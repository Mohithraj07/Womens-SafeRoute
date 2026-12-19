export const MAX_ACCEPTABLE_ACCURACY_METERS = 150;
export const MAX_READING_AGE_MS = 60_000;

export type GeolocationErrorCode =
  | 'UNSUPPORTED'
  | 'PERMISSION_DENIED'
  | 'POSITION_UNAVAILABLE'
  | 'TIMEOUT'
  | 'POOR_ACCURACY'
  | 'STALE_READING'
  | 'INVALID_COORDS';

export class GeolocationAcquisitionError extends Error {
  constructor(
    public readonly code: GeolocationErrorCode,
    message: string,
  ) {
    super(message);
    this.name = 'GeolocationAcquisitionError';
  }
}

export interface AcquiredLocation {
  latitude: number;
  longitude: number;
  accuracyMeters: number;
  timestamp: number;
}

export function acquireCurrentLocation(options?: {
  maximumAgeMs?: number;
  timeoutMs?: number;
  maxAccuracyMeters?: number;
}): Promise<AcquiredLocation> {
  const maximumAgeMs = options?.maximumAgeMs ?? 15_000;
  const timeoutMs = options?.timeoutMs ?? 10_000;
  const maxAccuracyMeters = options?.maxAccuracyMeters ?? MAX_ACCEPTABLE_ACCURACY_METERS;

  return new Promise((resolve, reject) => {
    if (typeof navigator === 'undefined' || !navigator.geolocation) {
      reject(
        new GeolocationAcquisitionError(
          'UNSUPPORTED',
          'Browser geolocation is not supported on this device. Switch to Search Starting Place to enter your origin.',
        ),
      );
      return;
    }

    navigator.geolocation.getCurrentPosition(
      (pos) => {
        const { latitude, longitude, accuracy } = pos.coords;
        if (
          !Number.isFinite(latitude) ||
          !Number.isFinite(longitude) ||
          latitude < -90 ||
          latitude > 90 ||
          longitude < -180 ||
          longitude > 180
        ) {
          reject(
            new GeolocationAcquisitionError(
              'INVALID_COORDS',
              'Device returned invalid GPS coordinates. Try refreshing GPS or search your starting place.',
            ),
          );
          return;
        }

        const readingTs = typeof pos.timestamp === 'number' && pos.timestamp > 0 ? pos.timestamp : Date.now();
        if (Date.now() - readingTs > MAX_READING_AGE_MS) {
          reject(
            new GeolocationAcquisitionError(
              'STALE_READING',
              'Device location reading is stale (>60s old). Please refresh GPS or search your starting place.',
            ),
          );
          return;
        }

        if (!Number.isFinite(accuracy) || accuracy <= 0 || accuracy > maxAccuracyMeters) {
          reject(
            new GeolocationAcquisitionError(
              'POOR_ACCURACY',
              `GPS accuracy is too low (±${Math.round(accuracy || 0)}m; required ≤${maxAccuracyMeters}m). Move to an open area or search your starting place.`,
            ),
          );
          return;
        }

        resolve({
          latitude,
          longitude,
          accuracyMeters: accuracy,
          timestamp: readingTs,
        });
      },
      (err) => {
        if (err.code === 1) {
          reject(
            new GeolocationAcquisitionError(
              'PERMISSION_DENIED',
              'Location permission was denied. Enable Location access in your browser site settings (lock/tune icon next to the URL) or switch to Search Starting Place.',
            ),
          );
        } else if (err.code === 3) {
          reject(
            new GeolocationAcquisitionError(
              'TIMEOUT',
              'Location request timed out. Retry GPS or switch to Search Starting Place.',
            ),
          );
        } else {
          reject(
            new GeolocationAcquisitionError(
              'POSITION_UNAVAILABLE',
              'Current device location is unavailable. Check GPS/location services or switch to Search Starting Place.',
            ),
          );
        }
      },
      {
        enableHighAccuracy: true,
        timeout: timeoutMs,
        maximumAge: maximumAgeMs,
      },
    );
  });
}
