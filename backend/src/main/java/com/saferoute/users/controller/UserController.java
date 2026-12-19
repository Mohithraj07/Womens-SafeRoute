package com.saferoute.users.controller;

import com.saferoute.auth.service.JwtAuthenticationDetails;
import com.saferoute.auth.service.RefreshCookieHelper;
import com.saferoute.common.dto.ApiResponse;
import com.saferoute.users.dto.SessionDto;
import com.saferoute.users.dto.UpdateProfileRequest;
import com.saferoute.users.dto.UserProfileDto;
import com.saferoute.users.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users & Sessions", description = "Authenticated user profile and session management")
public class UserController {

    private final UserService userService;
    private final RefreshCookieHelper cookieHelper;

    public UserController(UserService userService, RefreshCookieHelper cookieHelper) {
        this.userService = userService;
        this.cookieHelper = cookieHelper;
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Get current user profile")
    public ResponseEntity<ApiResponse<UserProfileDto>> getMyProfile(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.ok("Profile fetched", userService.getProfile(userId)));
    }

    @PatchMapping("/me")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Update current user profile", description = "Updates permitted profile fields (fullName only)")
    public ResponseEntity<ApiResponse<UserProfileDto>> updateMyProfile(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Profile updated", userService.updateProfile(userId, request)));
    }

    @GetMapping("/me/sessions")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "List active sessions for current user")
    public ResponseEntity<ApiResponse<List<SessionDto>>> listSessions(
            @AuthenticationPrincipal UUID userId,
            Authentication authentication,
            HttpServletRequest request) {
        String currentToken = resolveCurrentRefreshToken(request);
        UUID jwtSessionId = extractJwtSessionId(authentication);
        return ResponseEntity.ok(ApiResponse.ok(
                "Active sessions fetched", userService.listActiveSessions(userId, jwtSessionId, currentToken)));
    }

    @DeleteMapping("/me/sessions/{sessionId}")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Revoke a specific session owned by the current user")
    public ResponseEntity<ApiResponse<Void>> revokeSession(
            @AuthenticationPrincipal UUID userId,
            Authentication authentication,
            @PathVariable UUID sessionId,
            HttpServletRequest request) {
        String currentToken = resolveCurrentRefreshToken(request);
        UUID jwtSessionId = extractJwtSessionId(authentication);
        userService.revokeSession(userId, sessionId, jwtSessionId, currentToken);
        return ResponseEntity.ok(ApiResponse.ok("Session revoked", null));
    }

    @DeleteMapping("/me/sessions/others")
    @PreAuthorize("hasAnyRole('USER','MODERATOR','ADMIN')")
    @Operation(summary = "Revoke all other active sessions")
    public ResponseEntity<ApiResponse<Void>> revokeOtherSessions(
            @AuthenticationPrincipal UUID userId,
            Authentication authentication,
            HttpServletRequest request) {
        String currentToken = resolveCurrentRefreshToken(request);
        UUID jwtSessionId = extractJwtSessionId(authentication);
        userService.revokeOtherSessions(userId, jwtSessionId, currentToken);
        return ResponseEntity.ok(ApiResponse.ok("Other sessions revoked", null));
    }

    private UUID extractJwtSessionId(Authentication authentication) {
        if (authentication != null && authentication.getDetails() instanceof JwtAuthenticationDetails details) {
            return details.sessionId();
        }
        return null;
    }

    private String resolveCurrentRefreshToken(HttpServletRequest request) {
        String cookieToken = cookieHelper.extractRefreshCookie(request);
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken;
        }
        String headerToken = request.getHeader("X-Refresh-Token");
        return (headerToken != null && !headerToken.isBlank()) ? headerToken.trim() : null;
    }
}
