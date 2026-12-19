package com.saferoute.auth;

import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.auth.entity.OtpVerification;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.repository.OtpVerificationRepository;
import com.saferoute.auth.service.DevMockOtpProvider;
import com.saferoute.auth.service.OtpService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.TokenHashService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    @Mock
    private OtpVerificationRepository otpRepository;

    private TokenHashService tokenHashService;
    private OtpService otpService;

    @BeforeEach
    void setUp() {
        tokenHashService = new TokenHashService("test-pepper-at-least-32-bytes-long!");
        otpService = new OtpService(
                otpRepository,
                tokenHashService,
                new DevMockOtpProvider(),
                new RateLimitService(null, "development"),
                300,
                3,
                60,
                true,
                "development"
        );
    }

    @Test
    void issuesAndVerifiesOtpSuccessfully() {
        when(otpRepository.findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                "+919876543210", OtpPurpose.REGISTRATION)).thenReturn(Optional.empty());
        when(otpRepository.save(any(OtpVerification.class))).thenAnswer(inv -> inv.getArgument(0));

        OtpDispatchResultDto issued = otpService.issueOtp(null, "+919876543210", OtpPurpose.REGISTRATION, false);
        assertTrue(issued.devMockOtpAdapter());
        assertNotNull(issued.devOtp());

        ArgumentCaptor<OtpVerification> captor = ArgumentCaptor.forClass(OtpVerification.class);
        verify(otpRepository).save(captor.capture());
        OtpVerification saved = captor.getValue();

        when(otpRepository.findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                "+919876543210", OtpPurpose.REGISTRATION)).thenReturn(Optional.of(saved));

        OtpVerification verified = otpService.verifyAndConsumeOtp(
                "+919876543210", OtpPurpose.REGISTRATION, issued.devOtp());
        assertNotNull(verified.getConsumedAt());
    }

    @Test
    void rejectsExpiredOtp() {
        OtpVerification expired = new OtpVerification();
        expired.setDestination("+919876543210");
        expired.setPurpose(OtpPurpose.REGISTRATION);
        expired.setOtpHash(tokenHashService.hash("123456"));
        expired.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(10));
        expired.setResendAvailableAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(10));

        when(otpRepository.findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                "+919876543210", OtpPurpose.REGISTRATION)).thenReturn(Optional.of(expired));
        when(otpRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThrows(AuthException.class, () ->
                otpService.verifyAndConsumeOtp("+919876543210", OtpPurpose.REGISTRATION, "123456"));
    }

    @Test
    void enforcesMaxAttemptsLimit() {
        OtpVerification otp = new OtpVerification();
        otp.setDestination("+919876543210");
        otp.setPurpose(OtpPurpose.REGISTRATION);
        otp.setOtpHash(tokenHashService.hash("654321"));
        otp.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5));
        otp.setResendAvailableAt(OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(60));
        otp.setAttempts(3);

        when(otpRepository.findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                "+919876543210", OtpPurpose.REGISTRATION)).thenReturn(Optional.of(otp));
        when(otpRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AuthException ex = assertThrows(AuthException.class, () ->
                otpService.verifyAndConsumeOtp("+919876543210", OtpPurpose.REGISTRATION, "654321"));
        assertEquals(429, ex.getStatus().value());
    }
}
