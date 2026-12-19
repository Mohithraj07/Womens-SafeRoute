package com.saferoute.auth.validation;

import java.util.Locale;
import java.util.regex.Pattern;

public final class InputNormalizer {

    private static final Pattern INDIAN_MOBILE_PATTERN = Pattern.compile("^\\+91[6-9]\\d{9}$");

    private InputNormalizer() {
    }

    public static String normalizeEmail(String email) {
        if (email == null) {
            throw new IllegalArgumentException("Email is required");
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || !normalized.contains("@")) {
            throw new IllegalArgumentException("Invalid email format");
        }
        return normalized;
    }

    public static String normalizeIndianMobile(String rawMobile) {
        if (rawMobile == null) {
            throw new IllegalArgumentException("Mobile number is required");
        }
        String digits = rawMobile.replaceAll("[\\s\\-()]", "").trim();
        if (digits.startsWith("0") && digits.length() == 11) {
            digits = "+91" + digits.substring(1);
        } else if (digits.startsWith("91") && digits.length() == 12) {
            digits = "+" + digits;
        } else if (digits.length() == 10 && digits.matches("^[6-9]\\d{9}$")) {
            digits = "+91" + digits;
        }

        if (!INDIAN_MOBILE_PATTERN.matcher(digits).matches()) {
            throw new IllegalArgumentException("Mobile number must be a valid Indian mobile number (+91XXXXXXXXXX)");
        }
        return digits;
    }

    public static boolean looksLikeEmail(String identifier) {
        return identifier != null && identifier.contains("@");
    }
}
