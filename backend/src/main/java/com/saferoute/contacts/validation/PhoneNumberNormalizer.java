package com.saferoute.contacts.validation;

import java.util.regex.Pattern;

/**
 * Normalizes emergency contact phone numbers, supporting both Indian +91
 * numbers (defaulting 10-digit [6-9]XXXXXXXXX or 0-prefixed 11-digit numbers
 * to +91) and international E.164 numbers (+[1-9]\d{7,14}).
 */
public final class PhoneNumberNormalizer {

    private static final Pattern INDIAN_10_DIGIT = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern INDIAN_E164 = Pattern.compile("^\\+91[6-9]\\d{9}$");
    private static final Pattern INTERNATIONAL_E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");

    private PhoneNumberNormalizer() {
    }

    public static String normalize(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new IllegalArgumentException("Phone number is required");
        }
        String cleaned = rawPhone.replaceAll("[\\s\\-()]", "").trim();

        if (cleaned.startsWith("+")) {
            if (cleaned.startsWith("+91")) {
                if (!INDIAN_E164.matcher(cleaned).matches()) {
                    throw new IllegalArgumentException("Invalid Indian mobile number (+91XXXXXXXXXX)");
                }
                return cleaned;
            }
            if (!INTERNATIONAL_E164.matcher(cleaned).matches()) {
                throw new IllegalArgumentException("Invalid E.164 international phone number");
            }
            return cleaned;
        }

        if (cleaned.startsWith("0") && cleaned.length() == 11 && INDIAN_10_DIGIT.matcher(cleaned.substring(1)).matches()) {
            return "+91" + cleaned.substring(1);
        }
        if (cleaned.startsWith("91") && cleaned.length() == 12 && INDIAN_10_DIGIT.matcher(cleaned.substring(2)).matches()) {
            return "+" + cleaned;
        }
        if (INDIAN_10_DIGIT.matcher(cleaned).matches()) {
            return "+91" + cleaned;
        }

        throw new IllegalArgumentException("Phone number must be a valid Indian (+91) or E.164 international number");
    }
}
