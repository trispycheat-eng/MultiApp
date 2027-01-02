package org.waxmoon;

import android.app.Activity;
import android.os.Bundle;

/** Silently consumes the native engine's neutralized legacy store redirect. */
public final class StoreRedirectBlockActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        android.util.Log.i("TrispyRedirect", "Consumed neutralized legacy marketplace redirect");
        finish();
    }
}
