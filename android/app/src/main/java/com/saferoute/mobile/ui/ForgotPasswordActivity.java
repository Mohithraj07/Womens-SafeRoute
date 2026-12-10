package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.saferoute.mobile.BuildConfig;
import com.saferoute.mobile.R;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.AuthApi;
import com.saferoute.mobile.network.AuthModels;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ForgotPasswordActivity extends AppCompatActivity {

    private EditText etIdentifier;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot_password);

        etIdentifier = findViewById(R.id.etIdentifier);
        tvStatus = findViewById(R.id.tvStatus);

        findViewById(R.id.btnSendReset).setOnClickListener(v -> sendReset());
    }

    private void sendReset() {
        String identifier = etIdentifier.getText().toString().trim();
        if (identifier.isEmpty()) {
            tvStatus.setText("Email or mobile is required");
            tvStatus.setVisibility(View.VISIBLE);
            return;
        }

        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        api.forgotPassword(new AuthModels.ForgotPasswordRequest(identifier))
                .enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call,
                            Response<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> response) {
                        Intent intent = new Intent(ForgotPasswordActivity.this, ResetPasswordActivity.class);
                        intent.putExtra("destination", identifier);
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            AuthModels.OtpDispatchData data = response.body().data;
                            intent.putExtra("devMockOtpAdapter", data.devMockOtpAdapter);
                            if (BuildConfig.DEBUG && data.devMockOtpAdapter && data.devOtp != null) {
                                intent.putExtra("devOtp", data.devOtp);
                            }
                        }
                        startActivity(intent);
                        finish();
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call, Throwable t) {
                        tvStatus.setText("Network error: " + t.getMessage());
                        tvStatus.setVisibility(View.VISIBLE);
                    }
                });
    }
}
