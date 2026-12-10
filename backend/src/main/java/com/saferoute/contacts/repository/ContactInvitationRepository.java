package com.saferoute.contacts.repository;

import com.saferoute.contacts.entity.ContactInvitation;
import com.saferoute.contacts.entity.InvitationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ContactInvitationRepository extends JpaRepository<ContactInvitation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ContactInvitation i WHERE i.invitationTokenHash = :tokenHash")
    Optional<ContactInvitation> findByInvitationTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("UPDATE ContactInvitation i SET i.status = :cancelledStatus WHERE i.contactId = :contactId AND i.ownerUserId = :ownerUserId AND i.status = :pendingStatus")
    int cancelPendingForContact(
            @Param("contactId") UUID contactId,
            @Param("ownerUserId") UUID ownerUserId,
            @Param("pendingStatus") InvitationStatus pendingStatus,
            @Param("cancelledStatus") InvitationStatus cancelledStatus);
}
