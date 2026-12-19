package com.saferoute.auth.repository;

import com.saferoute.auth.entity.OtpPurpose;
import com.saferoute.auth.entity.OtpVerification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface OtpVerificationRepository extends JpaRepository<OtpVerification, UUID> {
    Optional<OtpVerification> findTopByDestinationAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            String destination, OtpPurpose purpose);
}
