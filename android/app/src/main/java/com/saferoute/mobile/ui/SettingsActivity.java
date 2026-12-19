package com.saferoute.mobile.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.saferoute.mobile.R;

public class SettingsActivity extends AppCompatActivity {

    private TextView tvLocationPermissionStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        tvLocationPermissionStatus = findViewById(R.id.tvLocationPermissionStatus);

        findViewById(R.id.btnOpenAppSettings).setOnClickListener(v -> openAppSettings());
        findViewById(R.id.btnSettingsProfile).setOnClickListener(
                v -> startActivity(new Intent(this, ProfileActivity.class)));
        findViewById(R.id.btnSettingsContacts).setOnClickListener(
                v -> startActivity(new Intent(this, ContactsActivity.class)));
        findViewById(R.id.btnSettingsSessions).setOnClickListener(
                v -> startActivity(new Intent(this, SessionsActivity.class)));

        refreshLocationPermissionStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLocationPermissionStatus();
    }

    private void refreshLocationPermissionStatus() {
        boolean fineGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarseGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (fineGranted) {
            tvLocationPermissionStatus.setText(
                    "Precise Location: GRANTED\nLive route deviation tracking and GPS attachment for SOS are enabled.");
            tvLocationPermissionStatus.setTextColor(getColor(R.color.navy_950));
        } else if (coarseGranted) {
            tvLocationPermissionStatus.setText(
                    "Approximate Location: GRANTED (Precise Location Denied)\nOpen App Settings to enable Precise Location for accurate route tracking.");
            tvLocationPermissionStatus.setTextColor(getColor(R.color.text_primary));
        } else {
            tvLocationPermissionStatus.setText(
                    "Location Permission: DENIED\nSOS can still be activated without GPS, or tap \"Open App Settings\" to grant location access.");
            tvLocationPermissionStatus.setTextColor(getColor(R.color.sos_red));
        }
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }
}
