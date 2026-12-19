package com.saferoute.mobile;

import com.saferoute.mobile.ui.SafetyConfidenceHelper;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SafetyConfidenceHelperTest {

    @Test
    public void zeroConfidenceClearlyWarnsInsufficientSafetyDataAndNeverClaimsSafe() {
        String msg = SafetyConfidenceHelper.describeConfidenceDetail(
                0.0, "STREET_LIGHTING_UNKNOWN,CCTV_COVERAGE_UNKNOWN", null);
        assertTrue(msg.contains("INSUFFICIENT SAFETY DATA"));
        assertTrue(msg.contains("not verified safe"));
        assertTrue(msg.contains("STREET_LIGHTING_UNKNOWN"));
        assertFalse(msg.toLowerCase().contains("is verified safe"));
    }

    @Test
    public void lowAndSupportedConfidenceRemainConservative() {
        String low = SafetyConfidenceHelper.describeConfidenceDetail(0.3, "POLICE_DATA_UNKNOWN", null);
        assertTrue(low.contains("limited coverage"));
        assertTrue(low.contains("POLICE_DATA_UNKNOWN"));

        String supported = SafetyConfidenceHelper.describeConfidenceDetail(0.9, null, null);
        assertTrue(supported.contains("comparative estimate only"));
        assertTrue(supported.contains("not a safety guarantee"));
    }
}
