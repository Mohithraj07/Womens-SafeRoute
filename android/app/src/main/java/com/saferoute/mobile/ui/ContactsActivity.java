package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.ContactModels;
import com.saferoute.mobile.network.ContactsApi;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ContactsActivity extends AppCompatActivity {

    private TextView tvContactsSummary;
    private LinearLayout llContactsContainer;
    private MaterialButton btnAddContact;
    private final List<ContactModels.EmergencyContact> activeContacts = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_contacts);

        tvContactsSummary = findViewById(R.id.tvContactsSummary);
        llContactsContainer = findViewById(R.id.llContactsContainer);
        btnAddContact = findViewById(R.id.btnAddContact);

        btnAddContact.setOnClickListener(v ->
                startActivity(new Intent(this, AddEditContactActivity.class)));

        findViewById(R.id.btnRespondInvite).setOnClickListener(v ->
                startActivity(new Intent(this, RespondInvitationActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadContacts();
    }

    private void loadContacts() {
        tvContactsSummary.setText("Loading contacts…");
        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.listContacts().enqueue(new Callback<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> call,
                    Response<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> response) {
                if (response.code() == 401) {
                    redirectToLogin();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    renderContacts(response.body().data);
                } else {
                    tvContactsSummary.setText(ApiErrorParser.extractMessage(response, "Failed to load contacts"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> call, Throwable t) {
                tvContactsSummary.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void renderContacts(List<ContactModels.EmergencyContact> contacts) {
        llContactsContainer.removeAllViews();
        activeContacts.clear();
        for (ContactModels.EmergencyContact c : contacts) {
            if (c.active) {
                activeContacts.add(c);
            }
        }

        tvContactsSummary.setText(activeContacts.size() + " / 10 active contacts");
        btnAddContact.setEnabled(activeContacts.size() < 10);

        if (contacts.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No emergency contacts added yet.");
            empty.setTextColor(getColor(R.color.text_secondary));
            llContactsContainer.addView(empty);
            return;
        }

        for (int i = 0; i < contacts.size(); i++) {
            final ContactModels.EmergencyContact c = contacts.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(getColor(android.R.color.white));
            card.setPadding(32, 24, 32, 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, 20);
            card.setLayoutParams(params);

            String prefix = c.active && c.priorityOrder != null
                    ? "#" + c.priorityOrder + " " + c.priorityTier + " • "
                    : "[INACTIVE] ";

            TextView title = new TextView(this);
            title.setText(prefix + c.fullName + " (" + c.relationship + ")");
            title.setTextColor(getColor(R.color.navy_950));
            title.setTextSize(16);
            card.addView(title);

            TextView details = new TextView(this);
            details.setText(
                    c.phoneNumber
                            + "\nPhone: " + c.verificationStatus + " | Consent: " + c.consentStatus
                            + "\nAvailability: " + c.availabilityStatus
                            + "\nSOS Eligible: " + (c.sosEligible ? "Yes" : "No (Verify Phone)")
                            + " | Live Sharing Eligible: " + (c.liveLocationSharingEligible ? "Yes" : "No")
            );
            details.setTextColor(getColor(R.color.text_secondary));
            details.setTextSize(13);
            card.addView(details);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            MaterialButton btnManage = new MaterialButton(this);
            btnManage.setText("Details / Verify");
            btnManage.setOnClickListener(v -> {
                Intent intent = new Intent(this, ContactDetailActivity.class);
                intent.putExtra("contact", c);
                startActivity(intent);
            });
            actions.addView(btnManage);

            if (c.active) {
                final int activeIdx = activeContacts.indexOf(c);
                if (activeIdx > 0 && activeContacts.get(activeIdx - 1).priorityTier.equals(c.priorityTier)) {
                    MaterialButton btnUp = new MaterialButton(this);
                    btnUp.setText("Up");
                    btnUp.setOnClickListener(v -> moveActiveContact(activeIdx, -1));
                    actions.addView(btnUp);
                }
                if (activeIdx >= 0 && activeIdx < activeContacts.size() - 1
                        && activeContacts.get(activeIdx + 1).priorityTier.equals(c.priorityTier)) {
                    MaterialButton btnDown = new MaterialButton(this);
                    btnDown.setText("Down");
                    btnDown.setOnClickListener(v -> moveActiveContact(activeIdx, 1));
                    actions.addView(btnDown);
                }
            }

            card.addView(actions);
            llContactsContainer.addView(card);
        }
    }

    private void moveActiveContact(int index, int delta) {
        int target = index + delta;
        if (target < 0 || target >= activeContacts.size()) return;
        List<String> ids = new ArrayList<>();
        for (ContactModels.EmergencyContact c : activeContacts) {
            ids.add(c.id);
        }
        String moved = ids.remove(index);
        ids.add(target, moved);

        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        api.reorderPriorities(new ContactModels.ReorderPrioritiesRequest(ids))
                .enqueue(new Callback<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> call,
                            Response<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> response) {
                        if (response.code() == 401) {
                            redirectToLogin();
                            return;
                        }
                        if (response.isSuccessful()) {
                            loadContacts();
                        } else {
                            tvContactsSummary.setText(ApiErrorParser.extractMessage(response, "Reorder failed"));
                        }
                    }

                    @Override
                    public void onFailure(
                            Call<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> call, Throwable t) {
                        tvContactsSummary.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void redirectToLogin() {
        new EncryptedTokenStore(this).clearTokens();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
