package com.saferoute.auth.repository;

import com.saferoute.auth.entity.UserDevice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserDeviceRepository extends JpaRepository<UserDevice, UUID> {
    Optional<UserDevice> findByUserIdAndDeviceIdentifierHashAndRevokedAtIsNull(UUID userId, String deviceIdentifierHash);
}
