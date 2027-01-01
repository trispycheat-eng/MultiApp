package org.waxmoon

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.IDN
import java.util.Locale

/**
 * Lightweight DNS-focused local VPN.
 *
 * Android DNS traffic and selected well-known public DNS resolver IPs are routed
 * through this TUN interface. UDP/53 queries are inspected and forwarded or blocked;
 * packets to the captured resolver IPs on other ports are intentionally dropped.
 * General traffic to other destinations remains on the normal network connection.
 */
class DomainBlockVpnService : VpnService() {
    companion object {
        const val ACTION_START = "org.waxmoon.domainblock.START"
        const val ACTION_STOP = "org.waxmoon.domainblock.STOP"
        const val PREFS = "domain_blocker"
        const val PREF_ENABLED = "enabled"
        const val PREF_BLOCKLIST = "blocklist"
        const val PREF_ALLOWLIST = "allowlist"
        const val PREF_BLOCKED_COUNT = "blocked_count"
        const val PREF_LAST_BLOCKED = "last_blocked"
        private const val TAG = "DomainBlockVpn"
        private const val CHANNEL_ID = "domain_blocker"
        private const val NOTIFICATION_ID = 7401
        private const val DNS_ADDRESS = "10.10.10.1"
        private const val TUN_ADDRESS = "10.10.10.2"
        private const val DNS_PORT = 53

        const val DEFAULT_BLOCKLIST = """doubleclick.net
googlesyndication.com
googleadservices.com
adservice.google.com
pagead2.googlesyndication.com
securepubads.g.doubleclick.net
googletagmanager.com
adnxs.com
app-measurement.com
amazon-adsystem.com
adsrvr.org
adform.net
criteo.com
taboola.com
outbrain.com
scorecardresearch.com
quantserve.com
dns.google
cloudflare-dns.com
mozilla.cloudflare-dns.com
doh.opendns.com
dns.quad9.net
dns.nextdns.io
"""

        fun normalizeDomains(source: String): Set<String> {
            return source.lineSequence()
                .map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
                .mapNotNull { line ->
                    val parts = line.split(Regex("\\s+"))
                    val candidate = if (parts.size > 1 && isAddressLiteral(parts[0])) parts[1] else parts[0]
                    val normalized = candidate.removePrefix("*.").trim('.').lowercase(Locale.US)
                    val ascii = try {
                        IDN.toASCII(normalized, IDN.USE_STD3_ASCII_RULES)
                    } catch (_: IllegalArgumentException) {
                        return@mapNotNull null
                    }
                    val labels = ascii.split('.')
                    val validLabels = labels.all { label ->
                        label.isNotEmpty() && label.length <= 63 &&
                            label.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))
                    }
                    if (ascii.length <= 253 && labels.size >= 2 && validLabels) ascii else null
                }
                .toSet()
        }

        private fun isAddressLiteral(value: String): Boolean {
            return value == "0.0.0.0" || value == "127.0.0.1" ||
                value.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) || value == "::1"
        }

        fun matchesDomain(host: String, domains: Set<String>): Boolean {
            val normalized = host.trimEnd('.').lowercase(Locale.US)
            return domains.any { normalized == it || normalized.endsWith(".$it") }
        }
    }

    @Volatile private var running = false
    private var tunnel: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFiltering()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> startFiltering()
        }
        return START_STICKY
    }

    private fun startFiltering() {
        if (running) return
        createNotificationChannel()
        val notificationBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        startForeground(
            NOTIFICATION_ID,
            notificationBuilder
                .setContentTitle("TrispyCheats Domain Blocker")
                .setContentText("Filtering DNS requests on this device")
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setOngoing(true)
                .build()
        )

        try {
            val descriptor = Builder()
                .setSession("TrispyCheats Domain Blocker")
                .addAddress(TUN_ADDRESS, 32)
                .addDnsServer(DNS_ADDRESS)
                .addRoute(DNS_ADDRESS, 32)
                // Capture common hard-coded public DNS resolvers too. DNS replies
                // are generated locally; protected upstream sockets bypass this VPN.
                .addRoute("1.1.1.1", 32)
                .addRoute("1.0.0.1", 32)
                .addRoute("8.8.8.8", 32)
                .addRoute("8.8.4.4", 32)
                .addRoute("9.9.9.9", 32)
                .addRoute("149.112.112.112", 32)
                .establish()

            if (descriptor == null) {
                Log.e(TAG, "VPN interface could not be established; permission may have been revoked")
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, false).apply()
                stopForeground(true)
                stopSelf()
                return
            }

            tunnel = descriptor
            running = true
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, true).apply()
            worker = Thread({ processPackets(descriptor) }, "DomainBlock-DNS").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "DNS-only VPN started")
        } catch (error: Throwable) {
            Log.e(TAG, "Could not start DNS VPN", error)
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, false).apply()
            stopForeground(true)
            stopSelf()
        }
    }

    private fun processPackets(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val packetBuffer = ByteArray(32767)

        try {
            while (running) {
                val count = input.read(packetBuffer)
                if (count <= 0) continue
                val response = handlePacket(packetBuffer, count) ?: continue
                output.write(response)
            }
        } catch (error: Throwable) {
            if (running) Log.e(TAG, "DNS tunnel stopped unexpectedly", error)
        } finally {
            try { input.close() } catch (_: Throwable) { }
            try { output.close() } catch (_: Throwable) { }
        }
    }

    private fun handlePacket(packet: ByteArray, packetLength: Int): ByteArray? {
        if (packetLength < 28 || (packet[0].toInt() ushr 4 and 0x0F) != 4) return null
        val ipHeaderLength = (packet[0].toInt() and 0x0F) * 4
        if (ipHeaderLength < 20 || packetLength < ipHeaderLength + 8) return null
        if ((packet[9].toInt() and 0xFF) != 17) return null // UDP only.

        val sourcePort = readU16(packet, ipHeaderLength)
        val destinationPort = readU16(packet, ipHeaderLength + 2)
        if (destinationPort != DNS_PORT) return null

        val udpLength = readU16(packet, ipHeaderLength + 4)
        if (udpLength < 8 || ipHeaderLength + udpLength > packetLength) return null
        val dnsOffset = ipHeaderLength + 8
        val dnsQuery = packet.copyOfRange(dnsOffset, ipHeaderLength + udpLength)
        if (dnsQuery.size < 12 || (dnsQuery[2].toInt() and 0x80) != 0) return null

        val host = readQuestionName(dnsQuery) ?: return null
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val allowlist = normalizeDomains(prefs.getString(PREF_ALLOWLIST, "") ?: "")
        // Merge built-in protections with the user's additional rules so
        // existing installs receive the expanded defaults after an app update.
        val customBlocklist = prefs.getString(PREF_BLOCKLIST, "") ?: ""
        val blocklist = normalizeDomains("$DEFAULT_BLOCKLIST\n$customBlocklist")

        val blocked = !matchesDomain(host, allowlist) && matchesDomain(host, blocklist)
        val dnsResponse = if (blocked) {
            val nextCount = (prefs.getInt(PREF_BLOCKED_COUNT, 0).toLong() + 1L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            prefs.edit()
                .putInt(PREF_BLOCKED_COUNT, nextCount)
                .putString(PREF_LAST_BLOCKED, host)
                .apply()
            Log.d(TAG, "Blocked DNS request: $host (total=$nextCount)")
            buildDnsError(dnsQuery, 3) // NXDOMAIN
        } else {
            forwardDns(dnsQuery) ?: buildDnsError(dnsQuery, 2) // SERVFAIL
        }

        return buildIpv4UdpResponse(packet, ipHeaderLength, sourcePort, dnsResponse)
    }

    private fun forwardDns(query: ByteArray): ByteArray? {
        val upstreams = arrayOf("1.1.1.1", "8.8.8.8")
        for (upstream in upstreams) {
            try {
                DatagramSocket().use { socket ->
                    if (!protect(socket)) {
                        Log.w(TAG, "Could not protect upstream DNS socket")
                        return null
                    }
                    socket.soTimeout = 2500
                    val destination = InetAddress.getByName(upstream)
                    socket.send(DatagramPacket(query, query.size, destination, DNS_PORT))
                    val responseBuffer = ByteArray(4096)
                    val response = DatagramPacket(responseBuffer, responseBuffer.size)
                    socket.receive(response)
                    return response.data.copyOfRange(0, response.length)
                }
            } catch (error: Throwable) {
                Log.w(TAG, "DNS upstream $upstream failed: ${error.message}")
            }
        }
        return null
    }

    private fun readQuestionName(dns: ByteArray): String? {
        if (dns.size < 17 || readU16(dns, 4) < 1) return null
        var offset = 12
        val labels = ArrayList<String>()
        while (offset < dns.size) {
            val length = dns[offset++].toInt() and 0xFF
            if (length == 0) break
            if ((length and 0xC0) != 0 || length > 63 || offset + length > dns.size) return null
            labels.add(String(dns, offset, length, Charsets.US_ASCII))
            offset += length
        }
        if (labels.isEmpty()) return null
        return labels.joinToString(".").lowercase(Locale.US)
    }

    private fun buildDnsError(query: ByteArray, responseCode: Int): ByteArray {
        val response = query.copyOf()
        response[2] = (response[2].toInt() or 0x80).toByte() // QR = response.
        response[3] = ((response[3].toInt() and 0xF0) or 0x80 or (responseCode and 0x0F)).toByte() // RA + RCODE.
        response[6] = 0
        response[7] = 0
        response[8] = 0
        response[9] = 0
        response[10] = 0
        response[11] = 0
        return response
    }

    private fun buildIpv4UdpResponse(
        request: ByteArray,
        ipHeaderLength: Int,
        clientPort: Int,
        dnsPayload: ByteArray
    ): ByteArray {
        val packet = ByteArray(20 + 8 + dnsPayload.size)
        packet[0] = 0x45
        packet[1] = 0
        writeU16(packet, 2, packet.size)
        packet[4] = request[4]
        packet[5] = request[5]
        packet[6] = 0x40
        packet[7] = 0
        packet[8] = 64
        packet[9] = 17
        // Server address = request destination, client address = request source.
        System.arraycopy(request, 16, packet, 12, 4)
        System.arraycopy(request, 12, packet, 16, 4)
        writeU16(packet, 20, DNS_PORT)
        writeU16(packet, 22, clientPort)
        writeU16(packet, 24, 8 + dnsPayload.size)
        writeU16(packet, 26, 0) // UDP checksum is optional for IPv4.
        System.arraycopy(dnsPayload, 0, packet, 28, dnsPayload.size)
        writeU16(packet, 10, ipv4Checksum(packet, 0, 20))
        return packet
    }

    private fun ipv4Checksum(buffer: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        while (index < offset + length) {
            sum += (((buffer[index].toInt() and 0xFF) shl 8) or
                (buffer[index + 1].toInt() and 0xFF)).toLong()
            index += 2
        }
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
    }

    private fun writeU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 1] = (value and 0xFF).toByte()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Domain blocker",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Shows when DNS domain filtering is active." }
            )
        }
    }

    private fun stopFiltering() {
        running = false
        try { tunnel?.close() } catch (_: Throwable) { }
        tunnel = null
        worker?.interrupt()
        worker = null
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_ENABLED, false).apply()
        stopForeground(true)
    }

    override fun onRevoke() {
        stopFiltering()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopFiltering()
        super.onDestroy()
    }
}
