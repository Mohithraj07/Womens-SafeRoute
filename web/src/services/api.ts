import axios, { AxiosError, InternalAxiosRequestConfig } from 'axios';
import { useAuthStore, UserProfile } from '../store/useAuthStore';

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api/v1';

export const apiClient = axios.create({
  baseURL,
  timeout: 10000,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
    'X-Requested-With': 'XMLHttpRequest',
  },
});

function readXsrfCookie(): string | null {
  if (typeof document === 'undefined') return null;
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
  return match ? decodeURIComponent(match[1]) : null;
}

apiClient.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = useAuthStore.getState().accessToken;
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  const xsrf = readXsrfCookie();
  if (xsrf) {
    config.headers['X-XSRF-TOKEN'] = xsrf;
  }
  return config;
});

let refreshPromise: Promise<string | null> | null = null;

async function performSilentRefresh(): Promise<string | null> {
  const tokenBeforeRefresh = useAuthStore.getState().accessToken;
  try {
    const res = await apiClient.post<ApiResponse<AuthData>>('/auth/refresh', {
      clientType: 'WEB',
    });
    if (res.data.success && res.data.data) {
      useAuthStore.getState().setSession(res.data.data.accessToken, res.data.data.user);
      return res.data.data.accessToken;
    }
    if (useAuthStore.getState().accessToken === tokenBeforeRefresh) {
      useAuthStore.getState().clearSession();
    }
    return null;
  } catch {
    if (useAuthStore.getState().accessToken === tokenBeforeRefresh) {
      useAuthStore.getState().clearSession();
    }
    return null;
  }
}

function getOrCreateRefreshPromise(): Promise<string | null> {
  if (!refreshPromise) {
    refreshPromise = performSilentRefresh().finally(() => {
      refreshPromise = null;
    });
  }
  return refreshPromise;
}

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const original = error.config as (InternalAxiosRequestConfig & { _retry?: boolean }) | undefined;
    const url = original?.url || '';
    const isAuthPublic =
      url.includes('/auth/login') ||
      url.includes('/auth/register') ||
      url.includes('/auth/refresh') ||
      url.includes('/auth/verify-otp');

    if (error.response?.status === 401 && original && !original._retry && !isAuthPublic) {
      original._retry = true;
      const newToken = await getOrCreateRefreshPromise();
      if (newToken) {
        original.headers.Authorization = `Bearer ${newToken}`;
        return apiClient(original);
      }
    }
    return Promise.reject(error);
  },
);

export interface ApiResponse<T> {
  success: boolean;
  message: string;
  data: T;
  timestamp: string;
}

export interface HealthData {
  status: string;
  service: string;
  version: string;
  environment: string;
  timestamp: string;
}

export interface AuthData {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  refreshToken: string | null;
  user: UserProfile;
}

export interface RegisterData {
  userId: string;
  email: string;
  mobileNumber: string;
  accountStatus: string;
  otpDestination: string;
  devMockOtpAdapter: boolean;
  devOtp: string | null;
}

export interface OtpDispatchData {
  devMockOtpAdapter: boolean;
  devOtp: string | null;
}

export interface SessionItem {
  sessionId: string;
  deviceName: string;
  deviceType: 'WEB' | 'ANDROID' | 'UNKNOWN';
  createdAt: string;
  lastUsedAt: string | null;
  expiresAt: string;
  current: boolean;
}

export function extractApiError(err: unknown): string {
  if (axios.isAxiosError(err)) {
    const msg = (err.response?.data as { message?: string } | undefined)?.message;
    if (msg) return msg;
    if (err.message) return err.message;
  }
  return 'An unexpected error occurred';
}

export async function fetchBackendHealth(): Promise<ApiResponse<HealthData>> {
  const res = await apiClient.get<ApiResponse<HealthData>>('/health');
  return res.data;
}

export async function registerUser(payload: {
  fullName: string;
  email: string;
  mobileNumber: string;
  password: string;
  termsAccepted: boolean;
}): Promise<ApiResponse<RegisterData>> {
  const res = await apiClient.post<ApiResponse<RegisterData>>('/auth/register', payload);
  return res.data;
}

