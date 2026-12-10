package com.saferoute.mobile;

import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.ApiErrorParser;
import com.saferoute.mobile.network.AuthModels;
import com.saferoute.mobile.network.ContactModels;
import com.saferoute.mobile.network.ContactsApi;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ContactsApiTest {

    private MockWebServer server;
    private InMemoryTokenStore store;
    private ContactsApi contactsApi;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        store = new InMemoryTokenStore();
        store.saveTokens("access-1", "refresh-1");

        String baseUrl = server.url("/api/v1/").toString();
        Retrofit refreshRetrofit = new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(new OkHttpClient())
                .addConverterFactory(GsonConverterFactory.create())
                .build();
        Retrofit authRetrofit = ApiClient.createAuthenticatedRetrofit(baseUrl, store, refreshRetrofit);
        contactsApi = authRetrofit.create(ContactsApi.class);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void crudOtpInviteRevokeAndPriorityReorder() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(201).setBody(
                "{\"success\":true,\"data\":{\"id\":\"c1\",\"fullName\":\"Mom\",\"priorityTier\":\"PRIMARY\",\"priorityOrder\":1,\"sosEligible\":false,\"liveLocationSharingEligible\":false}}"));
        Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> created = contactsApi.createContact(
                new ContactModels.CreateContactRequest(
                        "Mom", "PARENT", "+919876543210", null, "PRIMARY", true, false, true, "SMS"))
                .execute();
        assertEquals(201, created.code());
        assertEquals("Bearer access-1", server.takeRequest().getHeader("Authorization"));

        server.enqueue(new MockResponse().setResponseCode(200).setBody(
                "{\"success\":true,\"data\":{\"devMockOtpAdapter\":true,\"devOtp\":\"123456\"}}"));
        Response<AuthModels.ApiEnvelope<AuthModels.OtpDispatchData>> otpRes =
                contactsApi.sendVerificationOtp("c1").execute();
        assertTrue(otpRes.isSuccessful());
        assertEquals("123456", otpRes.body().data.devOtp);
        server.takeRequest();

        server.enqueue(new MockResponse().setResponseCode(200).setBody(
                "{\"success\":true,\"data\":{\"id\":\"c1\",\"verificationStatus\":\"VERIFIED\",\"sosEligible\":true,\"liveLocationSharingEligible\":false}}"));
        Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> verified =
                contactsApi.confirmVerificationOtp("c1", new ContactModels.ConfirmOtpRequest("123456")).execute();
        assertTrue(verified.body().data.sosEligible);
        assertFalse(verified.body().data.liveLocationSharingEligible);
        server.takeRequest();

        server.enqueue(new MockResponse().setResponseCode(200).setBody(
                "{\"success\":true,\"data\":{\"id\":\"c1\",\"consentStatus\":\"REVOKED\",\"liveLocationSharingEligible\":false}}"));
        Response<AuthModels.ApiEnvelope<ContactModels.EmergencyContact>> revoked =
                contactsApi.revokeConsent("c1").execute();
        assertEquals("REVOKED", revoked.body().data.consentStatus);
        server.takeRequest();

        server.enqueue(new MockResponse().setResponseCode(200).setBody(
                "{\"success\":true,\"data\":[{\"id\":\"c2\",\"priorityOrder\":1},{\"id\":\"c1\",\"priorityOrder\":2}]}"));
        Response<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> reordered =
                contactsApi.reorderPriorities(new ContactModels.ReorderPrioritiesRequest(Arrays.asList("c2", "c1"))).execute();
        assertEquals(2, reordered.body().data.size());
        server.takeRequest();
    }

    @Test
    public void publicInvitationResponseDoesNotSendAuthorizationHeaderAndParsesError() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(400)
                .setBody("{\"success\":false,\"message\":\"Invitation is invalid or has expired\"}"));

        Response<AuthModels.ApiEnvelope<Void>> res = contactsApi.respondToInvitation(
                new ContactModels.RespondInvitationRequest("bad-token", "ACCEPT")).execute();
        assertEquals(400, res.code());
        assertEquals("Invitation is invalid or has expired", ApiErrorParser.extractMessage(res, "Error"));
        assertNull(server.takeRequest().getHeader("Authorization"));
    }

    @Test
    public void expiredTokenTriggersRefreshBeforeListingContacts() throws Exception {
        store.saveTokens("expired-access", "refresh-1");
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("/api/v1/auth/refresh".equals(request.getPath())) {
                    return new MockResponse().setResponseCode(200)
                            .setBody("{\"success\":true,\"data\":{\"accessToken\":\"fresh-access\",\"refreshToken\":\"refresh-2\"}}");
                }
                if ("/api/v1/contacts".equals(request.getPath())) {
                    if ("Bearer fresh-access".equals(request.getHeader("Authorization"))) {
                        return new MockResponse().setResponseCode(200)
                                .setBody("{\"success\":true,\"data\":[]}");
                    }
                    return new MockResponse().setResponseCode(401);
                }
                return new MockResponse().setResponseCode(404);
            }
        });

        Response<AuthModels.ApiEnvelope<List<ContactModels.EmergencyContact>>> res =
                contactsApi.listContacts().execute();
        assertEquals(200, res.code());
        assertEquals("fresh-access", store.getAccessToken());
        assertEquals("refresh-2", store.getRefreshToken());
    }

    private static final class InMemoryTokenStore implements SecureTokenStore {
        private String access;
        private String refresh;

        @Override
        public void saveTokens(String accessToken, String refreshToken) {
            this.access = accessToken;
            this.refresh = refreshToken;
        }

        @Override
        public String getAccessToken() {
            return access;
        }

        @Override
        public String getRefreshToken() {
            return refresh;
        }

        @Override
        public void clearTokens() {
            this.access = null;
            this.refresh = null;
        }

        @Override
        public boolean hasSession() {
            return refresh != null && !refresh.isEmpty();
        }
    }
}
