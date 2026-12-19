import { apiClient, ApiResponse } from './api';

export type VerificationStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface SafetyObservationDto {
  id: string;
  segmentGeohash: string;
  areaName: string | null;
  lightingScore: number | null;
  cctvScore: number | null;
  policeVerified: boolean;
  policeOperational24x7: boolean;
  policePublicAccessible: boolean;
  policeDistanceMeters: number | null;
  hospitalVerified: boolean;
  hospitalOperational24x7: boolean;
  hospitalPublicAccessible: boolean;
  hospitalDistanceMeters: number | null;
  publicActivityScore: number | null;
  seriousHazard: boolean;
  hazardDescription: string | null;
  observedAt: string;
  expiresAt: string;
  sourceType: string;
  verificationStatus: VerificationStatus;
  provenance: string | null;
  evidenceNote: string | null;
  evidenceUrl: string | null;
  submittedByUserId: string | null;
  reviewedByUserId: string | null;
  reviewedAt: string | null;
  reviewNote: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateObservationRequest {
  areaName?: string;
  latitude: number;
  longitude: number;
  lightingScore?: number;
  cctvScore?: number;
  policeVerified: boolean;
  policeOperational24x7: boolean;
  policePublicAccessible: boolean;
  policeDistanceMeters?: number;
  hospitalVerified: boolean;
  hospitalOperational24x7: boolean;
  hospitalPublicAccessible: boolean;
  hospitalDistanceMeters?: number;
  publicActivityScore?: number;
  seriousHazard: boolean;
  hazardDescription?: string;
  provenance?: string;
  evidenceNote?: string;
  evidenceUrl?: string;
  ttlDays?: number;
}

export interface ReviewObservationRequest {
  decision: 'APPROVED' | 'REJECTED';
  reviewNote?: string;
}

export interface OverpassIngestRequest {
  south: number;
  west: number;
  north: number;
  east: number;
}

export async function submitSafetyObservation(
  payload: CreateObservationRequest,
): Promise<SafetyObservationDto> {
  const res = await apiClient.post<ApiResponse<SafetyObservationDto>>(
    '/safety/observations',
    payload,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to submit safety observation');
  }
  return res.data.data;
}

export async function getMySafetyObservations(): Promise<SafetyObservationDto[]> {
  const res = await apiClient.get<ApiResponse<SafetyObservationDto[]>>(
    '/safety/observations/mine',
  );
  return res.data.data || [];
}

export async function getAreaSafetyObservations(
  lat: number,
  lng: number,
): Promise<SafetyObservationDto[]> {
  const res = await apiClient.get<ApiResponse<SafetyObservationDto[]>>(
    '/safety/observations/area',
    { params: { lat, lng } },
  );
  return res.data.data || [];
}

export async function getPendingSafetyObservations(): Promise<SafetyObservationDto[]> {
  const res = await apiClient.get<ApiResponse<SafetyObservationDto[]>>(
    '/safety/observations/pending',
  );
  return res.data.data || [];
}

export async function reviewSafetyObservation(
  id: string,
  payload: ReviewObservationRequest,
): Promise<SafetyObservationDto> {
  const res = await apiClient.post<ApiResponse<SafetyObservationDto>>(
    `/safety/observations/${id}/review`,
    payload,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to review safety observation');
  }
  return res.data.data;
}

export async function ingestOsmObservations(
  payload: OverpassIngestRequest,
): Promise<SafetyObservationDto[]> {
  const res = await apiClient.post<ApiResponse<SafetyObservationDto[]>>(
    '/safety/observations/ingest/osm',
    payload,
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to ingest OSM Overpass observations');
  }
  return res.data.data;
}

export interface PbfCoverageDto {
  datasetName: string;
  available: boolean;
  fileSizeBytes: number;
  south?: number;
  west?: number;
  north?: number;
  east?: number;
  coverageDisclaimer: string;
}

export interface SafetyImportRunDto {
  id: string;
  datasetName: string;
  importMode: 'FULL_DATASET' | 'BOUNDED_BBOX';
  bboxSouth?: number;
  bboxWest?: number;
  bboxNorth?: number;
  bboxEast?: number;
  status: 'RUNNING' | 'COMPLETED' | 'FAILED';
  totalBlocksScanned: number;
  lastProcessedBlock: number;
  featuresExtracted: number;
  observationsInserted: number;
  duplicatesSkipped: number;
  batchesCommitted: number;
  errorMessage?: string;
  startedAt: string;
  completedAt?: string;
}

export interface PbfIngestRequest {
  south?: number;
  west?: number;
  north?: number;
  east?: number;
  resumeRunId?: string;
}

export async function getPbfCoverage(): Promise<PbfCoverageDto> {
  const res = await apiClient.get<ApiResponse<PbfCoverageDto>>(
    '/safety/observations/ingest/pbf/coverage',
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to fetch PBF coverage');
  }
  return res.data.data;
}

export async function listPbfImportRuns(): Promise<SafetyImportRunDto[]> {
  const res = await apiClient.get<ApiResponse<SafetyImportRunDto[]>>(
    '/safety/observations/ingest/pbf/runs',
  );
  return res.data.data || [];
}

export async function startPbfImport(
  payload?: PbfIngestRequest,
): Promise<SafetyImportRunDto> {
  const res = await apiClient.post<ApiResponse<SafetyImportRunDto>>(
    '/safety/observations/ingest/pbf',
    payload || {},
  );
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Failed to start local PBF import');
  }
  return res.data.data;
}
