package com.saferoute.mobile.network;

import java.util.List;

public final class SosModels {

    private SosModels() {}

    public static class ActivateSosRequest {
        public String journeyId;
        public String triggerSource;
        public Double latitude;
        public Double longitude;
        public Double accuracyMeters;
        public String note;

        public ActivateSosRequest(String journeyId, String triggerSource,
                                  Double latitude, Double longitude,
                                  Double accuracyMeters, String note) {
            this.journeyId = journeyId;
            this.triggerSource = triggerSource;
            this.latitude = latitude;
            this.longitude = longitude;
            this.accuracyMeters = accuracyMeters;
            this.note = note;
        }
    }

    public static class CancelSosRequest {
        public String reason;

        public CancelSosRequest(String reason) {
            this.reason = reason;
        }
    }

    public static class SosDeliveryDto {
        public String id;
        public String contactId;
        public String contactName;
        public String channel;
        public String destinationMasked;
        public String status;
        public int retryCount;
        public String nextRetryAt;
        public String providerName;
        public String providerMessageId;
        public String sanitizedErrorCode;
        public String confirmedAt;
        public String createdAt;
    }

    public static class SosEventDto {
        public String id;
        public String userId;
        public String journeyId;
        public String status;
        public String triggerSource;
        public Double latitude;
        public Double longitude;
        public Double accuracyMeters;
        public String note;
        public String cancelReason;
        public String evidenceHoldId;
        public String activatedAt;
        public String cancelledAt;
        public String resolvedAt;
        public List<SosDeliveryDto> deliveries;
    }

    public static class IndianEmergencyResourceDto {
        public String number;
        public String name;
        public String label;
        public String description;
        public boolean available24x7;
        public boolean autoDispatchSupported;

        public String displayLabel() {
            if (name != null && !name.isEmpty()) {
                return name;
            }
            return label != null ? label : "";
        }
    }

    public static class EmergencyResourcesResponse {
        public String country;
        public boolean autoDispatchSupported;
        public String disclaimer;
        public List<IndianEmergencyResourceDto> resources;
    }
}
