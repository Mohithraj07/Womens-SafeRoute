package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthApi;
import com.saferoute.mobile.network.AuthModels;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LoginActivity extends AppCompatActivity {

    private EditText etIdentifier;
    private EditText etPassword;
    private TextView tvError;
    private MaterialButton btnLogin;
    private SecureTokenStore tokenStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        tokenStore = new EncryptedTokenStore(this);
        etIdentifier = findViewById(R.id.etIdentifier);
        etPassword = findViewById(R.id.etPassword);
        tvError = findViewById(R.id.tvError);
        btnLogin = findViewById(R.id.btnLogin);

        btnLogin.setOnClickListener(v -> attemptLogin());
        findViewById(R.id.btnGoRegister).setOnClickListener(
                v -> startActivity(new Intent(this, RegisterActivity.class)));
        findViewById(R.id.btnGoForgot).setOnClickListener(
                v -> startActivity(new Intent(this, ForgotPasswordActivity.class)));
    }

    private void attemptLogin() {
        String identifier = etIdentifier.getText().toString().trim();
        String password = etPassword.getText().toString();
        if (identifier.isEmpty() || password.isEmpty()) {
            showError("Email/mobile and password are required");
            return;
        }

        tvError.setVisibility(View.GONE);
        btnLogin.setEnabled(false);

        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        AuthModels.LoginRequest req = new AuthModels.LoginRequest(
                identifier, password, Build.MANUFACTURER + " " + Build.MODEL);

        api.login(req).enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.AuthData>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<AuthModels.AuthData>> call,
                    Response<AuthModels.ApiEnvelope<AuthModels.AuthData>> response) {
                btnLogin.setEnabled(true);
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    AuthModels.AuthData data = response.body().data;
                    tokenStore.saveTokens(data.accessToken, data.refreshToken);
                    startActivity(new Intent(LoginActivity.this, ProfileActivity.class));
                    finish();
                } else {
                    showError(ApiErrorParser.extractMessage(response, "Login failed"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.AuthData>> call, Throwable t) {
                btnLogin.setEnabled(true);
                showError("Network error: " + t.getMessage());
            }
        });
    }

    private void showError(String msg) {
        tvError.setText(msg);
        tvError.setVisibility(View.VISIBLE);
    }
}
