package com.saferoute.mobile.ui;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.saferoute.mobile.R;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.ContactModels;
import com.saferoute.mobile.network.ContactsApi;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class RespondInvitationActivity extends AppCompatActivity {

    private EditText etInviteToken;
    private TextView tvInviteStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_respond_invitation);

        etInviteToken = findViewById(R.id.etInviteToken);
        tvInviteStatus = findViewById(R.id.tvInviteStatus);

        String tokenExtra = getIntent().getStringExtra("token");
        if (tokenExtra != null) {
            etInviteToken.setText(tokenExtra);
        }

        findViewById(R.id.btnAcceptConsent).setOnClickListener(v -> respond("ACCEPT"));
        findViewById(R.id.btnDeclineConsent).setOnClickListener(v -> respond("DECLINE"));
    }

    private void respond(String action) {
        String token = etInviteToken.getText().toString().trim();
        if (token.isEmpty()) {
            tvInviteStatus.setText("Invitation token is required.");
            return;
        }

        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.respondToInvitation(new ContactModels.RespondInvitationRequest(token, action))
                .enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Void>> call,
                            Response<AuthModels.ApiEnvelope<Void>> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            tvInviteStatus.setText(response.body().message != null
                                    ? response.body().message
                                    : "Your response has been recorded.");
                        } else {
                            tvInviteStatus.setText(ApiErrorParser.extractMessage(response, "Response failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                        tvInviteStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }
}
