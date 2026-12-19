import { apiClient, ApiResponse } from './api';

export interface GeocodingPlaceDto {
  displayName: string;
  shortName: string;
  latitude: number;
  longitude: number;
  category: string;
  type: string;
  countryCode: string;
  attribution: string;
}

export async function searchPlaces(query: string, limit = 5): Promise<GeocodingPlaceDto[]> {
  const res = await apiClient.get<ApiResponse<GeocodingPlaceDto[]>>('/geocoding/search', {
    params: { q: query, limit },
  });
  if (!res.data.success) {
    throw new Error(res.data.message || 'Geocoding search failed');
  }
  return res.data.data || [];
}

export async function reverseGeocode(lat: number, lng: number): Promise<GeocodingPlaceDto> {
  const res = await apiClient.get<ApiResponse<GeocodingPlaceDto>>('/geocoding/reverse', {
    params: { lat, lng },
  });
  if (!res.data.success || !res.data.data) {
    throw new Error(res.data.message || 'Reverse geocoding failed');
  }
  return res.data.data;
}
