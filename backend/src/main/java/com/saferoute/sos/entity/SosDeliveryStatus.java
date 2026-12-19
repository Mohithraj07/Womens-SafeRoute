package com.saferoute.sos.entity;

public enum SosDeliveryStatus {
    QUEUED,
    MOCK_SENT,
    SENT,
    DELIVERED,
    FAILED,
    DISPATCH_STATUS_UNKNOWN,
    SKIPPED_CHANNEL_UNAVAILABLE
}
