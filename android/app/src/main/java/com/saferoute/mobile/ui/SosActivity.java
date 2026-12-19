package com.saferoute.mobile.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.SosApi;
import com.saferoute.mobile.network.SosModels;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class SosActivity extends AppCompatActivity {

    public static final String EXTRA_JOURNEY_ID = "journey_id";

    private TextView tvSosStatus;
    private TextView tvEmergencyDisclaimer;
    private EditText etSosNote;
    private MaterialButton btnActivateSos;
    private LinearLayout llEmergencyResourcesContainer;
    private LinearLayout llSosHistoryContainer;

    private SecureTokenStore tokenStore;
    private FusedLocationProviderClient fusedLocationClient;
    private String activeJourneyId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sos);

        tokenStore = new EncryptedTokenStore(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        activeJourneyId = getIntent().getStringExtra(EXTRA_JOURNEY_ID);

        tvSosStatus = findViewById(R.id.tvSosStatus);
        tvEmergencyDisclaimer = findViewById(R.id.tvEmergencyDisclaimer);
        etSosNote = findViewById(R.id.etSosNote);
        btnActivateSos = findViewById(R.id.btnActivateSos);
        llEmergencyResourcesContainer = findViewById(R.id.llEmergencyResourcesContainer);
        llSosHistoryContainer = findViewById(R.id.llSosHistoryContainer);

        btnActivateSos.setOnClickListener(v -> activateSosWithOptionalGps());
        findViewById(R.id.btnCall112).setOnClickListener(v -> dialNumber("112"));
        findViewById(R.id.btnRefreshSos).setOnClickListener(v -> loadSosHistory());

        loadEmergencyResources();
        loadSosHistory();
    }

    private void activateSosWithOptionalGps() {
        btnActivateSos.setEnabled(false);
        String note = etSosNote.getText().toString().trim();
        String effectiveNote = note.isEmpty() ? null : note;

        boolean fineGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (!fineGranted) {
            tvSosStatus.setText("Location permission not granted. Activating SOS without GPS coordinates…");
            sendActivateSos(null, null, null, effectiveNote);
            return;
        }

        tvSosStatus.setText("Checking current GPS before activating SOS…");
        CancellationTokenSource cts = new CancellationTokenSource();
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                .addOnSuccessListener(this, location -> {
                    if (location != null) {
                        String validationError = LocationValidationHelper.validateReading(
                                location.getLatitude(),
                                location.getLongitude(),
                                location.hasAccuracy(),
                                location.getAccuracy(),
                                location.getTime(),
                                System.currentTimeMillis());
                        if (validationError == null) {
                            sendActivateSos(
                                    location.getLatitude(),
                                    location.getLongitude(),
                                    (double) location.getAccuracy(),
                                    effectiveNote);
                            return;
                        }
                    }
                    tvSosStatus.setText("Valid GPS unavailable. Activating SOS without GPS coordinates…");
                    sendActivateSos(null, null, null, effectiveNote);
                })
                .addOnFailureListener(this, err -> {
                    tvSosStatus.setText("GPS lookup failed. Activating SOS without GPS coordinates…");
                    sendActivateSos(null, null, null, effectiveNote);
                });
    }

    private void sendActivateSos(Double latitude, Double longitude, Double accuracyMeters, String note) {
        SosApi api = ApiClient.getClient(this).create(SosApi.class);
        SosModels.ActivateSosRequest request = new SosModels.ActivateSosRequest(
                activeJourneyId,
                "MANUAL_APP",
                latitude,
                longitude,
                accuracyMeters,
                note
        );
        api.activateSos(request).enqueue(new Callback<AuthModels.ApiEnvelope<SosModels.SosEventDto>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call,
                    Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> response) {
                btnActivateSos.setEnabled(true);
                if (response.code() == 401) {
                    redirectToLogin();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    SosModels.SosEventDto event = response.body().data;
                    String gpsNote = (event.latitude != null && event.longitude != null)
                            ? String.format(Locale.US, "GPS attached (%.5f, %.5f)", event.latitude, event.longitude)
                            : "No GPS attached";
                    tvSosStatus.setText("SOS ACTIVATED (" + event.status + ") • " + gpsNote);
                    etSosNote.setText("");
                    loadSosHistory();
                } else {
                    tvSosStatus.setText(ApiErrorParser.extractMessage(response, "Failed to activate SOS"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call, Throwable t) {
                btnActivateSos.setEnabled(true);
                tvSosStatus.setText("Network error activating SOS: " + t.getMessage());
            }
        });
    }

    private void loadEmergencyResources() {
        SosApi api = ApiClient.getClient(this).create(SosApi.class);
        api.getEmergencyResources().enqueue(
                new Callback<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>> call,
                            Response<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            renderEmergencyResources(response.body().data);
                        } else {
                            renderFallbackEmergencyResources();
                        }
                    }

                    @Override
                    public void onFailure(
                            Call<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>> call,
                            Throwable t) {
                        renderFallbackEmergencyResources();
                    }
                });
    }

    private void renderEmergencyResources(SosModels.EmergencyResourcesResponse data) {
        if (data.disclaimer != null && !data.disclaimer.isEmpty()) {
            tvEmergencyDisclaimer.setText(data.disclaimer);
        }
        llEmergencyResourcesContainer.removeAllViews();
        if (data.resources == null || data.resources.isEmpty()) {
            renderFallbackEmergencyResources();
            return;
        }
        for (SosModels.IndianEmergencyResourceDto r : data.resources) {
            addEmergencyResourceCard(r.number, r.displayLabel(), r.description);
        }
    }

    private void renderFallbackEmergencyResources() {
        llEmergencyResourcesContainer.removeAllViews();
        List<String[]> defaults = Arrays.asList(
                new String[]{"112", "National Emergency Number", "Police, Fire & Ambulance (India)"},
                new String[]{"181", "Women Helpline", "24x7 Women in Distress Helpline"},
                new String[]{"1091", "Women Police Helpline", "Direct Police Women Assistance"},
                new String[]{"108", "Ambulance / Medical Emergency", "Emergency Medical Response"}
        );
        for (String[] item : defaults) {
            addEmergencyResourceCard(item[0], item[1], item[2]);
        }
    }

    private void addEmergencyResourceCard(String number, String label, String description) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(getColor(android.R.color.white));
        card.setPadding(28, 20, 28, 20);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, 12);
        card.setLayoutParams(params);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(number + " — " + (label != null ? label : ""));
        tvTitle.setTextColor(getColor(R.color.navy_950));
        tvTitle.setTextSize(15);
        card.addView(tvTitle);

        if (description != null && !description.isEmpty()) {
            TextView tvDesc = new TextView(this);
            tvDesc.setText(description);
            tvDesc.setTextColor(getColor(R.color.text_secondary));
            tvDesc.setTextSize(12);
            card.addView(tvDesc);
        }

        MaterialButton btnDial = new MaterialButton(this);
        btnDial.setText("Call " + number);
        btnDial.setOnClickListener(v -> dialNumber(number));
        card.addView(btnDial);

        llEmergencyResourcesContainer.addView(card);
    }

    private void loadSosHistory() {
        SosApi api = ApiClient.getClient(this).create(SosApi.class);
        api.getSosHistory().enqueue(new Callback<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>> call,
                    Response<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>> response) {
                if (response.code() == 401) {
                    redirectToLogin();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    renderSosHistory(response.body().data);
                } else {
                    showHistoryMessage(ApiErrorParser.extractMessage(response, "Failed to load SOS history"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>> call, Throwable t) {
                showHistoryMessage("Network error: " + t.getMessage());
            }
        });
    }

    private void showHistoryMessage(String msg) {
        llSosHistoryContainer.removeAllViews();
        TextView tv = new TextView(this);
        tv.setText(msg);
        tv.setTextColor(getColor(R.color.text_secondary));
        llSosHistoryContainer.addView(tv);
    }

    private void renderSosHistory(List<SosModels.SosEventDto> events) {
        llSosHistoryContainer.removeAllViews();
        if (events.isEmpty()) {
            showHistoryMessage("No SOS events recorded.");
            return;
        }

        for (SosModels.SosEventDto e : events) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(getColor(android.R.color.white));
            card.setPadding(32, 24, 32, 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, 18);
            card.setLayoutParams(params);

            TextView tvHeader = new TextView(this);
            tvHeader.setText("Status: " + (e.status != null ? e.status : "UNKNOWN")
                    + " • Source: " + (e.triggerSource != null ? e.triggerSource : "—"));
            tvHeader.setTextColor(getColor("ACTIVE".equals(e.status) ? R.color.sos_red : R.color.navy_950));
            tvHeader.setTextSize(15);
            card.addView(tvHeader);

            StringBuilder details = new StringBuilder();
            details.append("Activated: ").append(e.activatedAt != null ? e.activatedAt : "—");
            if (e.latitude != null && e.longitude != null) {
                details.append(String.format(Locale.US, "\nLocation: %.5f, %.5f", e.latitude, e.longitude));
                if (e.accuracyMeters != null) {
                    details.append(String.format(Locale.US, " (±%.0fm)", e.accuracyMeters));
                }
            } else {
                details.append("\nLocation: Not attached");
            }
            if (e.note != null && !e.note.isEmpty()) {
                details.append("\nNote: ").append(e.note);
            }
            if (e.cancelReason != null && !e.cancelReason.isEmpty()) {
                details.append("\nCancel Reason: ").append(e.cancelReason);
            }

            if (e.deliveries != null && !e.deliveries.isEmpty()) {
                details.append("\n\nContact Deliveries:");
                for (SosModels.SosDeliveryDto d : e.deliveries) {
                    details.append("\n• ")
                            .append(d.contactName != null ? d.contactName : "Contact")
                            .append(" [").append(d.channel != null ? d.channel : "—").append("] ")
                            .append(d.destinationMasked != null ? d.destinationMasked : "")
                            .append(" → ").append(d.status != null ? d.status : "UNKNOWN");
                    if (d.retryCount > 0) {
                        details.append(" (retries: ").append(d.retryCount).append(")");
                    }
                    if (d.sanitizedErrorCode != null && !d.sanitizedErrorCode.isEmpty()) {
                        details.append(" [").append(d.sanitizedErrorCode).append("]");
                    }
                }
            } else {
                details.append("\n\nNo contact deliveries recorded.");
            }

            TextView tvDetails = new TextView(this);
            tvDetails.setText(details.toString());
            tvDetails.setTextColor(getColor(R.color.text_secondary));
            tvDetails.setTextSize(12);
            card.addView(tvDetails);

            if ("ACTIVE".equals(e.status)) {
                MaterialButton btnCancel = new MaterialButton(this);
                btnCancel.setText("Cancel SOS");
                btnCancel.setOnClickListener(v -> promptCancelSos(e.id));
                card.addView(btnCancel);
            }

            if (hasRetryableDeliveries(e)) {
                MaterialButton btnRetry = new MaterialButton(this);
                btnRetry.setText("Retry Failed Notifications");
                btnRetry.setOnClickListener(v -> retrySosDeliveries(e.id));
                card.addView(btnRetry);
            }

            llSosHistoryContainer.addView(card);
        }
    }

    private boolean hasRetryableDeliveries(SosModels.SosEventDto event) {
        if (event.deliveries == null) {
            return false;
        }
        for (SosModels.SosDeliveryDto d : event.deliveries) {
            if ("FAILED".equals(d.status) || "UNKNOWN".equals(d.status)) {
                return true;
            }
        }
        return false;
    }

    private void promptCancelSos(String sosId) {
        EditText input = new EditText(this);
        input.setHint("Reason for cancelling (optional)");
        new AlertDialog.Builder(this)
                .setTitle("Cancel Active SOS")
                .setMessage("Confirm you are safe and want to cancel this SOS alert.")
                .setView(input)
                .setPositiveButton("Cancel SOS", (dialog, which) -> {
                    String reason = input.getText().toString().trim();
                    cancelSos(sosId, reason.isEmpty() ? "User cancelled from mobile app" : reason);
                })
                .setNegativeButton("Keep Active", null)
                .show();
    }

    private void cancelSos(String sosId, String reason) {
        SosApi api = ApiClient.getClient(this).create(SosApi.class);
        api.cancelSos(sosId, new SosModels.CancelSosRequest(reason))
                .enqueue(new Callback<AuthModels.ApiEnvelope<SosModels.SosEventDto>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call,
                            Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> response) {
                        if (response.code() == 401) {
                            redirectToLogin();
                            return;
                        }
                        if (response.isSuccessful()) {
                            tvSosStatus.setText("SOS cancelled.");
                            loadSosHistory();
                        } else {
                            tvSosStatus.setText(ApiErrorParser.extractMessage(response, "Failed to cancel SOS"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call, Throwable t) {
                        tvSosStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void retrySosDeliveries(String sosId) {
        SosApi api = ApiClient.getClient(this).create(SosApi.class);
        api.retryFailedDeliveries(sosId)
                .enqueue(new Callback<AuthModels.ApiEnvelope<SosModels.SosEventDto>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call,
                            Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> response) {
                        if (response.code() == 401) {
                            redirectToLogin();
                            return;
                        }
                        if (response.isSuccessful()) {
                            tvSosStatus.setText("Retried failed SOS notifications.");
                            loadSosHistory();
                        } else {
                            tvSosStatus.setText(ApiErrorParser.extractMessage(response, "Retry failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<SosModels.SosEventDto>> call, Throwable t) {
                        tvSosStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void dialNumber(String number) {
        Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number));
        startActivity(dialIntent);
    }

    private void redirectToLogin() {
        tokenStore.clearTokens();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
