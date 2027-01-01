package org.waxmoon;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;

/** Closes the neutralized legacy marketplace URI emitted by the native engine. */
public final class StoreRedirectBlockActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri target = getIntent() == null ? null : getIntent().getData();
        String host = target == null ? "none" : String.valueOf(target.getHost());
        MoonApplication.recordDiagnostic("Blocked legacy native-engine store redirect intent; host=" + host);
        finish();
    }
}
