package com.saferoute.users;

import com.saferoute.auth.repository.RefreshTokenRepository;
import com.saferoute.auth.service.RefreshTokenService;
import com.saferoute.common.exception.ResourceNotFoundException;
import com.saferoute.users.dto.UpdateProfileRequest;
import com.saferoute.users.dto.UserProfileDto;
import com.saferoute.users.entity.AccountStatus;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import com.saferoute.users.mapper.UserMapper;
import com.saferoute.users.repository.UserRepository;
import com.saferoute.users.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private RefreshTokenService refreshTokenService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, refreshTokenRepository, refreshTokenService, new UserMapper());
    }

    @Test
    void updatesOwnFullNameOnly() {
        UUID userId = UUID.randomUUID();
        Role role = new Role();
        role.setName("USER");

        User user = new User();
        user.setId(userId);
        user.setFullName("Old Name");
        user.setEmail("a@example.com");
        user.setMobileNumber("+919876543210");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setRoles(Set.of(role));

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserProfileDto updated = userService.updateProfile(userId, new UpdateProfileRequest("New Name"));
        assertEquals("New Name", updated.fullName());
        assertEquals(1, updated.roles().size());
        assertEquals("USER", updated.roles().get(0));
    }

    @Test
    void rejectsRevokingSessionOwnedByAnotherUser() {
        UUID userId = UUID.randomUUID();
        UUID otherSessionId = UUID.randomUUID();
        when(refreshTokenRepository.findByIdAndUserId(otherSessionId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> userService.revokeSession(userId, otherSessionId));
    }
}
