package com.saferoute.notifications.service;

import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.exception.RateLimitExceededException;
import com.saferoute.contacts.entity.EmergencyContact;
import com.saferoute.contacts.repository.EmergencyContactRepository;
import com.saferoute.location.entity.LocationShare;
import com.saferoute.location.entity.LocationShareActivationToken;
import com.saferoute.location.entity.RecipientAccessSession;
import com.saferoute.location.repository.LocationShareActivationTokenRepository;
import com.saferoute.location.repository.LocationShareRepository;
import com.saferoute.location.repository.RecipientAccessSessionRepository;
import com.saferoute.notifications.entity.NotificationOutbox;
import com.saferoute.notifications.repository.NotificationOutboxRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Crash-safe, Tx0-Tx3 OTP outbox & verification service for emergency recipients.
 */
@Service
public class RecipientOtpOutboxService {

    public static final int OTP_EXPIRY_SECONDS = 300;
    public static final int OTP_MAX_ATTEMPTS = 5;
    public static final int OTP_RESEND_COOLDOWN_SECONDS = 60;
    public static final int OTP_MAX_RESENDS = 3;
    public static final int MAX_OUTBOX_RETRIES = 3;

    private final LocationShareActivationTokenRepository tokenRepository;
    private final LocationShareRepository shareRepository;
    private final EmergencyContactRepository contactRepository;
    private final RecipientAccessSessionRepository sessionRepository;
    private final NotificationOutboxRepository outboxRepository;
    private final OtpCryptoService cryptoService;
    private final SmsGatewayAdapter smsGateway;
    private final TransactionTemplate txTemplate;
    private final boolean devExposeOtp;
    private final long sessionMaxSeconds;
    private final String appEnvironment;

