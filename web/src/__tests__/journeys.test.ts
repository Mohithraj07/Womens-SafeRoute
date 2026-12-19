import { describe, it, expect } from 'vitest';
import { getTileProviderConfig } from '../config/mapConfig';
import { describeSafetyConfidence } from '../utils/safetyConfidence';
import { applyRecipientWsMessage } from '../pages/RecipientSharePage';

describe('Phase 3 Map, Safety Confidence & WebSocket Client', () => {
  it('defaults to OpenFreeMap with mandatory OSM ODbL attribution and SLA disclaimer', () => {
    const cfg = getTileProviderConfig();
    expect(cfg.providerId).toBe('openfreemap');
    expect(cfg.styleUrl).toContain('openfreemap.org');
    expect(cfg.attribution).toContain('OpenStreetMap contributors');
    expect(cfg.slaDisclaimer).toContain('no contractual uptime SLA');
  });

  it('shows unverified safety warning for zero and low confidence without claiming safety', () => {
    const zero = describeSafetyConfidence(0);
    expect(zero.level).toBe('UNAVAILABLE');
    expect(zero.bannerMessage).toContain('Safety information unavailable');
    expect(zero.bannerMessage).not.toMatch(/verified safe/i);

    const low = describeSafetyConfidence(0.3, 'STREET_LIGHTING_UNKNOWN');
    expect(low.level).toBe('LOW');
    expect(low.subMessage).toContain('STREET_LIGHTING_UNKNOWN');

    const supported = describeSafetyConfidence(0.9);
    expect(supported.level).toBe('SUPPORTED');
    expect(supported.bannerMessage).toContain('comparative estimate only');
  });

  it('applies incoming WebSocket LOCATION_UPDATE and JOURNEY_ENDED envelopes', () => {
    const initial = {
      journeyId: 'j-1',
      status: 'ACTIVE',
      deviationActive: false,
      latestLatitude: 12.97,
      latestLongitude: 77.59,
    };
    const updated = applyRecipientWsMessage(initial, {
      type: 'LOCATION_UPDATE',
      timestamp: '2026-12-10T08:00:00Z',
      payload: { latitude: 12.98, longitude: 77.60, accuracyMeters: 6 },
    });
    expect(updated?.latestLatitude).toBe(12.98);
    expect(updated?.latestLongitude).toBe(77.60);
    expect(updated?.accuracyMeters).toBe(6);

    const ended = applyRecipientWsMessage(updated, { type: 'JOURNEY_ENDED' });
    expect(ended?.status).toBe('COMPLETED');
  });
});
