package com.saferoute.location.repository;

import com.saferoute.location.entity.RecipientWsTicket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface RecipientWsTicketRepository extends JpaRepository<RecipientWsTicket, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM RecipientWsTicket t WHERE t.ticketHmac = :ticketHmac")
    Optional<RecipientWsTicket> findByTicketHmacForUpdate(@Param("ticketHmac") String ticketHmac);
}
