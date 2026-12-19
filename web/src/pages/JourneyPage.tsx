import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  Navigation,
  AlertTriangle,
  ShieldCheck,
  Share2,
  Play,
  CheckCircle2,
  MapPin,
  Lock,
  Search,
  Loader2,
  LocateFixed,
  XCircle,
} from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { SafeRouteMap } from '../components/SafeRouteMap';
import { describeSafetyConfidence } from '../utils/safetyConfidence';
import { acquireCurrentLocation, GeolocationAcquisitionError } from '../utils/geolocation';
import { GeocodingPlaceDto, reverseGeocode, searchPlaces } from '../services/geocodingApi';
import {
  JourneyDetailDto,
  JourneyDto,
  planJourney,
  listJourneys,
  getJourneyDetail,
  startJourney,
  completeJourney,
  cancelJourney,
  ingestLocation,
  placeIncidentHold,
  createLocationShare,
  revokeLocationShare,
} from '../services/journeysApi';
import { extractApiError, listContacts, EmergencyContact } from '../services/api';

interface ResolvedPlace {
  lat: number;
  lng: number;
  label: string;
}

export function JourneyPage() {
  const [originMode, setOriginMode] = useState<'current' | 'search'>('current');
  const [currentOrigin, setCurrentOrigin] = useState<ResolvedPlace | null>(null);
  const [locating, setLocating] = useState(false);
  const [geoStatus, setGeoStatus] = useState<string>('');
  const [geoError, setGeoError] = useState<string | null>(null);

  const [originQuery, setOriginQuery] = useState('');
  const [originSuggestions, setOriginSuggestions] = useState<GeocodingPlaceDto[]>([]);
  const [originSearching, setOriginSearching] = useState(false);
  const [selectedOriginPlace, setSelectedOriginPlace] = useState<ResolvedPlace | null>(null);

  const [destQuery, setDestQuery] = useState('');
  const [destSuggestions, setDestSuggestions] = useState<GeocodingPlaceDto[]>([]);
  const [destSearching, setDestSearching] = useState(false);
  const [selectedDest, setSelectedDest] = useState<ResolvedPlace | null>(null);

  const [profile, setProfile] = useState('foot');

  const [detail, setDetail] = useState<JourneyDetailDto | null>(null);
  const [history, setHistory] = useState<JourneyDto[]>([]);
  const [contacts, setContacts] = useState<EmergencyContact[]>([]);
  const [selectedRouteId, setSelectedRouteId] = useState<string | undefined>(undefined);
  const [selectedContactId, setSelectedContactId] = useState<string>('');
  const [createdActivationToken, setCreatedActivationToken] = useState<string | null>(null);

  const [currentPos, setCurrentPos] = useState<{ lat: number; lng: number } | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const detectCurrentLocation = useCallback(async (forceFresh = false): Promise<ResolvedPlace | null> => {
    setLocating(true);
    setGeoError(null);
    setGeoStatus('Acquiring current device location...');
    try {
      const loc = await acquireCurrentLocation({
        maximumAgeMs: forceFresh ? 0 : 15_000,
        timeoutMs: 10_000,
      });
      setCurrentPos({ lat: loc.latitude, lng: loc.longitude });
      let label = `Current GPS location (±${Math.round(loc.accuracyMeters)}m)`;
      try {
        const rev = await reverseGeocode(loc.latitude, loc.longitude);
        label = rev.shortName || rev.displayName || label;
      } catch {
        // Reverse geocoding failure must not block valid GPS coordinates
      }
      const resolved: ResolvedPlace = { lat: loc.latitude, lng: loc.longitude, label };
      setCurrentOrigin(resolved);
      setGeoStatus(`${label} (±${Math.round(loc.accuracyMeters)}m)`);
      return resolved;
    } catch (err: unknown) {
      const msg =
        err instanceof GeolocationAcquisitionError
          ? err.message
          : 'Unable to acquire device location. Switch to Search Starting Place.';
      setCurrentOrigin(null);
      setGeoStatus('');
      setGeoError(msg);
      return null;
    } finally {
      setLocating(false);
    }
  }, []);

  const [searchParams] = useSearchParams();
  const requestedJourneyId = searchParams.get('journeyId');
  const lastWatchUploadRef = useRef<number>(0);

  useEffect(() => {
    void detectCurrentLocation(false);
    void (async () => {
      try {
        const [jList, cList] = await Promise.all([listJourneys(), listContacts()]);
        setHistory(jList);
        setContacts(cList.data || []);
        const targetId =
          requestedJourneyId && jList.some((j) => j.id === requestedJourneyId)
            ? requestedJourneyId
            : jList[0]?.id;
        if (targetId) {
          const latest = await getJourneyDetail(targetId);
          setDetail(latest);
          setSelectedRouteId(latest.journey.selectedRouteId);
        }
      } catch (err: unknown) {
        setError(extractApiError(err));
      }
    })();
  }, [detectCurrentLocation, requestedJourneyId]);

  useEffect(() => {
    if (detail?.journey.status !== 'ACTIVE' || typeof navigator === 'undefined' || !navigator.geolocation) {
      return;
    }
    const journeyId = detail.journey.id;
    const watchId = navigator.geolocation.watchPosition(
      (pos) => {
        const now = Date.now();
        if (now - lastWatchUploadRef.current < 5000) return;
        const { latitude, longitude, accuracy, speed } = pos.coords;
        if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || accuracy > 250) return;
        lastWatchUploadRef.current = now;
        setCurrentPos({ lat: latitude, lng: longitude });
        void ingestLocation(journeyId, {
          latitude,
          longitude,
          accuracyMeters: accuracy,
          speedMps: speed ?? undefined,
        }).then(async () => {
          const updated = await getJourneyDetail(journeyId);
          setDetail(updated);
        }).catch(() => {
          // Non-fatal background watch update failure; manual ping remains available
        });
      },
      () => {
        // Watch errors handled cleanly; manual ping remains available
      },
      { enableHighAccuracy: true, maximumAge: 5000, timeout: 10000 },
    );
    return () => {
      navigator.geolocation.clearWatch(watchId);
    };
  }, [detail?.journey.id, detail?.journey.status]);

  const handleOriginQueryChange = (val: string) => {
    setOriginQuery(val);
    setSelectedOriginPlace(null);
    setOriginSuggestions([]);
    setError(null);
  };

  const handleDestQueryChange = (val: string) => {
    setDestQuery(val);
    setSelectedDest(null);
    setDestSuggestions([]);
    setError(null);
  };

  const handleSearchOrigin = async () => {
    const trimmed = originQuery.trim();
    setError(null);
    setNotice(null);
    if (trimmed.length < 2) {
      setOriginSuggestions([]);
      setError('Enter at least 2 characters to search for a starting place.');
      return;
    }
    setOriginSearching(true);
    try {
      const places = await searchPlaces(trimmed, 5);
      if (places.length === 0) {
        setOriginSuggestions([]);
        setError(`No matching starting place found for "${trimmed}". Try a more specific locality, landmark, or address.`);
        return;
      }
      if (places.length === 1) {
        const chosen = places[0];
        const label = chosen.shortName || chosen.displayName;
        setSelectedOriginPlace({ lat: chosen.latitude, lng: chosen.longitude, label });
        setOriginQuery(label);
        setOriginSuggestions([]);
      } else {
        setOriginSuggestions(places);
      }
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Starting place search is temporarily unavailable.');
      setOriginSuggestions([]);
    } finally {
      setOriginSearching(false);
    }
  };

  const handleSearchDest = async () => {
    const trimmed = destQuery.trim();
    setError(null);
    setNotice(null);
    if (trimmed.length < 2) {
      setDestSuggestions([]);
      setError('Enter at least 2 characters to search for a destination.');
      return;
    }
    setDestSearching(true);
    try {
      const places = await searchPlaces(trimmed, 5);
      if (places.length === 0) {
        setDestSuggestions([]);
        setError(`No matching destination found for "${trimmed}". Try a more specific locality, landmark, or address.`);
        return;
      }
      if (places.length === 1) {
        const chosen = places[0];
        const label = chosen.shortName || chosen.displayName;
        setSelectedDest({ lat: chosen.latitude, lng: chosen.longitude, label });
        setDestQuery(label);
        setDestSuggestions([]);
      } else {
        setDestSuggestions(places);
      }
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Destination search is temporarily unavailable.');
      setDestSuggestions([]);
    } finally {
      setDestSearching(false);
    }
  };

  const resolveTypedPlace = async (
    query: string,
    kind: 'origin' | 'destination',
  ): Promise<ResolvedPlace | null> => {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setError(`Please enter a ${kind} place name, address, or landmark.`);
      return null;
    }
    const matches = await searchPlaces(trimmed, 5);
    if (matches.length === 0) {
      setError(
        `No matching ${kind} found for "${trimmed}". Try a more specific Indian locality, landmark, or address.`,
      );
      return null;
    }
    const exact = matches.find(
      (m) =>
        m.shortName.toLowerCase() === trimmed.toLowerCase() ||
        m.displayName.toLowerCase() === trimmed.toLowerCase(),
    );
    if (matches.length === 1 || exact) {
      const chosen = exact ?? matches[0];
      return {
        lat: chosen.latitude,
        lng: chosen.longitude,
        label: chosen.shortName || chosen.displayName,
      };
    }
    if (kind === 'origin') {
      setOriginSuggestions(matches);
    } else {
      setDestSuggestions(matches);
    }
    setError(`Multiple places match "${trimmed}". Please select the exact ${kind} from the suggestions.`);
    return null;
  };

  const handlePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setNotice(null);
    setLoading(true);
    try {
      let origin: ResolvedPlace | null = null;
      if (originMode === 'current') {
        origin = await detectCurrentLocation(true);
        if (!origin) {
          setError('Current location could not be acquired. Enable location access or switch to Search Starting Place.');
          return;
        }
      } else {
        origin = selectedOriginPlace ?? (await resolveTypedPlace(originQuery, 'origin'));
        if (!origin) return;
        setSelectedOriginPlace(origin);
      }

      let dest = selectedDest;
      if (!dest) {
        dest = await resolveTypedPlace(destQuery, 'destination');
        if (!dest) return;
        setSelectedDest(dest);
        setDestSuggestions([]);
      }

      const res = await planJourney({
        originLat: origin.lat,
        originLng: origin.lng,
        originLabel: origin.label,
        destinationLat: dest.lat,
        destinationLng: dest.lng,
        destinationLabel: dest.label,
        profile,
      });
      setDetail(res);
      setSelectedRouteId(res.journey.selectedRouteId);
      setHistory((prev) => [res.journey, ...prev]);
      setNotice('Routes calculated with balanced 45/35/20 scoring.');
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to calculate routes');
    } finally {
      setLoading(false);
    }
  };

  const handleStart = async () => {
    if (!detail) return;
    setError(null);
    try {
      await startJourney(detail.journey.id, selectedRouteId);
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Journey is now ACTIVE. Continuous browser GPS watch enabled while this tab remains open.');
    } catch (err: unknown) {
      setError(extractApiError(err));
    }
  };

  const handleComplete = async () => {
    if (!detail) return;
    setError(null);
    try {
      await completeJourney(detail.journey.id);
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Journey completed. Active shares revoked; raw GPS expires 24h after completion.');
    } catch (err: unknown) {
      setError(extractApiError(err));
    }
  };

  const handleCancel = async () => {
    if (!detail) return;
    setError(null);
    try {
      await cancelJourney(detail.journey.id);
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Journey cancelled. Active shares revoked.');
    } catch (err: unknown) {
      setError(extractApiError(err));
    }
  };

  const handleSendPositionPing = async () => {
    if (!detail) return;
    try {
      const loc = await acquireCurrentLocation({ maximumAgeMs: 0, timeoutMs: 8000 });
      setCurrentPos({ lat: loc.latitude, lng: loc.longitude });
      await ingestLocation(detail.journey.id, {
        latitude: loc.latitude,
        longitude: loc.longitude,
        accuracyMeters: loc.accuracyMeters,
      });
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice(`Location reading ingested (±${Math.round(loc.accuracyMeters)}m).`);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Location ingestion failed');
    }
  };

  const handleIncidentHold = async () => {
    if (!detail) return;
    try {
      await placeIncidentHold(detail.journey.id, 'SOS', 'User requested SOS evidence preservation');
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Incident evidence hold placed. Raw GPS will not be purged during hold.');
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to place incident hold');
    }
  };

  const handleCreateShare = async () => {
    if (!detail || !selectedContactId) return;
    setError(null);
    try {
      const res = await createLocationShare(detail.journey.id, selectedContactId, 4);
      setCreatedActivationToken(res.activationToken);
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Restricted share created. Share the activation link securely with your contact.');
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Unable to create location share');
    }
  };

  const handleRevokeShare = async (shareId: string) => {
    if (!detail) return;
    try {
      const res = await revokeLocationShare(detail.journey.id, shareId);
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice(
        res.barrierSatisfied
          ? 'Share revoked and all delivery barriers verified.'
          : 'Share revocation committed; barrier verification pending.',
      );
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Failed to revoke share');
    }
  };

  const eligibleContacts = contacts.filter((c) => c.liveLocationSharingEligible);
  const mapOrigin = detail
    ? { lat: detail.journey.originLat, lng: detail.journey.originLng }
    : originMode === 'current'
      ? currentOrigin
        ? { lat: currentOrigin.lat, lng: currentOrigin.lng }
        : undefined
      : selectedOriginPlace
        ? { lat: selectedOriginPlace.lat, lng: selectedOriginPlace.lng }
        : undefined;
  const mapDestination = detail
    ? { lat: detail.journey.destinationLat, lng: detail.journey.destinationLng }
    : selectedDest
      ? { lat: selectedDest.lat, lng: selectedDest.lng }
      : undefined;

  return (
    <AppShell>
      <div className="max-w-6xl mx-auto px-6 py-8 space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-slate-900 flex items-center gap-2">
              <Navigation className="h-6 w-6 text-indigo-600" />
              Smart SafeRoute Navigation &amp; Live Tracking
            </h1>
            <p className="text-sm text-slate-600">
              Balanced routing (45% Safety · 35% Time · 20% Distance). Safety scores are comparative estimates, never guarantees.
            </p>
          </div>
          <button
            type="button"
            onClick={() => {
              setOriginMode('current');
              void detectCurrentLocation(true);
            }}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            {locating ? <Loader2 className="h-4 w-4 animate-spin text-indigo-600" /> : <LocateFixed className="h-4 w-4 text-indigo-600" />}
            Use My Current Location
          </button>
        </div>

        {error && <div className="rounded-xl bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">{error}</div>}
        {notice && <div className="rounded-xl bg-indigo-50 border border-indigo-200 px-4 py-3 text-sm text-indigo-900">{notice}</div>}

        {detail?.journey.deviationActive && (
          <div className="rounded-xl bg-amber-50 border border-amber-300 px-4 py-3 text-sm text-amber-900 flex items-center gap-2">
            <AlertTriangle className="h-5 w-5 text-amber-600 shrink-0" />
            <span>
              <strong>Route Deviation Detected:</strong> 3 consecutive qualifying GPS readings exceeded the 75m corridor.
            </span>
          </div>
        )}

        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <form onSubmit={(e) => void handlePlan(e)} className="bg-white rounded-2xl border border-slate-200 p-5 space-y-4">
            <h2 className="font-semibold text-slate-900">Plan SafeRoute Journey</h2>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <label className="text-xs font-semibold uppercase tracking-wide text-slate-600">
                  Starting Location
                </label>
                <div className="flex gap-1 text-xs">
                  <button
                    type="button"
                    onClick={() => {
                      setOriginMode('current');
                      void detectCurrentLocation(true);
                    }}
                    className={`rounded-md px-2 py-1 font-medium cursor-pointer ${
                      originMode === 'current'
                        ? 'bg-indigo-100 text-indigo-800'
                        : 'text-slate-600 hover:bg-slate-100'
                    }`}
                  >
                    Current GPS
                  </button>
                  <button
                    type="button"
                    onClick={() => setOriginMode('search')}
                    className={`rounded-md px-2 py-1 font-medium cursor-pointer ${
                      originMode === 'search'
                        ? 'bg-indigo-100 text-indigo-800'
                        : 'text-slate-600 hover:bg-slate-100'
                    }`}
                  >
                    Search Place
                  </button>
                </div>
              </div>

              {originMode === 'current' ? (
                <div className="rounded-xl border border-slate-200 bg-slate-50 p-3 text-xs space-y-1.5">
                  <div className="flex items-center gap-1.5 font-medium text-slate-800">
                    {locating ? (
                      <>
                        <Loader2 className="h-3.5 w-3.5 animate-spin text-indigo-600" />
                        <span>Acquiring device location...</span>
                      </>
                    ) : currentOrigin ? (
                      <>
                        <MapPin className="h-3.5 w-3.5 text-emerald-600 shrink-0" />
                        <span>{geoStatus}</span>
                      </>
                    ) : (
                      <>
                        <AlertTriangle className="h-3.5 w-3.5 text-amber-600 shrink-0" />
                        <span>Current location not yet available</span>
                      </>
                    )}
                  </div>
                  {geoError && (
                    <div className="text-amber-800 space-y-1">
                      <p>{geoError}</p>
                      <button
                        type="button"
                        onClick={() => setOriginMode('search')}
                        className="font-semibold text-indigo-700 underline cursor-pointer"
                      >
                        Search starting place manually instead
                      </button>
                    </div>
                  )}
                </div>
              ) : (
                <div className="relative space-y-1">
                  <div className="flex gap-1.5">
                    <div className="relative flex-1">
                      <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
                      <input
                        value={originQuery}
                        onChange={(e) => handleOriginQueryChange(e.target.value)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            e.preventDefault();
                            void handleSearchOrigin();
                          }
                        }}
                        placeholder="Search starting locality, station, or address..."
                        aria-label="Starting place search"
                        className="w-full rounded-lg border border-slate-300 pl-9 pr-3 py-2 text-sm"
                      />
                    </div>
                    <button
                      type="button"
                      onClick={() => void handleSearchOrigin()}
                      disabled={originSearching}
                      aria-label="Search starting place"
                      className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50 cursor-pointer"
                    >
                      {originSearching ? <Loader2 className="h-3.5 w-3.5 animate-spin text-indigo-600" /> : 'Search'}
                    </button>
                  </div>
                  {selectedOriginPlace && (
                    <div className="text-[11px] text-emerald-700 font-medium">
                      Selected: {selectedOriginPlace.label}
                    </div>
                  )}
                  {originSuggestions.length > 0 && (
                    <ul className="max-h-48 overflow-y-auto rounded-xl border border-slate-200 bg-white divide-y divide-slate-100 shadow-sm">
                      {originSuggestions.map((place, idx) => (
                        <li key={`${place.latitude}-${place.longitude}-${idx}`}>
                          <button
                            type="button"
                            onClick={() => {
                              const label = place.shortName || place.displayName;
                              setSelectedOriginPlace({ lat: place.latitude, lng: place.longitude, label });
                              setOriginQuery(label);
                              setOriginSuggestions([]);
                            }}
                            className="w-full text-left px-3 py-2 hover:bg-indigo-50 cursor-pointer"
                          >
                            <div className="text-xs font-semibold text-slate-900">{place.shortName}</div>
                            <div className="text-[11px] text-slate-500 truncate">{place.displayName}</div>
                          </button>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-semibold uppercase tracking-wide text-slate-600">
                Destination
              </label>
              <div className="flex gap-1.5">
                <div className="relative flex-1">
                  <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
                  <input
                    value={destQuery}
                    onChange={(e) => handleDestQueryChange(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter') {
                        e.preventDefault();
                        void handleSearchDest();
                      }
                    }}
                    placeholder="Search Indian address, landmark, station, airport..."
                    aria-label="Destination search"
                    className="w-full rounded-lg border border-slate-300 pl-9 pr-3 py-2 text-sm"
                  />
                </div>
                <button
                  type="button"
                  onClick={() => void handleSearchDest()}
                  disabled={destSearching}
                  aria-label="Search destination"
                  className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50 cursor-pointer"
                >
                  {destSearching ? <Loader2 className="h-3.5 w-3.5 animate-spin text-indigo-600" /> : 'Search'}
                </button>
              </div>
              {selectedDest && (
                <div className="text-[11px] text-emerald-700 font-medium">
                  Selected: {selectedDest.label}
                </div>
              )}
              {destSuggestions.length > 0 && (
                <ul className="max-h-52 overflow-y-auto rounded-xl border border-slate-200 bg-white divide-y divide-slate-100 shadow-sm">
                  {destSuggestions.map((place, idx) => (
                    <li key={`${place.latitude}-${place.longitude}-${idx}`}>
                      <button
                        type="button"
                        onClick={() => {
                          const label = place.shortName || place.displayName;
                          setSelectedDest({ lat: place.latitude, lng: place.longitude, label });
                          setDestQuery(label);
                          setDestSuggestions([]);
                        }}
                        className="w-full text-left px-3 py-2 hover:bg-indigo-50 cursor-pointer"
                      >
                        <div className="text-xs font-semibold text-slate-900">{place.shortName}</div>
                        <div className="text-[11px] text-slate-500 truncate">{place.displayName}</div>
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="space-y-1">
              <label className="text-xs font-semibold uppercase tracking-wide text-slate-600">
                Travel Mode
              </label>
              <select
                value={profile}
                onChange={(e) => setProfile(e.target.value)}
                aria-label="Travel Mode"
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
              >
                <option value="foot">Walking (foot)</option>
                <option value="car">Cab / Driving (car)</option>
              </select>
            </div>

            <button
              type="submit"
              disabled={loading || locating}
              className="w-full rounded-xl bg-indigo-600 text-white py-2.5 text-sm font-medium hover:bg-indigo-700 disabled:opacity-50 cursor-pointer"
            >
              {loading ? 'Calculating Routes...' : 'Calculate SafeRoute'}
            </button>

            <div className="text-[11px] text-slate-400">
              Place search powered by OpenStreetMap Nominatim (© OpenStreetMap contributors).
            </div>

            {detail && (
              <div className="pt-3 border-t border-slate-200 space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
                  <span>
                    Journey Status: <span className="text-indigo-700">{detail.journey.status}</span>
                  </span>
                  {detail.journey.incidentHold && (
                    <span className="inline-flex items-center gap-1 rounded-full bg-rose-100 px-2 py-0.5 text-[11px] font-semibold text-rose-800">
                      <Lock className="h-3 w-3" /> Evidence Hold Active
                    </span>
                  )}
                </div>
                <div className="flex flex-wrap gap-2">
                  {detail.journey.status === 'PLANNED' && (
                    <button type="button" onClick={() => void handleStart()} className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 text-white px-3 py-1.5 text-xs font-medium cursor-pointer">
                      <Play className="h-3.5 w-3.5" /> Start Journey
                    </button>
                  )}
                  {detail.journey.status === 'ACTIVE' && (
                    <>
                      <button type="button" onClick={() => void handleSendPositionPing()} className="inline-flex items-center gap-1 rounded-lg bg-indigo-600 text-white px-3 py-1.5 text-xs font-medium cursor-pointer">
                        <MapPin className="h-3.5 w-3.5" /> Send GPS Ping
                      </button>
                      <button type="button" onClick={() => void handleComplete()} className="inline-flex items-center gap-1 rounded-lg bg-slate-800 text-white px-3 py-1.5 text-xs font-medium cursor-pointer">
                        <CheckCircle2 className="h-3.5 w-3.5" /> Complete
                      </button>
                    </>
                  )}
                  {(detail.journey.status === 'PLANNED' || detail.journey.status === 'ACTIVE') && (
                    <button type="button" onClick={() => void handleCancel()} className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white text-slate-700 px-3 py-1.5 text-xs font-medium hover:bg-slate-50 cursor-pointer">
                      <XCircle className="h-3.5 w-3.5" /> Cancel
                    </button>
                  )}
                  <button
                    type="button"
                    disabled={detail.journey.incidentHold}
                    onClick={() => void handleIncidentHold()}
                    className="inline-flex items-center gap-1 rounded-lg bg-rose-600 text-white px-3 py-1.5 text-xs font-medium disabled:opacity-50 cursor-pointer"
                  >
                    <Lock className="h-3.5 w-3.5" /> {detail.journey.incidentHold ? 'Evidence Hold Active' : 'SOS Evidence Hold'}
                  </button>
                </div>
              </div>
            )}
          </form>

          <div className="lg:col-span-2 space-y-4">
            <SafeRouteMap
              origin={mapOrigin}
              destination={mapDestination}
              currentPosition={currentPos ?? (detail?.latestLocation ? { lat: detail.latestLocation.latitude, lng: detail.latestLocation.longitude } : null)}
              routes={detail?.routes ?? []}
              selectedRouteId={selectedRouteId}
            />

            {detail && (
              <div className="bg-white rounded-2xl border border-slate-200 p-5 space-y-3">
                <h3 className="font-semibold text-slate-900">Route Alternatives &amp; Safety Confidence</h3>
                <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                  {detail.routes.map((r) => (
                    <button
                      key={r.id}
                      type="button"
                      onClick={() => setSelectedRouteId(r.id)}
                      className={`text-left rounded-xl border p-3.5 transition-colors cursor-pointer ${
                        (selectedRouteId ?? detail.journey.selectedRouteId) === r.id
                          ? 'border-indigo-600 bg-indigo-50/40'
                          : 'border-slate-200 hover:bg-slate-50'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="text-sm font-semibold text-slate-900">Score {r.balancedScore}</span>
                        <span className="text-xs text-slate-500">{Math.round(r.distanceMeters)}m · {Math.round(r.durationSeconds / 60)}m</span>
                      </div>
                      <div className="mt-1 text-xs text-slate-600">
                        Est. Safety: {r.rawSafetyScore} · Time: {r.normalizedTimeScore} · Dist: {r.normalizedDistanceScore}
                      </div>
                      <div className="mt-1 text-xs text-slate-500">
                        Data Confidence: {Math.round(r.confidenceScore * 100)}% ({r.providerName})
                      </div>
                      {r.confidenceScore <= 0 && (
                        <div className="mt-1.5 inline-block rounded-md bg-amber-100 px-2 py-0.5 text-[11px] font-semibold text-amber-900">
                          Insufficient safety data — ranked by time/distance only
                        </div>
                      )}
                      {(() => {
                        const conf = describeSafetyConfidence(r.confidenceScore, r.missingDataIndicators);
                        return (
                          <div
                            className={`mt-1.5 rounded-lg px-2 py-1 text-[11px] font-medium ${
                              conf.level === 'UNAVAILABLE' || conf.level === 'LOW'
                                ? 'bg-amber-50 text-amber-900 border border-amber-200'
                                : 'bg-slate-50 text-slate-700 border border-slate-200'
                            }`}
                          >
                            {conf.bannerMessage}
                          </div>
                        );
                      })()}
                      {r.hazardWarningRequired && (
                        <div className="mt-1.5 text-xs font-medium text-rose-700">
                          Hazard Warning {r.hazardExcluded ? '(Excluded)' : ''}
                        </div>
                      )}
                      {r.missingDataIndicators && (
                        <div className="mt-1 text-[11px] text-amber-700 truncate" title={r.missingDataIndicators}>
                          Missing: {r.missingDataIndicators}
                        </div>
                      )}
                    </button>
                  ))}
                </div>

                <div className="pt-4 border-t border-slate-200 space-y-3">
                  <h3 className="font-semibold text-slate-900 flex items-center gap-2">
                    <Share2 className="h-4 w-4 text-indigo-600" />
                    Restricted Emergency-Contact Live Sharing
                  </h3>
                  <div className="flex flex-wrap gap-2">
                    <select
                      value={selectedContactId}
                      onChange={(e) => setSelectedContactId(e.target.value)}
                      className="rounded-lg border border-slate-300 px-3 py-2 text-sm min-w-56"
                    >
                      <option value="">Select eligible contact (verified + consented)...</option>
                      {eligibleContacts.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.fullName} ({c.priorityTier})
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      onClick={() => void handleCreateShare()}
                      disabled={!selectedContactId}
                      className="rounded-lg bg-indigo-600 text-white px-4 py-2 text-sm font-medium disabled:opacity-50 cursor-pointer"
                    >
                      Create Share Link
                    </button>
                  </div>

                  {createdActivationToken && (
                    <div className="rounded-xl bg-slate-50 border border-slate-200 p-3 text-xs space-y-1">
                      <div className="font-semibold text-slate-700">Single-Use Recipient Activation URL:</div>
                      <code className="block break-all text-indigo-700">
                        {`${window.location.origin}/share/${createdActivationToken}`}
                      </code>
                    </div>
                  )}

                  {detail.shares.length > 0 && (
                    <div className="space-y-2">
                      {detail.shares.map((s) => (
                        <div key={s.id} className="flex items-center justify-between rounded-lg border border-slate-200 px-3 py-2 text-xs">
                          <span>
                            Share {s.id.slice(0, 8)} · State: <strong>{s.revocationState}</strong> · Epoch {s.authVersion}
                          </span>
                          {s.revocationState === 'ACTIVE' && (
                            <button
                              type="button"
                              onClick={() => void handleRevokeShare(s.id)}
                              className="rounded-md bg-rose-600 text-white px-2.5 py-1 text-xs font-medium cursor-pointer"
                            >
                              Revoke
                            </button>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            )}

            {history.length > 0 && (
              <div className="bg-white rounded-2xl border border-slate-200 p-4 text-xs text-slate-600 flex items-center gap-2">
                <ShieldCheck className="h-4 w-4 text-emerald-600 shrink-0" />
                <span>
                  Recent journeys: {history.length} · Raw GPS retention default: 24h after journey completion (unless SOS hold active).
                </span>
              </div>
            )}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
