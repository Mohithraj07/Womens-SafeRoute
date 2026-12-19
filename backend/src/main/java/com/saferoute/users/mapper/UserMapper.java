package com.saferoute.users.mapper;

import com.saferoute.users.dto.UserProfileDto;
import com.saferoute.users.entity.Role;
import com.saferoute.users.entity.User;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class UserMapper {

    public UserProfileDto toProfileDto(User user) {
        List<String> roles = user.getRoles().stream()
                .map(Role::getName)
                .sorted()
                .toList();

        return new UserProfileDto(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getMobileNumber(),
                user.getAccountStatus(),
                user.isEmailVerified(),
                user.isMobileVerified(),
                roles,
                user.getCreatedAt(),
                user.getLastLoginAt()
        );
    }
}
