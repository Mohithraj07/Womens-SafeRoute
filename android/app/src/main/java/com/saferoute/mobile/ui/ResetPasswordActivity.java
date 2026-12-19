package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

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

public class ResetPasswordActivity extends AppCompatActivity {

    private EditText etDestination, etOtp, etNewPassword;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reset_password);

        etDestination = findViewById(R.id.etDestination);
        etOtp = findViewById(R.id.etOtp);
        etNewPassword = findViewById(R.id.etNewPassword);
        tvStatus = findViewById(R.id.tvStatus);

        String dest = getIntent().getStringExtra("destination");
        boolean devMock = getIntent().getBooleanExtra("devMockOtpAdapter", false);
        String devOtp = getIntent().getStringExtra("devOtp");
        TextView tvDevOtp = findViewById(R.id.tvDevOtp);
        if (BuildConfig.DEBUG && devMock && devOtp != null && !devOtp.isEmpty()) {
            tvDevOtp.setText("Development OTP (testing only): " + devOtp);
            tvDevOtp.setVisibility(View.VISIBLE);
        }
        if (dest != null) etDestination.setText(dest);

        findViewById(R.id.btnResetPassword).setOnClickListener(v -> resetPassword());
    }

    private void resetPassword() {
        String destination = etDestination.getText().toString().trim();
        String otp = etOtp.getText().toString().trim();
        String newPassword = etNewPassword.getText().toString();

        String otpError = AuthValidator.validateOtp(otp);
        if (otpError != null) {
            tvStatus.setText(otpError);
            return;
        }
        String pwdError = AuthValidator.validatePassword(newPassword);
        if (pwdError != null) {
            tvStatus.setText(pwdError);
            return;
        }

        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.resetPassword(new AuthModels.ResetPasswordRequest(destination, otp, newPassword))
                .enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Void>> call,
                            Response<AuthModels.ApiEnvelope<Void>> response) {
                        if (response.isSuccessful()) {
                            startActivity(new Intent(ResetPasswordActivity.this, LoginActivity.class));
                            finish();
                        } else {
                            tvStatus.setText(ApiErrorParser.extractMessage(response, "Reset failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                        tvStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }
}
