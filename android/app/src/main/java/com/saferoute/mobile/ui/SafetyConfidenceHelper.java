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
}
