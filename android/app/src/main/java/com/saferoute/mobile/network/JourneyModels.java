package com.saferoute.mobile.network;

import java.util.List;

public final class JourneyModels {

    private JourneyModels() {}

    public static class PlanJourneyRequest {
        public double originLat;
        public double originLng;
        public String originLabel;
        public double destinationLat;
        public double destinationLng;
        public String destinationLabel;
        public String profile;

        public PlanJourneyRequest(double originLat, double originLng, String originLabel,
                                  double destinationLat, double destinationLng, String destinationLabel,
                                  String profile) {
            this.originLat = originLat;
            this.originLng = originLng;
            this.originLabel = originLabel;
            this.destinationLat = destinationLat;
            this.destinationLng = destinationLng;
            this.destinationLabel = destinationLabel;
            this.profile = profile;
        }
    }

    public static class StartJourneyRequest {
        public String routeId;
        public StartJourneyRequest(String routeId) { this.routeId = routeId; }
    }

    public static class IngestLocationRequest {
        public double latitude;
        public double longitude;
        public double accuracyMeters;
        public Double speedMps;

        public IngestLocationRequest(double latitude, double longitude, double accuracyMeters, Double speedMps) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.accuracyMeters = accuracyMeters;
            this.speedMps = speedMps;
        }
    }

    public static class IncidentHoldRequest {
        public String holdType;
        public String reason;
        public int retainDays;

        public IncidentHoldRequest(String holdType, String reason, int retainDays) {
            this.holdType = holdType;
            this.reason = reason;
            this.retainDays = retainDays;
        }
    }

    public static class JourneyDto {
        public String id;
        public String status;
        public double originLat;
        public double originLng;
        public String originLabel;
        public double destinationLat;
        public double destinationLng;
        public String destinationLabel;
        public String selectedRouteId;
        public int deviationCount;
        public boolean deviationActive;
        public boolean incidentHold;
    }

    public static class JourneyRouteDto {
        public String id;
        public String providerName;
        public String routeProfile;
        public String routeGeometryGeoJson;
        public double distanceMeters;
        public double durationSeconds;
        public double rawSafetyScore;
        public double normalizedTimeScore;
        public double normalizedDistanceScore;
        public double balancedScore;
        public double confidenceScore;
        public boolean hazardWarningRequired;
        public boolean hazardExcluded;
        public String missingDataIndicators;
        public String safetyDisclaimer;
        public boolean selected;
    }

    public static class JourneyDetailDto {
        public JourneyDto journey;
        public List<JourneyRouteDto> routes;
    }

    public static class DeviationEvaluationDto {
        public boolean qualifyingReading;
        public double distanceFromRouteMeters;
        public int updatedDeviationCount;
        public boolean deviationTriggered;
        public boolean resolvedReturnedToRoute;
    }

    public static class LocationIngestResultDto {
        public DeviationEvaluationDto deviationEvaluation;
    }

    public static class GeocodingPlaceDto {
        public String displayName;
        public String shortName;
        public double latitude;
        public double longitude;
        public String category;
        public String type;
        public String countryCode;
        public String attribution;
    }
}
