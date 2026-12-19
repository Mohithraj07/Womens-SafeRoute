package com.saferoute.mobile.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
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
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.sources.GeoJsonSource;

import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class JourneyActivity extends AppCompatActivity {

    public static final String OPENFREEMAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty";

    private MapView mapView;
    private MapLibreMap mapLibreMap;
    private EditText etOriginSearch, etDestSearch, etOriginLat, etOriginLng, etDestLat, etDestLng;
    private TextView tvJourneyStatus, tvRoutesSummary;
    private MaterialButton btnUseCurrentLocation, btnSearchOrigin, btnSearchDest;
    private MaterialButton btnPlan, btnStart, btnComplete, btnSosHold;

    private FusedLocationProviderClient fusedLocationClient;
    private String currentJourneyId;
    private String selectedRouteId;
    private String resolvedOriginLabel;
    private String resolvedDestLabel;
    private boolean suppressOriginWatcher = false;
    private boolean suppressDestWatcher = false;

    private final ActivityResultLauncher<String[]> trackingPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
                if (fineGranted) {
                    callStartJourneyApiAndLaunchService();
                } else {
                    tvJourneyStatus.setText("Fine location permission denied; live tracking not started.");
                }
            });

    private final ActivityResultLauncher<String> acquireLocationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (Boolean.TRUE.equals(granted)) {
                    acquireCurrentGpsLocation();
                } else {
                    clearOriginCoordinates();
                    boolean canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION);
                    if (!canAskAgain) {
                        tvJourneyStatus.setText(
                                "Location permission permanently denied. Open App Settings to enable Location, or search your starting place.");
                        new AlertDialog.Builder(JourneyActivity.this)
                                .setTitle("Location Permission Required")
                                .setMessage("Location access was permanently denied. Open App Settings to enable Location permission, or search your starting place manually.")
                                .setPositiveButton("Open Settings", (d, w) -> {
                                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                    intent.setData(Uri.fromParts("package", getPackageName(), null));
                                    startActivity(intent);
                                })
                                .setNegativeButton("Use Search", null)
                                .show();
                    } else {
                        tvJourneyStatus.setText(
                                "Location permission denied. Enable location access or search/enter your starting place.");
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MapLibre.getInstance(this);
        setContentView(R.layout.activity_journey);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        mapView = findViewById(R.id.mapView);
        etOriginSearch = findViewById(R.id.etOriginSearch);
        etDestSearch = findViewById(R.id.etDestSearch);
        etOriginLat = findViewById(R.id.etOriginLat);
        etOriginLng = findViewById(R.id.etOriginLng);
        etDestLat = findViewById(R.id.etDestLat);
        etDestLng = findViewById(R.id.etDestLng);
        tvJourneyStatus = findViewById(R.id.tvJourneyStatus);
        tvRoutesSummary = findViewById(R.id.tvRoutesSummary);
        btnUseCurrentLocation = findViewById(R.id.btnUseCurrentLocation);
        btnSearchOrigin = findViewById(R.id.btnSearchOrigin);
        btnSearchDest = findViewById(R.id.btnSearchDest);
        btnPlan = findViewById(R.id.btnPlanJourney);
        btnStart = findViewById(R.id.btnStartJourney);
        btnComplete = findViewById(R.id.btnCompleteJourney);
        btnSosHold = findViewById(R.id.btnSosHold);

        mapView.onCreate(savedInstanceState);
        mapView.getMapAsync(map -> {
            mapLibreMap = map;
            map.setStyle(OPENFREEMAP_STYLE_URL);
            map.setCameraPosition(new CameraPosition.Builder()
                    .target(new LatLng(20.5937, 78.9629))
                    .zoom(4.5)
                    .build());
        });

        setupSearchInvalidation();

        btnUseCurrentLocation.setOnClickListener(v -> requestOrAcquireCurrentGps());
        btnSearchOrigin.setOnClickListener(v -> performExplicitPlaceSearch(true));
        btnSearchDest.setOnClickListener(v -> performExplicitPlaceSearch(false));

        etOriginSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performExplicitPlaceSearch(true);
                return true;
            }
            return false;
        });
        etDestSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                performExplicitPlaceSearch(false);
                return true;
            }
            return false;
        });

        btnPlan.setOnClickListener(v -> planJourney());
        btnStart.setOnClickListener(v -> startJourneyAndTracking());
        btnComplete.setOnClickListener(v -> completeJourney());
        btnSosHold.setOnClickListener(v -> placeSosHold());

        restoreLatestJourney();
    }

    private void setupSearchInvalidation() {
        etOriginSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (!suppressOriginWatcher) {
                    clearOriginCoordinates();
                }
            }
        });
        etDestSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (!suppressDestWatcher) {
                    clearDestCoordinates();
                }
            }
        });
    }

    private void clearOriginCoordinates() {
        resolvedOriginLabel = null;
        etOriginLat.setText("");
        etOriginLng.setText("");
    }

    private void clearDestCoordinates() {
        resolvedDestLabel = null;
        etDestLat.setText("");
        etDestLng.setText("");
    }

    private void requestOrAcquireCurrentGps() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            acquireCurrentGpsLocation();
        } else {
            acquireLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
        }
    }

    private void acquireCurrentGpsLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            clearOriginCoordinates();
            tvJourneyStatus.setText("Location permission denied. Enable location access or search/enter your starting place.");
            return;
        }
        tvJourneyStatus.setText("Acquiring current GPS location...");
        CancellationTokenSource cts = new CancellationTokenSource();
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                .addOnSuccessListener(this, location -> {
                    if (location == null) {
                        clearOriginCoordinates();
                        tvJourneyStatus.setText("Current GPS location unavailable. Retry GPS or search starting place.");
                        return;
                    }
                    String validationError = LocationValidationHelper.validateReading(
                            location.getLatitude(),
                            location.getLongitude(),
                            location.hasAccuracy(),
                            location.getAccuracy(),
                            location.getTime(),
                            System.currentTimeMillis());
                    if (validationError != null) {
                        clearOriginCoordinates();
                        tvJourneyStatus.setText(validationError);
                        return;
                    }
                    double lat = location.getLatitude();
                    double lng = location.getLongitude();
                    etOriginLat.setText(String.format(Locale.US, "%.6f", lat));
                    etOriginLng.setText(String.format(Locale.US, "%.6f", lng));
                    resolvedOriginLabel = String.format(Locale.US, "Current GPS (±%.0fm)", location.getAccuracy());
                    suppressOriginWatcher = true;
                    etOriginSearch.setText(resolvedOriginLabel);
                    suppressOriginWatcher = false;
                    tvJourneyStatus.setText("GPS acquired: " + resolvedOriginLabel);
                    centerMapOn(lat, lng);

                    JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
                    api.reverseGeocode(lat, lng).enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.GeocodingPlaceDto>>() {
                        @Override
                        public void onResponse(
                                Call<AuthModels.ApiEnvelope<JourneyModels.GeocodingPlaceDto>> call,
                                Response<AuthModels.ApiEnvelope<JourneyModels.GeocodingPlaceDto>> response) {
                            if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                                JourneyModels.GeocodingPlaceDto place = response.body().data;
                                String label = (place.shortName != null && !place.shortName.isBlank())
                                        ? place.shortName : place.displayName;
                                if (label != null && !label.isBlank()) {
                                    resolvedOriginLabel = label;
                                    suppressOriginWatcher = true;
                                    etOriginSearch.setText(label);
                                    suppressOriginWatcher = false;
                                    tvJourneyStatus.setText("GPS acquired: " + label);
                                }
                            }
                        }

                        @Override
                        public void onFailure(
                                Call<AuthModels.ApiEnvelope<JourneyModels.GeocodingPlaceDto>> call,
                                Throwable t) {
                            // Reverse geocoding failure must not block valid GPS coordinates
                        }
                    });
                })
                .addOnFailureListener(this, ex -> {
                    clearOriginCoordinates();
                    tvJourneyStatus.setText("Failed to acquire GPS location. Retry or search starting place.");
                });
    }

    private void performExplicitPlaceSearch(boolean isOrigin) {
        String query = (isOrigin ? etOriginSearch : etDestSearch).getText().toString().trim();
        if (query.length() < 2) {
            tvJourneyStatus.setText("Enter at least 2 characters before pressing Search.");
            return;
        }
        tvJourneyStatus.setText(isOrigin ? "Searching starting place..." : "Searching destination...");
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.searchPlaces(query, 5).enqueue(new Callback<AuthModels.ApiEnvelope<List<JourneyModels.GeocodingPlaceDto>>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<List<JourneyModels.GeocodingPlaceDto>>> call,
                    Response<AuthModels.ApiEnvelope<List<JourneyModels.GeocodingPlaceDto>>> response) {
                if (!response.isSuccessful() || response.body() == null || response.body().data == null) {
                    if (isOrigin) clearOriginCoordinates(); else clearDestCoordinates();
                    tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Place search failed"));
                    return;
                }
                List<JourneyModels.GeocodingPlaceDto> results = response.body().data;
                if (results.isEmpty()) {
                    if (isOrigin) clearOriginCoordinates(); else clearDestCoordinates();
                    tvJourneyStatus.setText("No matching place found for \"" + query + "\".");
                    return;
                }
                if (results.size() == 1) {
                    applySelectedPlace(isOrigin, results.get(0));
                    return;
                }
                String[] labels = new String[results.size()];
                for (int i = 0; i < results.size(); i++) {
                    JourneyModels.GeocodingPlaceDto p = results.get(i);
                    labels[i] = (p.shortName != null && !p.shortName.isBlank()) ? p.shortName : p.displayName;
                }
                new AlertDialog.Builder(JourneyActivity.this)
                        .setTitle(isOrigin ? "Select Starting Place" : "Select Destination")
                        .setItems(labels, (dialog, which) -> applySelectedPlace(isOrigin, results.get(which)))
                        .setNegativeButton("Cancel", null)
                        .show();
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<List<JourneyModels.GeocodingPlaceDto>>> call,
                    Throwable t) {
                if (isOrigin) clearOriginCoordinates(); else clearDestCoordinates();
                tvJourneyStatus.setText("Place search error: " + t.getMessage());
            }
        });
    }

    private void applySelectedPlace(boolean isOrigin, JourneyModels.GeocodingPlaceDto place) {
        if (!LocationValidationHelper.isValidCoordinatePair(place.latitude, place.longitude)) {
            tvJourneyStatus.setText("Selected place has invalid coordinates.");
            return;
        }
        String label = (place.shortName != null && !place.shortName.isBlank()) ? place.shortName : place.displayName;
        if (isOrigin) {
            resolvedOriginLabel = label;
            suppressOriginWatcher = true;
            etOriginSearch.setText(label);
            suppressOriginWatcher = false;
            etOriginLat.setText(String.format(Locale.US, "%.6f", place.latitude));
            etOriginLng.setText(String.format(Locale.US, "%.6f", place.longitude));
            tvJourneyStatus.setText("Origin selected: " + label);
            centerMapOn(place.latitude, place.longitude);
        } else {
            resolvedDestLabel = label;
            suppressDestWatcher = true;
            etDestSearch.setText(label);
            suppressDestWatcher = false;
            etDestLat.setText(String.format(Locale.US, "%.6f", place.latitude));
            etDestLng.setText(String.format(Locale.US, "%.6f", place.longitude));
            tvJourneyStatus.setText("Destination selected: " + label);
        }
    }

    private void centerMapOn(double lat, double lng) {
        if (mapLibreMap != null) {
            mapLibreMap.setCameraPosition(new CameraPosition.Builder()
                    .target(new LatLng(lat, lng))
                    .zoom(13.5)
                    .build());
        }
    }

    private void drawRouteOnMap(String routeGeometryGeoJson, boolean hazardWarning) {
        if (mapLibreMap == null || routeGeometryGeoJson == null || routeGeometryGeoJson.isEmpty()) {
            return;
        }
        mapLibreMap.getStyle(style -> {
            final String sourceId = "saferoute-route-src";
            final String layerId = "saferoute-route-layer";
            if (style.getLayer(layerId) != null) {
                style.removeLayer(layerId);
            }
            if (style.getSource(sourceId) != null) {
                style.removeSource(sourceId);
            }
            String featureJson = "{\"type\":\"Feature\",\"properties\":{},\"geometry\":" + routeGeometryGeoJson + "}";
            style.addSource(new GeoJsonSource(sourceId, featureJson));
            LineLayer lineLayer = new LineLayer(layerId, sourceId).withProperties(
                    PropertyFactory.lineColor(hazardWarning ? "#dc2626" : "#4f46e5"),
                    PropertyFactory.lineWidth(5.0f),
                    PropertyFactory.lineOpacity(0.9f)
            );
            style.addLayer(lineLayer);
        });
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
        double[] originCoords = LocationValidationHelper.parseValidCoordinates(
                etOriginLat.getText().toString(), etOriginLng.getText().toString());
        if (originCoords == null) {
            tvJourneyStatus.setText("Origin coordinates are missing or invalid. Acquire GPS, search a place, or enter valid origin coordinates.");
            return;
        }
        double[] destCoords = LocationValidationHelper.parseValidCoordinates(
                etDestLat.getText().toString(), etDestLng.getText().toString());
        if (destCoords == null) {
            tvJourneyStatus.setText("Destination coordinates are missing or invalid. Search a destination or enter valid destination coordinates.");
            return;
        }

        String originLabel = (resolvedOriginLabel != null && !resolvedOriginLabel.isBlank()) ? resolvedOriginLabel : "Origin";
        String destLabel = (resolvedDestLabel != null && !resolvedDestLabel.isBlank()) ? resolvedDestLabel : "Destination";

        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.planJourney(new JourneyModels.PlanJourneyRequest(
                originCoords[0], originCoords[1], originLabel,
                destCoords[0], destCoords[1], destLabel, "foot"))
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
                                drawRouteOnMap(top.routeGeometryGeoJson, top.hazardWarningRequired);
                                String confMsg = SafetyConfidenceHelper.describeConfidenceDetail(
                                        top.confidenceScore, top.missingDataIndicators, top.safetyDisclaimer);
                                String hazardMsg = top.hazardWarningRequired
                                        ? (top.hazardExcluded ? " | HAZARD WARNING (EXCLUDED)" : " | HAZARD WARNING")
                                        : "";
                                tvRoutesSummary.setText(String.format(Locale.US,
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
        boolean fineGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        if (!fineGranted || !notifGranted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                trackingPermissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.POST_NOTIFICATIONS
                });
            } else {
                trackingPermissionLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION});
            }
            return;
        }
        callStartJourneyApiAndLaunchService();
    }

    private void callStartJourneyApiAndLaunchService() {
        if (currentJourneyId == null) {
            tvJourneyStatus.setText("Plan a journey first.");
            return;
        }
        btnStart.setEnabled(false);
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.startJourney(currentJourneyId, new JourneyModels.StartJourneyRequest(selectedRouteId))
                .enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>>() {
                    @Override
                    public void onResponse(
                            Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call,
                            Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> response) {
                        btnStart.setEnabled(true);
                        if (response.isSuccessful()) {
                            launchForegroundTrackingService();
                        } else {
                            tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Failed to start journey"));
                        }
                    }

                    @Override
                    public void onFailure(Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call, Throwable t) {
                        btnStart.setEnabled(true);
                        tvJourneyStatus.setText("Network error: " + t.getMessage());
                    }
                });
    }

    private void launchForegroundTrackingService() {
        Intent svc = new Intent(this, JourneyTrackingForegroundService.class);
        svc.setAction(JourneyTrackingForegroundService.ACTION_START_TRACKING);
        svc.putExtra(JourneyTrackingForegroundService.EXTRA_JOURNEY_ID, currentJourneyId);
        ContextCompat.startForegroundService(this, svc);
        tvJourneyStatus.setText("Journey ACTIVE · Foreground tracking running.");
    }

    private void completeJourney() {
        if (currentJourneyId == null) {
            tvJourneyStatus.setText("Plan or restore a journey first.");
            return;
        }
        btnComplete.setEnabled(false);
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.completeJourney(currentJourneyId).enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call,
                    Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> response) {
                btnComplete.setEnabled(true);
                if (response.isSuccessful()) {
                    Intent stopSvc = new Intent(JourneyActivity.this, JourneyTrackingForegroundService.class);
                    stopSvc.setAction(JourneyTrackingForegroundService.ACTION_STOP_TRACKING);
                    startService(stopSvc);
                    tvJourneyStatus.setText("Journey COMPLETED. GPS expires 24h after completion.");
                } else {
                    tvJourneyStatus.setText(ApiErrorParser.extractMessage(response, "Failed to complete journey"));
                }
            }

            @Override
            public void onFailure(Call<AuthModels.ApiEnvelope<JourneyModels.JourneyDto>> call, Throwable t) {
                btnComplete.setEnabled(true);
                tvJourneyStatus.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void placeSosHold() {
        if (currentJourneyId == null) {
            tvJourneyStatus.setText("Plan or restore a journey before placing an evidence hold.");
            return;
        }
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

    @Override protected void onStart() { super.onStart(); mapView.onStart(); }
    @Override protected void onResume() { super.onResume(); mapView.onResume(); }
    @Override protected void onPause() { super.onPause(); mapView.onPause(); }
    @Override protected void onStop() { super.onStop(); mapView.onStop(); }
    @Override public void onLowMemory() { super.onLowMemory(); mapView.onLowMemory(); }
    @Override protected void onSaveInstanceState(@NonNull Bundle outState) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState); }
    @Override protected void onDestroy() { super.onDestroy(); mapView.onDestroy(); }
}
