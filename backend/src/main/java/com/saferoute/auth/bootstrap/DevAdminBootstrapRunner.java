package com.saferoute.auth.bootstrap;

import com.saferoute.auth.validation.InputNormalizer;
import com.saferoute.auth.validation.PasswordPolicyValidator;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.RoleName;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;

/**
 * Development-only interactive CLI runner to provision an ADMIN account safely.
 * Activated ONLY with --spring.profiles.active=dev-admin-bootstrap and refused outside APP_ENV=development.
 */
@Component
@Profile("dev-admin-bootstrap")
public class DevAdminBootstrapRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevAdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationContext applicationContext;
    private final TransactionTemplate transactionTemplate;
    private final String environment;

    public DevAdminBootstrapRunner(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            ApplicationContext applicationContext,
            PlatformTransactionManager transactionManager,
            @Value("${saferoute.environment:development}") String environment) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.applicationContext = applicationContext;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.environment = environment;
    }

    @Override
    public void run(String... args) throws Exception {
        if (!"development".equalsIgnoreCase(environment)) {
            throw new IllegalStateException(
                    "Admin bootstrap CLI is strictly restricted to development (current environment: " + environment + ")");
        }

        Console console = System.console();
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

        String fullName = promptLine(console, reader, "Admin Full Name: ");
        String email = promptLine(console, reader, "Admin Email: ");
        String mobile = promptLine(console, reader, "Admin Mobile (+91XXXXXXXXXX): ");
        char[] passwordChars = promptSecret(console, reader, "Admin Password (hidden): ");
        char[] confirmChars = promptSecret(console, reader, "Confirm Password (hidden): ");

        try {
            if (!Arrays.equals(passwordChars, confirmChars)) {
                throw new IllegalArgumentException("Passwords do not match");
            }
            String rawPassword = new String(passwordChars);
            if (transactionTemplate != null) {
                transactionTemplate.executeWithoutResult(status -> provisionAdmin(fullName, email, mobile, rawPassword));
            } else {
                provisionAdmin(fullName, email, mobile, rawPassword);
            }
        } finally {
            Arrays.fill(passwordChars, '\0');
            Arrays.fill(confirmChars, '\0');
        }
        int exitCode = SpringApplication.exit(applicationContext, () -> 0);
        System.exit(exitCode);
    }

    @Transactional
    public User provisionAdmin(String fullName, String email, String mobile, String rawPassword) {
        if (!"development".equalsIgnoreCase(environment)) {
            throw new IllegalStateException(
                    "Admin bootstrap CLI is strictly restricted to development (current environment: " + environment + ")");
        }
        if (fullName == null || fullName.trim().isEmpty()) {
            throw new IllegalArgumentException("Full name is required");
        }

        String normalizedEmail = InputNormalizer.normalizeEmail(email);
        String normalizedMobile = InputNormalizer.normalizeIndianMobile(mobile);
        PasswordPolicyValidator.validate(rawPassword);

        if (userRepository.existsByNormalizedEmail(normalizedEmail)) {
            throw new IllegalStateException("An account with this email already exists; existing users are never modified");
        }
        if (userRepository.existsByNormalizedMobileNumber(normalizedMobile)) {
            throw new IllegalStateException("An account with this mobile number already exists; existing users are never modified");
        }

        Role userRole = roleRepository.findByName(RoleName.USER.name())
                .orElseThrow(() -> new IllegalStateException("USER role is not seeded"));
        Role adminRole = roleRepository.findByName(RoleName.ADMIN.name())
                .orElseThrow(() -> new IllegalStateException("ADMIN role is not seeded"));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        User admin = new User();
        admin.setFullName(fullName.trim());
        admin.setEmail(email.trim());
        admin.setNormalizedEmail(normalizedEmail);
        admin.setMobileNumber(normalizedMobile);
        admin.setNormalizedMobileNumber(normalizedMobile);
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setAccountStatus(AccountStatus.ACTIVE);
        admin.setEmailVerified(true);
        admin.setMobileVerified(true);
        admin.setTermsAccepted(true);
        admin.setTermsAcceptedAt(now);
        admin.getRoles().add(userRole);
        admin.getRoles().add(adminRole);

        User saved = userRepository.save(admin);
        log.info("Provisioned development ADMIN account (userId={}, email={})", saved.getId(), saved.getNormalizedEmail());
        return saved;
    }

    private String promptLine(Console console, BufferedReader reader, String label) throws Exception {
        if (console != null) {
            return console.readLine("%s", label);
        }
        System.out.print(label);
        System.out.flush();
        return reader.readLine();
    }

    private char[] promptSecret(Console console, BufferedReader reader, String label) throws Exception {
        if (console != null) {
            char[] chars = console.readPassword("%s", label);
            return chars != null ? chars : new char[0];
        }
        System.out.print(label);
        System.out.flush();
        String line = reader.readLine();
        return line != null ? line.toCharArray() : new char[0];
    }
}
