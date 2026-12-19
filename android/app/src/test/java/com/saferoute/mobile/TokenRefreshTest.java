package com.saferoute.mobile;

import com.saferoute.mobile.auth.SecureTokenStore;
import com.saferoute.mobile.network.ApiClient;
import com.saferoute.mobile.network.AuthApi;
import com.saferoute.mobile.network.AuthModels;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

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

public class TokenRefreshTest {

    private MockWebServer server;
    private InMemoryTokenStore store;
    private AuthApi authApi;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        store = new InMemoryTokenStore();

        String baseUrl = server.url("/api/v1/").toString();
        Retrofit refreshRetrofit = new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(new OkHttpClient())
                .addConverterFactory(GsonConverterFactory.create())
                .build();

        Retrofit authRetrofit = ApiClient.createAuthenticatedRetrofit(baseUrl, store, refreshRetrofit);
        authApi = authRetrofit.create(AuthApi.class);
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void publicEndpointsDoNotReceiveAuthorizationHeader() throws Exception {
        store.saveTokens("access-1", "refresh-1");
        server.enqueue(new MockResponse().setResponseCode(200)
                .setBody("{\"success\":true,\"message\":\"ok\",\"data\":null}"));

        authApi.login(new AuthModels.LoginRequest("a@b.com", "Pass@123", "Pixel")).execute();

        RecordedRequest req = server.takeRequest();
        assertNull(req.getHeader("Authorization"));
    }

    @Test
    public void expiredAccessTokenTriggersSingleRefreshAcrossConcurrent401s() throws Exception {
        store.saveTokens("expired-access", "refresh-1");
        final AtomicInteger refreshCalls = new AtomicInteger(0);

        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath();
                if ("/api/v1/auth/refresh".equals(path)) {
                    refreshCalls.incrementAndGet();
                    return new MockResponse().setResponseCode(200)
                            .setBody("{\"success\":true,\"data\":{\"accessToken\":\"fresh-access\",\"refreshToken\":\"refresh-2\"}}");
                }
                if ("/api/v1/users/me".equals(path)) {
                    String auth = request.getHeader("Authorization");
                    if ("Bearer fresh-access".equals(auth)) {
                        return new MockResponse().setResponseCode(200)
                                .setBody("{\"success\":true,\"data\":{\"fullName\":\"Ananya\"}}");
                    }
                    return new MockResponse().setResponseCode(401);
                }
                return new MockResponse().setResponseCode(404);
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch latch = new CountDownLatch(2);
        final int[] codes = new int[2];

        for (int i = 0; i < 2; i++) {
            final int idx = i;
            pool.submit(() -> {
                try {
                    Response<AuthModels.ApiEnvelope<AuthModels.UserProfile>> res = authApi.getProfile().execute();
                    codes[idx] = res.code();
                } catch (Exception e) {
                    codes[idx] = -1;
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await();
        pool.shutdown();

        assertEquals(200, codes[0]);
        assertEquals(200, codes[1]);
        assertEquals(1, refreshCalls.get());
        assertEquals("fresh-access", store.getAccessToken());
        assertEquals("refresh-2", store.getRefreshToken());
    }

    @Test
    public void failedRefreshClearsTokens() throws Exception {
        store.saveTokens("expired-access", "revoked-refresh");

        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("/api/v1/auth/refresh".equals(request.getPath())) {
                    return new MockResponse().setResponseCode(401);
                }
                return new MockResponse().setResponseCode(401);
            }
        });

        Response<AuthModels.ApiEnvelope<AuthModels.UserProfile>> res = authApi.getProfile().execute();
        assertEquals(401, res.code());
        assertFalse(store.hasSession());
        assertNull(store.getAccessToken());
        assertNull(store.getRefreshToken());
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
