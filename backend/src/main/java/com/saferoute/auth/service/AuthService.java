package com.saferoute.auth.service;

import com.saferoute.auth.dto.AuthResponse;
import com.saferoute.auth.dto.ChangePasswordRequest;
import com.saferoute.auth.dto.ForgotPasswordRequest;
import com.saferoute.auth.dto.LoginRequest;
import com.saferoute.auth.dto.OtpDispatchResultDto;
import com.saferoute.auth.dto.RegisterRequest;
import com.saferoute.auth.dto.RegisterResponse;
import com.saferoute.auth.dto.ResendOtpRequest;
import com.saferoute.auth.dto.ResetPasswordRequest;
import com.saferoute.auth.dto.VerifyOtpRequest;
import com.saferoute.auth.entity.ClientType;
import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.auth.entity.OtpVerification;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.validation.InputNormalizer;
import com.saferoute.auth.validation.PasswordPolicyValidator;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.RoleName;
import com.saferoute.users.entity.User;
import com.saferoute.users.mapper.UserMapper;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final OtpService otpService;
    private final RefreshTokenService refreshTokenService;
    private final RateLimitService rateLimitService;
    private final UserMapper userMapper;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            OtpService otpService,
            RefreshTokenService refreshTokenService,
            RateLimitService rateLimitService,
            UserMapper userMapper) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.otpService = otpService;
        this.refreshTokenService = refreshTokenService;
        this.rateLimitService = rateLimitService;
        this.userMapper = userMapper;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String normalizedEmail = InputNormalizer.normalizeEmail(request.email());
        String normalizedMobile = InputNormalizer.normalizeIndianMobile(request.mobileNumber());
        PasswordPolicyValidator.validate(request.password());

        if (userRepository.existsByNormalizedEmail(normalizedEmail)) {
            throw new AuthException(HttpStatus.CONFLICT, "An account with this email already exists");
        }
        if (userRepository.existsByNormalizedMobileNumber(normalizedMobile)) {
            throw new AuthException(HttpStatus.CONFLICT, "An account with this mobile number already exists");
        }

        Role userRole = roleRepository.findByName(RoleName.USER.name())
                .orElseThrow(() -> new IllegalStateException("Default USER role is not seeded"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(request.email().trim());
        user.setNormalizedEmail(normalizedEmail);
        user.setMobileNumber(normalizedMobile);
        user.setNormalizedMobileNumber(normalizedMobile);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setAccountStatus(AccountStatus.PENDING_VERIFICATION);
        user.setEmailVerified(false);
        user.setMobileVerified(false);
        user.setTermsAccepted(true);
        user.setTermsAcceptedAt(now);
        user.getRoles().add(userRole);

        user = userRepository.save(user);

        OtpDispatchResultDto otpResult = otpService.issueOtp(
                user, normalizedMobile, OtpPurpose.REGISTRATION, false);

        return new RegisterResponse(
                user.getId(),
                user.getEmail(),
                user.getMobileNumber(),
                user.getAccountStatus(),
                normalizedMobile,
                otpResult.devMockOtpAdapter(),
                otpResult.devOtp()
        );
    }

    @Transactional(noRollbackFor = AuthException.class)
    public void verifyOtp(VerifyOtpRequest request) {
        String normalizedDestination = normalizeDestination(request.destination());
        OtpVerification otp = otpService.verifyAndConsumeOtp(
                normalizedDestination, request.purpose(), request.otp());

        if (request.purpose() == OtpPurpose.REGISTRATION && otp.getUser() != null) {
            User user = otp.getUser();
            if (InputNormalizer.looksLikeEmail(normalizedDestination)) {
                user.setEmailVerified(true);
            } else {
                user.setMobileVerified(true);
            }
            if (user.getAccountStatus() == AccountStatus.PENDING_VERIFICATION) {
                user.setAccountStatus(AccountStatus.ACTIVE);
            }
            userRepository.save(user);
        }
    }

    @Transactional
    public OtpDispatchResultDto resendOtp(ResendOtpRequest request) {
        String normalizedDestination = normalizeDestination(request.destination());
        Optional<User> userOpt = findUserByNormalizedDestination(normalizedDestination);

        if (userOpt.isEmpty()) {
            // Avoid disclosing account existence for password reset; for registration still avoid leak
            return new OtpDispatchResultDto(true, null);
        }

        return otpService.issueOtp(userOpt.get(), normalizedDestination, request.purpose(), true);
    }

    @Transactional
    public LoginResult login(LoginRequest request) {
        String normalizedIdentifier = normalizeDestination(request.identifier());
        rateLimitService.checkAndIncrement("login:" + rateLimitService.hashIdentifier("login", normalizedIdentifier), 8, Duration.ofMinutes(15));

        User user = findUserByNormalizedDestination(normalizedIdentifier)
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        if (user.getAccountStatus() == AccountStatus.PENDING_VERIFICATION) {
            throw new AuthException(HttpStatus.FORBIDDEN, "Account verification required before login");
        }
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new AuthException(HttpStatus.FORBIDDEN, "Account is not active");
        }

        user.setLastLoginAt(OffsetDateTime.now(ZoneOffset.UTC));
        userRepository.save(user);

        ClientType clientType = request.clientType() != null ? request.clientType() : ClientType.WEB;
        RefreshTokenService.IssuedRefreshToken refreshToken = refreshTokenService.createSession(
                user, clientType, request.deviceName(), request.deviceIdentifier());
        String accessToken = jwtService.generateAccessToken(user, refreshToken.entity().getId());

        AuthResponse response = new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                clientType == ClientType.MOBILE ? refreshToken.rawToken() : null,
                userMapper.toProfileDto(user)
        );
        return new LoginResult(response, refreshToken.rawToken(), clientType);
    }

    @Transactional(noRollbackFor = AuthException.class)
    public LoginResult refresh(String rawRefreshToken, ClientType clientType) {
        RefreshTokenService.IssuedRefreshToken rotated = refreshTokenService.rotateToken(rawRefreshToken);
        User user = rotated.entity().getUser();

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            refreshTokenService.revokeAllForUser(user.getId());
            throw new AuthException(HttpStatus.FORBIDDEN, "Account is not active");
        }

        ClientType resolvedClient = clientType != null ? clientType : ClientType.WEB;
        String accessToken = jwtService.generateAccessToken(user, rotated.entity().getId());

        AuthResponse response = new AuthResponse(
                accessToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                resolvedClient == ClientType.MOBILE ? rotated.rawToken() : null,
                userMapper.toProfileDto(user)
        );
        return new LoginResult(response, rotated.rawToken(), resolvedClient);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revokeByRawToken(rawRefreshToken);
    }

    @Transactional
    public void logoutAll(UUID userId) {
        refreshTokenService.revokeAllForUser(userId);
    }

    @Transactional
    public OtpDispatchResultDto forgotPassword(ForgotPasswordRequest request) {
        String normalizedDestination = normalizeDestination(request.identifier());
        rateLimitService.checkAndIncrement("forgot:" + rateLimitService.hashIdentifier("forgot", normalizedDestination), 5, Duration.ofMinutes(15));

        Optional<User> userOpt = findUserByNormalizedDestination(normalizedDestination);
        if (userOpt.isEmpty() || userOpt.get().getAccountStatus() != AccountStatus.ACTIVE) {
            return new OtpDispatchResultDto(true, null);
        }

        return otpService.issueOtp(userOpt.get(), normalizedDestination, OtpPurpose.PASSWORD_RESET, false);
    }

    @Transactional(noRollbackFor = AuthException.class)
    public void resetPassword(ResetPasswordRequest request) {
        String normalizedDestination = normalizeDestination(request.destination());
        PasswordPolicyValidator.validate(request.newPassword());

        OtpVerification otp = otpService.verifyAndConsumeOtp(
                normalizedDestination, OtpPurpose.PASSWORD_RESET, request.otp());

        User user = otp.getUser();
        if (user == null) {
            user = findUserByNormalizedDestination(normalizedDestination)
                    .orElseThrow(() -> new AuthException(HttpStatus.BAD_REQUEST, "Invalid verification code"));
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "User not found"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }

        PasswordPolicyValidator.validate(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user.getId());
    }

    private String normalizeDestination(String raw) {
        if (InputNormalizer.looksLikeEmail(raw)) {
            return InputNormalizer.normalizeEmail(raw);
        }
        return InputNormalizer.normalizeIndianMobile(raw);
    }

    private Optional<User> findUserByNormalizedDestination(String normalized) {
        if (InputNormalizer.looksLikeEmail(normalized)) {
            return userRepository.findByNormalizedEmail(normalized);
        }
        return userRepository.findByNormalizedMobileNumber(normalized);
    }

    public record LoginResult(AuthResponse response, String rawRefreshToken, ClientType clientType) {
    }
}
