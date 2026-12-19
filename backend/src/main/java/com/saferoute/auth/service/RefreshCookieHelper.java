package com.saferoute.auth.service;

import com.saferoute.auth.exception.AuthException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

@Component
public class RefreshCookieHelper {

    public static final String REFRESH_COOKIE_NAME = "saferoute_refresh_token";
    public static final String XSRF_COOKIE_NAME = "XSRF-TOKEN";
    public static final String XSRF_HEADER_NAME = "X-XSRF-TOKEN";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final boolean cookieSecure;
    private final String sameSite;

    public RefreshCookieHelper(
            @Value("${saferoute.security.cookie-secure:false}") boolean cookieSecure,
            @Value("${saferoute.security.cookie-same-site:Lax}") String sameSite) {
        this.cookieSecure = cookieSecure;
        this.sameSite = sameSite;
    }

    public void setAuthCookies(HttpServletResponse response, String refreshToken, long maxAgeSeconds) {
        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path("/api/v1/auth")
                .maxAge(maxAgeSeconds)
                .build();

        byte[] csrfBytes = new byte[24];
        SECURE_RANDOM.nextBytes(csrfBytes);
        String csrfToken = Base64.getUrlEncoder().withoutPadding().encodeToString(csrfBytes);

        ResponseCookie xsrfCookie = ResponseCookie.from(XSRF_COOKIE_NAME, csrfToken)
                .httpOnly(false)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, xsrfCookie.toString());
    }

    public void clearAuthCookies(HttpServletResponse response) {
        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path("/api/v1/auth")
                .maxAge(0)
                .build();

        ResponseCookie xsrfCookie = ResponseCookie.from(XSRF_COOKIE_NAME, "")
                .httpOnly(false)
                .secure(cookieSecure)
                .sameSite(sameSite)
                .path("/")
                .maxAge(0)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, xsrfCookie.toString());
    }

    public String extractRefreshCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        return Arrays.stream(request.getCookies())
                .filter(c -> REFRESH_COOKIE_NAME.equals(c.getName()))
                .map(Cookie::getValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
    }

    public void verifyCsrfForCookieAuth(HttpServletRequest request) {
        String cookieCsrf = null;
        if (request.getCookies() != null) {
            cookieCsrf = Arrays.stream(request.getCookies())
                    .filter(c -> XSRF_COOKIE_NAME.equals(c.getName()))
                    .map(Cookie::getValue)
                    .findFirst()
                    .orElse(null);
        }
        String headerCsrf = request.getHeader(XSRF_HEADER_NAME);
        String requestedWith = request.getHeader("X-Requested-With");

        boolean validDoubleSubmit = cookieCsrf != null && !cookieCsrf.isBlank() && cookieCsrf.equals(headerCsrf);
        boolean validXhr = "XMLHttpRequest".equalsIgnoreCase(requestedWith);

        if (!validDoubleSubmit && !validXhr) {
            throw new AuthException(HttpStatus.FORBIDDEN, "CSRF validation failed for cookie authentication");
        }
    }
}
