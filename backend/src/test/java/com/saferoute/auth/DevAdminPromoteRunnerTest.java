package com.saferoute.auth;

import com.saferoute.auth.bootstrap.DevAdminPromoteRunner;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.RoleName;
import com.saferoute.users.entity.User;
import com.saferoute.users.repository.RoleRepository;
import com.saferoute.users.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DevAdminPromoteRunnerTest {

    @Test
    void refusesProductionEnvironment() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);

        DevAdminPromoteRunner prodRunner = new DevAdminPromoteRunner(userRepo, roleRepo, null, null, "production");
        assertThrows(IllegalStateException.class, () ->
                prodRunner.promoteToAdmin("user@saferoute.test", "+919876543210"));
        verifyNoInteractions(userRepo, roleRepo);
    }

    @Test
    void promotesMatchingAccountIdempotentlyWithoutChangingPasswordHash() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);

        UUID userId = UUID.randomUUID();
        User existing = new User();
        existing.setId(userId);
        existing.setNormalizedEmail("user@saferoute.test");
        existing.setNormalizedMobileNumber("+919876543210");
        existing.setPasswordHash("$2a$12$existingEncodedHashValue");
        existing.setAccountStatus(AccountStatus.ACTIVE);

        Role userRole = new Role();
        userRole.setId(UUID.randomUUID());
        userRole.setName(RoleName.USER.name());
        existing.getRoles().add(userRole);

        Role adminRole = new Role();
        adminRole.setId(UUID.randomUUID());
        adminRole.setName(RoleName.ADMIN.name());

        when(userRepo.findByNormalizedEmail("user@saferoute.test")).thenReturn(Optional.of(existing));
        when(userRepo.findByNormalizedMobileNumber("+919876543210")).thenReturn(Optional.of(existing));
        when(roleRepo.findByName("ADMIN")).thenReturn(Optional.of(adminRole));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        DevAdminPromoteRunner runner = new DevAdminPromoteRunner(userRepo, roleRepo, null, null, "development");
        User promoted = runner.promoteToAdmin("user@saferoute.test", "9876543210");

        assertEquals("$2a$12$existingEncodedHashValue", promoted.getPasswordHash());
        assertTrue(promoted.getRoles().stream().anyMatch(r -> "ADMIN".equals(r.getName())));
        assertTrue(promoted.getRoles().stream().anyMatch(r -> "USER".equals(r.getName())));
        verify(userRepo, times(1)).save(existing);

        // Idempotent second call does not re-save
        runner.promoteToAdmin("user@saferoute.test", "+919876543210");
        verify(userRepo, times(1)).save(existing);
    }

    @Test
    void rejectsIdentifierMismatchBetweenDifferentAccounts() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);

        User u1 = new User();
        u1.setId(UUID.randomUUID());
        User u2 = new User();
        u2.setId(UUID.randomUUID());

        when(userRepo.findByNormalizedEmail("a@saferoute.test")).thenReturn(Optional.of(u1));
        when(userRepo.findByNormalizedMobileNumber("+919876543210")).thenReturn(Optional.of(u2));

        DevAdminPromoteRunner runner = new DevAdminPromoteRunner(userRepo, roleRepo, null, null, "development");
        assertThrows(IllegalStateException.class, () ->
                runner.promoteToAdmin("a@saferoute.test", "+919876543210"));
        verify(userRepo, never()).save(any());
    }

    @Test
    void rejectsMissingAccount() {
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);

        when(userRepo.findByNormalizedEmail("missing@saferoute.test")).thenReturn(Optional.empty());

        DevAdminPromoteRunner runner = new DevAdminPromoteRunner(userRepo, roleRepo, null, null, "development");
        assertThrows(IllegalStateException.class, () ->
                runner.promoteToAdmin("missing@saferoute.test", "+919876543210"));
        verify(userRepo, never()).save(any());
    }
}
