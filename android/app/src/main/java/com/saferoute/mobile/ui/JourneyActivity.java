package com.saferoute.mobile.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.saferoute.mobile.R;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.JourneyApi;
import com.saferoute.mobile.network.JourneyModels;
import com.saferoute.mobile.service.JourneyTrackingForegroundService;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class JourneyActivity extends AppCompatActivity {

    public static final String OPENFREEMAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty";

    private MapView mapView;
    private EditText etOriginLat, etOriginLng, etDestLat, etDestLng;
    private TextView tvJourneyStatus, tvRoutesSummary;
    private MaterialButton btnPlan, btnStart, btnComplete, btnSosHold;
    private String currentJourneyId;
    private String selectedRouteId;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean fineGranted = result.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false);
                if (Boolean.TRUE.equals(fineGranted)) {
                    launchForegroundTrackingService();
                } else {
                    tvJourneyStatus.setText("Fine location permission denied; live tracking not started.");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MapLibre.getInstance(this);
        setContentView(R.layout.activity_journey);

        mapView = findViewById(R.id.mapView);
        etOriginLat = findViewById(R.id.etOriginLat);
        etOriginLng = findViewById(R.id.etOriginLng);
        etDestLat = findViewById(R.id.etDestLat);
        etDestLng = findViewById(R.id.etDestLng);
        tvJourneyStatus = findViewById(R.id.tvJourneyStatus);
        tvRoutesSummary = findViewById(R.id.tvRoutesSummary);
        btnPlan = findViewById(R.id.btnPlanJourney);
        btnStart = findViewById(R.id.btnStartJourney);
        btnComplete = findViewById(R.id.btnCompleteJourney);
        btnSosHold = findViewById(R.id.btnSosHold);

        mapView.onCreate(savedInstanceState);
        mapView.getMapAsync(map -> {
            map.setStyle(OPENFREEMAP_STYLE_URL);
            map.setCameraPosition(new CameraPosition.Builder()
                    .target(new LatLng(12.9716, 77.5946))
                    .zoom(13.0)
                    .build());
        });

        btnPlan.setOnClickListener(v -> planJourney());
        btnStart.setOnClickListener(v -> startJourneyAndTracking());
        btnComplete.setOnClickListener(v -> completeJourney());
        btnSosHold.setOnClickListener(v -> placeSosHold());

        restoreLatestJourney();
    }

    private void restoreLatestJourney() {
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.listJourneys().enqueue(new Callback<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> call,
                    Response<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null
                        && !response.body().data.isEmpty()) {
                    JourneyModels.JourneyDto latest = response.body().data.get(0);
                    currentJourneyId = latest.id;
                    selectedRouteId = latest.selectedRouteId;
                    tvJourneyStatus.setText("Restored Journey (" + latest.status + ")");
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> call, Throwable t) {
            }
        });
    }

    private void planJourney() {
        double oLat = parseOrDefault(etOriginLat.getText().toString(), 12.9716);
        double oLng = parseOrDefault(etOriginLng.getText().toString(), 77.5946);
        double dLat = parseOrDefault(etDestLat.getText().toString(), 12.9780);
        double dLng = parseOrDefault(etDestLng.getText().toString(), 77.6050);

        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.planJourney(new JourneyModels.PlanJourneyRequest(oLat, oLng, "Origin", dLat, dLng, "Destination", "foot"))
                .enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> call,
                            Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                            JourneyModels.JourneyDetailDto detail = response.body().data;
                            currentJourneyId = detail.journey.id;
                            selectedRouteId = detail.journey.selectedRouteId;
                            tvJourneyStatus.setText("Journey Planned (" + detail.journey.status + ")");
                            if (detail.routes != null && !detail.routes.isEmpty()) {
                                JourneyModels.JourneyRouteDto top = detail.routes.get(0);
                                String confMsg = SafetyConfidenceHelper.describeConfidenceDetail(
                                        top.confidenceScore, top.missingDataIndicators, top.safetyDisclaimer);
                                String hazardMsg = top.hazardWarningRequired
                                        ? (top.hazardExcluded ? " | HAZARD WARNING (EXCLUDED)" : " | HAZARD WARNING")
                                        : "";
                                tvRoutesSummary.setText(String.format(
                                        "Top Route (1 of %d): Score %.2f | Est. Safety %.2f | Conf %.0f%% | %.0fm%s\n%s",
                                        detail.routes.size(),
                                        top.balancedScore, top.rawSafetyScore, top.confidenceScore * 100,
                                        top.distanceMeters, hazardMsg, confMsg));
                            }
                        } else {
                            tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Route calculation failed"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> call, Throwable t) {
                        tvJourneyStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void startJourneyAndTracking() {
        if (currentJourneyId == null) {
            tvJourneyStatus.setText("Plan a journey first.");
            return;
        }
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.startJourney(currentJourneyId, new JourneyModels.StartJourneyRequest(selectedRouteId))
                .enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call,
                            Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> response) {
                        if (response.isSuccessful()) {
                            tvJourneyStatus.setText("Journey ACTIVE. Starting location service...");
                            requestPermissionsAndStartService();
                        } else {
                            tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Failed to start journey"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call, Throwable t) {
                        tvJourneyStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void requestPermissionsAndStartService() {
        boolean fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (fineGranted) {
            launchForegroundTrackingService();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS
            });
        } else {
            permissionLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION});
        }
    }

    private void launchForegroundTrackingService() {
        Intent svc = new Intent(this, JourneyTrackingForegroundService.class);
        svc.setAction(JourneyTrackingForegroundService.ACTION_START_TRACKING);
        svc.putExtra(JourneyTrackingForegroundService.EXTRA_JOURNEY_ID, currentJourneyId);
        ContextCompat.startForegroundService(this, svc);
        tvJourneyStatus.setText("Journey ACTIVE · Foreground tracking running.");
    }

    private void completeJourney() {
        if (currentJourneyId == null) return;
        Intent stopSvc = new Intent(this, JourneyTrackingForegroundService.class);
        stopSvc.setAction(JourneyTrackingForegroundService.ACTION_STOP_TRACKING);
        startService(stopSvc);

        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.completeJourney(currentJourneyId).enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call,
                    Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> response) {
                if (response.isSuccessful()) {
                    tvJourneyStatus.setText("Journey COMPLETED. GPS expires 24h after completion.");
                } else {
                    tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Failed to complete journey"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call, Throwable t) {
                tvJourneyStatus.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void placeSosHold() {
        if (currentJourneyId == null) return;
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.placeIncidentHold(currentJourneyId, new JourneyModels.IncidentHoldRequest("SOS", "Mobile SOS Hold", 90))
                .enqueue(new Callback<AuthModels.ApiEnvelope<Object>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<Object>> call,
                            Response<AuthModels.ApiEnvelope<Object>> response) {
                        tvJourneyStatus.setText(response.isSuccessful()
                                ? "SOS Evidence Hold placed."
                                : ApiErrorParser.extractMessage(response, "Hold failed"));
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<Object>> call, Throwable t) {
                        tvJourneyStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private double parseOrDefault(String raw, double fallback) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    @Override protected void onStart() { super.onStart(); mapView.onStart(); }
    @Override protected void onResume() { super.onResume(); mapView.onResume(); }
    @Override protected void onPause() { super.onPause(); mapView.onPause(); }
    @Override protected void onStop() { super.onStop(); mapView.onStop(); }
    @Override public void onLowMemory() { super.onLowMemory(); mapView.onLowMemory(); }
    @Override protected void onSaveInstanceState(@NonNull Bundle outState) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState); }
    @Override protected void onDestroy() { super.onDestroy(); mapView.onDestroy(); }
}
