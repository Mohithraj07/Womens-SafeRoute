package com.saferoute.notifications.repository;

import com.saferoute.notifications.entity.NotificationDispatchLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface NotificationDispatchLogRepository extends JpaRepository<NotificationDispatchLog, UUID> {
}
