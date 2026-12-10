package com.saferoute.notifications.entity;

public enum NotificationDispatchStatus {
    QUEUED,
    MOCK_SENT,
    SENT,
    FAILED,
    SKIPPED_CHANNEL_UNAVAILABLE
}
