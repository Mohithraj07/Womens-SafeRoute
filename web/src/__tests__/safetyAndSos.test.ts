import { beforeEach, describe, expect, it, vi } from 'vitest';
import { apiClient } from '../services/api';
import {
  getAreaSafetyObservations,
  getMySafetyObservations,
  getPendingSafetyObservations,
  ingestOsmObservations,
  reviewSafetyObservation,
  submitSafetyObservation,
} from '../services/safetyApi';
import {
  activateSos,
  cancelSos,
  getEmergencyResources,
  getNotificationHistory,
  getSosHistory,
  getUnreadNotificationCount,
  markAllNotificationsAsRead,
  markNotificationAsRead,
  resolveSos,
  retrySosDeliveries,
} from '../services/sosApi';

describe('Phase 8 Safety Observations & SOS API Clients', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('calls all /api/v1/safety/observations endpoints with expected payloads', async () => {
    const sampleObs = {
      id: 'obs-1',
      segmentGeohash: 'tdr1y',
      areaName: 'MG Road',
      verificationStatus: 'PENDING',
    };
    const getSpy = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValue({ data: { success: true, data: [sampleObs] } });
    const postSpy = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValue({ data: { success: true, data: sampleObs } });

    const created = await submitSafetyObservation({
      areaName: 'MG Road',
      latitude: 12.9716,
      longitude: 77.5946,
      lightingScore: 80,
      cctvScore: 70,
      policeVerified: true,
      policeOperational24x7: true,
      policePublicAccessible: true,
      policeDistanceMeters: 250,
      hospitalVerified: false,
      hospitalOperational24x7: false,
      hospitalPublicAccessible: false,
      publicActivityScore: 75,
      seriousHazard: false,
      provenance: 'USER_FIELD_REPORT',
      ttlDays: 30,
    });
    expect(created.id).toBe('obs-1');
    expect(postSpy).toHaveBeenCalledWith(
      '/safety/observations',
      expect.objectContaining({ areaName: 'MG Road', latitude: 12.9716, longitude: 77.5946 }),
    );

    const mine = await getMySafetyObservations();
    expect(mine).toHaveLength(1);
    expect(getSpy).toHaveBeenCalledWith('/safety/observations/mine');

    const area = await getAreaSafetyObservations(12.9716, 77.5946);
    expect(area).toHaveLength(1);
    expect(getSpy).toHaveBeenCalledWith('/safety/observations/area', {
      params: { lat: 12.9716, lng: 77.5946 },
    });

    const pending = await getPendingSafetyObservations();
    expect(pending).toHaveLength(1);
    expect(getSpy).toHaveBeenCalledWith('/safety/observations/pending');

    await reviewSafetyObservation('obs-1', { decision: 'APPROVED', reviewNote: 'Verified' });
    expect(postSpy).toHaveBeenCalledWith('/safety/observations/obs-1/review', {
      decision: 'APPROVED',
      reviewNote: 'Verified',
    });

    postSpy.mockResolvedValueOnce({ data: { success: true, data: [sampleObs] } });
    const ingested = await ingestOsmObservations({
      south: 12.96,
      west: 77.58,
      north: 12.98,
      east: 77.6,
    });
    expect(ingested).toHaveLength(1);
    expect(postSpy).toHaveBeenCalledWith('/safety/observations/ingest/osm', {
      south: 12.96,
      west: 77.58,
      north: 12.98,
      east: 77.6,
    });
  });

  it('calls all /api/v1/sos and /api/v1/notifications endpoints with expected payloads', async () => {
    const sampleSos = {
      id: 'sos-1',
      status: 'ACTIVE',
      triggerSource: 'WEB_MANUAL',
      deliveries: [
        {
          id: 'del-1',
          contactName: 'Meera',
          channel: 'SMS',
          status: 'MOCK_SENT',
        },
      ],
    };
    const postSpy = vi
      .spyOn(apiClient, 'post')
      .mockResolvedValue({ data: { success: true, data: sampleSos } });
    const getSpy = vi
      .spyOn(apiClient, 'get')
      .mockResolvedValue({ data: { success: true, data: [sampleSos] } });

    const activated = await activateSos({
      triggerSource: 'WEB_MANUAL',
      note: 'Need help',
    });
    expect(activated.id).toBe('sos-1');
    expect(activated.deliveries[0].status).toBe('MOCK_SENT');
    expect(postSpy).toHaveBeenCalledWith('/sos/activate', {
      triggerSource: 'WEB_MANUAL',
      note: 'Need help',
    });

    await cancelSos('sos-1', 'False alarm');
    expect(postSpy).toHaveBeenCalledWith('/sos/sos-1/cancel', { reason: 'False alarm' });

    await resolveSos('sos-1');
    expect(postSpy).toHaveBeenCalledWith('/sos/sos-1/resolve');

    await retrySosDeliveries('sos-1');
    expect(postSpy).toHaveBeenCalledWith('/sos/sos-1/retry');

    const history = await getSosHistory();
    expect(history).toHaveLength(1);
    expect(getSpy).toHaveBeenCalledWith('/sos');

    getSpy.mockResolvedValueOnce({
      data: {
        success: true,
        data: {
          country: 'IN',
          autoDispatchSupported: false,
          disclaimer: 'Manual dial required',
          resources: [{ number: '112', name: 'ERSS', description: 'Emergency', available24x7: true }],
        },
      },
    });
    const resources = await getEmergencyResources();
    expect(resources.autoDispatchSupported).toBe(false);
    expect(resources.resources[0].number).toBe('112');
    expect(getSpy).toHaveBeenCalledWith('/sos/emergency-resources');

    getSpy.mockResolvedValueOnce({
      data: {
        success: true,
        data: [{ id: 'n-1', sosEventId: 'sos-1', status: 'MOCK_SENT', readAt: null }],
      },
    });
    const notifications = await getNotificationHistory();
    expect(notifications).toHaveLength(1);
    expect(getSpy).toHaveBeenCalledWith('/notifications/history');

    getSpy.mockResolvedValueOnce({ data: { success: true, data: 1 } });
    const unread = await getUnreadNotificationCount();
    expect(unread).toBe(1);
    expect(getSpy).toHaveBeenCalledWith('/notifications/unread-count');

    postSpy.mockResolvedValueOnce({
      data: {
        success: true,
        data: { id: 'n-1', sosEventId: 'sos-1', status: 'MOCK_SENT', readAt: '2026-12-21T07:30:00Z' },
      },
    });
    const readItem = await markNotificationAsRead('n-1');
    expect(readItem.readAt).toBe('2026-12-21T07:30:00Z');
    expect(postSpy).toHaveBeenCalledWith('/notifications/n-1/read');

    postSpy.mockResolvedValueOnce({ data: { success: true, data: 1 } });
    const markedAll = await markAllNotificationsAsRead();
    expect(markedAll).toBe(1);
    expect(postSpy).toHaveBeenCalledWith('/notifications/read-all');
  });

  it('throws descriptive error when API responds with success=false', async () => {
    vi.spyOn(apiClient, 'post').mockResolvedValue({
      data: { success: false, message: 'Moderation permission denied', data: null },
    });

    await expect(
      reviewSafetyObservation('obs-1', { decision: 'APPROVED' }),
    ).rejects.toThrow('Moderation permission denied');
  });
});
