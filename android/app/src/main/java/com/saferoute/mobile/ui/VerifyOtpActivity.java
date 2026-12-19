package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.BuildConfig;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.AuthValidator;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthApi;
import com.saferoute.mobile.network.AuthModels;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class VerifyOtpActivity extends AppCompatActivity {

    private EditText etDestination, etOtp;
    private TextView tvStatus, tvDevOtp;
    private MaterialButton btnVerify, btnResend;
    private String purpose = "REGISTRATION";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verify_otp);

        etDestination = findViewById(R.id.etDestination);
        etOtp = findViewById(R.id.etOtp);
        tvStatus = findViewById(R.id.tvStatus);
        tvDevOtp = findViewById(R.id.tvDevOtp);
        btnVerify = findViewById(R.id.btnVerify);
        btnResend = findViewById(R.id.btnResend);

        String destExtra = getIntent().getStringExtra("destination");
        String purposeExtra = getIntent().getStringExtra("purpose");
        boolean devMock = getIntent().getBooleanExtra("devMockOtpAdapter", false);
        String devOtp = getIntent().getStringExtra("devOtp");

        if (destExtra != null) etDestination.setText(destExtra);
        if (purposeExtra != null) purpose = purposeExtra;
        showDevOtpBanner(devMock, devOtp);

        btnVerify.setOnClickListener(v -> attemptVerify());
        btnResend.setOnClickListener(v -> resendOtp());
    }

    private void showDevOtpBanner(boolean devMockOtpAdapter, String devOtp) {
        if (BuildConfig.DEBUG && devMockOtpAdapter && devOtp != null && !devOtp.isEmpty()) {
            tvDevOtp.setText("Development OTP (testing only): " + devOtp);
            tvDevOtp.setVisibility(View.VISIBLE);
        } else if (devMockOtpAdapter) {
            tvDevOtp.setText("Development mock OTP adapter active (no real SMS/email sent).");
            tvDevOtp.setVisibility(View.VISIBLE);
        } else {
            tvDevOtp.setVisibility(View.GONE);
        }
    }

    private void attemptVerify() {
        String destination = etDestination.getText().toString().trim();
        String otp = etOtp.getText().toString().trim();
        String error = AuthValidator.validateOtp(otp);
        if (error != null) {
            tvStatus.setText(error);
            return;
        }

        btnVerify.setEnabled(false);
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.verifyOtp(new AuthModels.VerifyOtpRequest(destination, otp, purpose))
                .enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Void>> call,
                            Response<AuthModels.ApiEnvelope<Void>> response) {
                        btnVerify.setEnabled(true);
                        if (response.isSuccessful()) {
                            startActivity(new Intent(VerifyOtpActivity.this, LoginActivity.class));
                            finish();
                        } else {
                            tvStatus.setText(ApiErrorParser.extractMessage(response, "Verification failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                        btnVerify.setEnabled(true);
                        tvStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void resendOtp() {
        String destination = etDestination.getText().toString().trim();
        btnResend.setEnabled(false);
        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.resendOtp(new AuthModels.ResendOtpRequest(destination, purpose))
                .enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call,
                            Response<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> response) {
                        btnResend.setEnabled(true);
                        if (response.isSuccessful() && response.body() != null) {
                            tvStatus.setText(response.body().message != null
                                    ? response.body().message
                                    : "Verification code resent");
                            if (response.body().data != null) {
                                showDevOtpBanner(response.body().data.devMockOtpAdapter, response.body().data.devOtp);
                            }
                        } else {
                            tvStatus.setText(ApiErrorParser.extractMessage(response, "Resend failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call, Throwable t) {
                        btnResend.setEnabled(true);
                        tvStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }
}
