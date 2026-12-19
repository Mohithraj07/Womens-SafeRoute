package com.saferoute.auth.bootstrap;

import com.saferoute.auth.validation.InputNormalizer;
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
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Development-only interactive CLI runner to promote an existing verified account to ADMIN.
 * Activated ONLY with --spring.profiles.active=dev-admin-promote and refused outside APP_ENV=development.
 */
@Component
@Profile("dev-admin-promote")
public class DevAdminPromoteRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevAdminPromoteRunner.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final ApplicationContext applicationContext;
    private final TransactionTemplate transactionTemplate;
    private final String environment;

    public DevAdminPromoteRunner(
            UserRepository userRepository,
            RoleRepository roleRepository,
            ApplicationContext applicationContext,
            PlatformTransactionManager transactionManager,
            @Value("${saferoute.environment:development}") String environment) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.applicationContext = applicationContext;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.environment = environment;
    }

    @Override
    public void run(String... args) throws Exception {
        if (!"development".equalsIgnoreCase(environment)) {
            throw new IllegalStateException(
                    "Admin promotion CLI is strictly restricted to development (current environment: " + environment + ")");
        }

        Console console = System.console();
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

        String email = promptLine(console, reader, "Existing Account Email: ");
        String mobile = promptLine(console, reader, "Existing Account Mobile (+91XXXXXXXXXX or 10 digits): ");

        User matched = verifyMatchingAccount(email, mobile);
        String confirmation = promptLine(console, reader,
                "Found account (" + matched.getNormalizedEmail() + ", " + matched.getNormalizedMobileNumber()
                        + ", status=" + matched.getAccountStatus()
                        + "). Type 'PROMOTE' to confirm assigning ADMIN role: ");
        if (!"PROMOTE".equals(confirmation == null ? "" : confirmation.trim())) {
            throw new IllegalStateException("Admin promotion cancelled: explicit 'PROMOTE' confirmation was not provided");
        }

        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> promoteToAdmin(email, mobile));
        } else {
            promoteToAdmin(email, mobile);
        }

        int exitCode = SpringApplication.exit(applicationContext, () -> 0);
        System.exit(exitCode);
    }

    public User verifyMatchingAccount(String email, String mobile) {
        if (!"development".equalsIgnoreCase(environment)) {
            throw new IllegalStateException(
                    "Admin promotion CLI is strictly restricted to development (current environment: " + environment + ")");
        }

        String normalizedEmail = InputNormalizer.normalizeEmail(email);
        String normalizedMobile = InputNormalizer.normalizeIndianMobile(mobile);

        User byEmail = userRepository.findByNormalizedEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalStateException("No account found for email: " + normalizedEmail));
        User byMobile = userRepository.findByNormalizedMobileNumber(normalizedMobile)
                .orElseThrow(() -> new IllegalStateException("No account found for mobile: " + normalizedMobile));

        if (!byEmail.getId().equals(byMobile.getId())) {
            throw new IllegalStateException(
                    "Identifier conflict: email and mobile belong to different accounts ("
                            + byEmail.getId() + " vs " + byMobile.getId() + ")");
        }
        return byEmail;
    }

    @Transactional
    public User promoteToAdmin(String email, String mobile) {
        User user = verifyMatchingAccount(email, mobile);
        Role adminRole = roleRepository.findByName(RoleName.ADMIN.name())
                .orElseThrow(() -> new IllegalStateException("ADMIN role is not seeded"));

        boolean alreadyAdmin = user.getRoles().stream()
                .anyMatch(r -> RoleName.ADMIN.name().equals(r.getName()));
        if (!alreadyAdmin) {
            user.getRoles().add(adminRole);
            user = userRepository.save(user);
            log.info("Promoted existing development account to ADMIN (userId={}, email={})",
                    user.getId(), user.getNormalizedEmail());
        } else {
            log.info("Development account already holds ADMIN role (userId={}, email={})",
                    user.getId(), user.getNormalizedEmail());
        }
        return user;
    }

    private String promptLine(Console console, BufferedReader reader, String label) throws Exception {
        if (console != null) {
            return console.readLine("%s", label);
        }
        System.out.print(label);
        System.out.flush();
        return reader.readLine();
    }
}
