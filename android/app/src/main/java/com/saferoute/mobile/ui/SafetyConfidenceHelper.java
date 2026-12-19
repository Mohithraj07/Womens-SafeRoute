package com.saferoute.mobile.ui;

public final class SafetyConfidenceHelper {

    private SafetyConfidenceHelper() {}

    public static String describeConfidence(double confidenceScore) {
        if (Double.isNaN(confidenceScore) || confidenceScore <= 0.0) {
            return "Safety information unavailable — this route has not been verified.";
        }
        if (confidenceScore < 0.5) {
            return "Safety information unavailable — limited coverage; this route has not been verified.";
        }
        if (confidenceScore < 0.8) {
            return "Moderate safety-data coverage (comparative estimate only).";
        }
        return "Supported by recent observations (comparative estimate only; not a safety guarantee).";
    }

    public static String describeConfidenceDetail(
            double confidenceScore,
            String missingDataIndicators,
            String safetyDisclaimer) {
        StringBuilder sb = new StringBuilder();
        if (Double.isNaN(confidenceScore) || confidenceScore <= 0.0) {
            sb.append("INSUFFICIENT SAFETY DATA: Ranked by time/distance only on neutral 50.0 baseline; not verified safe.");
        } else {
            sb.append(describeConfidence(confidenceScore));
        }
        if (missingDataIndicators != null && !missingDataIndicators.trim().isEmpty()) {
            sb.append("\nMissing: ").append(missingDataIndicators.trim());
        }
        if (safetyDisclaimer != null && !safetyDisclaimer.trim().isEmpty() && confidenceScore > 0.0) {
            sb.append("\n").append(safetyDisclaimer.trim());
        }
        return sb.toString();
    }
}
