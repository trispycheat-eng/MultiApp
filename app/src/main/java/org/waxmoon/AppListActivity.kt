package org.waxmoon

import androidx.compose.ui.Alignment

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import org.waxmoon.ui.theme.GithubMultiAppTheme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.hack.opensdk.BuildConfig
import com.hack.opensdk.CmdConstants
import com.hack.opensdk.HackApi
import com.hack.utils.FileUtils
import java.io.File
class AppListActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val composeRoot = androidx.compose.ui.platform.LocalView.current
            SideEffect {
                composeRoot.isHapticFeedbackEnabled = false
                composeRoot.isSoundEffectsEnabled = false
            }
            GithubMultiAppTheme {
                var loading by rememberSaveable { mutableStateOf(true) }
                val loginPrefs = remember { getSharedPreferences("multapp_auth", Context.MODE_PRIVATE) }
                var authenticated by rememberSaveable { mutableStateOf(loginPrefs.getBoolean("remember_me", false)) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(1400)
                    loading = false
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedWhiteWavesBackground()
                    when {
                        loading -> StartupLoadingScreen()
                        authenticated -> AppLayout(onLogout = {
                            loginPrefs.edit().putBoolean("remember_me", false).apply()
                            authenticated = false
                        })
                        else -> LoginScreen(onLogin = { username, password, rememberMe ->
                            val valid = username == "Trispy" && password == "Trispy"
                            if (valid) {
                                loginPrefs.edit().putBoolean("remember_me", rememberMe).apply()
                            }
                            authenticated = valid
                        })
                    }
                }
                HelperUpdatePrompt()
            }
        }
    }
}

const val INSTALL_SUCCEEDED = 1
const val INSTALL_FAILED_ALREADY_EXISTS = -1
const val INSTALL_FAILED_INVALID_APK = -2
const val INSTALL_FAILED_INVALID_URI = -3

const val START_SUCCESS = 0
private val recentVirtualLaunchRequests = java.util.concurrent.ConcurrentHashMap<String, Long>()


val TAG = AppListActivity::class.simpleName
var reduceUiMotion by mutableStateOf(false)
var userSpace by mutableStateOf(0)
var dialogState = mutableStateOf(Any())


var assistInstallRequestContract = object : ActivityResultContract<ApkInfo, ApkInfo>() {
    var info: ApkInfo? = null

    override fun parseResult(resultCode: Int, intent: Intent?): ApkInfo {
        return info!!
    }

    override fun createIntent(context: Context, input: ApkInfo): Intent {
        info = input
        return Intent().apply {
            setDataAndType(requestInstallAssist(context), "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION.or(Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
            action = Intent.ACTION_VIEW
        }

    }

    fun requestInstallAssist(context: Context): Uri? {
        val file = File(context.externalCacheDir, "assist.apk")
        FileUtils.extractAsset(context, "assist.apk", file)
        val authority = context.packageName + ":" + MoonProvider::class.qualifiedName
        val uri = FileProvider.getUriForFile(context, authority, file)
        return uri
    }
}

fun isInstall(info: ApkInfo): Boolean {
    return try {
        val installedInfo = MoonApplication.INSTANCE().packageManager.getPackageInfo(info.getShellPackage(), 0)
        // Force an update of the old helper APK so its obsolete launcher entry is removed.
        (if (android.os.Build.VERSION.SDK_INT >= 28) installedInfo.longVersionCode else installedInfo.versionCode.toLong()) >= 1022L
    } catch (e: Exception) {
        false
    }
}


@Composable
fun AssistInstallDialog() {
    val openDialog = remember { dialogState }
    val launcher = rememberLauncherForActivityResult(contract = assistInstallRequestContract) {
        if (!isInstall(it)) {
            Toast.makeText(
                MoonApplication.INSTANCE(), R.string.toast_fail,
                Toast.LENGTH_SHORT
            ).show()
        }

    }
    if (openDialog.value is ApkInfo) {
        AlertDialog(
            onDismissRequest = {
                // Dismiss the dialog when the user clicks outside the dialog or on the back
                // button. If you want to disable that functionality, simply use an empty
                // onCloseRequest.
                openDialog.value = Any()
            },
            title = {
                Text(text = "Hint")
            },
            text = {
                Text(
                    "need install assist package "
                )
            },

            confirmButton = {
                TextButton(
                    onClick = {
                        launcher.launch(openDialog.value as ApkInfo)
                        openDialog.value = Any()
                    }
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        openDialog.value = Any()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun AnimatedWhiteWavesBackground() {
    if (reduceUiMotion) {
        Canvas(modifier = Modifier.fillMaxSize()) { drawRect(Color(0xFFF8FAFF)) }
        return
    }
    val transition = rememberInfiniteTransition()
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawRect(Color(0xFFF8FAFF))
        val w = size.width
        val h = size.height
        for (band in 0..5) {
            val path = androidx.compose.ui.graphics.Path()
            val center = h * (0.13f + band * 0.145f)
            val amplitude = h * (0.022f + (band % 3) * 0.006f)
            val speedOffset = phase * w * (if (band % 2 == 0) 1f else -1f)
            for (step in 0..80) {
                val x = w * step / 80f
                val angle = ((x + speedOffset + band * 95f) / w * Math.PI * 2.0)
                val y = center + kotlin.math.sin(angle).toFloat() * amplitude
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = if (band % 2 == 0) Color(0xFFB9C9E2).copy(alpha = 0.52f) else Color(0xFFD5DEEC).copy(alpha = 0.72f),
                style = Stroke(width = if (band % 2 == 0) 3.2f else 2.0f)
            )
        }
        val softPath = androidx.compose.ui.graphics.Path()
        val baseline = h * 0.83f
        for (step in 0..80) {
            val x = w * step / 80f
            val y = baseline + kotlin.math.sin(((x - phase * w) / w * Math.PI * 2.0)).toFloat() * h * 0.035f
            if (step == 0) softPath.moveTo(x, y) else softPath.lineTo(x, y)
        }
        drawPath(softPath, color = Color(0xFFCBD7E8).copy(alpha = 0.65f), style = Stroke(width = 4f))
    }
}

@Composable
fun StartupLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(92.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF172554), Color(0xFF2563EB)))),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                Text("TC", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.h4)
            }
            Spacer(Modifier.height(22.dp))
            Text("TRISPY CHEATS", color = Color(0xFF172554),
                fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.h6)
            Spacer(Modifier.height(18.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(34.dp),
                color = Color(0xFF2563EB),
                strokeWidth = 3.dp
            )
            Spacer(Modifier.height(10.dp))
            Text("Starting MultiApp…", color = Color(0xFF53627A),
                style = MaterialTheme.typography.caption)
        }
    }
}

