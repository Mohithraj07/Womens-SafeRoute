import axios from 'axios';
import { apiClient, ApiResponse } from './api';

export interface JourneyRouteDto {
  id: string;
  providerName: string;
  routeProfile: string;
  routeGeometryGeoJson: string;
  distanceMeters: number;
  durationSeconds: number;
  rawSafetyScore: number;
  normalizedTimeScore: number;
  normalizedDistanceScore: number;
  balancedScore: number;
  confidenceScore: number;
  hazardWarningRequired: boolean;
  hazardExcluded: boolean;
  missingDataIndicators: string;
  selected: boolean;
}

export interface JourneyDto {
  id: string;
  status: 'PLANNED' | 'ACTIVE' | 'COMPLETED' | 'CANCELLED';
  originLat: number;
  originLng: number;
  originLabel?: string;
  destinationLat: number;
  destinationLng: number;
  destinationLabel?: string;
  selectedRouteId?: string;
  deviationCount: number;
  deviationActive: boolean;
  incidentHold: boolean;
  startedAt?: string;
  endedAt?: string;
}

export interface LocationUpdateDto {
  id: string;
  latitude: number;
  longitude: number;
  accuracyMeters: number;
  recordedAt: string;
  qualifyingForDeviation: boolean;
  distanceFromRouteMeters?: number;
}

export interface LocationShareDto {
  id: string;
  journeyId: string;
  contactId: string;
  revocationState: 'ACTIVE' | 'REVOKING' | 'REVOKED';
  authVersion: number;
  expiresAt: string;
}

export interface JourneyDetailDto {
  journey: JourneyDto;
  routes: JourneyRouteDto[];
  latestLocation?: LocationUpdateDto;
  deviations: Array<{
    id: string;
    distanceMeters: number;
    consecutiveCount: number;
    eventStatus: string;
    detectedAt: string;
  }>;
  shares: LocationShareDto[];
}

export interface ShareCreationResultDto {
  share: LocationShareDto;
  activationToken: string;
}

export interface RecipientAuthDto {
  recipientAccessToken: string;
  recipientSessionId: string;
  shareId: string;
  journeyId: string;
  expiresAt: string;
}

export interface RecipientJourneyViewDto {
  journeyId: string;
  status: string;
  originLabel?: string;
  destinationLabel?: string;
  latestLatitude?: number;
  latestLongitude?: number;
  accuracyMeters?: number;
  lastUpdatedAt?: string;
  deviationActive: boolean;
}

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api/v1';

export async function planJourney(payload: {
  originLat: number;
  originLng: number;
  originLabel?: string;
  destinationLat: number;
  destinationLng: number;
  destinationLabel?: string;
  profile: string;
}): Promise<JourneyDetailDto> {
  const res = await apiClient.post<ApiResponse<JourneyDetailDto>>('/journeys', payload);
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function listJourneys(): Promise<JourneyDto[]> {
  const res = await apiClient.get<ApiResponse<JourneyDto[]>>('/journeys');
  return res.data.data || [];
}

export async function getJourneyDetail(journeyId: string): Promise<JourneyDetailDto> {
  const res = await apiClient.get<ApiResponse<JourneyDetailDto>>(`/journeys/${journeyId}`);
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function startJourney(journeyId: string, routeId?: string): Promise<JourneyDto> {
  const res = await apiClient.post<ApiResponse<JourneyDto>>(`/journeys/${journeyId}/start`, { routeId });
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function completeJourney(journeyId: string): Promise<JourneyDto> {
  const res = await apiClient.post<ApiResponse<JourneyDto>>(`/journeys/${journeyId}/complete`);
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function cancelJourney(journeyId: string): Promise<JourneyDto> {
  const res = await apiClient.post<ApiResponse<JourneyDto>>(`/journeys/${journeyId}/cancel`);
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function ingestLocation(
  journeyId: string,
  payload: { latitude: number; longitude: number; accuracyMeters: number; speedMps?: number },
): Promise<void> {
  await apiClient.post(`/journeys/${journeyId}/locations`, payload);
}

export async function placeIncidentHold(journeyId: string, holdType: string, reason: string): Promise<void> {
  await apiClient.post(`/journeys/${journeyId}/incident-hold`, { holdType, reason, retainDays: 90 });
}

export async function createLocationShare(
  journeyId: string,
  contactId: string,
  durationHours = 4,
): Promise<ShareCreationResultDto> {
  const res = await apiClient.post<ApiResponse<ShareCreationResultDto>>(`/journeys/${journeyId}/shares`, {
    contactId,
    durationHours,
  });
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function revokeLocationShare(journeyId: string, shareId: string): Promise<{ barrierSatisfied: boolean }> {
  const res = await apiClient.post<ApiResponse<{ barrierSatisfied: boolean }>>(
    `/journeys/${journeyId}/shares/${shareId}/revoke`,
  );
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function requestRecipientChallenge(activationToken: string, resend = false) {
  const path = resend ? '/recipient-auth/resend' : '/recipient-auth/challenge';
  const res = await axios.post<ApiResponse<{ challengeId: string; otpExpiresAt: string; devOtp?: string }>>(
    `${baseURL}${path}`,
    { activationToken },
  );
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function activateRecipientSession(activationToken: string, otp: string): Promise<RecipientAuthDto> {
  const res = await axios.post<ApiResponse<RecipientAuthDto>>(`${baseURL}/recipient-auth/activate`, {
    activationToken,
    otp,
  });
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function fetchRecipientJourney(recipientJwt: string): Promise<RecipientJourneyViewDto> {
  const res = await axios.get<ApiResponse<RecipientJourneyViewDto>>(`${baseURL}/recipient/journeys/current`, {
    headers: { Authorization: `Bearer ${recipientJwt}` },
  });
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export async function requestRecipientWsTicket(recipientJwt: string): Promise<{ ticket: string; expiresAt: string }> {
  const res = await axios.post<ApiResponse<{ ticket: string; expiresAt: string }>>(
    `${baseURL}/recipient/ws-ticket`,
    {},
    { headers: { Authorization: `Bearer ${recipientJwt}` } },
  );
  if (!res.data.success || !res.data.data) throw new Error(res.data.message);
  return res.data.data;
}

export function buildRecipientWebSocketUrl(): string {
  const origin = typeof window !== 'undefined' ? window.location.origin : 'http://localhost:8080';
  const wsBase = origin.replace(/^http/, 'ws');
  return `${wsBase}/ws/recipient`;
}
