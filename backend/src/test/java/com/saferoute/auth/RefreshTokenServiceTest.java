package com.saferoute.auth;

import com.saferoute.auth.entity.RefreshToken;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.repository.RefreshTokenRepository;
import com.saferoute.auth.repository.UserDeviceRepository;
import com.saferoute.auth.service.RefreshTokenService;
import com.saferoute.auth.service.TokenHashService;
import com.saferoute.users.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private UserDeviceRepository userDeviceRepository;

    private TokenHashService tokenHashService;
    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        tokenHashService = new TokenHashService("test-pepper-at-least-32-bytes-long!");
        refreshTokenService = new RefreshTokenService(
                refreshTokenRepository, userDeviceRepository, tokenHashService, 604800);
    }

    @Test
    void rotatesValidTokenAndPreservesFamily() {
        User user = new User();
        user.setId(UUID.randomUUID());

        UUID familyId = UUID.randomUUID();
        RefreshToken existing = new RefreshToken();
        existing.setId(UUID.randomUUID());
        existing.setUser(user);
        existing.setTokenFamilyId(familyId);
        existing.setTokenHash(tokenHashService.hash("raw-token-1"));
        existing.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusDays(7));

        when(refreshTokenRepository.findByTokenHash(tokenHashService.hash("raw-token-1")))
                .thenReturn(Optional.of(existing));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> {
            RefreshToken rt = inv.getArgument(0);
            if (rt.getId() == null) rt.setId(UUID.randomUUID());
            return rt;
        });

        RefreshTokenService.IssuedRefreshToken rotated = refreshTokenService.rotateToken("raw-token-1");
        assertNotEquals("raw-token-1", rotated.rawToken());
        assertEquals(familyId, rotated.entity().getTokenFamilyId());
    }

    @Test
    void revokesEntireFamilyWhenRevokedTokenIsReused() {
        User user = new User();
        user.setId(UUID.randomUUID());
        UUID familyId = UUID.randomUUID();

        RefreshToken reused = new RefreshToken();
        reused.setId(UUID.randomUUID());
        reused.setUser(user);
        reused.setTokenFamilyId(familyId);
        reused.setTokenHash(tokenHashService.hash("stolen-token"));
        reused.setRevokedAt(OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(2));
        reused.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusDays(7));

        when(refreshTokenRepository.findByTokenHash(tokenHashService.hash("stolen-token")))
                .thenReturn(Optional.of(reused));

        assertThrows(AuthException.class, () -> refreshTokenService.rotateToken("stolen-token"));
        verify(refreshTokenRepository).revokeFamily(eq(familyId), any(OffsetDateTime.class));
    }
}
