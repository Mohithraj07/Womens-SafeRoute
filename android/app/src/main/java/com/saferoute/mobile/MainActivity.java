package com.saferoute.mobile;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.HealthApi;
import com.saferoute.mobile.network.HealthResponse;
import com.saferoute.mobile.ui.LoginActivity;
import com.saferoute.mobile.ui.ProfileActivity;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private TextView tvBackendStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvBackendStatus = findViewById(R.id.tvBackendStatus);
        MaterialButton btnSignIn = findViewById(R.id.btnSignIn);
        MaterialButton btnCall112 = findViewById(R.id.btnCall112);

        btnSignIn.setOnClickListener(v -> {
            Class<?> target = LoginActivity.class;
            try {
                EncryptedTokenStore store = new EncryptedTokenStore(this);
                if (store.hasSession()) {
                    target = ProfileActivity.class;
                }
            } catch (IllegalStateException ignored) {
                target = LoginActivity.class;
            }
            startActivity(new Intent(this, target));
        });

        btnCall112.setOnClickListener(v -> {
            Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"));
            try {
                startActivity(dialIntent);
            } catch (android.content.ActivityNotFoundException ex) {
                tvBackendStatus.setText("No dialer app available. Emergency number: 112");
            }
        });

        checkBackendHealth();
    }

    private void checkBackendHealth() {
        HealthApi healthApi = ApiClient.getClient().create(HealthApi.class);
        healthApi.getHealth().enqueue(new Callback<HealthResponse>() {
            @Override
            public void onResponse(Call<HealthResponse> call, Response<HealthResponse> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    HealthResponse.Data data = response.body().data;
                    tvBackendStatus.setText("Backend: " + data.status + " (" + data.service + " v" + data.version + ")");
                } else {
                    tvBackendStatus.setText("Backend returned HTTP " + response.code());
                }
            }

            @Override
            public void onFailure(Call<HealthResponse> call, Throwable t) {
                tvBackendStatus.setText("Backend unreachable: " + t.getMessage());
            }
        });
    }
}
