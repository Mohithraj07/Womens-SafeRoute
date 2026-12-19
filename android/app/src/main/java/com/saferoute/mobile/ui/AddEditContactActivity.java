package com.saferoute.mobile.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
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

public class AddEditContactActivity extends AppCompatActivity {

    private static final String[] TIERS = {"PRIMARY", "SECONDARY"};
    private static final String[] CHANNELS = {"SMS", "EMAIL", "PUSH", "ALL"};
    private static final String[] AVAILABILITY = {"AVAILABLE", "BUSY", "UNAVAILABLE", "DO_NOT_DISTURB"};

    private EditText etFullName, etRelationship, etPhoneNumber, etEmail;
    private Spinner spPriorityTier, spPreferredChannel, spAvailability;
    private CheckBox cbNotifySos, cbNotifyJourney, cbNotifyCheckin;
    private TextView tvFormError;
    private MaterialButton btnSaveContact;

    private ContactModels.EmergencyContact editingContact;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_edit_contact);

        etFullName = findViewById(R.id.etFullName);
        etRelationship = findViewById(R.id.etRelationship);
        etPhoneNumber = findViewById(R.id.etPhoneNumber);
        etEmail = findViewById(R.id.etEmail);
        spPriorityTier = findViewById(R.id.spPriorityTier);
        spPreferredChannel = findViewById(R.id.spPreferredChannel);
        spAvailability = findViewById(R.id.spAvailability);
        cbNotifySos = findViewById(R.id.cbNotifySos);
        cbNotifyJourney = findViewById(R.id.cbNotifyJourney);
        cbNotifyCheckin = findViewById(R.id.cbNotifyCheckin);
        tvFormError = findViewById(R.id.tvFormError);
        btnSaveContact = findViewById(R.id.btnSaveContact);

        spPriorityTier.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, TIERS));
        spPreferredChannel.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, CHANNELS));
        spAvailability.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, AVAILABILITY));

        editingContact = (ContactModels.EmergencyContact) getIntent().getSerializableExtra("contact");
        if (editingContact != null) {
            ((TextView) findViewById(R.id.tvFormTitle)).setText("Edit Emergency Contact");
            findViewById(R.id.tvAvailabilityLabel).setVisibility(View.VISIBLE);
            spAvailability.setVisibility(View.VISIBLE);
            etFullName.setText(editingContact.fullName);
            etRelationship.setText(editingContact.relationship);
            etPhoneNumber.setText(editingContact.phoneNumber);
            if (editingContact.email != null) etEmail.setText(editingContact.email);
            cbNotifySos.setChecked(editingContact.notifyOnSos);
            cbNotifyJourney.setChecked(editingContact.notifyOnJourney);
            cbNotifyCheckin.setChecked(editingContact.notifyOnMissedCheckin);
            selectSpinner(spPriorityTier, TIERS, editingContact.priorityTier);
            selectSpinner(spPreferredChannel, CHANNELS, editingContact.preferredChannel);
            selectSpinner(spAvailability, AVAILABILITY, editingContact.availabilityStatus);
        }

        btnSaveContact.setOnClickListener(v -> saveContact());
    }

    private void selectSpinner(Spinner spinner, String[] items, String value) {
        if (value == null) return;
        for (int i = 0; i < items.length; i++) {
            if (items[i].equals(value)) {
                spinner.setSelection(i);
                return;
            }
        }
    }

    private void saveContact() {
        String fullName = etFullName.getText().toString().trim();
        String relationship = etRelationship.getText().toString().trim();
        String phone = etPhoneNumber.getText().toString().trim();
        String email = etEmail.getText().toString().trim();
        String tier = TIERS[spPriorityTier.getSelectedItemPosition()];
        String channel = CHANNELS[spPreferredChannel.getSelectedItemPosition()];

        String validationError = ContactValidator.validateContact(fullName, relationship, phone, email, channel);
        if (validationError != null) {
            tvFormError.setText(validationError);
            tvFormError.setVisibility(View.VISIBLE);
            return;
        }

        tvFormError.setVisibility(View.GONE);
        btnSaveContact.setEnabled(false);

        ContactsApi api = ApiClient.getClient(this).create(ContactsApi.class);
        Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> callback =
                new Callback<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call,
                            Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> response) {
                        btnSaveContact.setEnabled(true);
                        if (response.isSuccessful()) {
                            finish();
                        } else {
                            tvFormError.setText(ApiErrorParser.extractMessage(response, "Save failed"));
                            tvFormError.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onFailure(
                            Call<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> call, Throwable t) {
                        btnSaveContact.setEnabled(true);
                        tvFormError.setText("Network error: " + t.getMessage());
                        tvFormError.setVisibility(View.VISIBLE);
                    }
                };

        if (editingContact != null) {
            ContactModels.UpdateContactRequest req = new ContactModels.UpdateContactRequest();
            req.fullName = fullName;
            req.relationship = relationship;
            req.phoneNumber = phone;
            req.email = email;
            req.priorityTier = tier;
            req.preferredChannel = channel;
            req.availabilityStatus = AVAILABILITY[spAvailability.getSelectedItemPosition()];
            req.notifyOnSos = cbNotifySos.isChecked();
            req.notifyOnJourney = cbNotifyJourney.isChecked();
            req.notifyOnMissedCheckin = cbNotifyCheckin.isChecked();
            api.updateContact(editingContact.id, req).enqueue(callback);
        } else {
            ContactModels.CreateContactRequest req = new ContactModels.CreateContactRequest(
                    fullName, relationship, phone, email, tier,
                    cbNotifySos.isChecked(), cbNotifyJourney.isChecked(), cbNotifyCheckin.isChecked(), channel);
            api.createContact(req).enqueue(callback);
        }
    }
}
