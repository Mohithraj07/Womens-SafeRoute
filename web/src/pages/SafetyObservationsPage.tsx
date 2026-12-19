import { FormEvent, useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Compass,
  Database,
  MapPin,
  RefreshCw,
  Shield,
  ShieldCheck,
  XCircle,
} from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { extractApiError } from '../services/api';
import {
  getAreaSafetyObservations,
  getMySafetyObservations,
  getPbfCoverage,
  getPendingSafetyObservations,
  ingestOsmObservations,
  listPbfImportRuns,
  PbfCoverageDto,
  reviewSafetyObservation,
  SafetyImportRunDto,
  SafetyObservationDto,
  startPbfImport,
  submitSafetyObservation,
  VerificationStatus,
} from '../services/safetyApi';
import { useAuthStore } from '../store/useAuthStore';
import { acquireCurrentLocation } from '../utils/geolocation';

function VerificationBadge({ status }: { status: VerificationStatus }) {
  if (status === 'APPROVED') {
    return (
      <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 border border-emerald-200 px-2.5 py-0.5 text-xs font-semibold text-emerald-800">
        <CheckCircle2 className="h-3 w-3" />
        APPROVED
      </span>
    );
  }
  if (status === 'REJECTED') {
    return (
      <span className="inline-flex items-center gap-1 rounded-full bg-red-50 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
        <XCircle className="h-3 w-3" />
        REJECTED
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 border border-amber-200 px-2.5 py-0.5 text-xs font-semibold text-amber-800">
      <Clock className="h-3 w-3" />
      PENDING
    </span>
  );
}

function hasAnyRole(roles: string[] | undefined, targets: string[]): boolean {
  if (!roles) return false;
  return roles.some((r) => {
    const normalized = r.replace(/^ROLE_/, '').toUpperCase();
    return targets.includes(normalized);
  });
}

export function SafetyObservationsPage() {
  const user = useAuthStore((s) => s.user);
  const isModeratorOrAdmin = useMemo(
    () => hasAnyRole(user?.roles, ['ADMIN', 'MODERATOR']),
    [user?.roles],
  );
  const isAdmin = useMemo(() => hasAnyRole(user?.roles, ['ADMIN']), [user?.roles]);

  // Submission form state (no hardcoded coordinates)
  const [areaName, setAreaName] = useState('');
  const [latitude, setLatitude] = useState('');
  const [longitude, setLongitude] = useState('');
  const [lightingScore, setLightingScore] = useState('70');
  const [cctvScore, setCctvScore] = useState('50');
  const [publicActivityScore, setPublicActivityScore] = useState('65');
  const [policeVerified, setPoliceVerified] = useState(false);
  const [policeOperational24x7, setPoliceOperational24x7] = useState(false);
  const [policePublicAccessible, setPolicePublicAccessible] = useState(false);
  const [policeDistanceMeters, setPoliceDistanceMeters] = useState('');
  const [hospitalVerified, setHospitalVerified] = useState(false);
  const [hospitalOperational24x7, setHospitalOperational24x7] = useState(false);
  const [hospitalPublicAccessible, setHospitalPublicAccessible] = useState(false);
  const [hospitalDistanceMeters, setHospitalDistanceMeters] = useState('');
  const [seriousHazard, setSeriousHazard] = useState(false);
  const [hazardDescription, setHazardDescription] = useState('');
  const [provenance, setProvenance] = useState('USER_FIELD_REPORT');
  const [evidenceNote, setEvidenceNote] = useState('');
  const [evidenceUrl, setEvidenceUrl] = useState('');
  const [ttlDays, setTtlDays] = useState('30');

  // Lists & query state
  const [myObservations, setMyObservations] = useState<SafetyObservationDto[]>([]);
  const [areaObservations, setAreaObservations] = useState<SafetyObservationDto[]>([]);
  const [areaLat, setAreaLat] = useState('');
  const [areaLng, setAreaLng] = useState('');
  const [areaSearched, setAreaSearched] = useState(false);

  // Moderation & OSM state
  const [pendingObservations, setPendingObservations] = useState<SafetyObservationDto[]>([]);
  const [reviewNotes, setReviewNotes] = useState<Record<string, string>>({});
  const [osmSouth, setOsmSouth] = useState('');
  const [osmWest, setOsmWest] = useState('');
  const [osmNorth, setOsmNorth] = useState('');
  const [osmEast, setOsmEast] = useState('');
  const [pbfCoverage, setPbfCoverage] = useState<PbfCoverageDto | null>(null);
  const [pbfRuns, setPbfRuns] = useState<SafetyImportRunDto[]>([]);
  const [pbfSouth, setPbfSouth] = useState('');
  const [pbfWest, setPbfWest] = useState('');
  const [pbfNorth, setPbfNorth] = useState('');
  const [pbfEast, setPbfEast] = useState('');
  const [pbfLoading, setPbfLoading] = useState(false);

  // Feedback state
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [areaLoading, setAreaLoading] = useState(false);
  const [modLoading, setModLoading] = useState(false);
  const [osmLoading, setOsmLoading] = useState(false);
  const [gpsLoading, setGpsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const loadInitialData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const mine = await getMySafetyObservations();
      setMyObservations(mine);
      if (isModeratorOrAdmin) {
        const pending = await getPendingSafetyObservations();
        setPendingObservations(pending);
      }
      if (isAdmin) {
        const [cov, runs] = await Promise.all([getPbfCoverage(), listPbfImportRuns()]);
        setPbfCoverage(cov);
        setPbfRuns(runs);
      }
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  }, [isModeratorOrAdmin, isAdmin]);

  useEffect(() => {
    void loadInitialData();
  }, [loadInitialData]);

  const hasRunningPbfRun = pbfRuns.some((r) => r.status === 'RUNNING');

  useEffect(() => {
    if (!isAdmin || !hasRunningPbfRun) return;
    const timer = window.setInterval(() => {
      void (async () => {
        try {
          const runs = await listPbfImportRuns();
          setPbfRuns(runs);
          if (!runs.some((r) => r.status === 'RUNNING')) {
            const pending = await getPendingSafetyObservations();
            setPendingObservations(pending);
          }
        } catch {
          // Non-blocking poll
        }
      })();
    }, 2000);
    return () => window.clearInterval(timer);
  }, [isAdmin, hasRunningPbfRun]);

  const handleUseGpsForForm = async () => {
    setGpsLoading(true);
    setError(null);
    try {
      const loc = await acquireCurrentLocation();
      setLatitude(loc.latitude.toFixed(6));
      setLongitude(loc.longitude.toFixed(6));
      if (!areaLat && !areaLng) {
        setAreaLat(loc.latitude.toFixed(6));
        setAreaLng(loc.longitude.toFixed(6));
      }
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : 'Unable to acquire GPS location. Please enter coordinates manually.',
      );
    } finally {
      setGpsLoading(false);
    }
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);

    const latNum = Number(latitude);
    const lngNum = Number(longitude);
    if (!Number.isFinite(latNum) || !Number.isFinite(lngNum) || latitude.trim() === '' || longitude.trim() === '') {
      setError('Valid latitude and longitude are required. Use GPS or enter coordinates manually.');
      return;
    }

    setSubmitting(true);
    try {
      const created = await submitSafetyObservation({
        areaName: areaName.trim() || undefined,
        latitude: latNum,
        longitude: lngNum,
        lightingScore: lightingScore !== '' ? Number(lightingScore) : undefined,
        cctvScore: cctvScore !== '' ? Number(cctvScore) : undefined,
        publicActivityScore: publicActivityScore !== '' ? Number(publicActivityScore) : undefined,
        policeVerified,
        policeOperational24x7,
        policePublicAccessible,
        policeDistanceMeters: policeDistanceMeters !== '' ? Number(policeDistanceMeters) : undefined,
        hospitalVerified,
        hospitalOperational24x7,
        hospitalPublicAccessible,
        hospitalDistanceMeters: hospitalDistanceMeters !== '' ? Number(hospitalDistanceMeters) : undefined,
        seriousHazard,
        hazardDescription: hazardDescription.trim() || undefined,
        provenance: provenance.trim() || undefined,
        evidenceNote: evidenceNote.trim() || undefined,
        evidenceUrl: evidenceUrl.trim() || undefined,
        ttlDays: ttlDays !== '' ? Number(ttlDays) : undefined,
      });

      setMyObservations((prev) => [created, ...prev]);
      if (isModeratorOrAdmin && created.verificationStatus === 'PENDING') {
        setPendingObservations((prev) => [created, ...prev]);
      }
      setSuccess('Safety observation submitted for moderation review.');
      setAreaName('');
      setHazardDescription('');
      setEvidenceNote('');
      setEvidenceUrl('');
      setSeriousHazard(false);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setSubmitting(false);
    }
  };

  const handleSearchArea = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    const latNum = Number(areaLat);
    const lngNum = Number(areaLng);
    if (!Number.isFinite(latNum) || !Number.isFinite(lngNum) || areaLat.trim() === '' || areaLng.trim() === '') {
      setError('Enter valid area latitude and longitude to inspect approved observations.');
      return;
    }

    setAreaLoading(true);
    try {
      const list = await getAreaSafetyObservations(latNum, lngNum);
      setAreaObservations(list);
      setAreaSearched(true);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setAreaLoading(false);
    }
  };

  const handleReview = async (id: string, decision: 'APPROVED' | 'REJECTED') => {
    setModLoading(true);
    setError(null);
    setSuccess(null);
    try {
      const updated = await reviewSafetyObservation(id, {
        decision,
        reviewNote: reviewNotes[id]?.trim() || undefined,
      });
      setPendingObservations((prev) => prev.filter((item) => item.id !== id));
      setMyObservations((prev) => prev.map((item) => (item.id === id ? updated : item)));
      setSuccess(`Observation ${decision.toLowerCase()}.`);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setModLoading(false);
    }
  };

  const handleOsmIngest = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    const south = Number(osmSouth);
    const west = Number(osmWest);
    const north = Number(osmNorth);
    const east = Number(osmEast);
    if (
      !Number.isFinite(south) ||
      !Number.isFinite(west) ||
      !Number.isFinite(north) ||
      !Number.isFinite(east) ||
      osmSouth.trim() === '' ||
      osmWest.trim() === '' ||
      osmNorth.trim() === '' ||
      osmEast.trim() === ''
    ) {
      setError('All four bounding-box coordinates (south, west, north, east) are required.');
      return;
    }

    setOsmLoading(true);
    try {
      const ingested = await ingestOsmObservations({ south, west, north, east });
      setPendingObservations((prev) => [...ingested, ...prev]);
      setSuccess(`Ingested ${ingested.length} OSM Overpass observation(s) into pending review queue.`);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setOsmLoading(false);
    }
  };

  const handlePbfImport = async (mode: 'BOUNDED' | 'FULL', resumeRunId?: string) => {
    setError(null);
    setSuccess(null);
    let payload: { south?: number; west?: number; north?: number; east?: number; resumeRunId?: string } = {};
    if (resumeRunId) {
      payload = { resumeRunId };
    } else if (mode === 'BOUNDED') {
      const s = Number(pbfSouth);
      const w = Number(pbfWest);
      const n = Number(pbfNorth);
      const e = Number(pbfEast);
      if (
        !Number.isFinite(s) || !Number.isFinite(w) || !Number.isFinite(n) || !Number.isFinite(e) ||
        pbfSouth.trim() === '' || pbfWest.trim() === '' || pbfNorth.trim() === '' || pbfEast.trim() === ''
      ) {
        setError('All four bounding-box coordinates are required for bounded local PBF import.');
        return;
      }
      payload = { south: s, west: w, north: n, east: e };
    }
    setPbfLoading(true);
    try {
      const run = await startPbfImport(payload);
      setPbfRuns((prev) => [run, ...prev.filter((r) => r.id !== run.id)]);
      setSuccess(`Started local PBF import (${run.importMode}) on ${run.datasetName}.`);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setPbfLoading(false);
    }
  };

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-navy-950 flex items-center gap-2">
              <Shield className="h-6 w-6 text-purple-soft" />
              Safety Observations &amp; Moderation
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Report street lighting, CCTV, police/hospital presence, or hazards, and inspect verified area observations.
            </p>
          </div>
          <button
            type="button"
            onClick={() => void loadInitialData()}
            disabled={loading}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>

        {error && (
          <div className="rounded-xl bg-red-50 border border-red-200 p-4 text-sm text-red-800 flex items-start gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        {success && (
          <div className="rounded-xl bg-emerald-50 border border-emerald-200 p-4 text-sm text-emerald-800 flex items-start gap-2">
            <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
            <span>{success}</span>
          </div>
        )}

        {/* Submit New Safety Observation */}
        <form
          onSubmit={(e) => void handleSubmit(e)}
          className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-5"
        >
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-lg font-semibold text-navy-950">Submit New Safety Observation</h2>
            <button
              type="button"
              onClick={() => void handleUseGpsForForm()}
              disabled={gpsLoading}
              className="inline-flex items-center gap-1.5 rounded-xl bg-navy-950 px-3.5 py-2 text-xs font-semibold text-white hover:bg-navy-800 cursor-pointer disabled:opacity-60"
            >
              <MapPin className="h-3.5 w-3.5" />
              {gpsLoading ? 'Acquiring GPS...' : 'Use Current GPS'}
            </button>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div>
              <label htmlFor="obs-area" className="block text-xs font-medium text-slate-700 mb-1">
                Area / Street Name
              </label>
              <input
                id="obs-area"
                type="text"
                maxLength={150}
                value={areaName}
                onChange={(e) => setAreaName(e.target.value)}
                placeholder="e.g. MG Road Metro Exit"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="obs-lat" className="block text-xs font-medium text-slate-700 mb-1">
                Latitude *
              </label>
              <input
                id="obs-lat"
                type="number"
                step="any"
                min={-90}
                max={90}
                required
                value={latitude}
                onChange={(e) => setLatitude(e.target.value)}
                placeholder="e.g. 12.971599"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="obs-lng" className="block text-xs font-medium text-slate-700 mb-1">
                Longitude *
              </label>
              <input
                id="obs-lng"
                type="number"
                step="any"
                min={-180}
                max={180}
                required
                value={longitude}
                onChange={(e) => setLongitude(e.target.value)}
                placeholder="e.g. 77.594566"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div>
              <label htmlFor="obs-lighting" className="block text-xs font-medium text-slate-700 mb-1">
                Lighting Score (0–100)
              </label>
              <input
                id="obs-lighting"
                type="number"
                min={0}
                max={100}
                value={lightingScore}
                onChange={(e) => setLightingScore(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="obs-cctv" className="block text-xs font-medium text-slate-700 mb-1">
                CCTV Coverage Score (0–100)
              </label>
              <input
                id="obs-cctv"
                type="number"
                min={0}
                max={100}
                value={cctvScore}
                onChange={(e) => setCctvScore(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <div>
              <label htmlFor="obs-activity" className="block text-xs font-medium text-slate-700 mb-1">
                Public Activity Score (0–100)
              </label>
              <input
                id="obs-activity"
                type="number"
                min={0}
                max={100}
                value={publicActivityScore}
                onChange={(e) => setPublicActivityScore(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="rounded-xl border border-slate-200 p-4 space-y-2.5">
              <div className="text-xs font-semibold uppercase text-slate-600">Police Presence</div>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={policeVerified}
                  onChange={(e) => setPoliceVerified(e.target.checked)}
                />
                Police station/outpost verified
              </label>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={policeOperational24x7}
                  onChange={(e) => setPoliceOperational24x7(e.target.checked)}
                />
                Operational 24x7
              </label>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={policePublicAccessible}
                  onChange={(e) => setPolicePublicAccessible(e.target.checked)}
                />
                Publicly accessible
              </label>
              <input
                type="number"
                min={0}
                step="any"
                value={policeDistanceMeters}
                onChange={(e) => setPoliceDistanceMeters(e.target.value)}
                placeholder="Distance in meters (optional)"
                className="w-full rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
              />
            </div>

            <div className="rounded-xl border border-slate-200 p-4 space-y-2.5">
              <div className="text-xs font-semibold uppercase text-slate-600">Hospital / Medical</div>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={hospitalVerified}
                  onChange={(e) => setHospitalVerified(e.target.checked)}
                />
                Hospital / clinic verified
              </label>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={hospitalOperational24x7}
                  onChange={(e) => setHospitalOperational24x7(e.target.checked)}
                />
                Operational 24x7
              </label>
              <label className="flex items-center gap-2 text-sm text-slate-700">
                <input
                  type="checkbox"
                  checked={hospitalPublicAccessible}
                  onChange={(e) => setHospitalPublicAccessible(e.target.checked)}
                />
                Publicly accessible
              </label>
              <input
                type="number"
                min={0}
                step="any"
                value={hospitalDistanceMeters}
                onChange={(e) => setHospitalDistanceMeters(e.target.value)}
                placeholder="Distance in meters (optional)"
                className="w-full rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
              />
            </div>
          </div>

          <div className="rounded-xl border border-slate-200 p-4 space-y-3">
            <label className="flex items-center gap-2 text-sm font-medium text-red-700">
              <input
                type="checkbox"
                checked={seriousHazard}
                onChange={(e) => setSeriousHazard(e.target.checked)}
              />
              Report Serious Hazard (dark alley, broken streetlights, harassment hotspot, etc.)
            </label>
            {seriousHazard && (
              <textarea
                rows={2}
                maxLength={500}
                value={hazardDescription}
                onChange={(e) => setHazardDescription(e.target.value)}
                placeholder="Describe the serious hazard..."
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            )}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <div>
              <label htmlFor="obs-provenance" className="block text-xs font-medium text-slate-700 mb-1">
                Provenance
              </label>
              <select
                id="obs-provenance"
                value={provenance}
                onChange={(e) => setProvenance(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm bg-white"
              >
                <option value="USER_FIELD_REPORT">USER_FIELD_REPORT</option>
                <option value="COMMUNITY_AUDIT">COMMUNITY_AUDIT</option>
                <option value="MUNICIPAL_RECORD">MUNICIPAL_RECORD</option>
              </select>
            </div>
            <div>
              <label htmlFor="obs-evidence-url" className="block text-xs font-medium text-slate-700 mb-1">
                Evidence URL (optional)
              </label>
              <input
                id="obs-evidence-url"
                type="url"
                maxLength={500}
                value={evidenceUrl}
                onChange={(e) => setEvidenceUrl(e.target.value)}
                placeholder="https://..."
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <div>
              <label htmlFor="obs-ttl" className="block text-xs font-medium text-slate-700 mb-1">
                TTL Days (1–180)
              </label>
              <input
                id="obs-ttl"
                type="number"
                min={1}
                max={180}
                value={ttlDays}
                onChange={(e) => setTtlDays(e.target.value)}
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
          </div>

          <div>
            <label htmlFor="obs-evidence-note" className="block text-xs font-medium text-slate-700 mb-1">
              Evidence Note (optional)
            </label>
            <input
              id="obs-evidence-note"
              type="text"
              maxLength={500}
              value={evidenceNote}
              onChange={(e) => setEvidenceNote(e.target.value)}
              placeholder="Time of visit, visibility conditions, landmarks..."
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>

          <button
            type="submit"
            disabled={submitting}
            className="inline-flex items-center gap-2 rounded-xl bg-purple-soft px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-500 cursor-pointer disabled:opacity-60"
          >
            <ShieldCheck className="h-4 w-4" />
            {submitting ? 'Submitting...' : 'Submit Observation for Review'}
          </button>
        </form>

        {/* Approved Area Observations & My Submissions */}
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4">
            <h2 className="text-lg font-semibold text-navy-950 flex items-center gap-2">
              <Compass className="h-5 w-5 text-purple-soft" />
              Approved Area Observations
            </h2>
            <form onSubmit={(e) => void handleSearchArea(e)} className="flex flex-wrap gap-2">
              <input
                type="number"
                step="any"
                min={-90}
                max={90}
                value={areaLat}
                onChange={(e) => setAreaLat(e.target.value)}
                placeholder="Latitude"
                className="flex-1 min-w-[120px] rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
              <input
                type="number"
                step="any"
                min={-180}
                max={180}
                value={areaLng}
                onChange={(e) => setAreaLng(e.target.value)}
                placeholder="Longitude"
                className="flex-1 min-w-[120px] rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
              <button
                type="submit"
                disabled={areaLoading}
                className="rounded-xl bg-navy-950 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800 cursor-pointer disabled:opacity-60"
              >
                {areaLoading ? 'Loading...' : 'Lookup Area'}
              </button>
            </form>

            {!areaSearched ? (
              <p className="text-sm text-slate-500">
                Enter coordinates to view approved safety observations in that geohash area.
              </p>
            ) : areaObservations.length === 0 ? (
              <p className="text-sm text-slate-500">No approved observations found for this area.</p>
            ) : (
              <div className="space-y-3">
                {areaObservations.map((obs) => (
                  <div key={obs.id} className="rounded-xl border border-slate-200 p-3.5 text-sm space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-navy-950">
                        {obs.areaName || `Geohash ${obs.segmentGeohash}`}
                      </span>
                      <VerificationBadge status={obs.verificationStatus} />
                    </div>
                    <div className="text-xs text-slate-600 flex flex-wrap gap-3">
                      {obs.lightingScore != null && <span>Lighting: {obs.lightingScore}/100</span>}
                      {obs.cctvScore != null && <span>CCTV: {obs.cctvScore}/100</span>}
                      {obs.publicActivityScore != null && (
                        <span>Activity: {obs.publicActivityScore}/100</span>
                      )}
                    </div>
                    {obs.seriousHazard && (
                      <div className="text-xs font-medium text-red-700">
                        Hazard: {obs.hazardDescription || 'Serious hazard reported'}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4">
            <h2 className="text-lg font-semibold text-navy-950">My Submissions</h2>
            {loading ? (
              <p className="text-sm text-slate-500">Loading your submissions...</p>
            ) : myObservations.length === 0 ? (
              <p className="text-sm text-slate-500">You have not submitted any safety observations yet.</p>
            ) : (
              <div className="space-y-3">
                {myObservations.map((obs) => (
                  <div key={obs.id} className="rounded-xl border border-slate-200 p-3.5 text-sm space-y-1.5">
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-navy-950">
                        {obs.areaName || `Geohash ${obs.segmentGeohash}`}
                      </span>
                      <VerificationBadge status={obs.verificationStatus} />
                    </div>
                    <div className="text-xs text-slate-600">
                      Submitted {new Date(obs.createdAt).toLocaleString()} • Source: {obs.sourceType}
                    </div>
                    {obs.reviewNote && (
                      <div className="text-xs text-slate-700 bg-slate-50 rounded-lg px-2.5 py-1.5">
                        Review note: {obs.reviewNote}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        {/* Admin / Moderator Moderation Section */}
        {isModeratorOrAdmin && (
          <div className="rounded-2xl bg-white border-2 border-purple-soft/40 p-6 shadow-sm space-y-6">
            <div>
              <h2 className="text-lg font-semibold text-navy-950">
                Moderator &amp; Admin Review Queue
              </h2>
              <p className="text-sm text-slate-600">
                Approve or reject pending community and OSM safety observations.
              </p>
            </div>

            {loading ? (
              <p className="text-sm text-slate-500">Loading moderation queue...</p>
            ) : pendingObservations.length === 0 ? (
              <p className="text-sm text-slate-500">No pending observations in the moderation queue.</p>
            ) : (
              <div className="space-y-3">
                {pendingObservations.map((obs) => (
                  <div key={obs.id} className="rounded-xl border border-slate-200 p-4 space-y-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <div>
                        <span className="font-semibold text-navy-950">
                          {obs.areaName || `Geohash ${obs.segmentGeohash}`}
                        </span>
                        <span className="ml-2 text-xs text-slate-500">
                          ({obs.sourceType} • {obs.provenance || 'N/A'})
                        </span>
                      </div>
                      <VerificationBadge status={obs.verificationStatus} />
                    </div>

                    <div className="text-xs text-slate-600 flex flex-wrap gap-3">
                      {obs.lightingScore != null && <span>Lighting: {obs.lightingScore}</span>}
                      {obs.cctvScore != null && <span>CCTV: {obs.cctvScore}</span>}
                      {obs.publicActivityScore != null && <span>Activity: {obs.publicActivityScore}</span>}
                      {obs.policeVerified && <span>Police Verified</span>}
                      {obs.hospitalVerified && <span>Hospital Verified</span>}
                      {obs.seriousHazard && (
                        <span className="text-red-700 font-semibold">
                          Hazard: {obs.hazardDescription || 'Yes'}
                        </span>
                      )}
                    </div>

                    {obs.evidenceNote && (
                      <p className="text-xs text-slate-700">Evidence: {obs.evidenceNote}</p>
                    )}

                    <div className="flex flex-wrap items-center gap-2">
                      <input
                        type="text"
                        value={reviewNotes[obs.id] || ''}
                        onChange={(e) =>
                          setReviewNotes((prev) => ({ ...prev, [obs.id]: e.target.value }))
                        }
                        placeholder="Optional review note..."
                        className="flex-1 min-w-[200px] rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                      />
                      <button
                        type="button"
                        disabled={modLoading}
                        onClick={() => void handleReview(obs.id, 'APPROVED')}
                        className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-emerald-700 cursor-pointer disabled:opacity-60"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                        Approve
                      </button>
                      <button
                        type="button"
                        disabled={modLoading}
                        onClick={() => void handleReview(obs.id, 'REJECTED')}
                        className="inline-flex items-center gap-1 rounded-lg bg-red-600 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 cursor-pointer disabled:opacity-60"
                      >
                        <XCircle className="h-3.5 w-3.5" />
                        Reject
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}

            {isAdmin && (
              <form
                onSubmit={(e) => void handleOsmIngest(e)}
                className="pt-4 border-t border-slate-200 space-y-3"
              >
                <div className="flex items-center gap-2">
                  <Database className="h-4 w-4 text-purple-soft" />
                  <h3 className="text-sm font-semibold text-navy-950">
                    Admin: OSM Overpass Bounding-Box Ingestion
                  </h3>
                </div>
                <p className="text-xs text-slate-600">
                  Ingest police stations, hospitals, and street-lighting metadata from OpenStreetMap Overpass into the pending review queue (max 0.05° span).
                </p>
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <input
                    type="number"
                    step="any"
                    value={osmSouth}
                    onChange={(e) => setOsmSouth(e.target.value)}
                    placeholder="South lat"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={osmWest}
                    onChange={(e) => setOsmWest(e.target.value)}
                    placeholder="West lng"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={osmNorth}
                    onChange={(e) => setOsmNorth(e.target.value)}
                    placeholder="North lat"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={osmEast}
                    onChange={(e) => setOsmEast(e.target.value)}
                    placeholder="East lng"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                </div>
                <button
                  type="submit"
                  disabled={osmLoading}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-navy-950 px-4 py-2 text-xs font-semibold text-white hover:bg-navy-800 cursor-pointer disabled:opacity-60"
                >
                  <Database className="h-3.5 w-3.5" />
                  {osmLoading ? 'Ingesting...' : 'Ingest OSM Observations'}
                </button>
              </form>
            )}

            {isAdmin && (
              <div className="pt-4 border-t border-slate-200 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Database className="h-4 w-4 text-purple-soft" />
                    <h3 className="text-sm font-semibold text-navy-950">
                      Admin: Local OSM PBF Dataset Import
                    </h3>
                  </div>
                  {pbfCoverage && (
                    <span className="text-xs font-medium text-slate-600">
                      {pbfCoverage.datasetName} ({Math.round(pbfCoverage.fileSizeBytes / (1024 * 1024))} MB)
                    </span>
                  )}
                </div>

                {pbfCoverage && (
                  <div className="rounded-xl bg-slate-50 border border-slate-200 p-3 text-xs text-slate-700 space-y-1">
                    <div>
                      <strong>Coverage:</strong>{' '}
                      {pbfCoverage.available && pbfCoverage.south != null
                        ? `Lat ${pbfCoverage.south.toFixed(2)}° to ${pbfCoverage.north?.toFixed(2)}°, Lng ${pbfCoverage.west?.toFixed(2)}° to ${pbfCoverage.east?.toFixed(2)}°`
                        : 'Dataset unavailable'}
                    </div>
                    <div className="text-amber-800">{pbfCoverage.coverageDisclaimer}</div>
                  </div>
                )}

                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <input
                    type="number"
                    step="any"
                    value={pbfSouth}
                    onChange={(e) => setPbfSouth(e.target.value)}
                    placeholder="PBF South lat"
                    aria-label="PBF South lat"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={pbfWest}
                    onChange={(e) => setPbfWest(e.target.value)}
                    placeholder="PBF West lng"
                    aria-label="PBF West lng"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={pbfNorth}
                    onChange={(e) => setPbfNorth(e.target.value)}
                    placeholder="PBF North lat"
                    aria-label="PBF North lat"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                  <input
                    type="number"
                    step="any"
                    value={pbfEast}
                    onChange={(e) => setPbfEast(e.target.value)}
                    placeholder="PBF East lng"
                    aria-label="PBF East lng"
                    className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm"
                  />
                </div>

                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={pbfLoading || hasRunningPbfRun || pbfCoverage?.available === false}
                    onClick={() => void handlePbfImport('BOUNDED')}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 cursor-pointer disabled:opacity-60"
                  >
                    <Database className="h-3.5 w-3.5" />
                    Import Bounded PBF Region
                  </button>
                  <button
                    type="button"
                    disabled={pbfLoading || hasRunningPbfRun || pbfCoverage?.available === false}
                    onClick={() => void handlePbfImport('FULL')}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-800 hover:bg-slate-50 cursor-pointer disabled:opacity-60"
                  >
                    Import Full PBF Dataset
                  </button>
                </div>

                {pbfRuns.length > 0 && (
                  <div className="space-y-2 pt-2">
                    <div className="text-xs font-semibold uppercase text-slate-600">
                      Local PBF Import History
                    </div>
                    {pbfRuns.map((run) => (
                      <div
                        key={run.id}
                        className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs"
                      >
                        <div>
                          <span className="font-semibold text-slate-900">{run.importMode}</span> ·{' '}
                          <span className="font-semibold">{run.status}</span> · Extracted:{' '}
                          {run.featuresExtracted} · Inserted: {run.observationsInserted} · Skipped:{' '}
                          {run.duplicatesSkipped} · Batches: {run.batchesCommitted}
                          {run.errorMessage && (
                            <span className="block text-red-700">{run.errorMessage}</span>
                          )}
                        </div>
                        {run.status === 'FAILED' && (
                          <button
                            type="button"
                            onClick={() => void handlePbfImport('FULL', run.id)}
                            className="rounded-lg bg-amber-600 px-3 py-1 text-xs font-semibold text-white hover:bg-amber-700 cursor-pointer"
                          >
                            Resume
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </div>
    </AppShell>
  );
}
