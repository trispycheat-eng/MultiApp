package org.waxmoon;

import android.content.Context;
import android.util.Log;

import com.hack.opensdk.HackApplication;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Records uncaught exceptions in the helper/runtime process for the host Crash Logs panel. */
public class App extends HackApplication {
    @Override
    protected void attachBaseContext(Context base) {
        installHelperCrashLogger(base);
        super.attachBaseContext(base);
    }

    @Override
    public void onCreate() {
        configureSilentRuntimeNotificationChannel();
        super.onCreate();
    }

    private void configureSilentRuntimeNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return;
        try {
            android.app.NotificationManager manager =
                (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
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
            Log.w("TrispyHelper", "Could not configure silent runtime notification channel", error);
        }
    }

    private static void installHelperCrashLogger(Context context) {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                File log = new File(context.getFilesDir(), "multapp-helper-crash.log");
                try (FileWriter writer = new FileWriter(log, true)) {
                    writer.append("\n===== HELPER CRASH ")
                        .append(new java.util.Date().toString())
                        .append(" =====\nThread: ")
                        .append(thread.getName())
                        .append("\n");
                    StringWriter trace = new StringWriter();
                    error.printStackTrace(new PrintWriter(trace));
                    writer.append(trace.toString()).append("\n");
                }
            } catch (Throwable ignored) {
            }
            Log.e("TrispyHelperCrash", "Uncaught helper/runtime exception", error);
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }
}
