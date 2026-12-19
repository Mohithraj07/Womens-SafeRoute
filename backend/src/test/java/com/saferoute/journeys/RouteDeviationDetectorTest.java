package com.saferoute.journeys;

import com.saferoute.journeys.entity.Journey;
import com.saferoute.journeys.service.RouteDeviationDetector;
import com.saferoute.routing.dto.GeoPoint;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteDeviationDetectorTest {

    private final RouteDeviationDetector detector = new RouteDeviationDetector(75.0, 65.0, 3, 50.0, 60, 120);
    private final List<GeoPoint> route = List.of(
            new GeoPoint(12.9716, 77.5946),
            new GeoPoint(12.9716, 77.6046)
    );

    @Test
    void triggersAfterThreeConsecutiveQualifyingReadingsBeyond75mAndResetsAt65m() {
        Journey journey = new Journey();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // ~111m north of route (0.001 deg lat)
        double offLat = 12.9726;
        double lng = 77.5996;

        var r1 = detector.evaluate(journey, route, offLat, lng, 10.0, now.minusSeconds(20), now, null, null);
        assertTrue(r1.qualifyingReading());
        assertEquals(1, r1.updatedDeviationCount());
        assertFalse(r1.deviationTriggered());

        var r2 = detector.evaluate(journey, route, offLat, lng, 10.0, now.minusSeconds(10), now,
                new GeoPoint(offLat, lng), now.minusSeconds(20));
        assertEquals(2, r2.updatedDeviationCount());
        assertFalse(r2.deviationTriggered());

        var r3 = detector.evaluate(journey, route, offLat, lng, 10.0, now, now,
                new GeoPoint(offLat, lng), now.minusSeconds(10));
        assertEquals(3, r3.updatedDeviationCount());
        assertTrue(r3.deviationTriggered());
        assertTrue(journey.isDeviationActive());

        // Return inside 65m corridor (on route) -> resets
        var r4 = detector.evaluate(journey, route, 12.9716, lng, 10.0, now.plusSeconds(10), now.plusSeconds(10),
                new GeoPoint(offLat, lng), now);
        assertEquals(0, r4.updatedDeviationCount());
        assertTrue(r4.resolvedReturnedToRoute());
        assertFalse(journey.isDeviationActive());
    }

    @Test
    void ignoresInaccurateAndStaleReadings() {
        Journey journey = new Journey();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // Poor accuracy (120m > 50m)
        var inaccurate = detector.evaluate(journey, route, 12.9730, 77.5996, 120.0, now, now, null, null);
        assertFalse(inaccurate.qualifyingReading());
        assertEquals(0, journey.getDeviationCount());

        // Stale reading (90s old > 60s)
        var stale = detector.evaluate(journey, route, 12.9730, 77.5996, 10.0, now.minusSeconds(90), now, null, null);
        assertFalse(stale.qualifyingReading());
        assertEquals(0, journey.getDeviationCount());
    }
}
