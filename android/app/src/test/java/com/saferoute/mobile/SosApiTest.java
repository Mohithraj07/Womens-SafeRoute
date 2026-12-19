package com.saferoute.mobile;

import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.JourneyApi;
import com.saferoute.mobile.network.JourneyModels;
import com.saferoute.mobile.network.SosApi;
import com.saferoute.mobile.network.SosModels;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SosApiTest {

    private MockWebServer server;
    private SosApi sosApi;
    private JourneyApi journeyApi;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(GsonConverterFactory.create())
                .build();
        sosApi = retrofit.create(SosApi.class);
        journeyApi = retrofit.create(JourneyApi.class);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void activateCancelRetryAndHistoryRoundTrip() throws Exception {
        String activateBody = """
                {
                  "success": true,
                  "message": "SOS activated",
                  "data": {
                    "id": "sos-1",
                    "status": "ACTIVE",
                    "triggerSource": "MANUAL_APP",
                    "latitude": 12.9716,
                    "longitude": 77.5946,
                    "accuracyMeters": 12.0,
                    "note": "Need help",
                    "activatedAt": "2026-12-18T10:00:00Z",
                    "deliveries": [
                      {
                        "id": "del-1",
                        "contactName": "Mom",
                        "channel": "SMS",
                        "destinationMasked": "+91******3210",
                        "status": "MOCK_SENT",
                        "retryCount": 0
                      },
                      {
                        "id": "del-2",
                        "contactName": "Sister",
                        "channel": "PUSH",
                        "destinationMasked": "device-1",
                        "status": "FAILED",
                        "retryCount": 1,
                        "sanitizedErrorCode": "PUSH_UNAVAILABLE"
                      }
                    ]
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(201).setBody(activateBody));

        Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> activated = sosApi.activateSos(
                new SosModels.ActivateSosRequest(null, "MANUAL_APP", 12.9716, 77.5946, 12.0, "Need help")
        ).execute();

        assertTrue(activated.isSuccessful());
        assertNotNull(activated.body());
        assertEquals("ACTIVE", activated.body().data.status);
        assertEquals(2, activated.body().data.deliveries.size());
        assertEquals("MOCK_SENT", activated.body().data.deliveries.get(0).status);
        assertEquals("FAILED", activated.body().data.deliveries.get(1).status);
        assertEquals("PUSH_UNAVAILABLE", activated.body().data.deliveries.get(1).sanitizedErrorCode);

        String retryBody = """
                {
                  "success": true,
                  "data": {
                    "id": "sos-1",
                    "status": "ACTIVE",
                    "deliveries": [
                      { "id": "del-2", "contactName": "Sister", "status": "SENT", "retryCount": 2 }
                    ]
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(retryBody));
        Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> retried =
                sosApi.retryFailedDeliveries("sos-1").execute();
        assertTrue(retried.isSuccessful());
        assertEquals("SENT", retried.body().data.deliveries.get(0).status);

        String cancelBody = """
                {
                  "success": true,
                  "data": {
                    "id": "sos-1",
                    "status": "CANCELLED",
                    "cancelReason": "Safe now"
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(cancelBody));
        Response<AuthModels.ApiEnvelope<SosModels.SosEventDto>> cancelled =
                sosApi.cancelSos("sos-1", new SosModels.CancelSosRequest("Safe now")).execute();
        assertTrue(cancelled.isSuccessful());
        assertEquals("CANCELLED", cancelled.body().data.status);
        assertEquals("Safe now", cancelled.body().data.cancelReason);

        String historyBody = """
                {
                  "success": true,
                  "data": [
                    {
                      "id": "sos-1",
                      "status": "CANCELLED",
                      "latitude": null,
                      "longitude": null
                    }
                  ]
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(historyBody));
        Response<AuthModels.ApiEnvelope<List<SosModels.SosEventDto>>> history =
                sosApi.getSosHistory().execute();
        assertTrue(history.isSuccessful());
        assertEquals(1, history.body().data.size());
        assertNull(history.body().data.get(0).latitude);
    }

    @Test
    public void emergencyResourcesAndJourneyHistoryDeserialize() throws Exception {
        String resourcesBody = """
                {
                  "success": true,
                  "data": {
                    "country": "IN",
                    "autoDispatchSupported": false,
                    "disclaimer": "No automatic dispatch to police or emergency services.",
                    "resources": [
                      { "number": "112", "name": "National Emergency Number", "description": "All-in-one", "available24x7": true },
                      { "number": "181", "name": "Women Helpline", "description": "24x7 support", "available24x7": true }
                    ]
                  }
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(resourcesBody));
        Response<AuthModels.ApiEnvelope<SosModels.EmergencyResourcesResponse>> res =
                sosApi.getEmergencyResources().execute();
        assertTrue(res.isSuccessful());
        assertFalse(res.body().data.autoDispatchSupported);
        assertEquals(2, res.body().data.resources.size());
        assertEquals("112", res.body().data.resources.get(0).number);
        assertEquals("National Emergency Number", res.body().data.resources.get(0).displayLabel());

        String journeysBody = """
                {
                  "success": true,
                  "data": [
                    {
                      "id": "j-10",
                      "status": "ACTIVE",
                      "originLabel": "Indiranagar",
                      "destinationLabel": "MG Road",
                      "deviationActive": true,
                      "incidentHold": true
                    }
                  ]
                }
                """;
        server.enqueue(new MockResponse().setResponseCode(200).setBody(journeysBody));
        Response<AuthModels.ApiEnvelope<List<JourneyModels.JourneyDto>>> journeys =
                journeyApi.listJourneys().execute();
        assertTrue(journeys.isSuccessful());
        assertEquals(1, journeys.body().data.size());
        assertEquals("Indiranagar", journeys.body().data.get(0).originLabel);
        assertTrue(journeys.body().data.get(0).deviationActive);
        assertTrue(journeys.body().data.get(0).incidentHold);
    }
}
