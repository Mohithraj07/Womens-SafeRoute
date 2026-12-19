package com.saferoute.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.saferoute.mobile.R;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.JourneyApi;
import com.saferoute.mobile.network.JourneyModels;

import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class JourneyHistoryActivity extends AppCompatActivity {

    private TextView tvStatus;
    private LinearLayout llContainer;
    private SecureTokenStore tokenStore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_journey_history);

        tokenStore = new EncryptedTokenStore(this);
        tvStatus = findViewById(R.id.tvJourneyHistoryStatus);
        llContainer = findViewById(R.id.llJourneysContainer);

        findViewById(R.id.btnOpenJourneyPlanner).setOnClickListener(
                v -> startActivity(new Intent(this, JourneyActivity.class)));
        findViewById(R.id.btnRefreshJourneys).setOnClickListener(v -> loadJourneys());

        loadJourneys();
    }

    private void loadJourneys() {
        tvStatus.setText("Loading journeys…");
        JourneyApi api = ApiClient.getClient(this).create(JourneyApi.class);
        api.listJourneys().enqueue(new Callback<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>>() {
            @Override
            public void onResponse(
                    Call<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> call,
                    Response<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> response) {
                if (response.code() == 401) {
                    redirectToLogin();
                    return;
                }
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    renderJourneys(response.body().data);
                } else {
                    tvStatus.setText(ApiErrorParser.extractMessage(response, "Failed to load journey history"));
                }
            }

            @Override
            public void onFailure(
                    Call<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> call, Throwable t) {
                tvStatus.setText("Network error: " + t.getMessage());
            }
        });
    }

    private void renderJourneys(List<JourneyModels.JourneyDto> journeys) {
        llContainer.removeAllViews();
        if (journeys.isEmpty()) {
            tvStatus.setText("No journeys recorded yet. Tap \"Plan New Journey\" to start.");
            return;
        }
        tvStatus.setText("Total journeys: " + journeys.size());

        for (JourneyModels.JourneyDto j : journeys) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(getColor(android.R.color.white));
            card.setPadding(32, 24, 32, 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, 0, 0, 20);
            card.setLayoutParams(params);

            String origin = (j.originLabel != null && !j.originLabel.isEmpty())
                    ? j.originLabel
                    : String.format(Locale.US, "%.4f, %.4f", j.originLat, j.originLng);
            String dest = (j.destinationLabel != null && !j.destinationLabel.isEmpty())
                    ? j.destinationLabel
                    : String.format(Locale.US, "%.4f, %.4f", j.destinationLat, j.destinationLng);

            TextView tvRoute = new TextView(this);
            tvRoute.setText(origin + " \u2192 " + dest);
            tvRoute.setTextColor(getColor(R.color.navy_950));
            tvRoute.setTextSize(15);
            card.addView(tvRoute);

            TextView tvMeta = new TextView(this);
            tvMeta.setText("Status: " + (j.status != null ? j.status : "UNKNOWN")
                    + "\nDeviation Active: " + (j.deviationActive ? "YES (count: " + j.deviationCount + ")" : "No")
                    + "\nIncident Hold: " + (j.incidentHold ? "ACTIVE (retained beyond 24h)" : "None"));
            tvMeta.setTextColor(getColor(j.deviationActive || j.incidentHold
                    ? R.color.sos_red : R.color.text_secondary));
            tvMeta.setTextSize(13);
            card.addView(tvMeta);

            llContainer.addView(card);
        }
    }

    private void redirectToLogin() {
        tokenStore.clearTokens();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
