package com.saferoute.mobile.auth;

public interface SecureTokenStore {
    void saveTokens(String accessToken, String refreshToken);
    String getAccessToken();
    String getRefreshToken();
    void clearTokens();
    boolean hasSession();
}
