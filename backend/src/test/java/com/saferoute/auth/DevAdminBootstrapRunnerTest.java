package com.saferoute.auth;

import com.saferoute.auth.bootstrap.DevAdminBootstrapRunner;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.RoleName;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DevAdminBootstrapRunnerTest {

    @Test
    void refusesProductionEnvironment() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();

        DevAdminBootstrapRunner prodRunner = new DevAdminBootstrapRunner(userRepo, roleRepo, encoder, null, null, "production");
        assertThrows(IllegalStateException.class, () ->
                prodRunner.provisionAdmin("Prod Admin", "admin@example.com", "+919876543210", "StrongPass@2026!"));
        verifyNoInteractions(userRepo, roleRepo);
    }

    @Test
    void provisionsActiveAdminWithEncodedPasswordAndAdminRoleInDevelopment() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();

        Role userRole = new Role();
        userRole.setId(UUID.randomUUID());
        userRole.setName(RoleName.USER.name());

        Role adminRole = new Role();
        adminRole.setId(UUID.randomUUID());
        adminRole.setName(RoleName.ADMIN.name());

        when(userRepo.existsByNormalizedEmail("admin.dev@saferoute.test")).thenReturn(false);
        when(userRepo.existsByNormalizedMobileNumber("+919876543210")).thenReturn(false);
        when(roleRepo.findByName("USER")).thenReturn(Optional.of(userRole));
        when(roleRepo.findByName("ADMIN")).thenReturn(Optional.of(adminRole));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        DevAdminBootstrapRunner devRunner = new DevAdminBootstrapRunner(userRepo, roleRepo, encoder, null, null, "development");
        User saved = devRunner.provisionAdmin("Dev Admin", "admin.dev@saferoute.test", "+919876543210", "StrongPass@2026!");

        assertEquals(AccountStatus.ACTIVE, saved.getAccountStatus());
        assertTrue(saved.isEmailVerified());
        assertTrue(saved.isMobileVerified());
        assertNotEquals("StrongPass@2026!", saved.getPasswordHash());
        assertTrue(encoder.matches("StrongPass@2026!", saved.getPasswordHash()));
        assertTrue(saved.getRoles().stream().anyMatch(r -> "ADMIN".equals(r.getName())));
        assertTrue(saved.getRoles().stream().anyMatch(r -> "USER".equals(r.getName())));
    }

    @Test
    void refusesToOverwriteExistingAccount() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        PasswordEncoder encoder = new BCryptPasswordEncoder();

        when(userRepo.existsByNormalizedEmail("existing@saferoute.test")).thenReturn(true);

        DevAdminBootstrapRunner devRunner = new DevAdminBootstrapRunner(userRepo, roleRepo, encoder, null, null, "development");
        assertThrows(IllegalStateException.class, () ->
                devRunner.provisionAdmin("Existing", "existing@saferoute.test", "+919876543210", "StrongPass@2026!"));
        verify(userRepo, never()).save(any());
    }
}
