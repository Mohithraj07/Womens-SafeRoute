package com.saferoute.users.service;

import com.saferoute.auth.entity.DeviceType;
import com.saferoute.auth.entity.RefreshToken;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.repository.RefreshTokenRepository;
import com.saferoute.auth.service.RefreshTokenService;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.users.dto.SessionDto;
import com.saferoute.users.dto.UpdateProfileRequest;
import com.saferoute.users.dto.UserProfileDto;
import com.saferoute.users.entity.User;
import com.saferoute.users.mapper.UserMapper;
import com.saferoute.users.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenService refreshTokenService;
    private final UserMapper userMapper;

    public UserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            RefreshTokenService refreshTokenService,
            UserMapper userMapper) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenService = refreshTokenService;
        this.userMapper = userMapper;
    }

    @Transactional(readOnly = true)
    public UserProfileDto getProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return userMapper.toProfileDto(user);
    }

    @Transactional
    public UserProfileDto updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setFullName(request.fullName().trim());
        user = userRepository.save(user);
        return userMapper.toProfileDto(user);
    }

    @Transactional(readOnly = true)
    public List<SessionDto> listActiveSessions(UUID userId, String currentRawRefreshToken) {
        return listActiveSessions(userId, null, currentRawRefreshToken);
    }

    @Transactional(readOnly = true)
    public List<SessionDto> listActiveSessions(UUID userId, UUID jwtSessionId, String currentRawRefreshToken) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UUID currentSessionId = resolveCurrentSessionId(userId, jwtSessionId, currentRawRefreshToken, now);

        List<RefreshToken> activeTokens = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(userId, now);

        return activeTokens.stream()
                .map(rt -> new SessionDto(
                        rt.getId(),
                        rt.getDevice() != null ? rt.getDevice().getDeviceName() : "Unknown Device",
                        rt.getDevice() != null ? rt.getDevice().getDeviceType() : DeviceType.UNKNOWN,
                        rt.getCreatedAt(),
                        rt.getLastUsedAt(),
                        rt.getExpiresAt(),
                        currentSessionId != null && currentSessionId.equals(rt.getId())
                ))
                .toList();
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId) {
        revokeSession(userId, sessionId, null, null);
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId, UUID jwtSessionId, String currentRawRefreshToken) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UUID currentSessionId = resolveCurrentSessionId(userId, jwtSessionId, currentRawRefreshToken, now);
        if (currentSessionId != null && currentSessionId.equals(sessionId)) {
            throw new AuthException(HttpStatus.BAD_REQUEST,
                    "Cannot revoke the current active session individually; use logout instead");
        }

        RefreshToken token = refreshTokenRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found"));
        if (token.getRevokedAt() == null) {
            token.setRevokedAt(now);
            refreshTokenRepository.save(token);
        }
    }

    @Transactional
    public void revokeOtherSessions(UUID userId, String currentRawRefreshToken) {
        revokeOtherSessions(userId, null, currentRawRefreshToken);
    }

    @Transactional
    public void revokeOtherSessions(UUID userId, UUID jwtSessionId, String currentRawRefreshToken) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UUID currentSessionId = resolveCurrentSessionId(userId, jwtSessionId, currentRawRefreshToken, now);
        if (currentSessionId == null) {
            refreshTokenRepository.revokeAllForUser(userId, now);
        } else {
            refreshTokenRepository.revokeOtherSessionsForUser(userId, currentSessionId, now);
        }
    }

    private UUID resolveCurrentSessionId(
            UUID userId, UUID jwtSessionId, String currentRawRefreshToken, OffsetDateTime now) {
        if (jwtSessionId != null) {
            var validated = refreshTokenRepository.findByIdAndUserId(jwtSessionId, userId)
                    .filter(rt -> rt.getRevokedAt() == null && rt.getExpiresAt().isAfter(now));
            if (validated.isPresent()) {
                return validated.get().getId();
            }
        }
        return refreshTokenService.resolveSessionId(currentRawRefreshToken);
    }
}
