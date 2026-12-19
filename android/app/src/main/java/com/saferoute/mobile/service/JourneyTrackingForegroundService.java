package com.saferoute.mobile.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.JourneyApi;
import com.saferoute.mobile.network.JourneyModels;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class JourneyTrackingForegroundService extends Service {

    public static final String CHANNEL_ID = "saferoute_journey_tracking";
    public static final String CHANNEL_DEVIATION_ID = "saferoute_route_deviation";
    public static final String ACTION_START_TRACKING = "com.saferoute.mobile.START_TRACKING";
    public static final String ACTION_STOP_TRACKING = "com.saferoute.mobile.STOP_TRACKING";
    public static final String EXTRA_JOURNEY_ID = "extra_journey_id";
    private static final int NOTIFICATION_ID = 1001;
    private static final int DEVIATION_NOTIFICATION_ID = 1002;

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private final Queue<JourneyModels.IngestLocationRequest> offlineBuffer = new ConcurrentLinkedQueue<>();
    private String activeJourneyId;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_TRACKING.equals(intent.getAction())) {
            stopTrackingAndSelf();
            return START_NOT_STICKY;
        }

        if (intent != null && intent.hasExtra(EXTRA_JOURNEY_ID)) {
            activeJourneyId = intent.getStringExtra(EXTRA_JOURNEY_ID);
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("SafeRoute Journey Active")
                .setContentText("Authorized live location tracking is active.")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        startLocationUpdates();
        return START_NOT_STICKY;
    }

    private void startLocationUpdates() {
        if (locationCallback != null) {
            return;
        }
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
                .setMinUpdateIntervalMillis(5000L)
                .setMinUpdateDistanceMeters(10.0f)
                .build();

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult result) {
                Location loc = result.getLastLocation();
                if (loc == null || activeJourneyId == null) {
                    return;
                }
                JourneyModels.IngestLocationRequest payload = new JourneyModels.IngestLocationRequest(
                        loc.getLatitude(),
                        loc.getLongitude(),
                        loc.hasAccuracy() ? loc.getAccuracy() : 25.0,
                        loc.hasSpeed() ? (double) loc.getSpeed() : null
                );
                offlineBuffer.offer(payload);
                flushBuffer();
            }
        };

        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());
        } catch (SecurityException ex) {
            stopTrackingAndSelf();
        }
    }

    private void flushBuffer() {
        if (activeJourneyId == null) {
            return;
        }
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        JourneyModels.IngestLocationRequest next = offlineBuffer.peek();
        if (next == null) {
            return;
        }
        api.ingestLocation(activeJourneyId, next).enqueue(new Callback<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>> call,
                    Response<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>> response) {
                if (response.isSuccessful()) {
                    offlineBuffer.poll();
                    if (response.body() != null && response.body().data != null
                            && response.body().data.deviationEvaluation != null
                            && response.body().data.deviationEvaluation.deviationTriggered) {
                        notifyDeviation();
                    }
                    if (!offlineBuffer.isEmpty()) {
                        flushBuffer();
                    }
                } else if (response.code() == 401 || response.code() == 403) {
                    stopTrackingAndSelf();
                } else if (response.code() >= 400 && response.code() < 500) {
                    // Drop permanently rejected client payload so queue does not stall
                    offlineBuffer.poll();
                    if (!offlineBuffer.isEmpty()) {
                        flushBuffer();
                    }
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>> call,
                    Throwable t) {
                // Keep in offlineBuffer for next location tick / reconnect flush
            }
        });
    }

    private void notifyDeviation() {
        Notification alert = new NotificationCompat.Builder(this, CHANNEL_DEVIATION_ID)
                .setContentTitle("Route Deviation Detected")
                .setContentText("3 consecutive readings exceeded the 75m SafeRoute corridor.")
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build();
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(DEVIATION_NOTIFICATION_ID, alert);
        }
    }

    private void stopTrackingAndSelf() {
        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
            locationCallback = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (fusedLocationClient != null && locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
            locationCallback = null;
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Active Journey Tracking",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationChannel deviationChannel = new NotificationChannel(
                    CHANNEL_DEVIATION_ID,
                    "Route Deviation Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
                manager.createNotificationChannel(deviationChannel);
            }
        }
    }
}
