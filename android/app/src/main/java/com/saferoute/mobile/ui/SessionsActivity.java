package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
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

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SessionsActivity extends AppCompatActivity {

    private TextView tvSessionStatus;
    private LinearLayout llSessionsContainer;
    private SecureTokenStore tokenStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sessions);

        tokenStore = new EncryptedTokenStore(this);
        tvSessionStatus = findViewById(R.id.tvSessionStatus);
        llSessionsContainer = findViewById(R.id.llSessionsContainer);

        findViewById(R.id.btnRevokeOthers).setOnClickListener(v -> revokeOthers());
        findViewById(R.id.btnLogoutAll).setOnClickListener(v -> logoutAll());

        loadSessions();
    }

    private void loadSessions() {
        tvSessionStatus.setText("Loading active sessions…");
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.listSessions(tokenStore.getRefreshToken())
                .enqueue(new Callback<AuthModels.ApiEnvelope<List<AuthModels.SessionItem>>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<List<AuthModels.SessionItem>>> call,
                            Response<AuthModels.ApiEnvelope<List<AuthModels.SessionItem>>> response) {
                        if (response.code() == 401) {
                            redirectToLogin();
                            return;
                        }
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            renderSessions(response.body().data);
                        } else {
                            tvSessionStatus.setText(ApiErrorParser.extractMessage(response, "Failed to load sessions"));
                        }
                    }

                    @Override
                    public void onFailure(
                            Call<AuthModels.ApiEnvelope<List<AuthModels.SessionItem>>> call, Throwable t) {
                        tvSessionStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void renderSessions(List<AuthModels.SessionItem> sessions) {
        llSessionsContainer.removeAllViews();
        if (sessions.isEmpty()) {
            tvSessionStatus.setText("No active sessions found.");
            return;
        }
        tvSessionStatus.setText("Active sessions: " + sessions.size());

        for (AuthModels.SessionItem item : sessions) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(getColor(android.R.color.white));
            card.setPadding(32, 24, 32, 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, 20);
            card.setLayoutParams(params);

            TextView title = new TextView(this);
            title.setText(item.deviceName + " (" + item.deviceType + ")"
                    + (item.current ? " [Current]" : ""));
            title.setTextColor(getColor(R.color.navy_950));
            title.setTextSize(15);
            card.addView(title);

            TextView meta = new TextView(this);
            meta.setText("Created: " + item.createdAt
                    + "\nLast used: " + (item.lastUsedAt != null ? item.lastUsedAt : "—"));
            meta.setTextColor(getColor(R.color.text_secondary));
            meta.setTextSize(12);
            card.addView(meta);

            if (!item.current) {
                MaterialButton revokeBtn = new MaterialButton(this);
                revokeBtn.setText("Revoke Session");
                revokeBtn.setOnClickListener(v -> revokeSingle(item.sessionId));
                card.addView(revokeBtn);
            }

            llSessionsContainer.addView(card);
        }
    }

    private void revokeSingle(String sessionId) {
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.revokeSession(sessionId).enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<Void>> call,
                    Response<AuthModels.ApiEnvelope<Void>> response) {
                if (response.code() == 401) {
                    redirectToLogin();
                    return;
                }
                if (!response.isSuccessful()) {
                    tvSessionStatus.setText(com.saferoute.mobile.network.ApiErrorParser.extractMessage(
                            response, "Failed to revoke session"));
                    return;
                }
                loadSessions();
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                tvSessionStatus.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void revokeOthers() {
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.revokeOtherSessions(tokenStore.getRefreshToken())
                .enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Void>> call,
                            Response<AuthModels.ApiEnvelope<Void>> response) {
                        if (response.code() == 401) {
                            redirectToLogin();
                            return;
                        }
                        if (!response.isSuccessful()) {
                            tvSessionStatus.setText(com.saferoute.mobile.network.ApiErrorParser.extractMessage(
                                    response, "Failed to revoke other sessions"));
                            return;
                        }
                        loadSessions();
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                        tvSessionStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void logoutAll() {
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.logoutAll().enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<Void>> call,
                    Response<AuthModels.ApiEnvelope<Void>> response) {
                redirectToLogin();
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                redirectToLogin();
            }
        });
    }

    private void redirectToLogin() {
        Intent stopSvc = new Intent(this, com.saferoute.mobile.service.JourneyTrackingForegroundService.class);
        stopSvc.setAction(com.saferoute.mobile.service.JourneyTrackingForegroundService.ACTION_STOP_TRACKING);
        try {
            stopService(stopSvc);
        } catch (Exception ignored) {
        }
        tokenStore.clearTokens();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
