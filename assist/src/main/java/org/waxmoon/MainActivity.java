package org.waxmoon;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;

import com.hack.assist.AssistProvider;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // This activity is an internal helper handshake only. Never redirect to
        // the upstream WaxMoon master app or its Play Store listing.
        try {
            ProviderInfo info = getPackageManager().getProviderInfo(
                new ComponentName(this, AssistProvider.class), 0);
            Intent result = new Intent();
            result.setData(new Uri.Builder().scheme("content")
                .authority(info.authority).build());
            setResult(Activity.RESULT_OK, result);
        } catch (PackageManager.NameNotFoundException e) {
            setResult(Activity.RESULT_CANCELED);
        }
        finish();
    }
}
