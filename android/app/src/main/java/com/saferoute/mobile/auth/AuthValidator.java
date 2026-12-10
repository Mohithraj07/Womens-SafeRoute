package com.saferoute.mobile.auth;

import java.util.regex.Pattern;

public final class AuthValidator {

    private static final Pattern INDIAN_MOBILE = Pattern.compile("^(\\+91|91|0)?[6-9]\\d{9}$");
    private static final Pattern OTP_PATTERN = Pattern.compile("^\\d{6}$");
    private static final Pattern UPPER = Pattern.compile("[A-Z]");
    private static final Pattern LOWER = Pattern.compile("[a-z]");
    private static final Pattern DIGIT = Pattern.compile("\\d");
    private static final Pattern SPECIAL = Pattern.compile("[^A-Za-z0-9]");

    private AuthValidator() {
    }

    public static String validateRegistration(
            String fullName,
            String email,
            String mobile,
            String password,
            String confirmPassword,
            boolean termsAccepted) {
        if (fullName == null || fullName.trim().length() < 2) {
            return "Full name must be at least 2 characters";
        }
        if (email == null || !email.contains("@")) {
            return "Valid email is required";
        }
        String cleanedMobile = mobile == null ? "" : mobile.replaceAll("[\\s\\-()]", "");
        if (!INDIAN_MOBILE.matcher(cleanedMobile).matches()) {
            return "Valid Indian mobile number is required";
        }
        String pwdError = validatePassword(password);
        if (pwdError != null) {
            return pwdError;
        }
        if (!password.equals(confirmPassword)) {
            return "Passwords do not match";
        }
        if (!termsAccepted) {
            return "Terms and privacy policy must be accepted";
        }
        return null;
    }

    public static String validatePassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) {
            return "Password must be between 8 and 128 characters";
        }
        if (!UPPER.matcher(password).find()
                || !LOWER.matcher(password).find()
                || !DIGIT.matcher(password).find()
                || !SPECIAL.matcher(password).find()) {
            return "Password must include uppercase, lowercase, numeric, and special characters";
        }
        return null;
    }

    public static String validateOtp(String otp) {
        if (otp == null || !OTP_PATTERN.matcher(otp.trim()).matches()) {
            return "Enter a 6-digit OTP";
        }
        return null;
    }
}