@Composable
fun LoginScreen(onLogin: (String, String, Boolean) -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(false) }
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = 10.dp,
            backgroundColor = Color(0xFFFFFFFF),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("TrispyCheats", style = MaterialTheme.typography.h5, fontWeight = FontWeight.Bold, color = Color(0xFF171717))
                Text("Sign in to continue", color = Color(0xFF555555))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; error = false },
                    label = { Text("Username", color = Color(0xFF444444)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.outlinedTextFieldColors(
                        textColor = Color(0xFF171717),
                        cursorColor = Color(0xFF2457C5),
                        focusedBorderColor = Color(0xFF2457C5),
                        unfocusedBorderColor = Color(0xFF777777),
                        focusedLabelColor = Color(0xFF2457C5),
                        unfocusedLabelColor = Color(0xFF444444)
                    )
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = false },
                    label = { Text("Password", color = Color(0xFF444444)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.outlinedTextFieldColors(
                        textColor = Color(0xFF171717),
                        cursorColor = Color(0xFF2457C5),
                        focusedBorderColor = Color(0xFF2457C5),
                        unfocusedBorderColor = Color(0xFF777777),
                        focusedLabelColor = Color(0xFF2457C5),
                        unfocusedLabelColor = Color(0xFF444444)
                    )
                )
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = rememberMe,
                        onCheckedChange = { rememberMe = it },
                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFF2457C5))
                    )
                    Text("Remember me", color = Color(0xFF333333))
                }
                if (error) Text("Incorrect username or password", color = Color(0xFFB00020))
                Button(
                    onClick = {
                        val valid = username == "Trispy" && password == "Trispy"
                        error = !valid
                        if (valid) onLogin(username, password, rememberMe)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(backgroundColor = Color(0xFF202124), contentColor = Color.White)
                ) { Text("LOGIN") }
            }
        }
    }
}

@Composable
fun AppLayout(onLogout: () -> Unit = {}) {
    Scaffold(
        backgroundColor = Color.Transparent,
        topBar = { MyAppBar(onLogout) },
        content = { innerPadding ->
            AppDashboard(Modifier.padding(innerPadding))
            AssistInstallDialog()
        }
    )
}

