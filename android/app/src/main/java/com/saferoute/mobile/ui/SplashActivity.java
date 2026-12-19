package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

import com.saferoute.mobile.MainActivity;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;

public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DELAY_MS = 350L;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        handler.postDelayed(this::routeNext, SPLASH_DELAY_MS);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void routeNext() {
        boolean authenticated = false;
        try {
            SecureTokenStore tokenStore = new EncryptedTokenStore(this);
            authenticated = tokenStore.hasSession();
        } catch (IllegalStateException ignored) {
            authenticated = false;
        }

        Class<?> target = authenticated ? ProfileActivity.class : MainActivity.class;
        Intent intent = new Intent(this, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