export async function verifyOtpCode(payload: {
  destination: string;
  otp: string;
  purpose: 'REGISTRATION' | 'PASSWORD_RESET';
}): Promise<ApiResponse<null>> {
  const res = await apiClient.post<ApiResponse<null>>('/auth/verify-otp', payload);
  return res.data;
}

export async function resendOtpCode(payload: {
  destination: string;
  purpose: 'REGISTRATION' | 'PASSWORD_RESET';
}): Promise<ApiResponse<OtpDispatchData>> {
  const res = await apiClient.post<ApiResponse<OtpDispatchData>>('/auth/resend-otp', payload);
  return res.data;
}

export async function loginUser(payload: {
  identifier: string;
  password: string;
  deviceName?: string;
}): Promise<ApiResponse<AuthData>> {
  const res = await apiClient.post<ApiResponse<AuthData>>('/auth/login', {
    ...payload,
    clientType: 'WEB',
  });
  if (res.data.success && res.data.data) {
    useAuthStore.getState().setSession(res.data.data.accessToken, res.data.data.user);
  }
  return res.data;
}

export async function initializeWebSession(): Promise<void> {
  if (useAuthStore.getState().accessToken) {
    useAuthStore.getState().setInitializing(false);
    return;
  }
  await getOrCreateRefreshPromise();
}

export async function logoutUser(): Promise<void> {
  try {
    await apiClient.post('/auth/logout', { clientType: 'WEB' });
  } finally {
    useAuthStore.getState().clearSession();
  }
}

export async function logoutAllSessions(): Promise<void> {
  try {
    await apiClient.post('/auth/logout-all');
  } finally {
    useAuthStore.getState().clearSession();
  }
}

export async function forgotPassword(identifier: string): Promise<ApiResponse<OtpDispatchData>> {
  const res = await apiClient.post<ApiResponse<OtpDispatchData>>('/auth/forgot-password', { identifier });
  return res.data;
}

export async function resetPassword(payload: {
  destination: string;
  otp: string;
  newPassword: string;
}): Promise<ApiResponse<null>> {
  const res = await apiClient.post<ApiResponse<null>>('/auth/reset-password', payload);
  return res.data;
}

export async function changePassword(payload: {
  currentPassword: string;
  newPassword: string;
}): Promise<ApiResponse<null>> {
  const res = await apiClient.post<ApiResponse<null>>('/auth/change-password', payload);
  return res.data;
}

export async function fetchMyProfile(): Promise<ApiResponse<UserProfile>> {
  const res = await apiClient.get<ApiResponse<UserProfile>>('/users/me');
  return res.data;
}

export async function updateMyProfile(fullName: string): Promise<ApiResponse<UserProfile>> {
  const res = await apiClient.patch<ApiResponse<UserProfile>>('/users/me', { fullName });
  return res.data;
}

export async function fetchActiveSessions(): Promise<ApiResponse<SessionItem[]>> {
  const res = await apiClient.get<ApiResponse<SessionItem[]>>('/users/me/sessions');
  return res.data;
}

export async function revokeSession(sessionId: string): Promise<ApiResponse<null>> {
  const res = await apiClient.delete<ApiResponse<null>>(`/users/me/sessions/${sessionId}`);
  return res.data;
}

export async function revokeOtherSessions(): Promise<ApiResponse<null>> {
  const res = await apiClient.delete<ApiResponse<null>>('/users/me/sessions/others');
  return res.data;
}

export type PriorityTier = 'PRIMARY' | 'SECONDARY';
export type VerificationStatus = 'UNVERIFIED' | 'PENDING' | 'VERIFIED' | 'FAILED';
export type ConsentStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'REVOKED';
export type AvailabilityStatus = 'AVAILABLE' | 'BUSY' | 'UNAVAILABLE' | 'DO_NOT_DISTURB';
export type NotificationChannel = 'SMS' | 'PUSH' | 'EMAIL' | 'ALL';
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'EXPIRED' | 'CANCELLED';