@Composable
fun MyAppBar(onLogout: () -> Unit = {}) {
    var userId by rememberSaveable { mutableStateOf(userSpace) }
    var expanded by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf("") }
    val context = LocalContext.current
    TopAppBar(
        title = { Text("MultiApp", color = Color(0xFF202124)) },
        backgroundColor = Color.White.copy(alpha = 0.96f),
        actions = {
            IconButton(onClick = { if (userId > 0) { userSpace--; userId = userSpace } }) {
                Icon(Icons.Filled.ArrowLeft, contentDescription = "Previous space", tint = Color.DarkGray)
            }
            Text("Space $userId", color = Color.DarkGray)
            IconButton(onClick = { userSpace++; userId = userSpace }) {
                Icon(Icons.Filled.ArrowRight, contentDescription = "Next space", tint = Color.DarkGray)
            }
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = Color.DarkGray)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(onClick = { expanded = false; panel = "settings" }) { Text("Settings") }
                DropdownMenuItem(onClick = { expanded = false; panel = "logs" }) { Text("Crash Logs") }
                DropdownMenuItem(onClick = { expanded = false; panel = "about" }) { Text("About Me") }
                DropdownMenuItem(onClick = { expanded = false; panel = "domains" }) { Text("Domain Blocker") }
                DropdownMenuItem(onClick = { expanded = false; panel = "faq" }) { Text("FAQ") }
                DropdownMenuItem(onClick = { expanded = false; onLogout() }) { Text("Log out") }
                DropdownMenuItem(onClick = {
                    expanded = false
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/TrispyCheats")))
                }) { Text("Telegram: @TrispyCheats") }
            }
        }
    )
    if (panel == "settings") {
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Text("Settings") },
            text = {
                Column {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Performance mode", fontWeight = FontWeight.Bold)
                            Text("Reduces MultiApp background animation and UI work. It cannot force extra FPS inside games.", style = MaterialTheme.typography.caption)
                        }
                        Switch(checked = reduceUiMotion, onCheckedChange = { reduceUiMotion = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("For device-level gaming performance, use your phone's built-in game mode and close unused apps.")
                }
            },
            confirmButton = { TextButton(onClick = { panel = "" }) { Text("DONE") } }
        )
    }
    if (panel == "domains") {
        DomainBlockerDialog(onDismiss = { panel = "" })
    }
    if (panel == "about") {
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Text("About the Developer") },
            text = { Text("TrispyCheats\nIndependent Android app developer and coder. Building and improving mobile tools with a focus on simple design and useful features.\n\nTelegram: @TrispyCheats\nhttps://t.me/TrispyCheats") },
            confirmButton = { TextButton(onClick = { panel = "" }) { Text("CLOSE") } }
        )
    }
    if (panel == "faq") {
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Text("FAQ") },
            text = {
                Column {
                    Text("Q: Why does an app fail to open?\nA: Some apps rely on services or features that a virtual space may not support. Check Crash Logs and try adding the app again.")
                    Spacer(Modifier.height(8.dp))
                    Text("Q: Does Performance mode boost game FPS?\nA: It reduces MultiApp UI animation only. Game FPS depends on the phone, game and virtualisation overhead.")
                    Spacer(Modifier.height(8.dp))
                    Text("Q: Where can I get help?\nA: Visit the TrispyCheats Telegram channel.")
                }
            },
            confirmButton = { TextButton(onClick = { panel = "" }) { Text("CLOSE") } }
        )
    }
    if (panel == "logs") {
        val logFile = File(context.filesDir, "multapp-crash.log")
        val logText = remember(panel) {
            try {
                val mainLog = if (logFile.exists()) logFile.readText() else ""
                val helperLog = try {
                    val helperContext = context.createPackageContext(
                        BuildConfig.ASSIST_PACKAGE,
                        Context.CONTEXT_IGNORE_SECURITY
                    )
                    val helperFile = File(helperContext.filesDir, "multapp-helper-crash.log")
                    if (helperFile.exists()) helperFile.readText() else ""
                } catch (_: Throwable) {
                    ""
                }
                val combined = buildString {
                    if (mainLog.isNotBlank()) append("===== MAIN APP LOG =====\n").append(mainLog)
                    if (helperLog.isNotBlank()) append("\n===== VIRTUAL HELPER / RUNTIME LOG =====\n").append(helperLog)
                }
                if (combined.isBlank()) "No crash logs recorded yet." else combined.takeLast(16000)
            } catch (e: Throwable) {
                "Could not read crash logs: ${e.message}"
            }
        }
        val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Text("Crash Logs") },
            text = {
                Text(
                    logText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.caption
                )
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(onClick = {
                        clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(logText))
                        Toast.makeText(context, "Crash logs copied", Toast.LENGTH_SHORT).show()
                    }) { Text("COPY") }
                    TextButton(onClick = {
                        try { if (logFile.exists()) logFile.writeText("") } catch (_: Throwable) { }
                        try {
                            val helperContext = context.createPackageContext(
                                BuildConfig.ASSIST_PACKAGE,
                                Context.CONTEXT_IGNORE_SECURITY
                            )
                            File(helperContext.filesDir, "multapp-helper-crash.log").writeText("")
                        } catch (_: Throwable) { }
                        panel = ""
                    }) { Text("CLEAR") }
                    TextButton(onClick = { panel = "" }) { Text("CLOSE") }
                }
            }
        )
    }
}

