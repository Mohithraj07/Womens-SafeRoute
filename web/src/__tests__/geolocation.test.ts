import { describe, it, expect, vi, afterEach } from 'vitest';
import { acquireCurrentLocation, GeolocationAcquisitionError } from '../utils/geolocation';

describe('acquireCurrentLocation', () => {
  const originalGeo = navigator.geolocation;

  afterEach(() => {
    Object.defineProperty(navigator, 'geolocation', {
      value: originalGeo,
      configurable: true,
    });
    vi.restoreAllMocks();
  });

  it('returns fresh coordinates when accuracy is within limit', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (success: PositionCallback) => {
          success({
            coords: { latitude: 12.9716, longitude: 77.5946, accuracy: 18 } as GeolocationCoordinates,
            timestamp: Date.now(),
          } as GeolocationPosition);
        },
      },
      configurable: true,
    });

    const loc = await acquireCurrentLocation();
    expect(loc.latitude).toBeCloseTo(12.9716, 4);
    expect(loc.longitude).toBeCloseTo(77.5946, 4);
    expect(loc.accuracyMeters).toBe(18);
  });

  it('rejects permission denied without substituting fallback coordinates', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (_s: PositionCallback, error: PositionErrorCallback) => {
          error({ code: 1, message: 'User denied Geolocation' } as GeolocationPositionError);
        },
      },
      configurable: true,
    });

    await expect(acquireCurrentLocation()).rejects.toMatchObject({
      name: 'GeolocationAcquisitionError',
      code: 'PERMISSION_DENIED',
    });
  });

  it('rejects poor GPS accuracy readings', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (success: PositionCallback) => {
          success({
            coords: { latitude: 12.9716, longitude: 77.5946, accuracy: 850 } as GeolocationCoordinates,
            timestamp: Date.now(),
          } as GeolocationPosition);
        },
      },
      configurable: true,
    });

    await expect(acquireCurrentLocation()).rejects.toBeInstanceOf(GeolocationAcquisitionError);
    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'POOR_ACCURACY' });
  });

  it('rejects stale GPS readings older than 60s', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (success: PositionCallback) => {
          success({
            coords: { latitude: 12.9716, longitude: 77.5946, accuracy: 12 } as GeolocationCoordinates,
            timestamp: Date.now() - 120_000,
          } as GeolocationPosition);
        },
      },
      configurable: true,
    });

    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'STALE_READING' });
  });

  it('rejects unsupported geolocation, timeouts, unavailable positions, and invalid coordinates', async () => {
    Object.defineProperty(navigator, 'geolocation', {
      value: undefined,
      configurable: true,
    });
    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'UNSUPPORTED' });

    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (_s: PositionCallback, error: PositionErrorCallback) => {
          error({ code: 3, message: 'Timeout' } as GeolocationPositionError);
        },
      },
      configurable: true,
    });
    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'TIMEOUT' });

    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (_s: PositionCallback, error: PositionErrorCallback) => {
          error({ code: 2, message: 'Position unavailable' } as GeolocationPositionError);
        },
      },
      configurable: true,
    });
    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'POSITION_UNAVAILABLE' });

    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (success: PositionCallback) => {
          success({
            coords: { latitude: 95.0, longitude: 77.5, accuracy: 10 } as GeolocationCoordinates,
            timestamp: Date.now(),
          } as GeolocationPosition);
        },
      },
      configurable: true,
    });
    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'INVALID_COORDS' });
  });

  it('recovers when a subsequent GPS reading succeeds after a temporary failure', async () => {
    let attempt = 0;
    Object.defineProperty(navigator, 'geolocation', {
      value: {
        getCurrentPosition: (success: PositionCallback, error: PositionErrorCallback) => {
          attempt += 1;
          if (attempt === 1) {
            error({ code: 2, message: 'Temporary GPS drop' } as GeolocationPositionError);
          } else {
            success({
              coords: { latitude: 12.9352, longitude: 77.6245, accuracy: 14 } as GeolocationCoordinates,
              timestamp: Date.now(),
            } as GeolocationPosition);
          }
        },
      },
      configurable: true,
    });

    await expect(acquireCurrentLocation()).rejects.toMatchObject({ code: 'POSITION_UNAVAILABLE' });
    const recovered = await acquireCurrentLocation();
    expect(recovered.latitude).toBeCloseTo(12.9352, 4);
    expect(recovered.longitude).toBeCloseTo(77.6245, 4);
    expect(recovered.accuracyMeters).toBe(14);
  });
});