    public RecipientOtpOutboxService(
            LocationShareActivationTokenRepository tokenRepository,
            LocationShareRepository shareRepository,
            EmergencyContactRepository contactRepository,
            RecipientAccessSessionRepository sessionRepository,
            NotificationOutboxRepository outboxRepository,
            OtpCryptoService cryptoService,
            SmsGatewayAdapter smsGateway,
            PlatformTransactionManager txManager,
            boolean devExposeOtp,
            long sessionMaxSeconds) {
        this(tokenRepository, shareRepository, contactRepository, sessionRepository,
                outboxRepository, cryptoService, smsGateway, txManager,
                devExposeOtp, sessionMaxSeconds, "development");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RecipientOtpOutboxService(
            LocationShareActivationTokenRepository tokenRepository,
            LocationShareRepository shareRepository,
            EmergencyContactRepository contactRepository,
            RecipientAccessSessionRepository sessionRepository,
            NotificationOutboxRepository outboxRepository,
            OtpCryptoService cryptoService,
            SmsGatewayAdapter smsGateway,
            PlatformTransactionManager txManager,
            @Value("${saferoute.otp.dev-expose-in-response:false}") boolean devExposeOtp,
            @Value("${saferoute.recipient.session-max-seconds:14400}") long sessionMaxSeconds,
            @Value("${saferoute.environment:development}") String appEnvironment) {
        this.tokenRepository = tokenRepository;
        this.shareRepository = shareRepository;
        this.contactRepository = contactRepository;
        this.sessionRepository = sessionRepository;
        this.outboxRepository = outboxRepository;
        this.cryptoService = cryptoService;
        this.smsGateway = smsGateway;
        this.txTemplate = new TransactionTemplate(txManager);
        this.devExposeOtp = devExposeOtp;
        this.sessionMaxSeconds = sessionMaxSeconds;
        this.appEnvironment = appEnvironment;
    }

    public record ChallengeResult(UUID challengeId, OffsetDateTime otpExpiresAt, String devOtp) {}

    public record ActivationResult(
            RecipientAccessSession session,
            LocationShare share,
            EmergencyContact contact
    ) {}

    /**
     * Tx 0: Create initial OTP challenge or resend (superseding any prior challenge).
     */
    public ChallengeResult issueOrResendChallenge(String rawActivationToken, boolean isResend) {
        String tokenHmac = cryptoService.hmacSha256(rawActivationToken);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        record Tx0Output(UUID outboxId, ChallengeResult result, String phone) {}

        Tx0Output out = txTemplate.execute(status -> {
            LocationShareActivationToken token = tokenRepository.findByTokenHmacForUpdate(tokenHmac)
                    .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Invalid activation token"));

            if (token.getConsumedAt() != null || token.getRevokedAt() != null || !token.getExpiresAt().isAfter(now)) {
                throw new AuthException(HttpStatus.GONE, "Activation token is expired, consumed, or revoked");
            }

            LocationShare share = shareRepository.findById(token.getShareId())
                    .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Location share not found"));
            if (share.getRevocationState() != LocationShare.RevocationState.ACTIVE || !share.getExpiresAt().isAfter(now)) {
                throw new AuthException(HttpStatus.GONE, "Location share is no longer active");
            }

            EmergencyContact contact = contactRepository.findById(share.getContactId())
                    .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Emergency contact not found"));

            if (isResend || token.getActiveChallengeId() != null) {
                if (token.getLastOtpSentAt() != null
                        && token.getLastOtpSentAt().plusSeconds(OTP_RESEND_COOLDOWN_SECONDS).isAfter(now)) {
                    throw new RateLimitExceededException("Please wait 60 seconds before requesting another OTP");
                }
                if (token.getActiveChallengeId() != null) {
                    if (token.getOtpResendCount() >= OTP_MAX_RESENDS) {
                        throw new RateLimitExceededException("Maximum OTP resend limit reached");
                    }
                    token.setOtpResendCount(token.getOtpResendCount() + 1);
                }
            }

            // Supersede any existing outbox entries and wipe ciphertext
            List<NotificationOutbox> existing = outboxRepository.findByActivationTokenId(token.getId());
            for (NotificationOutbox prev : existing) {
                if (prev.getDispatchStatus() == NotificationOutbox.DispatchStatus.PENDING
                        || prev.getDispatchStatus() == NotificationOutbox.DispatchStatus.DISPATCHING
                        || prev.getDispatchStatus() == NotificationOutbox.DispatchStatus.DISPATCH_COMMITTED
                        || prev.getDispatchStatus() == NotificationOutbox.DispatchStatus.DISPATCH_STATUS_UNKNOWN) {
                    prev.setDispatchStatus(NotificationOutbox.DispatchStatus.CANCELLED_SUPERSEDED);
                    prev.setOtpCiphertext(null);
                    outboxRepository.save(prev);
                }
            }

            String otp = cryptoService.generateSixDigitOtp();
            UUID challengeId = UUID.randomUUID();
            OffsetDateTime otpExpiresAt = now.plusSeconds(OTP_EXPIRY_SECONDS);

            token.setActiveChallengeId(challengeId);
            token.setOtpHmac(cryptoService.hmacSha256(otp));
            token.setHmacKeyId(cryptoService.getActiveHmacKeyId());
            token.setOtpExpiresAt(otpExpiresAt);
            token.setOtpAttempts(0);
            token.setLastOtpSentAt(now);
            tokenRepository.save(token);

            NotificationOutbox outbox = new NotificationOutbox();
            outbox.setActivationTokenId(token.getId());
            outbox.setChallengeId(challengeId);
            outbox.setDispatchIdempotencyKey(UUID.randomUUID());
            outbox.setOtpCiphertext(cryptoService.encryptOtp(otp, token.getId(), challengeId));
            outbox.setEncKeyId(cryptoService.getActiveEncKeyId());
            outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.PENDING);
            outbox.setNextRetryAt(now);
            NotificationOutbox savedOutbox = outboxRepository.save(outbox);

            boolean exposeDev = devExposeOtp && "development".equalsIgnoreCase(appEnvironment);
            return new Tx0Output(
                    savedOutbox.getId(),
                    new ChallengeResult(challengeId, otpExpiresAt, exposeDev ? otp : null),
                    contact.getNormalizedPhoneNumber()
            );
        });

        if (out != null) {
            processOutboxEntry(out.outboxId(), out.phone());
            return out.result();
        }
        throw new IllegalStateException("Failed to create OTP challenge");
    }

