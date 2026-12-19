package com.saferoute.mobile.ui;

/**
 * Pure-Java validation helpers for GPS readings and manually entered/selected coordinates.
 * Never substitutes hardcoded fallback coordinates.
 */
public final class LocationValidationHelper {

    public static final double MAX_ACCEPTABLE_ACCURACY_METERS = 150.0;
    public static final long MAX_READING_AGE_MS = 60_000L;

    private LocationValidationHelper() {}

    /**
     * Parses and range-validates latitude/longitude strings.
     * Returns null if either value is blank, non-numeric, non-finite, or out of WGS84 bounds.
     */
    public static double[] parseValidCoordinates(String latRaw, String lngRaw) {
        if (latRaw == null || lngRaw == null) {
            return null;
        }
        String latTrim = latRaw.trim();
        String lngTrim = lngRaw.trim();
        if (latTrim.isEmpty() || lngTrim.isEmpty()) {
            return null;
        }
        try {
            double lat = Double.parseDouble(latTrim);
            double lng = Double.parseDouble(lngTrim);
            if (!isValidCoordinatePair(lat, lng)) {
                return null;
            }
            return new double[]{lat, lng};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static boolean isValidCoordinatePair(double lat, double lng) {
        return Double.isFinite(lat) && Double.isFinite(lng)
                && lat >= -90.0 && lat <= 90.0
                && lng >= -180.0 && lng <= 180.0;
    }

    /**
     * Validates a GPS reading for coordinate validity, accuracy, and freshness.
     * Returns null if valid, or a user-facing error message if invalid.
     */
    public static String validateReading(
            double lat,
            double lng,
            boolean hasAccuracy,
            float accuracyMeters,
            long readingTimeMs,
            long nowMs) {
        if (!isValidCoordinatePair(lat, lng)) {
            return "Device returned invalid GPS coordinates. Retry GPS or search your starting place.";
        }
        if (readingTimeMs <= 0 || (nowMs - readingTimeMs) > MAX_READING_AGE_MS) {
            return "Device location reading is stale (>60s old). Retry GPS or search your starting place.";
        }
        if (!hasAccuracy || !Float.isFinite(accuracyMeters) || accuracyMeters <= 0f
                || accuracyMeters > MAX_ACCEPTABLE_ACCURACY_METERS) {
            int rounded = Float.isFinite(accuracyMeters) ? Math.round(accuracyMeters) : 0;
            return "GPS accuracy is too low (±" + rounded + "m; required ≤150m). Move to an open area or search your starting place.";
        }
        return null;
    }
}
