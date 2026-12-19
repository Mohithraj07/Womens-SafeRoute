package com.saferoute.mobile;

import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.JourneyApi;
import com.saferoute.mobile.network.JourneyModels;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class JourneyIntegrationTest {

    private MockWebServer server;
    private JourneyApi api;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(GsonConverterFactory.create())
                .build();
        api = retrofit.create(JourneyApi.class);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void planJourneyDeserializesRoutesAndScores() throws Exception {
        String body = """
                {
                  "success": true,
                  "message": "Journey planned",
                  "data": {
                    "journey": { "id": "j-1", "status": "PLANNED", "selectedRouteId": "r-1" },
                    "routes": [
                      {
                        "id": "r-1",
                        "providerName": "dev-mock",
                        "distanceMeters": 1200.0,
                        "durationSeconds": 800.0,
                        "rawSafetyScore": 50.0,
                        "balancedScore": 77.5,
                        "confidenceScore": 0.0,
                        "selected": true
                      }
                    ]
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(201).setBody(body));

        Response<AuthModels.ApiEnvelope<JourneyModels.JourneyDetailDto>> res = api.planJourney(
                new JourneyModels.PlanJourneyRequest(12.9716, 77.5946, "A", 12.9780, 77.6050, "B", "foot")
        ).execute();

        assertTrue(res.isSuccessful());
        assertNotNull(res.body());
        assertEquals("j-1", res.body().data.journey.id);
        assertEquals(77.5, res.body().data.routes.get(0).balancedScore, 0.01);
        assertEquals(50.0, res.body().data.routes.get(0).rawSafetyScore, 0.01);
    }

    @Test
    public void ingestLocationDeserializesDeviationEvaluation() throws Exception {
        String body = """
                {
                  "success": true,
                  "message": "Location updated",
                  "data": {
                    "deviationEvaluation": {
                      "qualifyingReading": true,
                      "distanceFromRouteMeters": 84.5,
                      "updatedDeviationCount": 3,
                      "deviationTriggered": true,
                      "resolvedReturnedToRoute": false
                    }
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(body));

        Response<AuthModels.ApiEnvelope<JourneyModels.LocationIngestResultDto>> res = api.ingestLocation(
                "j-1", new JourneyModels.IngestLocationRequest(12.9726, 77.5996, 10.0, 1.2)
        ).execute();

        assertTrue(res.isSuccessful());
        assertTrue(res.body().data.deviationEvaluation.deviationTriggered);
        assertEquals(3, res.body().data.deviationEvaluation.updatedDeviationCount);
    }

    @Test
    public void safetyConfidenceMessagesDistinguishUnavailableLowAndSupported() {
        String zero = com.saferoute.mobile.ui.SafetyConfidenceHelper.describeConfidence(0.0);
        assertTrue(zero.contains("Safety information unavailable"));
        String low = com.saferoute.mobile.ui.SafetyConfidenceHelper.describeConfidence(0.25);
        assertTrue(low.contains("limited coverage"));
        String supported = com.saferoute.mobile.ui.SafetyConfidenceHelper.describeConfidence(0.90);
        assertTrue(supported.contains("comparative estimate only"));
    }
}