    /**
     * Tx 1 -> Tx 2 (DISPATCH_COMMITTED) -> External SMS Call -> Tx 3 (Outcome).
     */
    public void processOutboxEntry(UUID outboxId, String destinationPhone) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // Tx 1 & Tx 2 combined when processing a single known outbox entry immediately
        record PreparedDispatch(UUID tokenId, UUID challengeId, UUID idempotencyKey, String otpPlain, String phone) {}

        PreparedDispatch prepared = txTemplate.execute(status -> {
            NotificationOutbox outbox = outboxRepository.findByIdForUpdate(outboxId).orElse(null);
            if (outbox == null || outbox.getDispatchStatus() != NotificationOutbox.DispatchStatus.PENDING) {
                return null;
            }
            outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.DISPATCHING);
            outbox.setLockedAt(now);

            LocationShareActivationToken token = tokenRepository.findByIdForUpdate(outbox.getActivationTokenId())
                    .orElse(null);
            if (token == null
                    || !outbox.getChallengeId().equals(token.getActiveChallengeId())
                    || token.getOtpExpiresAt() == null || !token.getOtpExpiresAt().isAfter(now)
                    || token.getConsumedAt() != null || token.getRevokedAt() != null
                    || outbox.getOtpCiphertext() == null) {
                outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.CANCELLED_SUPERSEDED);
                outbox.setOtpCiphertext(null);
                outboxRepository.save(outbox);
                return null;
            }

