package com.saferoute.users.repository;

import com.saferoute.users.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    boolean existsByNormalizedEmail(String normalizedEmail);
    boolean existsByNormalizedMobileNumber(String normalizedMobileNumber);
    Optional<User> findByNormalizedEmail(String normalizedEmail);
    Optional<User> findByNormalizedMobileNumber(String normalizedMobileNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") UUID id);
}
