import { apiClient, ApiResponse } from './api';

export type SosStatus = 'ACTIVE' | 'CANCELLED' | 'RESOLVED';

export type SosDeliveryStatus =
  | 'QUEUED'
  | 'MOCK_SENT'
  | 'SENT'
  | 'DELIVERED'
  | 'FAILED'
  | 'DISPATCH_STATUS_UNKNOWN'
  | 'SKIPPED_CHANNEL_UNAVAILABLE';

export interface SosDeliveryDto {
  id: string;
  contactId: string;
  contactName: string;
  channel: string;
  destinationMasked: string;
  status: SosDeliveryStatus;
  retryCount: number;
  nextRetryAt: string | null;
  providerName: string | null;
  providerMessageId: string | null;
  sanitizedErrorCode: string | null;
  confirmedAt: string | null;
  createdAt: string;
}

export interface SosEventDto {
  id: string;
  userId: string;
  journeyId: string | null;
  status: SosStatus;
  triggerSource: string;
  latitude: number | null;
  longitude: number | null;
  accuracyMeters: number | null;
  note: string | null;
  cancelReason: string | null;
  evidenceHoldId: string | null;
  activatedAt: string;
  cancelledAt: string | null;
  resolvedAt: string | null;
  deliveries: SosDeliveryDto[];
}

export interface IndianEmergencyResourceDto {
  number: string;
  name: string;
  description: string;
  available24x7: boolean;
}

export interface EmergencyResourcesResponse {
  country: string;
  autoDispatchSupported: boolean;
  disclaimer: string;
  resources: IndianEmergencyResourceDto[];
}

export interface NotificationHistoryItemDto {
  id: string;
  sosEventId: string;
  contactName: string;
  channel: string;
  destinationMasked: string;
  status: SosDeliveryStatus;
  providerName: string | null;
  sanitizedErrorCode: string | null;
  retryCount: number;
  confirmedAt: string | null;
  readAt?: string | null;
  createdAt: string;
}

export interface ActivateSosRequest {
  journeyId?: string;
  triggerSource?: string;
  latitude?: number;
  longitude?: number;
  accuracyMeters?: number;
  note?: string;
}

export async function activateSos(
  payload: ActivateSosRequest = {},
): Promise<SosEventDto> {
  const res = await apiClient.post<ApiResponse<SosEventDto>>(
    '/sos/activate',
    payload,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to activate SOS');
  }
  return res.data.data;
}

export async function cancelSos(
  sosId: string,
  reason?: string,
): Promise<SosEventDto> {
  const res = await apiClient.post<ApiResponse<SosEventDto>>(
    `/sos/${sosId}/cancel`,
    reason ? { reason } : {},
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to cancel SOS');
  }
  return res.data.data;
}

export async function resolveSos(sosId: string): Promise<SosEventDto> {
  const res = await apiClient.post<ApiResponse<SosEventDto>>(
    `/sos/${sosId}/resolve`,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to resolve SOS');
  }
  return res.data.data;
}

export async function retrySosDeliveries(sosId: string): Promise<SosEventDto> {
  const res = await apiClient.post<ApiResponse<SosEventDto>>(
    `/sos/${sosId}/retry`,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to retry SOS deliveries');
  }
  return res.data.data;
}

export async function getSosHistory(): Promise<SosEventDto[]> {
  const res = await apiClient.get<ApiResponse<SosEventDto[]>>('/sos');
  return res.data.data || [];
}

export async function getEmergencyResources(): Promise<EmergencyResourcesResponse> {
  const res = await apiClient.get<ApiResponse<EmergencyResourcesResponse>>(
    '/sos/emergency-resources',
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to load emergency resources');
  }
  return res.data.data;
}

export async function getNotificationHistory(): Promise<NotificationHistoryItemDto[]> {
  const res = await apiClient.get<ApiResponse<NotificationHistoryItemDto[]>>(
    '/notifications/history',
  );
  return res.data.data || [];
}

export async function getUnreadNotificationCount(): Promise<number> {
  const res = await apiClient.get<ApiResponse<number>>(
    '/notifications/unread-count',
  );
  return res.data.data ?? 0;
}

export async function markNotificationAsRead(
  notificationId: string,
): Promise<NotificationHistoryItemDto> {
  const res = await apiClient.post<ApiResponse<NotificationHistoryItemDto>>(
    `/notifications/${notificationId}/read`,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to mark notification as read');
  }
  return res.data.data;
}

export async function markAllNotificationsAsRead(): Promise<number> {
  const res = await apiClient.post<ApiResponse<number>>(
    '/notifications/read-all',
  );
  return res.data.data ?? 0;
}
