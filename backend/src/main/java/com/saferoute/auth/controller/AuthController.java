package com.saferoute.auth.controller;

import com.saferoute.auth.dto.AuthResponse;
import com.saferoute.auth.dto.ChangePasswordRequest;
import com.saferoute.auth.dto.ForgotPasswordRequest;
import com.saferoute.auth.dto.LoginRequest;
import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.auth.dto.RefreshRequest;
import com.saferoute.auth.dto.RegisterRequest;
import com.saferoute.auth.dto.RegisterResponse;
import com.saferoute.auth.dto.ResendOtpRequest;
import com.saferoute.auth.dto.ResetPasswordRequest;
import com.saferoute.auth.dto.VerifyOtpRequest;
import com.saferoute.auth.entity.ClientType;
import com.saferoute.auth.service.AuthService;
import com.saferoute.auth.service.RefreshCookieHelper;
import com.saferoute.auth.service.RefreshTokenService;
import com.saferoute.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Registration, OTP verification, login, JWT & refresh token rotation, and password management")
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshCookieHelper cookieHelper;

    public AuthController(
            AuthService authService,
            RefreshTokenService refreshTokenService,
            RefreshCookieHelper cookieHelper) {
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
        this.cookieHelper = cookieHelper;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account", description = "Creates a PENDING_VERIFICATION user with USER role and dispatches a verification OTP")
    public ResponseEntity<ApiResponse<RegisterResponse>> register(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse result = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Registration successful. Please verify your OTP.", result));
    }

    @PostMapping("/verify-otp")
    @Operation(summary = "Verify OTP", description = "Verifies a single-use OTP for registration or password reset")
    public ResponseEntity<ApiResponse<Void>> verifyOtp(@Valid @RequestBody VerifyOtpRequest request) {
        authService.verifyOtp(request);
        return ResponseEntity.ok(ApiResponse.ok("Verification successful", null));
    }

    @PostMapping("/resend-otp")
    @Operation(summary = "Resend OTP", description = "Resends verification OTP respecting cooldown and rate limits")
    public ResponseEntity<ApiResponse<OtpDispatchResultDto>> resendOtp(@Valid @RequestBody ResendOtpRequest request) {
        OtpDispatchResultDto result = authService.resendOtp(request);
        return ResponseEntity.ok(ApiResponse.ok("If the account exists, a verification code has been dispatched", result));
    }

    @PostMapping("/login")
    @Operation(summary = "Login with email or mobile number", description = "Issues short-lived JWT access token and HttpOnly refresh cookie (WEB) or refresh token in body (MOBILE)")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(request);
        if (result.clientType() == ClientType.WEB) {
            cookieHelper.setAuthCookies(response, result.rawRefreshToken(),
                    refreshTokenService.getRefreshExpirationSeconds());
        }
        return ResponseEntity.ok(ApiResponse.ok("Login successful", result.response()));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token", description = "Rotates refresh token, detects reuse, and issues a new JWT access token")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            @RequestBody(required = false) RefreshRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        String cookieToken = cookieHelper.extractRefreshCookie(request);
        String rawToken;
        ClientType clientType;

        if (cookieToken != null) {
            cookieHelper.verifyCsrfForCookieAuth(request);
            rawToken = cookieToken;
            clientType = (body != null && body.clientType() != null) ? body.clientType() : ClientType.WEB;
        } else {
            rawToken = body != null ? body.refreshToken() : null;
            clientType = (body != null && body.clientType() != null) ? body.clientType() : ClientType.MOBILE;
        }

        AuthService.LoginResult result = authService.refresh(rawToken, clientType);
        if (result.clientType() == ClientType.WEB) {
            cookieHelper.setAuthCookies(response, result.rawRefreshToken(),
                    refreshTokenService.getRefreshExpirationSeconds());
        }
        return ResponseEntity.ok(ApiResponse.ok("Token refreshed", result.response()));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout current session", description = "Revokes the current refresh token and clears auth cookies")
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestBody(required = false) RefreshRequest body,
            HttpServletRequest request,
            HttpServletResponse response) {
        String cookieToken = cookieHelper.extractRefreshCookie(request);
        if (cookieToken != null) {
            cookieHelper.verifyCsrfForCookieAuth(request);
            authService.logout(cookieToken);
        } else if (body != null && body.refreshToken() != null) {
            authService.logout(body.refreshToken());
        }
        cookieHelper.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.ok("Logged out", null));
    }

    @PostMapping("/logout-all")
    @Operation(summary = "Logout all sessions", description = "Revokes all active refresh tokens for the authenticated user")
    public ResponseEntity<ApiResponse<Void>> logoutAll(
            @AuthenticationPrincipal UUID userId,
            HttpServletResponse response) {
        authService.logoutAll(userId);
        cookieHelper.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.ok("All sessions logged out", null));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request password reset OTP", description = "Dispatches a PASSWORD_RESET OTP without disclosing account existence")
    public ResponseEntity<ApiResponse<OtpDispatchResultDto>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        OtpDispatchResultDto result = authService.forgotPassword(request);
        return ResponseEntity.ok(ApiResponse.ok(
                "If an active account matches that identifier, a reset code has been dispatched", result));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password with OTP", description = "Verifies PASSWORD_RESET OTP, updates password, and revokes all existing sessions")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.ok("Password has been reset", null));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change password", description = "Verifies current password, updates password, and revokes existing sessions")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {
        authService.changePassword(userId, request);
        cookieHelper.clearAuthCookies(response);
        return ResponseEntity.ok(ApiResponse.ok("Password changed successfully", null));
    }
}
