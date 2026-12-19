import { useEffect, useState } from 'react';
import { Navigation, AlertTriangle, ShieldCheck, Share2, Play, CheckCircle2, MapPin, Lock } from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { SafeRouteMap } from '../components/SafeRouteMap';
import { describeSafetyConfidence } from '../utils/safetyConfidence';
import {
  JourneyDetailDto,
  JourneyDto,
  planJourney,
  listJourneys,
  getJourneyDetail,
  startJourney,
  completeJourney,
  ingestLocation,
  placeIncidentHold,
  createLocationShare,
  revokeLocationShare,
} from '../services/journeysApi';
import { listContacts, EmergencyContact } from '../services/api';

export function JourneyPage() {
  const [originLat, setOriginLat] = useState('12.9716');
  const [originLng, setOriginLng] = useState('77.5946');
  const [originLabel, setOriginLabel] = useState('MG Road, Bengaluru');
  const [destLat, setDestLat] = useState('12.9780');
  const [destLng, setDestLng] = useState('77.6050');
  const [destLabel, setDestLabel] = useState('Indiranagar, Bengaluru');
  const [profile, setProfile] = useState('foot');

  const [detail, setDetail] = useState<JourneyDetailDto | null>(null);
  const [history, setHistory] = useState<JourneyDto[]>([]);
  const [contacts, setContacts] = useState<EmergencyContact[]>([]);
  const [selectedRouteId, setSelectedRouteId] = useState<string | undefined>(undefined);
  const [selectedContactId, setSelectedContactId] = useState<string>('');
  const [createdActivationToken, setCreatedActivationToken] = useState<string | null>(null);

  const [currentPos, setCurrentPos] = useState<{ lat: number; lng: number } | null>(null);
  const [geoStatus, setGeoStatus] = useState<string>('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    void (async () => {
      try {
        const [jList, cList] = await Promise.all([listJourneys(), listContacts()]);
        setHistory(jList);
        setContacts(cList.data || []);
        if (jList.length > 0) {
          const latest = await getJourneyDetail(jList[0].id);
          setDetail(latest);
          setSelectedRouteId(latest.journey.selectedRouteId);
        }
      } catch {
        // Non-blocking initial load
      }
    })();
  }, []);

  const detectCurrentLocation = () => {
    if (!navigator.geolocation) {
      setGeoStatus('Browser geolocation is not supported on this device.');
      return;
    }
    setGeoStatus('Requesting location permission...');
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setOriginLat(pos.coords.latitude.toFixed(6));
        setOriginLng(pos.coords.longitude.toFixed(6));
        setCurrentPos({ lat: pos.coords.latitude, lng: pos.coords.longitude });
        setGeoStatus(`Location updated (±${Math.round(pos.coords.accuracy)}m)`);
      },
      (err) => {
        setGeoStatus(`Location unavailable (${err.message}). Enter coordinates manually.`);
      },
      { enableHighAccuracy: true, timeout: 8000 },
    );
  };

  const handlePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setNotice(null);
    setLoading(true);
    try {
      const res = await planJourney({
        originLat: Number(originLat),
        originLng: Number(originLng),
        originLabel,
        destinationLat: Number(destLat),
        destinationLng: Number(destLng),
        destinationLabel: destLabel,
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
      setNotice('Journey is now ACTIVE. Live tracking enabled while this tab remains open.');
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : 'Could not start journey');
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
      setError(err instanceof Error ? err.message : 'Could not complete journey');
    }
  };

  const handleSendPositionPing = async () => {
    if (!detail) return;
    const lat = currentPos?.lat ?? Number(originLat);
    const lng = currentPos?.lng ?? Number(originLng);
    try {
      await ingestLocation(detail.journey.id, { latitude: lat, longitude: lng, accuracyMeters: 12 });
      const updated = await getJourneyDetail(detail.journey.id);
      setDetail(updated);
      setNotice('Location reading ingested.');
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
            onClick={detectCurrentLocation}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
          >
            <MapPin className="h-4 w-4 text-indigo-600" />
            Use My Location
          </button>
        </div>

        {geoStatus && <div className="text-xs text-slate-600">{geoStatus}</div>}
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
            <div className="grid grid-cols-2 gap-2">
              <input value={originLat} onChange={(e) => setOriginLat(e.target.value)} placeholder="Origin Lat" className="rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              <input value={originLng} onChange={(e) => setOriginLng(e.target.value)} placeholder="Origin Lng" className="rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <input value={originLabel} onChange={(e) => setOriginLabel(e.target.value)} placeholder="Origin label" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            <div className="grid grid-cols-2 gap-2">
              <input value={destLat} onChange={(e) => setDestLat(e.target.value)} placeholder="Dest Lat" className="rounded-lg border border-slate-300 px-3 py-2 text-sm" />
              <input value={destLng} onChange={(e) => setDestLng(e.target.value)} placeholder="Dest Lng" className="rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            </div>
            <input value={destLabel} onChange={(e) => setDestLabel(e.target.value)} placeholder="Destination label" className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm" />
            <select value={profile} onChange={(e) => setProfile(e.target.value)} className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm">
              <option value="foot">Walking (foot)</option>
              <option value="driving">Cab / Driving</option>
            </select>
            <button
              type="submit"
              disabled={loading}
              className="w-full rounded-xl bg-indigo-600 text-white py-2.5 text-sm font-medium hover:bg-indigo-700 disabled:opacity-50 cursor-pointer"
            >
              {loading ? 'Calculating Routes...' : 'Calculate SafeRoute'}
            </button>

            {detail && (
              <div className="pt-3 border-t border-slate-200 space-y-2">
                <div className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Journey Status: <span className="text-indigo-700">{detail.journey.status}</span>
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
                  <button type="button" onClick={() => void handleIncidentHold()} className="inline-flex items-center gap-1 rounded-lg bg-rose-600 text-white px-3 py-1.5 text-xs font-medium cursor-pointer">
                    <Lock className="h-3.5 w-3.5" /> SOS Evidence Hold
                  </button>
                </div>
              </div>
            )}
          </form>

          <div className="lg:col-span-2 space-y-4">
            <SafeRouteMap
              origin={detail ? { lat: detail.journey.originLat, lng: detail.journey.originLng } : { lat: Number(originLat), lng: Number(originLng) }}
              destination={detail ? { lat: detail.journey.destinationLat, lng: detail.journey.destinationLng } : undefined}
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
