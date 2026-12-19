package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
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

public class RegisterActivity extends AppCompatActivity {

    private EditText etFullName, etEmail, etMobile, etPassword, etConfirmPassword;
    private CheckBox cbTerms;
    private TextView tvError;
    private MaterialButton btnRegister;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        etFullName = findViewById(R.id.etFullName);
        etEmail = findViewById(R.id.etEmail);
        etMobile = findViewById(R.id.etMobile);
        etPassword = findViewById(R.id.etPassword);
        etConfirmPassword = findViewById(R.id.etConfirmPassword);
        cbTerms = findViewById(R.id.cbTerms);
        tvError = findViewById(R.id.tvError);
        btnRegister = findViewById(R.id.btnRegister);

        btnRegister.setOnClickListener(v -> attemptRegister());
    }

    private void attemptRegister() {
        String fullName = etFullName.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String mobile = etMobile.getText().toString().trim();
        String password = etPassword.getText().toString();
        String confirm = etConfirmPassword.getText().toString();
        boolean terms = cbTerms.isChecked();

        String error = AuthValidator.validateRegistration(fullName, email, mobile, password, confirm, terms);
        if (error != null) {
            tvError.setText(error);
            tvError.setVisibility(View.VISIBLE);
            return;
        }

        tvError.setVisibility(View.GONE);
        btnRegister.setEnabled(false);

        AuthApi api = ApiClient.getClient(this).create(AuthApi.class);
        AuthModels.RegisterRequest req = new AuthModels.RegisterRequest(fullName, email, mobile, password, terms);

        api.register(req).enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.RegisterData>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<AuthModels.RegisterData>> call,
                    Response<AuthModels.ApiEnvelope<AuthModels.RegisterData>> response) {
                btnRegister.setEnabled(true);
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    AuthModels.RegisterData data = response.body().data;
                    Intent intent = new Intent(RegisterActivity.this, VerifyOtpActivity.class);
                    intent.putExtra("destination", data.otpDestination);
                    intent.putExtra("purpose", "REGISTRATION");
                    intent.putExtra("devMockOtpAdapter", data.devMockOtpAdapter);
                    if (BuildConfig.DEBUG && data.devMockOtpAdapter && data.devOtp != null) {
                        intent.putExtra("devOtp", data.devOtp);
                    }
                    startActivity(intent);
                    finish();
                } else {
                    tvError.setText(ApiErrorParser.extractMessage(response, "Registration failed"));
                    tvError.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.RegisterData>> call, Throwable t) {
                btnRegister.setEnabled(true);
                tvError.setText("Network error: " + t.getMessage());
                tvError.setVisibility(View.VISIBLE);
            }
        });
    }
}
