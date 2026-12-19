package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.BuildConfig;
import com.saferoute.mobile.R;
import com.saferoute.mobile.contacts.ContactValidator;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.ContactModels;
import com.saferoute.mobile.network.ContactsApi;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ContactDetailActivity extends AppCompatActivity {

    private ContactModels.EmergencyContact contact;
    private TextView tvContactHeader, tvContactBody, tvDetailStatus;
    private EditText etContactOtp;
    private MaterialButton btnSendOtp, btnOpenDevInvite, btnRevokeConsent, btnToggleActive;
    private View llOtpSection;
    private String devInviteToken;
    private CountDownTimer cooldownTimer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contact_detail);

        contact = (ContactModels.EmergencyContact) getIntent().getSerializableExtra("contact");
        if (contact == null) {
            finish();
            return;
        }

        tvContactHeader = findViewById(R.id.tvContactHeader);
        tvContactBody = findViewById(R.id.tvContactBody);
        tvDetailStatus = findViewById(R.id.tvDetailStatus);
        etContactOtp = findViewById(R.id.etContactOtp);
        btnSendOtp = findViewById(R.id.btnSendOtp);
        btnOpenDevInvite = findViewById(R.id.btnOpenDevInvite);
        btnRevokeConsent = findViewById(R.id.btnRevokeConsent);
        btnToggleActive = findViewById(R.id.btnToggleActive);
        llOtpSection = findViewById(R.id.llOtpSection);

        btnSendOtp.setOnClickListener(v -> sendOtp());
        findViewById(R.id.btnConfirmOtp).setOnClickListener(v -> confirmOtp());
        findViewById(R.id.btnSendInvite).setOnClickListener(v -> sendInvite());
        btnOpenDevInvite.setOnClickListener(v -> {
            Intent intent = new Intent(this, RespondInvitationActivity.class);
            intent.putExtra("token", devInviteToken);
            startActivity(intent);
        });
        btnRevokeConsent.setOnClickListener(v -> confirmRevokeConsent());
        findViewById(R.id.btnEditContact).setOnClickListener(v -> {
            Intent intent = new Intent(this, AddEditContactActivity.class);
            intent.putExtra("contact", contact);
            startActivity(intent);
        });
        btnToggleActive.setOnClickListener(v -> toggleActive());
        findViewById(R.id.btnDeleteContact).setOnClickListener(v -> confirmDeleteContact());

        bindContact();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshContact();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (cooldownTimer != null) cooldownTimer.cancel();
    }

    private void refreshContact() {
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.getContact(contact.id).enqueue(new Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call,
                    Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    contact = response.body().data;
                    bindContact();
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call, Throwable t) {
            }
        });
    }

    private void bindContact() {
        tvContactHeader.setText(contact.fullName + " (" + contact.relationship + ")");
        tvContactBody.setText(
                "Phone: " + contact.phoneNumber
                        + "\nEmail: " + (contact.email != null ? contact.email : "—")
                        + "\nPriority: " + contact.priorityTier
                        + (contact.priorityOrder != null ? " (#" + contact.priorityOrder + ")" : " (Inactive)")
                        + "\nVerification: " + contact.verificationStatus
                        + "\nConsent: " + contact.consentStatus
                        + "\nAvailability: " + contact.availabilityStatus
                        + "\nChannel: " + contact.preferredChannel
                        + "\nSOS Eligible: " + (contact.sosEligible ? "Yes" : "No (Verify Phone)")
                        + "\nLive Sharing Eligible: " + (contact.liveLocationSharingEligible ? "Yes" : "No")
        );

        llOtpSection.setVisibility("VERIFIED".equals(contact.verificationStatus) || !contact.active
                ? View.GONE : View.VISIBLE);
        btnRevokeConsent.setVisibility("ACCEPTED".equals(contact.consentStatus) ? View.VISIBLE : View.GONE);
        btnToggleActive.setText(contact.active ? "Deactivate Contact" : "Reactivate Contact");
    }

    private void sendOtp() {
        btnSendOtp.setEnabled(false);
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.sendVerificationOtp(contact.id).enqueue(new Callback<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call,
                    Response<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    startCooldown();
                    AuthModels.OtpDispatchData data = response.body().data;
                    if (BuildConfig.DEBUG && data != null && data.devMockOtpAdapter && data.devOtp != null) {
                        showStatus("Dev Mock Notification Adapter (no real SMS sent).\nDevelopment OTP (testing only): " + data.devOtp);
                    } else {
                        showStatus("Dev Mock Notification Adapter active (no real SMS sent).");
                    }
                    refreshContact();
                } else {
                    btnSendOtp.setEnabled(true);
                    showStatus(ApiErrorParser.extractMessage(response, "Failed to send OTP"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> call, Throwable t) {
                btnSendOtp.setEnabled(true);
                showStatus("Network error: " + t.getMessage());
            }
        });
    }

    private void startCooldown() {
        if (cooldownTimer != null) cooldownTimer.cancel();
        cooldownTimer = new CountDownTimer(60000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                btnSendOtp.setText("Resend in " + (millisUntilFinished / 1000) + "s");
            }

            @Override
            public void onFinish() {
                btnSendOtp.setEnabled(true);
                btnSendOtp.setText("Send Verification OTP");
            }
        }.start();
    }

    private void confirmOtp() {
        String otp = etContactOtp.getText().toString().trim();
        String err = ContactValidator.validateOtp(otp);
        if (err != null) {
            showStatus(err);
            return;
        }
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.confirmVerificationOtp(contact.id, new ContactModels.ConfirmOtpRequest(otp))
                .enqueue(new Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call,
                            Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            contact = response.body().data;
                            bindContact();
                            showStatus("Contact phone verified.");
                        } else {
                            showStatus(ApiErrorParser.extractMessage(response, "OTP verification failed"));
                        }
                    }

                    @Override
                    public void onFailure(
                            Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call, Throwable t) {
                        showStatus("Network error: " + t.getMessage());
                    }
                });
    }

    private void sendInvite() {
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.sendInvitation(contact.id).enqueue(new Callback<AuthModels.ApiEnvelope<ContactModels.ContactInvitationResult>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<ContactModels.ContactInvitationResult>> call,
                    Response<AuthModels.ApiEnvelope<ContactModels.ContactInvitationResult>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    ContactModels.ContactInvitationResult res = response.body().data;
                    if (BuildConfig.DEBUG && res.devMockNotificationAdapter && res.devInvitationToken != null) {
                        devInviteToken = res.devInvitationToken;
                        btnOpenDevInvite.setVisibility(View.VISIBLE);
                        showStatus("Dev Mock Notification Adapter (no real SMS/email sent).\nInvitation created (testing token available).");
                    } else {
                        showStatus("Invitation dispatched.");
                    }
                    refreshContact();
                } else {
                    showStatus(ApiErrorParser.extractMessage(response, "Invitation failed"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<ContactModels.ContactInvitationResult>> call, Throwable t) {
                showStatus("Network error: " + t.getMessage());
            }
        });
    }

    private void confirmRevokeConsent() {
        new AlertDialog.Builder(this)
                .setTitle("Revoke Live-Sharing Consent?")
                .setMessage("Revoking consent immediately disables all future continuous live-location sharing with " + contact.fullName + ".")
                .setPositiveButton("Revoke Consent", (d, w) -> revokeConsent())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void revokeConsent() {
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.revokeConsent(contact.id).enqueue(new Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call,
                    Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    contact = response.body().data;
                    bindContact();
                    showStatus("Consent revoked. Continuous live-location sharing is disabled.");
                } else {
                    showStatus(ApiErrorParser.extractMessage(response, "Revoke failed"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call, Throwable t) {
                showStatus("Network error: " + t.getMessage());
            }
        });
    }

    private void toggleActive() {
        ContactModels.UpdateContactRequest req = new ContactModels.UpdateContactRequest();
        req.active = !contact.active;
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.updateContact(contact.id, req).enqueue(new Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call,
                    Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    contact = response.body().data;
                    bindContact();
                    showStatus(contact.active ? "Contact reactivated." : "Contact deactivated.");
                } else {
                    showStatus(ApiErrorParser.extractMessage(response, "Status update failed"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call, Throwable t) {
                showStatus("Network error: " + t.getMessage());
            }
        });
    }

    private void confirmDeleteContact() {
        new AlertDialog.Builder(this)
                .setTitle("Delete Contact?")
                .setMessage("Removing " + contact.fullName + " will cancel pending verifications and invitations.")
                .setPositiveButton("Delete", (d, w) -> deleteContact())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteContact() {
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.deleteContact(contact.id).enqueue(new Callback<AuthModels.ApiEnvelope<Void>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<Void>> call,
                    Response<AuthModels.ApiEnvelope<Void>> response) {
                if (response.isSuccessful()) {
                    finish();
                } else {
                    showStatus(ApiErrorParser.extractMessage(response, "Delete failed"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<Void>> call, Throwable t) {
                showStatus("Network error: " + t.getMessage());
            }
        });
    }

    private void showStatus(String msg) {
        tvDetailStatus.setText(msg);
        tvDetailStatus.setVisibility(View.VISIBLE);
    }
}
