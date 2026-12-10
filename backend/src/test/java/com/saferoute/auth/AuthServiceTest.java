package com.saferoute.auth;

import com.saferoute.auth.dto.LoginRequest;
import com.saferoute.auth.dto.RegisterRequest;
import com.saferoute.auth.entity.ClientType;
import com.saferoute.auth.exception.AuthException;
import com.saferoute.auth.service.AuthService;
import com.saferoute.auth.service.JwtService;
import com.saferoute.auth.service.OtpService;
import com.saferoute.auth.service.RateLimitService;
import com.saferoute.auth.service.RefreshTokenService;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import com.saferoute.users.mapper.UserMapper;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private JwtService jwtService;
    @Mock
    private OtpService otpService;
    @Mock
    private RefreshTokenService refreshTokenService;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        authService = new AuthService(
                userRepository,
                roleRepository,
                passwordEncoder,
                jwtService,
                otpService,
                refreshTokenService,
                new RateLimitService(null, "development"),
                new UserMapper()
        );
    }

    @Test
    void preventsDuplicateEmailRegistration() {
        when(userRepository.existsByNormalizedEmail("ananya@example.com")).thenReturn(true);

        RegisterRequest req = new RegisterRequest(
                "Ananya Sharma", "Ananya@example.com", "9876543210", "StrongPass@1", true);

        AuthException ex = assertThrows(AuthException.class, () -> authService.register(req));
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void rejectsLoginForPendingVerificationAccount() {
        Role userRole = new Role();
        userRole.setName("USER");

        User user = new User();
        user.setId(UUID.randomUUID());
        user.setNormalizedEmail("ananya@example.com");
        user.setPasswordHash(passwordEncoder.encode("StrongPass@1"));
        user.setAccountStatus(AccountStatus.PENDING_VERIFICATION);
        user.setRoles(Set.of(userRole));

        when(userRepository.findByNormalizedEmail("ananya@example.com")).thenReturn(Optional.of(user));

        AuthException ex = assertThrows(AuthException.class, () ->
                authService.login(new LoginRequest("ananya@example.com", "StrongPass@1", ClientType.WEB, null, null)));
        assertEquals(403, ex.getStatus().value());
    }
}
