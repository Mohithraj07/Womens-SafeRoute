package com.saferoute.auth.service;

import com.saferoute.auth.entity.ClientType;
import com.saferoute.auth.entity.DeviceType;
import com.saferoute.auth.entity.RefreshToken;
import com.saferoute.auth.entity.UserDevice;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.repository.RefreshTokenRepository;
import com.saferoute.auth.repository.UserDeviceRepository;
import com.saferoute.users.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserDeviceRepository userDeviceRepository;
    private final TokenHashService tokenHashService;
    private final long refreshExpirationSeconds;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            UserDeviceRepository userDeviceRepository,
            TokenHashService tokenHashService,
            @Value("${saferoute.jwt.refresh-expiration-seconds:604800}") long refreshExpirationSeconds) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userDeviceRepository = userDeviceRepository;
        this.tokenHashService = tokenHashService;
        this.refreshExpirationSeconds = refreshExpirationSeconds;
    }

    @Transactional
    public IssuedRefreshToken createSession(User user, ClientType clientType, String deviceName, String deviceIdentifier) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UserDevice device = resolveOrCreateDevice(user, clientType, deviceName, deviceIdentifier, now);

        String rawToken = generateOpaqueToken();
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setDevice(device);
        token.setTokenHash(tokenHashService.hash(rawToken));
        token.setTokenFamilyId(UUID.randomUUID());
        token.setExpiresAt(now.plusSeconds(refreshExpirationSeconds));
        token.setLastUsedAt(now);
        refreshTokenRepository.save(token);

        return new IssuedRefreshToken(rawToken, token);
    }

    @Transactional(noRollbackFor = AuthException.class)
    public IssuedRefreshToken rotateToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Refresh token is required");
        }

        String hash = tokenHashService.hash(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "Invalid refresh token"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (existing.getRevokedAt() != null || existing.getReplacedByTokenId() != null) {
            log.warn("Refresh token reuse detected for userId={} familyId={}; revoking token family",
                    existing.getUser().getId(), existing.getTokenFamilyId());
            refreshTokenRepository.revokeFamily(existing.getTokenFamilyId(), now);
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Session invalidated due to token reuse");
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Refresh token expired");
        }

        String newRawToken = generateOpaqueToken();
        RefreshToken replacement = new RefreshToken();
        replacement.setUser(existing.getUser());
        replacement.setDevice(existing.getDevice());
        replacement.setTokenHash(tokenHashService.hash(newRawToken));
        replacement.setTokenFamilyId(existing.getTokenFamilyId());
        replacement.setExpiresAt(now.plusSeconds(refreshExpirationSeconds));
        replacement.setLastUsedAt(now);
        replacement = refreshTokenRepository.save(replacement);

        existing.setRevokedAt(now);
        existing.setLastUsedAt(now);
        existing.setReplacedByTokenId(replacement.getId());
        refreshTokenRepository.save(existing);

        if (existing.getDevice() != null) {
            existing.getDevice().setLastSeenAt(now);
            userDeviceRepository.save(existing.getDevice());
        }

        return new IssuedRefreshToken(newRawToken, replacement);
    }

    @Transactional
    public void revokeByRawToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String hash = tokenHashService.hash(rawRefreshToken);
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(OffsetDateTime.now(ZoneOffset.UTC));
                refreshTokenRepository.save(token);
            }
        });
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        refreshTokenRepository.revokeAllForUser(userId, OffsetDateTime.now(ZoneOffset.UTC));
    }

    public UUID resolveSessionId(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return null;
        }
        String hash = tokenHashService.hash(rawRefreshToken);
        return refreshTokenRepository.findByTokenHash(hash)
                .map(RefreshToken::getId)
                .orElse(null);
    }

    public long getRefreshExpirationSeconds() {
        return refreshExpirationSeconds;
    }

    private UserDevice resolveOrCreateDevice(
            User user, ClientType clientType, String deviceName, String deviceIdentifier, OffsetDateTime now) {
        DeviceType deviceType = clientType == ClientType.MOBILE ? DeviceType.ANDROID : DeviceType.WEB;
        String safeName = (deviceName != null && !deviceName.isBlank())
                ? deviceName.trim().substring(0, Math.min(deviceName.trim().length(), 120))
                : (deviceType == DeviceType.ANDROID ? "Android Device" : "Web Browser");

        String identifierHash = (deviceIdentifier != null && !deviceIdentifier.isBlank())
                ? tokenHashService.hash(deviceIdentifier.trim())
                : null;

        if (identifierHash != null) {
            var existingDevice = userDeviceRepository
                    .findByUserIdAndDeviceIdentifierHashAndRevokedAtIsNull(user.getId(), identifierHash);
            if (existingDevice.isPresent()) {
                UserDevice dev = existingDevice.get();
                dev.setDeviceName(safeName);
                dev.setLastSeenAt(now);
                return userDeviceRepository.save(dev);
            }
        }

        UserDevice device = new UserDevice();
        device.setUser(user);
        device.setDeviceName(safeName);
        device.setDeviceType(deviceType);
        device.setDeviceIdentifierHash(identifierHash);
        device.setLastSeenAt(now);
        return userDeviceRepository.save(device);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record IssuedRefreshToken(String rawToken, RefreshToken entity) {
    }
}
