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
