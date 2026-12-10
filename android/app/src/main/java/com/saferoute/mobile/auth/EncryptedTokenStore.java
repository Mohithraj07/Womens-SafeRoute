package com.saferoute.mobile.auth;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.IOException;
import java.security.GeneralSecurityException;

/**
 * Android Keystore-backed encrypted token storage.
 * Never falls back to plaintext SharedPreferences.
 */
public class EncryptedTokenStore implements SecureTokenStore {

    private static final String PREF_FILE = "saferoute_secure_tokens";
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";

    private final SharedPreferences encryptedPrefs;

    public EncryptedTokenStore(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context.getApplicationContext())
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            this.encryptedPrefs = EncryptedSharedPreferences.create(
                    context.getApplicationContext(),
                    PREF_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException ex) {
            throw new IllegalStateException("Failed to initialize encrypted token store", ex);
        }
    }

    @Override
    public void saveTokens(String accessToken, String refreshToken) {
        encryptedPrefs.edit()
                .putString(KEY_ACCESS, accessToken)
                .putString(KEY_REFRESH, refreshToken)
                .apply();
    }

    @Override
    public String getAccessToken() {
        return encryptedPrefs.getString(KEY_ACCESS, null);
    }

    @Override
    public String getRefreshToken() {
        return encryptedPrefs.getString(KEY_REFRESH, null);
    }

    @Override
    public void clearTokens() {
        encryptedPrefs.edit().clear().apply();
    }

    @Override
    public boolean hasSession() {
        String refresh = getRefreshToken();
        return refresh != null && !refresh.isEmpty();
    }
}
