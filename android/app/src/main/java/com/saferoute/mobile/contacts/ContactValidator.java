package com.saferoute.mobile.contacts;

import java.util.regex.Pattern;

public final class ContactValidator {

    private static final Pattern INDIAN_10_DIGIT = Pattern.compile("^[6-9]\\d{9}$");
    private static final Pattern INDIAN_E164 = Pattern.compile("^\\+91[6-9]\\d{9}$");
    private static final Pattern INTERNATIONAL_E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern OTP_PATTERN = Pattern.compile("^\\d{6}$");

    private ContactValidator() {
    }

    public static boolean isValidPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.trim().isEmpty()) {
            return false;
        }
        String cleaned = rawPhone.replaceAll("[\\s\\-()]", "").trim();
        if (cleaned.startsWith("+")) {
            if (cleaned.startsWith("+91")) {
                return INDIAN_E164.matcher(cleaned).matches();
            }
            return INTERNATIONAL_E164.matcher(cleaned).matches();
        }
        if (cleaned.startsWith("0") && cleaned.length() == 11) {
            return INDIAN_10_DIGIT.matcher(cleaned.substring(1)).matches();
        }
        if (cleaned.startsWith("91") && cleaned.length() == 12) {
            return INDIAN_10_DIGIT.matcher(cleaned.substring(2)).matches();
        }
        return INDIAN_10_DIGIT.matcher(cleaned).matches();
    }

    public static String validateContact(
            String fullName,
            String relationship,
            String phoneNumber,
            String email,
            String preferredChannel) {
        if (fullName == null || fullName.trim().length() < 2 || fullName.trim().length() > 150) {
            return "Full name must be between 2 and 150 characters";
        }
        if (relationship == null || relationship.trim().length() < 2 || relationship.trim().length() > 50) {
            return "Relationship must be between 2 and 50 characters";
        }
        if (!isValidPhone(phoneNumber)) {
            return "Enter a valid Indian (+91) or international E.164 phone number";
        }
        String trimmedEmail = email == null ? "" : email.trim();
        if (!trimmedEmail.isEmpty() && !EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
            return "Invalid email format";
        }
        if ("EMAIL".equals(preferredChannel) && trimmedEmail.isEmpty()) {
            return "An email address is required when preferred channel is EMAIL";
        }
        return null;
    }

    public static String validateOtp(String otp) {
        if (otp == null || !OTP_PATTERN.matcher(otp.trim()).matches()) {
            return "Enter a 6-digit verification code";
        }
        return null;
    }
}
