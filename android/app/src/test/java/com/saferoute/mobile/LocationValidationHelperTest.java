package com.saferoute.mobile;

import com.saferoute.mobile.ui.LocationValidationHelper;
import org.junit.Test;

import static org.junit.Assert.*;

public class LocationValidationHelperTest {

    @Test
    public void parseValidCoordinatesAcceptsValidAndRejectsBlankInvalidOrOutOfRange() {
        double[] valid = LocationValidationHelper.parseValidCoordinates("12.9716", "77.5946");
        assertNotNull(valid);
        assertEquals(12.9716, valid[0], 0.0001);
        assertEquals(77.5946, valid[1], 0.0001);

        assertNull(LocationValidationHelper.parseValidCoordinates("", "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("12.9716", "   "));
        assertNull(LocationValidationHelper.parseValidCoordinates(null, "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("abc", "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("NaN", "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("91.0", "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("-91.0", "77.5946"));
        assertNull(LocationValidationHelper.parseValidCoordinates("12.97", "181.0"));
        assertNull(LocationValidationHelper.parseValidCoordinates("12.97", "-181.0"));
    }

    @Test
    public void validateReadingEnforcesCoordinatesAccuracyAndFreshness() {
        long now = 1_700_000_000_000L;
        assertNull(LocationValidationHelper.validateReading(12.9716, 77.5946, true, 12.0f, now - 5_000L, now));

        assertNotNull(LocationValidationHelper.validateReading(95.0, 77.5946, true, 12.0f, now - 5_000L, now));
        assertNotNull(LocationValidationHelper.validateReading(12.9716, 77.5946, true, 12.0f, now - 90_000L, now));
        assertNotNull(LocationValidationHelper.validateReading(12.9716, 77.5946, false, 12.0f, now - 5_000L, now));
        assertNotNull(LocationValidationHelper.validateReading(12.9716, 77.5946, true, 0.0f, now - 5_000L, now));
        assertNotNull(LocationValidationHelper.validateReading(12.9716, 77.5946, true, 300.0f, now - 5_000L, now));
    }
}