@Composable
fun HelperUpdatePrompt() {
    val context = LocalContext.current
    var helperRequired by remember { mutableStateOf(false) }
    var installedVersion by remember { mutableStateOf(0L) }

    fun refreshHelperState() {
        installedVersion = try {
            context.packageManager.getPackageInfo(BuildConfig.ASSIST_PACKAGE, 0).let { info ->
                if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            }
        } catch (_: Exception) {
            0L
        }
        helperRequired = installedVersion < 1022L
    }

    val installer = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        refreshHelperState()
        if (!helperRequired) {
            Toast.makeText(context, "Virtual helper is installed", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Finish installing the virtual helper to continue.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        refreshHelperState()
        MoonApplication.recordDiagnostic(
            "Component check: helperPackage=${BuildConfig.ASSIST_PACKAGE}, helperVersion=$installedVersion, " +
                "helperRequired=$helperRequired; redirect handler is built into the main app"
        )
    }

    if (helperRequired) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Virtual helper required") },
            text = {
                Text(
                    if (installedVersion == 0L) {
                        "Install the bundled TrispyCheats virtual helper to enable the virtual app runtime."
                    } else {
                        "The installed virtual helper is version $installedVersion. Update it to version 1.0.20 or newer."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        val file = File(context.externalCacheDir, "assist.apk")
                        if (file.exists()) file.delete()
                        FileUtils.extractAsset(context, "assist.apk", file)
                        val authority = context.packageName + ":" + MoonProvider::class.qualifiedName
                        val uri = FileProvider.getUriForFile(context, authority, file)
                        val installIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        installer.launch(installIntent)
                    } catch (error: Exception) {
                        Log.e(TAG, "Could not start virtual helper install", error)
                        Toast.makeText(context, "Helper install failed: ${error.message}", Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text(if (installedVersion == 0L) "INSTALL HELPER" else "UPDATE HELPER")
                }
            }
        )
    }
}
@Composable
fun DomainBlockerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(DomainBlockVpnService.PREFS, Context.MODE_PRIVATE) }
    var blocklist by remember {
        mutableStateOf(prefs.getString(DomainBlockVpnService.PREF_BLOCKLIST, DomainBlockVpnService.DEFAULT_BLOCKLIST)
            ?: DomainBlockVpnService.DEFAULT_BLOCKLIST)
    }
    var allowlist by remember {
        mutableStateOf(prefs.getString(DomainBlockVpnService.PREF_ALLOWLIST, "") ?: "")
    }
    var enabled by remember { mutableStateOf(prefs.getBoolean(DomainBlockVpnService.PREF_ENABLED, false)) }
    var blockedCount by remember {
        mutableStateOf(prefs.getInt(DomainBlockVpnService.PREF_BLOCKED_COUNT, 0))
    }
    var lastBlocked by remember {
        mutableStateOf(prefs.getString(DomainBlockVpnService.PREF_LAST_BLOCKED, "") ?: "")
    }

    LaunchedEffect(enabled) {
        while (enabled) {
            blockedCount = prefs.getInt(DomainBlockVpnService.PREF_BLOCKED_COUNT, 0)
            lastBlocked = prefs.getString(DomainBlockVpnService.PREF_LAST_BLOCKED, "") ?: ""
            kotlinx.coroutines.delay(1000L)
        }
    }

    fun saveRules() {
        prefs.edit()
            .putString(DomainBlockVpnService.PREF_BLOCKLIST, blocklist)
            .putString(DomainBlockVpnService.PREF_ALLOWLIST, allowlist)
            .apply()
        Toast.makeText(context, "Domain rules saved", Toast.LENGTH_SHORT).show()
    }

    fun startVpnNow() {
        val intent = Intent(context, DomainBlockVpnService::class.java).setAction(DomainBlockVpnService.ACTION_START)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
            enabled = true
        } catch (error: Exception) {
            enabled = false
            Toast.makeText(context, "Could not start DNS blocker: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            startVpnNow()
        } else {
            enabled = false
            Toast.makeText(context, "VPN permission was not granted", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestEnable() {
        saveRules()
        val permissionIntent = VpnService.prepare(context)
        if (permissionIntent == null) startVpnNow()
        else permissionLauncher.launch(permissionIntent)
    }

    fun stopVpn() {
        val intent = Intent(context, DomainBlockVpnService::class.java).setAction(DomainBlockVpnService.ACTION_STOP)
        context.startService(intent)
        prefs.edit().putBoolean(DomainBlockVpnService.PREF_ENABLED, false).apply()
        enabled = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Domain Blocker") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    if (enabled) "DNS filtering is enabled" else "DNS filtering is disabled",
                    color = if (enabled) Color(0xFF16803C) else Color.DarkGray,
                    fontWeight = FontWeight.Bold
                )
                Text("Blocked DNS requests: $blockedCount", fontWeight = FontWeight.SemiBold)
                Text("Last blocked domain: ${if (lastBlocked.isBlank()) "None yet" else lastBlocked}",
                    style = MaterialTheme.typography.caption, color = Color.DarkGray)
                TextButton(
                    onClick = {
                        prefs.edit()
                            .putInt(DomainBlockVpnService.PREF_BLOCKED_COUNT, 0)
                            .remove(DomainBlockVpnService.PREF_LAST_BLOCKED)
                            .apply()
                        blockedCount = 0
                        lastBlocked = ""
                    }
                ) { Text("RESET BLOCK STATS") }
                Text("Blocked domains (one per line; wildcard subdomains and hosts-file lines are supported)")
                OutlinedTextField(
                    value = blocklist,
                    onValueChange = { blocklist = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 7
                )
                Text("Allowed domains (these take priority over the blocklist)")
                OutlinedTextField(
                    value = allowlist,
                    onValueChange = { allowlist = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5
                )
                Text(
                    "This local VPN filters IPv4 UDP DNS and captures common hard-coded public DNS resolver IPs. Other IPv6 resolvers, other DoH providers, and direct IP connections may bypass it. Android allows one active VPN at a time.",
                    style = MaterialTheme.typography.caption,
                    color = Color.DarkGray
                )
                Button(
                    onClick = { if (enabled) stopVpn() else requestEnable() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = if (enabled) Color(0xFF8B1E1E) else Color(0xFF202124),
                        contentColor = Color.White
                    )
                ) {
                    Text(if (enabled) "DISABLE BLOCKER" else "ENABLE DNS BLOCKER")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { saveRules(); onDismiss() }) { Text("SAVE") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CLOSE") }
        }
    )
}

@Composable
fun AppDashboard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val hostApps = remember { mutableStateListOf<ApkInfo>() }
    val addedApps = remember { mutableStateListOf<ApkInfo>() }
    var showAddApps by remember { mutableStateOf(false) }
    var showHelperUpgrade by remember { mutableStateOf(false) }
    var helperUpgradeChecked by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }

    fun refreshApps() {
        hostApps.clear()
        addedApps.clear()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installedInSpace = try {
            HackApi.getInstalledPackages(0, userSpace)?.toSet() ?: emptySet()
        } catch (e: Exception) {
            Log.e(TAG, "Could not read virtual-space packages", e)
            emptySet()
        }
        val resolved = context.packageManager.queryIntentActivities(launcherIntent, 0)
        val seen = HashSet<String>()
        for (resolve in resolved) {
            val pkg = resolve.activityInfo.packageName
            if (pkg == context.packageName || !seen.add(pkg)) continue
            try {
                val info = ApkInfo(resolve.activityInfo.applicationInfo.sourceDir, true)
                info.init(context, pkg)
                if (info.valid()) {
                    hostApps.add(info)
                    if (installedInSpace.contains(pkg)) addedApps.add(info)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Skipping unsupported app $pkg", e)
            }
        }
    }

    LaunchedEffect(userSpace, refreshKey) { refreshApps() }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Button(
            onClick = { refreshApps(); showAddApps = true },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Color(0xFF202124), contentColor = Color.White),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("ADD APPS", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Text("Apps in Space $userSpace", style = MaterialTheme.typography.h6, color = Color(0xFF202124), fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (addedApps.isEmpty()) {
            Text("No apps added to this space yet. Tap ADD APPS to choose an app.", color = Color.DarkGray, modifier = Modifier.padding(12.dp))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(addedApps.size) { index ->
                    val app = addedApps[index]
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable { startApp(app) },
                        elevation = 3.dp,
                        backgroundColor = Color.White.copy(alpha = 0.96f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Image(bitmap = app.bitmap, contentDescription = app.label, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.label, color = Color(0xFF202124), fontWeight = FontWeight.Medium)
                                Text("Tap to open inside MultiApp", color = Color(0xFF555555), style = MaterialTheme.typography.caption)
                            }
                            IconButton(onClick = {
                                val result = uninstall(app)
                                if (result == 1) {
                                    Toast.makeText(context, "Removed from this space", Toast.LENGTH_SHORT).show()
                                    refreshKey++
                                } else {
                                    Toast.makeText(context, "Remove failed ($result)", Toast.LENGTH_LONG).show()
                                }
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove from space", tint = Color.DarkGray)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddApps) {
        AlertDialog(
            onDismissRequest = { showAddApps = false },
            title = { Text("Add apps to MultiApp") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(hostApps.size) { index ->
                        val app = hostApps[index]
                        val alreadyAdded = addedApps.any { it.pkgName == app.pkgName }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !alreadyAdded) {
                                val result = install(app)
                                if (result == INSTALL_SUCCEEDED || result == INSTALL_FAILED_ALREADY_EXISTS) {
                                    if (addedApps.none { it.pkgName == app.pkgName }) addedApps.add(app)
                                    Toast.makeText(context, if (result == INSTALL_SUCCEEDED) "Added to MultiApp" else "Already added", Toast.LENGTH_SHORT).show()
                                    refreshKey++
                                } else {
                                    Toast.makeText(context, "Could not add ${app.label} (error $result)", Toast.LENGTH_LONG).show()
                                }
                            }.padding(vertical = 9.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Image(bitmap = app.bitmap, contentDescription = null, modifier = Modifier.size(38.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(app.label, color = Color(0xFF202124), modifier = Modifier.weight(1f))
                            if (alreadyAdded) {
                                Text("ADDED", color = Color(0xFF16803C), fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Filled.Add, contentDescription = "Add")
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddApps = false }) { Text("DONE") } }
        )
    }
}

@Composable
fun BodyContent(modifier: Modifier = Modifier) {
    AppDashboard(modifier)
}

@Composable
fun ApkItem(modifier: Modifier = Modifier, apkInfo: ApkInfo) {
    var isExpanded by remember { mutableStateOf(false) }
    Column(
        modifier = modifier.padding(5.dp)
    ) {
        //ApkBaseInfo
        Row(modifier.fillMaxWidth(1.0f).clickable { startApp(apkInfo) }) {
            Image(
                bitmap = apkInfo.bitmap,
                contentDescription = null,
                modifier = modifier
                    .padding(5.dp)
                    .clip(CircleShape)
                    .size(60.dp)
                    .border(2.dp, MaterialTheme.colors.secondaryVariant, CircleShape)
            )
            Spacer(modifier = modifier.width(10.dp))

            Column(
                modifier
                    .padding(8.dp)
                    .weight(1.0f)
            ) {
                Text(text = apkInfo.label, fontWeight = FontWeight.Bold)
                Spacer(modifier = modifier.padding(3.dp))
                Log.d(TAG, "ApkInfo.pkgName: ${apkInfo.pkgName}")
                Text(
                    text = "${stringResource(id = R.string.item_pkg_name)}${apkInfo.pkgName}",
                    color = MaterialTheme.colors.secondaryVariant)
            }

            IconButton(onClick = { install(apkInfo) }) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add app to this space"
                )
            }
            IconButton(onClick = { isExpanded = !isExpanded }) {
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription =
                    if (isExpanded)
                        stringResource(R.string.item_show_less)
                    else
                        stringResource(R.string.item_show_more)
                )
            }
        }
        //detailInfo
        if (isExpanded) {
            Row(
                modifier = modifier
                    .padding(10.dp)
                    .fillMaxWidth(1.0f),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = { uninstall(apkInfo) }) {
                    Text(
                        text = stringResource(id = R.string.item_btn_uninstall),
                        color = Color.Gray
                    )
                }
                TextButton(onClick = { install(apkInfo) }) {
                    Text(text = stringResource(id = R.string.item_btn_install))
                }

                TextButton(onClick = {
                    if (TextUtils.equals(BuildConfig.ASSIST_PACKAGE, apkInfo.getShellPackage())) {
                        if (!isInstall(apkInfo)) {
                            dialogState.value = apkInfo
                            return@TextButton
                        }
                    }
                    startApp(apkInfo)
                }) {
                    Text(
                        text = stringResource(id = R.string.item_btn_start),
                        color = MaterialTheme.colors.secondary
                    )
                }
            }
        }
    }
}

// Google Play shortcut intentionally removed. All app launches must use the selected virtual space.

var uninstall: (ApkInfo)->Int = { apkInfo ->
    try {
        HackApi.uninstallPackage(apkInfo.pkgName, userSpace)
    } catch (error: Throwable) {
        MoonApplication.recordDiagnostic("Uninstall failed for ${apkInfo.pkgName} in space $userSpace: $error")
        Log.e(TAG, "Virtual uninstall failed for ${apkInfo.pkgName}", error)
        -10000
    }
}

var install: (ApkInfo)->Int = { apkInfo ->
    val ret = try {
        HackApi.installPackageFromHost(apkInfo.pkgName, userSpace, false)
    } catch (error: Throwable) {
        MoonApplication.recordDiagnostic("Install failed for ${apkInfo.pkgName} in space $userSpace: $error")
        Log.e(TAG, "Virtual install failed for ${apkInfo.pkgName}", error)
        -10000
    }
    when (ret) {
        INSTALL_SUCCEEDED -> Toast.makeText(MoonApplication.INSTANCE(), R.string.toast_success, Toast.LENGTH_SHORT).show()
        INSTALL_FAILED_ALREADY_EXISTS -> Toast.makeText(MoonApplication.INSTANCE(), R.string.toast_already_installed, Toast.LENGTH_SHORT).show()
        else -> Toast.makeText(MoonApplication.INSTANCE(), "Install failed ($ret)", Toast.LENGTH_LONG).show()
    }
    ret
}

private fun repairVirtualPackageFromHost(context: Context, packageName: String, spaceId: Int): Int {
    val hostInfo = context.packageManager.getPackageInfo(
        packageName,
        android.content.pm.PackageManager.GET_ACTIVITIES
    )
    val sourceFiles = linkedSetOf<String>()
    hostInfo.applicationInfo.sourceDir?.let { sourceFiles.add(it) }
    hostInfo.applicationInfo.splitSourceDirs?.forEach { sourceFiles.add(it) }
    val apkBytes = sourceFiles.map { File(it) }.filter { it.isFile }.sumOf { it.length() }
    val availableBytes = context.filesDir.usableSpace

    MoonApplication.recordDiagnostic(
        "Repairing $packageName in space $spaceId directly from host PackageManager; " +
            "hostApkCount=${sourceFiles.size}; hostApkBytes=$apkBytes; " +
            "appPrivateFreeBytes=$availableBytes; stagingCopy=disabled"
    )

    // The engine already exposes a host-package installer. Force a refresh through
    // that API rather than making an extra 440 MB+ copy of every split APK.
    val result = HackApi.installPackageFromHost(packageName, spaceId, true)
    MoonApplication.recordDiagnostic(
        "Direct host reinstall returned $result for $packageName; " +
            "remainingAppPrivateFreeBytes=${context.filesDir.usableSpace}"
    )
    return result
}

private fun virtualActivitySummary(packageInfo: PackageInfo?): String {
    val activities = packageInfo?.activities
    return if (activities.isNullOrEmpty()) "none" else activities.joinToString { activity ->
        "${activity.name}[enabled=${activity.enabled},exported=${activity.exported}]"
    }
}

private fun waitForVirtualApp(packageName: String, spaceId: Int, timeoutMs: Long): Boolean {
    val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
    do {
        try {
            if (HackApi.hasAnyRunningActivity(spaceId, packageName)) return true
        } catch (error: Throwable) {
            MoonApplication.recordDiagnostic("Running-activity poll failed for $packageName in space $spaceId: $error")
            return false
        }
        try {
            Thread.sleep(650)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            return false
        }
    } while (android.os.SystemClock.elapsedRealtime() < deadline)
    return false
}

var startApp: (ApkInfo)->Unit = startApp@{ apkInfo ->
    val appContext = MoonApplication.INSTANCE()
    try {
        val pkg = apkInfo.pkgName
        val launchSpace = userSpace
        val launchKey = "$launchSpace:$pkg"
        val now = android.os.SystemClock.elapsedRealtime()
        val allowLaunch = synchronized(recentVirtualLaunchRequests) {
            val previous = recentVirtualLaunchRequests[launchKey]
            if (previous != null && now - previous < 15000L) {
                false
            } else {
                recentVirtualLaunchRequests[launchKey] = now
                true
            }
        }
        if (!allowLaunch) {
            MoonApplication.recordDiagnostic("Repeated launch request suppressed for $pkg in space $launchSpace")
            return@startApp
        }
        val installed = try {
            HackApi.getInstalledPackages(0, launchSpace)?.contains(pkg) == true
        } catch (e: Exception) {
            Log.e(TAG, "Virtual package check failed for $pkg in space $launchSpace", e)
            MoonApplication.recordDiagnostic("Package check failed for $pkg in space $launchSpace: $e")
            false
        }

        MoonApplication.recordDiagnostic("Launch request: package=$pkg space=$launchSpace virtualInstalled=$installed")

        if (!installed) {
            MoonApplication.recordDiagnostic("Launch skipped: $pkg is not installed in Space $launchSpace")
        } else {
            val hostIntent = try {
                appContext.packageManager.getLaunchIntentForPackage(pkg)
            } catch (e: Exception) {
                Log.w(TAG, "Host launch-intent lookup failed for $pkg", e)
                null
            }

            var virtualIntent = try {
                HackApi.getLaunchIntentForPackage(pkg, launchSpace)
            } catch (e: Exception) {
                Log.w(TAG, "Virtual launch-intent lookup failed for $pkg", e)
                null
            }

            var virtualInfo = try {
                HackApi.getPackageInfo(pkg, launchSpace, android.content.pm.PackageManager.GET_ACTIVITIES)
            } catch (e: Exception) {
                Log.w(TAG, "Virtual package info lookup failed for $pkg", e)
                null
            }

            val targetComponent = hostIntent?.component
            var virtualTargetActivity = try {
                if (targetComponent != null) HackApi.getActivityInfo(
                    targetComponent, 0, launchSpace
                ) else null
            } catch (e: Exception) {
                Log.w(TAG, "Virtual activity lookup failed for $targetComponent", e)
                null
            }

            MoonApplication.recordDiagnostic(
                "Activity registry for $pkg: hostComponent=${targetComponent?.flattenToShortString() ?: "none"}; " +
                    "virtualLaunch=${virtualIntent?.component?.flattenToShortString() ?: "none"}; " +
                    "virtualActivities=${virtualActivitySummary(virtualInfo)}; " +
                    "virtualTargetFound=${virtualTargetActivity != null}"
            )
            if (virtualIntent == null && virtualTargetActivity != null) {
                MoonApplication.recordDiagnostic(
                    "Virtual launcher query returned no result for $pkg, but its exact ActivityInfo exists; " +
                        "will launch the registered virtual component without staging APK copies."
                )
            }

            // Do not reinstall merely because the virtual launcher query is empty.
            // If ActivityInfo exists, use that exact registered virtual component.
            // Repair only when the target activity is genuinely absent from the virtual registry.
            if (hostIntent != null && virtualTargetActivity == null) {
                try {
                    val repairResult = repairVirtualPackageFromHost(appContext, pkg, launchSpace)
                    MoonApplication.recordDiagnostic("Full APK-set repair returned $repairResult for $pkg")
                    if (repairResult == INSTALL_SUCCEEDED || repairResult == INSTALL_FAILED_ALREADY_EXISTS) {
                        virtualIntent = HackApi.getLaunchIntentForPackage(pkg, launchSpace)
                        virtualInfo = HackApi.getPackageInfo(
                            pkg, launchSpace, android.content.pm.PackageManager.GET_ACTIVITIES
                        )
                        virtualTargetActivity = try {
                            targetComponent?.let { HackApi.getActivityInfo(it, 0, launchSpace) }
                        } catch (e: Exception) {
                            null
                        }
                        MoonApplication.recordDiagnostic(
                            "After repair $pkg: virtualLaunch=${virtualIntent?.component?.flattenToShortString() ?: "none"}; " +
                                "virtualActivities=${virtualActivitySummary(virtualInfo)}; " +
                                "virtualTargetFound=${virtualTargetActivity != null}"
                        )
                    } else {
                        MoonApplication.recordDiagnostic(
                            "Full APK-set repair did not complete for $pkg (result=$repairResult)"
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Full APK-set repair failed for $pkg", e)
                    MoonApplication.recordDiagnostic("Full APK-set repair exception for $pkg: $e")
                }
            }

            // OpenSDK's documented launch flow is to pass the host PackageManager
            // launch Intent together with the selected virtual userId. The engine
            // resolves that app inside launchSpace; prefer this contract and use the
            // virtual-only Intent only when the host has no launcher Intent.
            val virtualComponent = virtualTargetActivity?.let { activity ->
                android.content.ComponentName(activity.packageName, activity.name)
            }
            val launchIntent = hostIntent
                ?: virtualIntent
                ?: virtualComponent?.let { component ->
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(component)
                }

            if (launchIntent == null) {
                val message = "No virtual launcher activity could be resolved for $pkg"
                Log.e(TAG, message)
                MoonApplication.recordDiagnostic(message)
                // Keep launch failures in Crash Logs instead of repeating popup feedback.
            } else {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                val component = launchIntent.component?.flattenToShortString() ?: "implicit"
                val launchSource = when {
                    hostIntent != null && launchIntent.component == hostIntent.component -> "host-package-manager"
                    virtualIntent != null && launchIntent.component == virtualIntent.component -> "virtual-package-manager"
                    else -> "registered-virtual-activity"
                }
                MoonApplication.recordDiagnostic(
                    "Starting $pkg in space $launchSpace via $component; source=$launchSource; " +
                        "action=${launchIntent.action}; categories=${launchIntent.categories}"
                )

                // Use the documented activity launch API only. The deprecated package-level
                // fallback can report acceptance even when no activity starts, which caused
                // duplicate internal launch attempts and repeated error feedback.
                val startRet = try {
                    HackApi.startActivity(launchIntent, launchSpace)
                } catch (launchError: Throwable) {
                    MoonApplication.recordDiagnostic("HackApi.startActivity threw for $pkg in space $launchSpace: $launchError")
                    Int.MIN_VALUE
                }
                MoonApplication.recordDiagnostic("HackApi.startActivity returned $startRet for $pkg in space $launchSpace")

                val launchAccepted = startRet == START_SUCCESS || startRet == 2 || startRet == 3
                if (launchAccepted) {
                    MoonApplication.recordDiagnostic(
                        "Launch request accepted for $pkg (startActivity=$startRet); checking activity visibility once"
                    )
                    Thread {
                        val running = waitForVirtualApp(pkg, launchSpace, 8000L)
                        MoonApplication.recordDiagnostic(
                            "Post-launch activity check for $pkg in space $launchSpace: running=$running; startActivity=$startRet"
                        )
                    }.start()
                } else {
                    val resultMeaning = if (startRet == -92) "START_CLASS_NOT_FOUND" else "START_FAILED"
                    val runtime = try {
                        HackApi.getRuntimeProperties().toString()
                    } catch (e: Throwable) {
                        "unavailable (${e.message})"
                    }
                    val message = "Virtual launch failed: package=$pkg space=$launchSpace result=$startRet " +
                        "meaning=$resultMeaning; hostComponent=${hostIntent?.component}; " +
                        "virtualTarget=${virtualTargetActivity?.name}; " +
                        "virtualActivities=${virtualActivitySummary(virtualInfo)}; runtime=$runtime"
                    Log.e(TAG, message)
                    MoonApplication.recordDiagnostic(message)
                    // No automatic package-level retries, toast loops, or haptic feedback.
                }
            }
        }
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to open virtual app ${apkInfo.pkgName} in space $userSpace", e)
        MoonApplication.recordDiagnostic("Launch exception for ${apkInfo.pkgName} in space $userSpace: $e")
        // The exception is preserved in Crash Logs; no repeated popup feedback.
    }
}

@Stable
class ApkInfo constructor(val apkPath: String, val sysInstalled: Boolean) {
    lateinit var label: String
    lateinit var pkgName: String
    lateinit var version: String
    lateinit var bitmap: ImageBitmap
    //系统app，比如通讯录，设置，相机等，暂不支持
    var sysApp: Boolean = false
    var extras: Bundle? = null


    fun getShellPackage():String{
        if (extras == null) {
            extras = HackApi.getPackageSetting(pkgName,userSpace, 0)
        }
        val assist: Boolean? = extras?.getBoolean(CmdConstants.PKG_SET_REQUEST_ASSISTANT, false)
        return if (assist != null && assist) BuildConfig.ASSIST_PACKAGE else BuildConfig.MASTER_PACKAGE
    }

    fun init(context: Context, pkg: String?) {
        val pm = context.packageManager
        val pkgInfo: PackageInfo?
        if (sysInstalled && pkg != null) {
            pkgInfo = pm.getPackageInfo(pkg, 0)
            val labelId: Int = pkgInfo.applicationInfo.labelRes
            when (labelId) {
                0 -> { label = pkgInfo.packageName}
                else -> {
                    label = pm.getResourcesForApplication(pkgInfo.packageName).getString(labelId)
                }
            }
        } else {
            pkgInfo = pm.getPackageArchiveInfo(apkPath, 0)
            label = pkgInfo?.packageName ?: ""
        }
        if (pkgInfo != null) {
            pkgInfo.applicationInfo.publicSourceDir
            pkgName = pkgInfo.packageName
            version = pkgInfo.versionName ?: ""
            val icon = pkgInfo.applicationInfo.loadIcon(pm)
            bitmap = getAppIconCompat(icon)
            sysApp = (pkgInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        }
    }

    fun valid(): Boolean {
        return pkgName.isNotBlank() && version.isNotBlank() && !sysApp
    }

    private fun getAppIconCompat(icon: Drawable) : ImageBitmap {
        // Some launcher icons (notably adaptive/vector wrappers) report -1 dimensions.
        // Normalize them before creating the bitmap so one malformed icon cannot crash
        // the app-list rendering path.
        val width = icon.intrinsicWidth.takeIf { it > 0 } ?: 96
        val height = icon.intrinsicHeight.takeIf { it > 0 } ?: 96
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val tmpCanvas = Canvas(bitmap)
        icon.setBounds(0, 0, width, height)
        icon.draw(tmpCanvas)
        return bitmap.asImageBitmap()
    }

    override fun toString(): String {
        return "ApkInfo(apkPath='$apkPath', sysInstalled=$sysInstalled, " +
                "label='$label', pkgName='$pkgName', " +
                "version='$version', bitmap=$bitmap, sysApp=$sysApp)"
    }

}

@Composable
fun Greeting(name: String) {
    Text(text = "Hello $name!")
}

@Preview(showBackground = true)
@Composable
fun DefaultPreview() {
    GithubMultiAppTheme {
        Greeting("Android")
    }
}