            String phone = destinationPhone;
            if (phone == null) {
                LocationShare share = shareRepository.findById(token.getShareId()).orElse(null);
                if (share == null) {
                    outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.CANCELLED_SUPERSEDED);
                    outbox.setOtpCiphertext(null);
                    outboxRepository.save(outbox);
                    return null;
                }
                phone = contactRepository.findById(share.getContactId())
                        .map(EmergencyContact::getNormalizedPhoneNumber).orElse(null);
            }
            if (phone == null) {
                outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.FAILED_EXHAUSTED);
                outbox.setOtpCiphertext(null);
                outboxRepository.save(outbox);
                return null;
            }

            String plainOtp;
            try {
                plainOtp = cryptoService.decryptOtp(outbox.getOtpCiphertext(), token.getId(), outbox.getChallengeId());
            } catch (Exception ex) {
                outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.FAILED_CRYPTO);
                outbox.setOtpCiphertext(null);
                outboxRepository.save(outbox);
                return null;
            }

            outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.DISPATCH_COMMITTED);
            outbox.setLockedAt(now);
            outboxRepository.save(outbox);
            return new PreparedDispatch(token.getId(), outbox.getChallengeId(),
                    outbox.getDispatchIdempotencyKey(), plainOtp, phone);
        });

        if (prepared == null) {
            return;
        }

        // External provider call OUTSIDE database transaction
        SmsGatewayAdapter.SmsSendResult sendResult = smsGateway.sendOtp(
                prepared.phone(), prepared.otpPlain(), prepared.idempotencyKey());

        recordOutcome(outboxId, sendResult);
    }

    /**
     * Tx 3: Record provider outcome with strict transport-stage classification.
     */
    public void recordOutcome(UUID outboxId, SmsGatewayAdapter.SmsSendResult result) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        txTemplate.executeWithoutResult(status -> {
            NotificationOutbox outbox = outboxRepository.findByIdForUpdate(outboxId).orElse(null);
            if (outbox == null) {
                return;
            }
            outbox.setProviderName(result.providerName());
            outbox.setProviderHttpStatus(result.httpStatus());
            outbox.setProviderResponseCode(result.responseCode());
            outbox.setLockedAt(null);

            boolean alreadySuperseded = outbox.getDispatchStatus() == NotificationOutbox.DispatchStatus.CANCELLED_SUPERSEDED;

            switch (result.outcomeType()) {
                case DEFINITE_ACCEPTANCE -> {
                    outbox.setProviderMessageId(result.providerMessageId());
                    outbox.setProviderAcceptedAt(now);
                    outbox.setOtpCiphertext(null);
                    if (!alreadySuperseded) {
                        outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.DISPATCHED_PROVIDER_ACCEPTED);
                    }
                }
                case PERMANENT_REJECTION -> {
                    outbox.setOtpCiphertext(null);
                    if (!alreadySuperseded) {
                        outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.FAILED_EXHAUSTED);
                    }
                }
                case DEFINITE_NON_ACCEPTANCE -> {
                    if (alreadySuperseded) {
                        outbox.setOtpCiphertext(null);
                    } else if (result.transportStage() == SmsGatewayAdapter.TransportStage.PRE_CONNECT_NOT_SENT
                            || !smsGateway.supportsIdempotency()) {
                        // Retryable only if definite non-acceptance and within retry budget
                        scheduleRetryOrExhaust(outbox, now);
                    } else {
                        scheduleRetryOrExhaust(outbox, now);
                    }
                }
                case AMBIGUOUS -> {
                    if (alreadySuperseded) {
                        outbox.setOtpCiphertext(null);
                    } else {
                        outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.DISPATCH_STATUS_UNKNOWN);
                        if (!smsGateway.supportsIdempotency()) {
                            outbox.setOtpCiphertext(null);
                        }
                    }
                }
            }
            outboxRepository.save(outbox);
        });
    }

    private void scheduleRetryOrExhaust(NotificationOutbox outbox, OffsetDateTime now) {
        LocationShareActivationToken token = tokenRepository.findById(outbox.getActivationTokenId()).orElse(null);
        boolean challengeActive = token != null
                && outbox.getChallengeId().equals(token.getActiveChallengeId())
                && token.getOtpExpiresAt() != null && token.getOtpExpiresAt().isAfter(now)
                && token.getConsumedAt() == null && token.getRevokedAt() == null;

        if (challengeActive && outbox.getRetryCount() < MAX_OUTBOX_RETRIES) {
            outbox.setRetryCount(outbox.getRetryCount() + 1);
            outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.PENDING);
            outbox.setNextRetryAt(now.plusSeconds(10L * outbox.getRetryCount()));
        } else {
            outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.FAILED_EXHAUSTED);
            outbox.setOtpCiphertext(null);
        }
    }

    @Scheduled(fixedDelay = 15000)
    public void processPendingAndRecoverStale() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<NotificationOutbox> pending = txTemplate.execute(s -> outboxRepository.claimPendingBatch(now, 20));
        if (pending != null) {
            for (NotificationOutbox row : pending) {
                processOutboxEntry(row.getId(), null);
            }
        }

        List<NotificationOutbox> stale = txTemplate.execute(
                s -> outboxRepository.claimStaleInFlightBatch(now.minusSeconds(30), 20));
        if (stale != null) {
            for (NotificationOutbox row : stale) {
                recoverStaleDispatch(row.getId());
            }
        }
    }

    public void recoverStaleDispatch(UUID outboxId) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        NotificationOutbox snapshot = txTemplate.execute(status -> {
            NotificationOutbox outbox = outboxRepository.findByIdForUpdate(outboxId).orElse(null);
            if (outbox == null) {
                return null;
            }
            LocationShareActivationToken token = tokenRepository.findByIdForUpdate(outbox.getActivationTokenId())
                    .orElse(null);
            boolean valid = token != null
                    && outbox.getChallengeId().equals(token.getActiveChallengeId())
                    && token.getOtpExpiresAt() != null && token.getOtpExpiresAt().isAfter(now)
                    && token.getConsumedAt() == null && token.getRevokedAt() == null
                    && outbox.getOtpCiphertext() != null;
            if (!valid) {
                outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.CANCELLED_SUPERSEDED);
                outbox.setOtpCiphertext(null);
                outbox.setLockedAt(null);
                outboxRepository.save(outbox);
                return null;
            }
            if (outbox.getDispatchStatus() == NotificationOutbox.DispatchStatus.DISPATCHING) {
                outbox.setDispatchStatus(NotificationOutbox.DispatchStatus.PENDING);
                outbox.setNextRetryAt(now);
                outbox.setLockedAt(null);
                return outboxRepository.save(outbox);
            }
            return outbox;
        });

        if (snapshot == null) {
            return;
        }
        if (snapshot.getDispatchStatus() == NotificationOutbox.DispatchStatus.PENDING) {
            processOutboxEntry(snapshot.getId(), null);
        } else if (snapshot.getDispatchStatus() == NotificationOutbox.DispatchStatus.DISPATCH_COMMITTED) {
            if (smsGateway.supportsIdempotency()) {
                SmsGatewayAdapter.SmsSendResult statusResult =
                        smsGateway.queryStatus(snapshot.getDispatchIdempotencyKey());
                recordOutcome(snapshot.getId(), statusResult);
            } else {
                txTemplate.executeWithoutResult(status -> {
                    NotificationOutbox o = outboxRepository.findByIdForUpdate(snapshot.getId()).orElse(null);
                    if (o != null) {
                        o.setDispatchStatus(NotificationOutbox.DispatchStatus.DISPATCH_STATUS_UNKNOWN);
                        o.setOtpCiphertext(null);
                        o.setLockedAt(null);
                        outboxRepository.save(o);
                    }
                });
            }
        }
    }

    @Transactional
    public ActivationResult verifyOtpAndActivate(String rawActivationToken, String otp) {
        String tokenHmac = cryptoService.hmacSha256(rawActivationToken);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        LocationShareActivationToken token = tokenRepository.findByTokenHmacForUpdate(tokenHmac)
                .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Invalid activation token"));

        if (token.getConsumedAt() != null || token.getRevokedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw new AuthException(HttpStatus.GONE, "Activation token is expired, consumed, or revoked");
        }
        if (token.getActiveChallengeId() == null || token.getOtpHmac() == null || token.getOtpExpiresAt() == null) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "No active OTP challenge for this token");
        }
        if (!token.getOtpExpiresAt().isAfter(now)) {
            throw new AuthException(HttpStatus.GONE, "OTP has expired; request a new OTP");
        }
        if (token.getOtpAttempts() >= OTP_MAX_ATTEMPTS) {
            token.setRevokedAt(now);
            tokenRepository.save(token);
            throw new AuthException(HttpStatus.LOCKED, "Maximum OTP attempts exceeded; token locked");
        }

        if (!cryptoService.constantTimeVerifyHmac(otp, token.getOtpHmac())) {
            int nextAttempts = token.getOtpAttempts() + 1;
            token.setOtpAttempts(nextAttempts);
            if (nextAttempts >= OTP_MAX_ATTEMPTS) {
                token.setRevokedAt(now);
            }
            tokenRepository.save(token);
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Invalid OTP code");
        }

        LocationShare share = shareRepository.findById(token.getShareId())
                .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Location share not found"));
        if (share.getRevocationState() != LocationShare.RevocationState.ACTIVE || !share.getExpiresAt().isAfter(now)) {
            throw new AuthException(HttpStatus.GONE, "Location share is no longer active");
        }

        EmergencyContact contact = contactRepository.findById(share.getContactId())
                .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "Emergency contact not found"));
        if (!contact.isLiveLocationSharingEligible()) {
            throw new AuthException(HttpStatus.FORBIDDEN, "Emergency contact is no longer eligible for live sharing");
        }

        token.setConsumedAt(now);
        token.setOtpHmac(null);
        tokenRepository.save(token);

        OffsetDateTime sessionExpiry = now.plusSeconds(sessionMaxSeconds);
        if (share.getExpiresAt().isBefore(sessionExpiry)) {
            sessionExpiry = share.getExpiresAt();
        }

        RecipientAccessSession session = new RecipientAccessSession();
        session.setActivationTokenId(token.getId());
        session.setShareId(share.getId());
        session.setContactId(contact.getId());
        session.setRevocationState(LocationShare.RevocationState.ACTIVE);
        session.setAuthVersion(share.getAuthVersion());
        session.setExpiresAt(sessionExpiry);
        RecipientAccessSession savedSession = sessionRepository.save(session);

        return new ActivationResult(savedSession, share, contact);
    }
}
