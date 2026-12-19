package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.AuthValidator;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthApi;
import com.saferoute.mobile.network.AuthModels;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileActivity extends AppCompatActivity {

    private TextView tvProfileDetails, tvProfileMsg, tvPasswordMsg;
    private EditText etFullName, etCurrentPassword, etNewPassword, etConfirmNewPassword;
    private MaterialButton btnUpdateProfile, btnChangePassword;
    private SecureTokenStore tokenStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        tokenStore = new EncryptedTokenStore(this);
        tvProfileDetails = findViewById(R.id.tvProfileDetails);
        tvProfileMsg = findViewById(R.id.tvProfileMsg);
        tvPasswordMsg = findViewById(R.id.tvPasswordMsg);
        etFullName = findViewById(R.id.etFullName);
        etCurrentPassword = findViewById(R.id.etCurrentPassword);
        etNewPassword = findViewById(R.id.etNewPassword);
        etConfirmNewPassword = findViewById(R.id.etConfirmNewPassword);
        btnUpdateProfile = findViewById(R.id.btnUpdateProfile);
        btnChangePassword = findViewById(R.id.btnChangePassword);

        btnUpdateProfile.setOnClickListener(v -> updateProfile());
        btnChangePassword.setOnClickListener(v -> changePassword());
        findViewById(R.id.btnSosEmergency).setOnClickListener(
                v -> startActivity(new Intent(this, SosActivity.class)));
        findViewById(R.id.btnContacts).setOnClickListener(
                v -> startActivity(new Intent(this, ContactsActivity.class)));
        findViewById(R.id.btnJourneys).setOnClickListener(
                v -> startActivity(new Intent(this, JourneyActivity.class)));
        findViewById(R.id.btnJourneyHistory).setOnClickListener(
                v -> startActivity(new Intent(this, JourneyHistoryActivity.class)));
        findViewById(R.id.btnSessions).setOnClickListener(
                v -> startActivity(new Intent(this, SessionsActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(
                v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.btnLogout).setOnClickListener(v -> logout(false));
        findViewById(R.id.btnLogoutAll).setOnClickListener(v -> logout(true));

        loadProfile();
    }

    private void loadProfile() {
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.getProfile().enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.UserProfile>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> call,
                    Response<AuthModels.ApiEnvelope<AuthModels.UserProfile>> response) {
                if (response.code() == 401) {
                    finishLogout();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    bindProfile(response.body().data);
                } else {
                    tvProfileDetails.setText(ApiErrorParser.extractMessage(response, "Failed to load profile"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> call, Throwable t) {
                tvProfileDetails.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void bindProfile(AuthModels.UserProfile p) {
        tvProfileDetails.setText(
                "Name: " + p.fullName
                        + "\nEmail: " + p.email + " (verified: " + p.emailVerified + ")"
                        + "\nMobile: " + p.mobileNumber + " (verified: " + p.mobileVerified + ")"
                        + "\nStatus: " + p.accountStatus
                        + "\nRoles: " + p.roles
        );
        etFullName.setText(p.fullName);
    }

    private void updateProfile() {
        String fullName = etFullName.getText().toString().trim();
        if (fullName.length() < 2) {
            showMsg(tvProfileMsg, "Full name must be at least 2 characters", true);
            return;
        }
        btnUpdateProfile.setEnabled(false);
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.updateProfile(new AuthModels.UpdateProfileRequest(fullName))
                .enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.UserProfile>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> call,
                            Response<AuthModels.ApiEnvelope<AuthModels.UserProfile>> response) {
                        btnUpdateProfile.setEnabled(true);
                        if (response.code() == 401) {
                            finishLogout();
                            return;
                        }
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            bindProfile(response.body().data);
                            showMsg(tvProfileMsg, "Profile updated.", false);
                        } else {
                            showMsg(tvProfileMsg, ApiErrorParser.extractMessage(response, "Update failed"), true);
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.UserProfile>> call, Throwable t) {
                        btnUpdateProfile.setEnabled(true);
                        showMsg(tvProfileMsg, "Network error: " + t.getMessage(), true);
                    }
                });
    }

    private void changePassword() {
        String current = etCurrentPassword.getText().toString();
        String next = etNewPassword.getText().toString();
        String confirm = etConfirmNewPassword.getText().toString();

        if (current.isEmpty()) {
            showMsg(tvPasswordMsg, "Current password is required", true);
            return;
        }
        String pwdError = AuthValidator.validatePassword(next);
        if (pwdError != null) {
            showMsg(tvPasswordMsg, pwdError, true);
            return;
        }
        if (!next.equals(confirm)) {
            showMsg(tvPasswordMsg, "New passwords do not match", true);
            return;
        }

        btnChangePassword.setEnabled(false);
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.changePassword(new AuthModels.ChangePasswordRequest(current, next))
                .enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Void>> call,
                            Response<AuthModels.ApiEnvelope<Void>> response) {
                        btnChangePassword.setEnabled(true);
                        if (response.code() == 401) {
                            finishLogout();
                            return;
                        }
                        if (response.isSuccessful()) {
                            finishLogout();
                        } else {
                            showMsg(tvPasswordMsg, ApiErrorParser.extractMessage(response, "Change failed"), true);
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                        btnChangePassword.setEnabled(true);
                        showMsg(tvPasswordMsg, "Network error: " + t.getMessage(), true);
                    }
                });
    }

    private void showMsg(TextView target, String message, boolean isError) {
        target.setText(message);
        target.setTextColor(getColor(isError ? R.color.sos_red : R.color.navy_950));
        target.setVisibility(View.VISIBLE);
    }

    private void logout(boolean allSessions) {
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        Call<AuthModels.ApiEnvelope<Void>> call = allSessions
                ? api.logoutAll()
                : api.logout(new AuthModels.RefreshRequest(tokenStore.getRefreshToken()));

        call.enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
            @Override
            public void onResponse(Call<AuthModels.ApiEnvelope<Void>> call, Response<AuthModels.ApiEnvelope<Void>> response) {
                finishLogout();
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                finishLogout();
            }
        });
    }

    private void finishLogout() {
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
