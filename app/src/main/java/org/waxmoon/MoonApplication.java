package org.waxmoon;

import android.app.Application;
import android.content.Context;

import com.hack.Slog;
import com.hack.opensdk.HackApi;
import com.hack.opensdk.HackApplication;

public class MoonApplication extends HackApplication {

    private static MoonApplication sInstance;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        sInstance = this;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        installCrashLogger();
        monitorApplicationEvent();
    }

    public static MoonApplication INSTANCE() {
        return sInstance;
    }

    private void installCrashLogger() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                java.io.File file = new java.io.File(getFilesDir(), "multapp-crash.log");
                java.io.FileWriter writer = new java.io.FileWriter(file, true);
                writer.append("\n===== CRASH " + new java.util.Date() + " =====\n");
                writer.append("Thread: " + thread.getName() + "\n");
                java.io.StringWriter trace = new java.io.StringWriter();
                error.printStackTrace(new java.io.PrintWriter(trace));
                writer.append(trace.toString());
                writer.append("\n");
                writer.close();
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
