package com.saferoute.auth.service;

import com.saferoute.auth.exception.RateLimitExceededException;
import com.saferoute.auth.validation.InputNormalizer;
import com.saferoute.common.exception.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RateLimitService {

    private static final DefaultRedisScript<List> ATOMIC_INCR_WITH_TTL_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('INCR', KEYS[1]) "
                    + "if c == 1 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1])) end "
                    + "local t = redis.call('TTL', KEYS[1]) "
                    + "return {c, t}",
            List.class
    );

    private final StringRedisTemplate redisTemplate;
    private final String appEnvironment;
    private final byte[] identifierHmacKey;
    private final Map<String, LocalWindow> localFallback = new ConcurrentHashMap<>();

    public RateLimitService(
            StringRedisTemplate redisTemplate,
            String appEnvironment) {
        this(redisTemplate, appEnvironment, "dev-only-rate-limit-hmac-secret-32-bytes!");
    }

    @Autowired
    public RateLimitService(
            @Autowired(required = false) StringRedisTemplate redisTemplate,
            @Value("${saferoute.environment:development}") String appEnvironment,
            @Value("${saferoute.rate-limit.identifier-hmac-secret:dev-only-rate-limit-hmac-secret-32-bytes!}") String identifierHmacSecret) {
        if (identifierHmacSecret == null || identifierHmacSecret.isBlank()) {
            throw new IllegalStateException("Rate limit identifier HMAC secret must not be blank");
        }
        byte[] keyBytes = identifierHmacSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("Rate limit identifier HMAC secret must be at least 32 bytes");
        }
        this.redisTemplate = redisTemplate;
        this.appEnvironment = appEnvironment;
        this.identifierHmacKey = keyBytes;
    }

    /**
     * Produces a domain-separated, bounded 32-hex-char HMAC-SHA256 pseudonym for
     * canonicalized phone/email identifiers so raw PII never appears in Redis keys.
     */
    public String hashIdentifier(String domain, String rawIdentifier) {
        if (domain == null || domain.isBlank() || rawIdentifier == null || rawIdentifier.isBlank()) {
            throw new IllegalArgumentException("Domain and identifier must not be blank");
        }
        String canonical = canonicalize(rawIdentifier);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(identifierHmacKey, "HmacSHA256"));
            byte[] digest = mac.doFinal((domain + ":" + canonical).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute rate-limit identifier HMAC", ex);
        }
    }

    private String canonicalize(String raw) {
        String trimmed = raw.trim();
        if (trimmed.contains("@")) {
            return InputNormalizer.normalizeEmail(trimmed);
        }
        try {
            return InputNormalizer.normalizeIndianMobile(trimmed);
        } catch (IllegalArgumentException ignored) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
    }

    public void checkAndIncrement(String key, int maxAttempts, Duration window) {
        checkAndIncrement(key, maxAttempts, window, false);
    }

    public void checkAndIncrementStrict(String key, int maxAttempts, Duration window) {
        boolean failClosed = "production".equalsIgnoreCase(appEnvironment);
        checkAndIncrement(key, maxAttempts, window, failClosed);
    }

    public void checkAndIncrement(String key, int maxAttempts, Duration window, boolean failClosedOnRedisUnavailable) {
        if (redisTemplate != null) {
            try {
                String redisKey = "ratelimit:" + key;
                @SuppressWarnings("unchecked")
                List<Long> res = redisTemplate.execute(
                        ATOMIC_INCR_WITH_TTL_SCRIPT,
                        List.of(redisKey),
                        String.valueOf(Math.max(1L, window.toSeconds()))
                );
                if (res != null && !res.isEmpty()) {
                    long count = res.get(0);
                    long ttl = res.size() > 1 && res.get(1) > 0 ? res.get(1) : window.toSeconds();
                    if (count > maxAttempts) {
                        throw new RateLimitExceededException("Too many requests. Please try again later.", ttl);
                    }
                    return;
                }
            } catch (RateLimitExceededException ex) {
                throw ex;
            } catch (Exception ex) {
                if (failClosedOnRedisUnavailable) {
                    throw new ServiceUnavailableException("Rate limiting service temporarily unavailable");
                }
            }
        } else if (failClosedOnRedisUnavailable) {
            throw new ServiceUnavailableException("Distributed rate limiter is required in production");
        }

        Instant now = Instant.now();
        LocalWindow entry = localFallback.compute(key, (k, existing) -> {
            if (existing == null || now.isAfter(existing.expiresAt())) {
                return new LocalWindow(1, now.plus(window));
            }
            return new LocalWindow(existing.count() + 1, existing.expiresAt());
        });
        if (entry.count() > maxAttempts) {
            long retryAfter = Math.max(1L, Duration.between(now, entry.expiresAt()).getSeconds());
            throw new RateLimitExceededException("Too many requests. Please try again later.", retryAfter);
        }
    }

    private record LocalWindow(int count, Instant expiresAt) {
    }
}

