package org.waxmoon;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;

import com.hack.Slog;
import com.hack.opensdk.HackApi;
import com.hack.opensdk.HackApplication;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.FileWriter;

public class MoonApplication extends HackApplication {

    private static MoonApplication sInstance;

    @Override
    protected void attachBaseContext(Context base) {
        sInstance = this;
        installCrashLogger(base);
        configureSilentRuntimeNotificationChannel(base);
        repairEngineCache(base);
        try {
            super.attachBaseContext(base);
        } catch (RuntimeException | Error error) {
            java.io.StringWriter trace = new java.io.StringWriter();
            error.printStackTrace(new java.io.PrintWriter(trace));
            recordDiagnostic(base, "Virtual engine failed during host attachBaseContext:\n" + trace);
            throw error;
        }
    }

    private static boolean containsBytes(File file, byte[] marker) {
        if (file == null || !file.isFile() || file.length() <= 0 || file.length() > 16 * 1024 * 1024) return false;
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int count = input.read(data, offset, data.length - offset);
                if (count < 0) break;
                offset += count;
            }
            if (offset != data.length || marker.length == 0) return false;
            for (int i = 0; i <= data.length - marker.length; i++) {
                int j = 0;
                while (j < marker.length && data[i + j] == marker[j]) j++;
                if (j == marker.length) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private static boolean hasLegacyStoreRedirect(File libRoot) {
        if (libRoot == null) return false;
        byte[] playUrl = "https://play.google.com/store/apps/details?id=".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] marketUrl = "market://details?id=".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] legacyStorePackage = ("com.android.vending" + (char) 0).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] oldRedirectShimPackage = ("org.waxmoon.github3" + (char) 0).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] oldHostAppPackage = ("org.waxmoon.github64" + (char) 0).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] oldHelperPackage = ("org.waxmoon.github32" + (char) 0).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (String abi : Build.SUPPORTED_ABIS) {
            File library = new File(new File(libRoot, abi), "libmultiapp.so");
            if (containsBytes(library, playUrl) || containsBytes(library, marketUrl) || containsBytes(library, legacyStorePackage) || containsBytes(library, oldRedirectShimPackage) || containsBytes(library, oldHostAppPackage) || containsBytes(library, oldHelperPackage)) return true;
        }
        return false;
    }

    private static void repairEngineCache(Context context) {
        File config = new File(new File(context.getFilesDir(), ".plugin"), "version.json");
        if (!config.isFile()) return;

        try (FileReader reader = new FileReader(config)) {
            char[] chars = new char[(int) Math.min(Math.max(config.length(), 1), 8192)];
            int count = reader.read(chars);
            JSONObject data = new JSONObject(count > 0 ? new String(chars, 0, count) : "{}");
            String current = data.optString("current", "");
            File workspace = TextUtils.isEmpty(current) ? null : new File(current);
            File engineJar = workspace == null ? null : new File(workspace, "base.apk");
            File libRoot = workspace == null ? null : new File(workspace, "lib");
            boolean hasNativeLib = false;
            boolean legacyStoreRedirect = hasLegacyStoreRedirect(libRoot);
            if (legacyStoreRedirect) {
                recordDiagnostic(context, "Cached engine contains a legacy marketplace URL or external redirect target; forcing extraction of the single-app redirect engine.");
            }

            if (libRoot != null) {
                for (String abi : Build.SUPPORTED_ABIS) {
                    File abiDir = new File(libRoot, abi);
                    File[] libraries = abiDir.listFiles((dir, name) -> name.endsWith(".so"));
                    if (libraries != null && libraries.length > 0) {
                        hasNativeLib = true;
                        break;
                    }
                }
            }

            if (engineJar == null || !engineJar.isFile() || engineJar.length() == 0 || !hasNativeLib || legacyStoreRedirect) {
                recordDiagnostic(context, "Virtualization engine cache is incomplete; forcing engine extraction.");
                config.delete();
            }
        } catch (Throwable error) {
            recordDiagnostic(context, "Virtualization engine cache metadata is invalid; forcing engine extraction: " + error);
            config.delete();
        }
    }

    public static void recordDiagnostic(String message) {
        MoonApplication app = sInstance;
        if (app != null) recordDiagnostic(app, message);
    }

    private static void recordDiagnostic(Context context, String message) {
        try (FileWriter writer = new FileWriter(new File(context.getFilesDir(), "multapp-crash.log"), true)) {
            writer.append("\n[").append(new java.util.Date().toString()).append("] ")
                .append(message).append("\n");
        } catch (Throwable ignored) { }
    }

    private void configureSilentRuntimeNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            android.app.NotificationManager manager =
                (android.app.NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            // The SDK creates this channel during attachBaseContext. Replace it
            // before SDK initialization so its first foreground notification is silent.
            manager.deleteNotificationChannel("hack_forground_id");
            android.app.NotificationChannel channel = new android.app.NotificationChannel(
                "hack_forground_id",
                "MultiApp background service",
                android.app.NotificationManager.IMPORTANCE_LOW
            );
            channel.enableVibration(false);
            channel.setVibrationPattern(null);
            channel.setSound(null, null);
            channel.enableLights(false);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        } catch (Throwable error) {
            java.io.StringWriter trace = new java.io.StringWriter();
            error.printStackTrace(new java.io.PrintWriter(trace));
            recordDiagnostic(context, "Could not configure silent runtime notification channel:\n" + trace);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        monitorApplicationEvent();
    }

    public static MoonApplication INSTANCE() {
        return sInstance;
    }

    private void installCrashLogger(Context context) {
        final File logFile = new File(context.getFilesDir(), "multapp-crash.log");
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try (FileWriter writer = new FileWriter(logFile, true)) {
                writer.append("\n===== CRASH " + new java.util.Date() + " =====\n");
                writer.append("Thread: " + thread.getName() + "\n");
                java.io.StringWriter trace = new java.io.StringWriter();
                error.printStackTrace(new java.io.PrintWriter(trace));
                writer.append(trace.toString()).append("\n");
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private void monitorApplicationEvent() {
        final String TAG = "EVENT";
        HackApi.registerApplicationCallback(new HackApi.ApplicationCallback() {
            @Override
            public void onInitAppContext(Object loadedApk, Context appContext) {
                Slog.d(TAG, "onInitAppContext %s %s", loadedApk, appContext);
            }

            @Override
            public void onAttachBaseContext(Application app) {
                Slog.d(TAG, "onAttachBaseContext %s", app);
            }

            @Override
            public void onInstallProviders(Application app) {
                Slog.d(TAG, "onInstallProviders %s", app);
            }

            @Override
            public void onCreate(Application app) {
                Slog.d(TAG, "onCreate %s", app);
            }
        });
    }
}
