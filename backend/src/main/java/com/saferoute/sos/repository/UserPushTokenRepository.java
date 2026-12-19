package com.saferoute.sos.repository;

import com.saferoute.sos.entity.UserPushToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserPushTokenRepository extends JpaRepository<UserPushToken, UUID> {

    List<UserPushToken> findByUserIdAndActiveTrue(UUID userId);

    Optional<UserPushToken> findByUserIdAndToken(UUID userId, String token);
}
