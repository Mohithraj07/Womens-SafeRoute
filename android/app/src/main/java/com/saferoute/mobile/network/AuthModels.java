package com.saferoute.mobile.network;

import java.util.List;

public final class AuthModels {

    private AuthModels() {
    }

    public static class ApiEnvelope<T> {
        public boolean success;
        public String message;
        public T data;
        public String timestamp;
    }

    public static class RegisterRequest {
        public String fullName;
        public String email;
        public String mobileNumber;
        public String password;
        public boolean termsAccepted;

        public RegisterRequest(String fullName, String email, String mobileNumber, String password, boolean termsAccepted) {
            this.fullName = fullName;
            this.email = email;
            this.mobileNumber = mobileNumber;
            this.password = password;
            this.termsAccepted = termsAccepted;
        }
    }

    public static class RegisterData {
        public String userId;
        public String email;
        public String mobileNumber;
        public String accountStatus;
        public String otpDestination;
        public boolean devMockOtpAdapter;
        public String devOtp;
    }

    public static class OtpDispatchData {
        public boolean devMockOtpAdapter;
        public String devOtp;
    }

    public static class VerifyOtpRequest {
        public String destination;
        public String otp;
        public String purpose;

        public VerifyOtpRequest(String destination, String otp, String purpose) {
            this.destination = destination;
            this.otp = otp;
            this.purpose = purpose;
        }
    }

    public static class ResendOtpRequest {
        public String destination;
        public String purpose;

        public ResendOtpRequest(String destination, String purpose) {
            this.destination = destination;
            this.purpose = purpose;
        }
    }

    public static class LoginRequest {
        public String identifier;
        public String password;
        public String clientType = "MOBILE";
        public String deviceName;
        public String deviceIdentifier;

        public LoginRequest(String identifier, String password, String deviceName) {
            this.identifier = identifier;
            this.password = password;
            this.deviceName = deviceName;
        }
    }

    public static class RefreshRequest {
        public String refreshToken;
        public String clientType = "MOBILE";

        public RefreshRequest(String refreshToken) {
            this.refreshToken = refreshToken;
        }
    }

    public static class ForgotPasswordRequest {
        public String identifier;

        public ForgotPasswordRequest(String identifier) {
            this.identifier = identifier;
        }
    }

    public static class ResetPasswordRequest {
        public String destination;
        public String otp;
        public String newPassword;

        public ResetPasswordRequest(String destination, String otp, String newPassword) {
            this.destination = destination;
            this.otp = otp;
            this.newPassword = newPassword;
        }
    }

    public static class ChangePasswordRequest {
        public String currentPassword;
        public String newPassword;

        public ChangePasswordRequest(String currentPassword, String newPassword) {
            this.currentPassword = currentPassword;
            this.newPassword = newPassword;
        }
    }

    public static class UpdateProfileRequest {
        public String fullName;

        public UpdateProfileRequest(String fullName) {
            this.fullName = fullName;
        }
    }

    public static class AuthData {
        public String accessToken;
        public String tokenType;
        public long expiresInSeconds;
        public String refreshToken;
        public UserProfile user;
    }

    public static class UserProfile {
        public String id;
        public String fullName;
        public String email;
        public String mobileNumber;
        public String accountStatus;
        public boolean emailVerified;
        public boolean mobileVerified;
        public List<String> roles;
        public String createdAt;
        public String lastLoginAt;
    }

    public static class SessionItem {
        public String sessionId;
        public String deviceName;
        public String deviceType;
        public String createdAt;
        public String lastUsedAt;
        public String expiresAt;
        public boolean current;
    }
}
