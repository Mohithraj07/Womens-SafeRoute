package com.saferoute.mobile.network;

import android.content.Context;

import com.saferoute.mobile.BuildConfig;
import com.saferoute.mobile.auth.EncryptedTokenStore;
import com.saferoute.mobile.auth.SecureTokenStore;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public final class ApiClient {

    private static Retrofit publicRetrofit;
    private static Retrofit authenticatedRetrofit;
    private static volatile SecureTokenStore tokenStore;

    private ApiClient() {
    }

    public static synchronized Retrofit getClient() {
        if (publicRetrofit == null) {
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .writeTimeout(15, TimeUnit.SECONDS)
                    .build();

            publicRetrofit = new Retrofit.Builder()
                    .baseUrl(BuildConfig.API_BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return publicRetrofit;
    }

    public static synchronized Retrofit getClient(Context context) {
        if (context == null) {
            return getClient();
        }
        if (tokenStore == null) {
            tokenStore = new EncryptedTokenStore(context.getApplicationContext());
        }
        if (authenticatedRetrofit == null) {
            authenticatedRetrofit = createAuthenticatedRetrofit(BuildConfig.API_BASE_URL, tokenStore, getClient());
        }
        return authenticatedRetrofit;
    }

    public static Retrofit createAuthenticatedRetrofit(String baseUrl, SecureTokenStore store, Retrofit refreshClient) {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(chain -> {
                    Request original = chain.request();
                    String path = original.url().encodedPath();
                    if (isPublicAuthPath(path)) {
                        return chain.proceed(original);
                    }
                    String accessToken = store.getAccessToken();
                    if (accessToken != null && !accessToken.isEmpty()) {
                        Request authorized = original.newBuilder()
                                .header("Authorization", "Bearer " + accessToken)
                                .build();
                        return chain.proceed(authorized);
                    }
                    return chain.proceed(original);
                })
                .authenticator(new TokenRefreshAuthenticator(store, refreshClient))
                .build();

        return new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build();
    }

    private static boolean isPublicAuthPath(String path) {
        return path.endsWith("/auth/login")
                || path.endsWith("/auth/register")
                || path.endsWith("/auth/refresh")
                || path.endsWith("/auth/verify-otp")
                || path.endsWith("/auth/resend-otp")
                || path.endsWith("/auth/forgot-password")
                || path.endsWith("/auth/reset-password")
                || path.endsWith("/contacts/invitations/respond");
    }

    private static final class TokenRefreshAuthenticator implements Authenticator {
        private final SecureTokenStore store;
        private final AuthApi refreshApi;

        TokenRefreshAuthenticator(SecureTokenStore store, Retrofit refreshRetrofit) {
            this.store = store;
            this.refreshApi = refreshRetrofit.create(AuthApi.class);
        }

        @Override
        public Request authenticate(Route route, Response response) throws IOException {
            if (responseCount(response) >= 2) {
                return null;
            }
            String path = response.request().url().encodedPath();
            if (isPublicAuthPath(path)) {
                return null;
            }

            synchronized (TokenRefreshAuthenticator.class) {
                String currentRefresh = store.getRefreshToken();
                if (currentRefresh == null || currentRefresh.isEmpty()) {
                    return null;
                }

                String latestAccess = store.getAccessToken();
                String failedHeader = response.request().header("Authorization");
                if (latestAccess != null && failedHeader != null
                        && !failedHeader.equals("Bearer " + latestAccess)) {
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + latestAccess)
                            .build();
                }

                retrofit2.Response<AuthModels.ApiEnvelope<AuthModels.AuthData>> refreshResponse =
                        refreshApi.refresh(new AuthModels.RefreshRequest(currentRefresh)).execute();

                if (refreshResponse.isSuccessful()
                        && refreshResponse.body() != null
                        && refreshResponse.body().data != null
                        && refreshResponse.body().data.accessToken != null) {
                    AuthModels.AuthData data = refreshResponse.body().data;
                    String nextRefresh = (data.refreshToken != null && !data.refreshToken.isEmpty())
                            ? data.refreshToken
                            : currentRefresh;
                    store.saveTokens(data.accessToken, nextRefresh);
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + data.accessToken)
                            .build();
                }

                if (refreshResponse.code() == 401 || refreshResponse.code() == 403) {
                    store.clearTokens();
                }
                return null;
            }
        }

        private int responseCount(Response response) {
            int count = 1;
            Response prior = response.priorResponse();
            while (prior != null) {
                count++;
                prior = prior.priorResponse();
            }
            return count;
        }
    }
}