export interface EmergencyContact {
  id: string;
  fullName: string;
  relationship: string;
  phoneNumber: string;
  email: string | null;
  priorityTier: PriorityTier;
  priorityOrder: number | null;
  verificationStatus: VerificationStatus;
  verifiedAt: string | null;
  consentStatus: ConsentStatus;
  consentRespondedAt: string | null;
  availabilityStatus: AvailabilityStatus;
  notifyOnSos: boolean;
  notifyOnJourney: boolean;
  notifyOnMissedCheckin: boolean;
  preferredChannel: NotificationChannel;
  active: boolean;
  sosEligible: boolean;
  liveLocationSharingEligible: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface CreateContactPayload {
  fullName: string;
  relationship: string;
  phoneNumber: string;
  email?: string | null;
  priorityTier: PriorityTier;
  notifyOnSos?: boolean;
  notifyOnJourney?: boolean;
  notifyOnMissedCheckin?: boolean;
  preferredChannel?: NotificationChannel;
}

export interface UpdateContactPayload {
  fullName?: string;
  relationship?: string;
  phoneNumber?: string;
  email?: string | null;
  priorityTier?: PriorityTier;
  availabilityStatus?: AvailabilityStatus;
  notifyOnSos?: boolean;
  notifyOnJourney?: boolean;
  notifyOnMissedCheckin?: boolean;
  preferredChannel?: NotificationChannel;
  active?: boolean;
}

export interface ContactInvitationResult {
  invitationId: string;
  contactId: string;
  invitationStatus: InvitationStatus;
  consentStatus: ConsentStatus;
  expiresAt: string;
  devMockNotificationAdapter: boolean;
  devInvitationToken: string | null;
}

export async function listContacts(): Promise<ApiResponse<EmergencyContact[]>> {
  const res = await apiClient.get<ApiResponse<EmergencyContact[]>>('/contacts');
  return res.data;
}

export async function getContact(contactId: string): Promise<ApiResponse<EmergencyContact>> {
  const res = await apiClient.get<ApiResponse<EmergencyContact>>(`/contacts/${contactId}`);
  return res.data;
}

export async function createContact(
  payload: CreateContactPayload,
): Promise<ApiResponse<EmergencyContact>> {
  const res = await apiClient.post<ApiResponse<EmergencyContact>>('/contacts', payload);
  return res.data;
}

export async function updateContact(
  contactId: string,
  payload: UpdateContactPayload,
): Promise<ApiResponse<EmergencyContact>> {
  const res = await apiClient.patch<ApiResponse<EmergencyContact>>(`/contacts/${contactId}`, payload);
  return res.data;
}

export async function deleteContact(contactId: string): Promise<ApiResponse<null>> {
  const res = await apiClient.delete<ApiResponse<null>>(`/contacts/${contactId}`);
  return res.data;
}

export async function reorderContactPriorities(
  orderedContactIds: string[],
): Promise<ApiResponse<EmergencyContact[]>> {
  const res = await apiClient.patch<ApiResponse<EmergencyContact[]>>('/contacts/priorities', {
    orderedContactIds,
  });
  return res.data;
}

export async function sendContactVerificationOtp(
  contactId: string,
): Promise<ApiResponse<OtpDispatchData>> {
  const res = await apiClient.post<ApiResponse<OtpDispatchData>>(`/contacts/${contactId}/verify/send`);
  return res.data;
}

export async function confirmContactVerificationOtp(
  contactId: string,
  otp: string,
): Promise<ApiResponse<EmergencyContact>> {
  const res = await apiClient.post<ApiResponse<EmergencyContact>>(
    `/contacts/${contactId}/verify/confirm`,
    { otp },
  );
  return res.data;
}

export async function sendContactInvitation(
  contactId: string,
): Promise<ApiResponse<ContactInvitationResult>> {
  const res = await apiClient.post<ApiResponse<ContactInvitationResult>>(`/contacts/${contactId}/invite`);
  return res.data;
}

export async function revokeContactConsent(
  contactId: string,
): Promise<ApiResponse<EmergencyContact>> {
  const res = await apiClient.post<ApiResponse<EmergencyContact>>(
    `/contacts/${contactId}/consent/revoke`,
  );
  return res.data;
}

export async function respondToContactInvitation(payload: {
  token: string;
  action: 'ACCEPT' | 'DECLINE';
}): Promise<ApiResponse<null>> {
  const res = await apiClient.post<ApiResponse<null>>('/contacts/invitations/respond', payload);
  return res.data;
}
