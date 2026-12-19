import { FormEvent, useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  MapPin,
  PhoneCall,
  RefreshCw,
  ShieldAlert,
  Siren,
  XCircle,
} from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { extractApiError } from '../services/api';
import {
  activateSos,
  cancelSos,
  EmergencyResourcesResponse,
  getEmergencyResources,
  getSosHistory,
  resolveSos,
  retrySosDeliveries,
  SosDeliveryDto,
  SosDeliveryStatus,
  SosEventDto,
} from '../services/sosApi';
import { acquireCurrentLocation } from '../utils/geolocation';

const DEFAULT_INDIAN_HELPLINES: EmergencyResourcesResponse = {
  country: 'IN',
  autoDispatchSupported: false,
  disclaimer:
    'Women SafeRoute does NOT automatically dial or dispatch police/emergency services. Please call 112 or the relevant helpline directly in an emergency.',
  resources: [
    {
      number: '112',
      name: 'National Emergency Number (ERSS)',
      description: 'Unified emergency response for police, fire, and medical assistance across India.',
      available24x7: true,
    },
    {
      number: '181',
      name: 'Women Helpline',
      description: '24x7 toll-free helpline for women in distress.',
      available24x7: true,
    },
    {
      number: '1091',
      name: 'Women Police Helpline',
      description: 'Dedicated police helpline for women safety.',
      available24x7: true,
    },
    {
      number: '108',
      name: 'Emergency Medical Ambulance',
      description: '24x7 emergency medical and ambulance service.',
      available24x7: true,
    },
  ],
};

function DeliveryStatusBadge({ status }: { status: SosDeliveryStatus }) {
  switch (status) {
    case 'DELIVERED':
    case 'SENT':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 border border-emerald-200 px-2.5 py-0.5 text-xs font-semibold text-emerald-800">
          {status}
        </span>
      );
    case 'MOCK_SENT':
      return (
        <span
          title="Simulated delivery in non-production/mock adapter mode — not a real carrier dispatch"
          className="inline-flex items-center gap-1 rounded-full bg-amber-50 border border-amber-300 px-2.5 py-0.5 text-xs font-semibold text-amber-800"
        >
          MOCK_SENT (Simulated)
        </span>
      );
    case 'FAILED':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-red-50 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
          FAILED
        </span>
      );
    case 'DISPATCH_STATUS_UNKNOWN':
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-orange-50 border border-orange-200 px-2.5 py-0.5 text-xs font-semibold text-orange-800">
          DISPATCH_STATUS_UNKNOWN
        </span>
      );
    default:
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-slate-100 border border-slate-200 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
          {status}
        </span>
      );
  }
}

function DeliveryTable({ deliveries }: { deliveries: SosDeliveryDto[] }) {
  if (!deliveries || deliveries.length === 0) {
    return (
      <p className="text-sm text-slate-500 italic">
        No contact delivery records for this SOS event (ensure you have verified/consented emergency contacts).
      </p>
    );
  }

  const hasMockSent = deliveries.some((d) => d.status === 'MOCK_SENT');

  return (
    <div className="space-y-2">
      {hasMockSent && (
        <div className="rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-xs text-amber-900">
          <strong>Notice:</strong> Deliveries marked <code className="font-mono">MOCK_SENT</code> were
          processed by a simulated/development adapter and were <strong>not</strong> sent over a real SMS/email/push network.
        </div>
      )}
      <div className="overflow-x-auto">
        <table className="w-full text-left text-sm border-collapse">
          <thead>
            <tr className="border-b border-slate-200 text-xs uppercase text-slate-500">
              <th className="py-2 pr-3">Contact</th>
              <th className="py-2 pr-3">Channel</th>
              <th className="py-2 pr-3">Destination</th>
              <th className="py-2 pr-3">Status</th>
              <th className="py-2 pr-3">Provider</th>
              <th className="py-2 pr-3">Retries</th>
              <th className="py-2">Error / Details</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {deliveries.map((d) => (
              <tr key={d.id}>
                <td className="py-2.5 pr-3 font-medium text-navy-950">{d.contactName}</td>
                <td className="py-2.5 pr-3 text-slate-700">{d.channel}</td>
                <td className="py-2.5 pr-3 font-mono text-xs text-slate-600">{d.destinationMasked}</td>
                <td className="py-2.5 pr-3">
                  <DeliveryStatusBadge status={d.status} />
                </td>
                <td className="py-2.5 pr-3 text-xs text-slate-600">{d.providerName || '—'}</td>
                <td className="py-2.5 pr-3 text-slate-700">{d.retryCount}</td>
                <td className="py-2.5 text-xs text-slate-600">
                  {d.sanitizedErrorCode
                    ? `Error: ${d.sanitizedErrorCode}`
                    : d.confirmedAt
                      ? `Confirmed ${new Date(d.confirmedAt).toLocaleTimeString()}`
                      : '—'}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}

export function SosPage() {
  const [events, setEvents] = useState<SosEventDto[]>([]);
  const [resources, setResources] = useState<EmergencyResourcesResponse>(DEFAULT_INDIAN_HELPLINES);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [gpsNotice, setGpsNotice] = useState<string | null>(null);
  const [successNotice, setSuccessNotice] = useState<string | null>(null);

  const [includeGps, setIncludeGps] = useState(true);
  const [note, setNote] = useState('');
  const [cancelReason, setCancelReason] = useState('');

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [historyRes, resourcesRes] = await Promise.allSettled([
        getSosHistory(),
        getEmergencyResources(),
      ]);
      if (historyRes.status === 'fulfilled') {
        setEvents(historyRes.value);
      } else {
        setError(extractApiError(historyRes.reason));
      }
      if (resourcesRes.status === 'fulfilled') {
        setResources(resourcesRes.value);
      } else {
        setResources(DEFAULT_INDIAN_HELPLINES);
        setGpsNotice('Emergency helpline API unavailable; displaying standard Indian 112/181/1091/108 reference.');
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const activeSos = useMemo(
    () => events.find((e) => e.status === 'ACTIVE') ?? null,
    [events],
  );

  const pastEvents = useMemo(
    () => events.filter((e) => e.id !== activeSos?.id),
    [events, activeSos],
  );

  const handleActivate = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    setGpsNotice(null);
    setSuccessNotice(null);

    let latitude: number | undefined;
    let longitude: number | undefined;
    let accuracyMeters: number | undefined;

    if (includeGps) {
      try {
        const loc = await acquireCurrentLocation({ timeoutMs: 8000 });
        latitude = loc.latitude;
        longitude = loc.longitude;
        accuracyMeters = loc.accuracyMeters;
      } catch (geoErr) {
        const msg =
          geoErr instanceof Error
            ? geoErr.message
            : 'Unable to acquire device GPS location.';
        setGpsNotice(
          `GPS unavailable (${msg}) — SOS activated without coordinates. Do not rely on stale or approximate location.`,
        );
      }
    }

    try {
      const created = await activateSos({
        triggerSource: 'WEB_MANUAL',
        latitude,
        longitude,
        accuracyMeters,
        note: note.trim() || undefined,
      });
      setEvents((prev) => [created, ...prev.filter((item) => item.id !== created.id)]);
      setNote('');
      setSuccessNotice('SOS alert activated and emergency contact notifications queued.');
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setSubmitting(false);
    }
  };

  const handleCancel = async () => {
    if (!activeSos) return;
    setActionLoading(true);
    setError(null);
    setSuccessNotice(null);
    try {
      const updated = await cancelSos(activeSos.id, cancelReason.trim() || undefined);
      setEvents((prev) => prev.map((e) => (e.id === updated.id ? updated : e)));
      setCancelReason('');
      setSuccessNotice('SOS alert cancelled.');
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setActionLoading(false);
    }
  };

  const handleResolve = async () => {
    if (!activeSos) return;
    setActionLoading(true);
    setError(null);
    setSuccessNotice(null);
    try {
      const updated = await resolveSos(activeSos.id);
      setEvents((prev) => prev.map((e) => (e.id === updated.id ? updated : e)));
      setSuccessNotice('SOS alert marked as resolved.');
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setActionLoading(false);
    }
  };

  const handleRetry = async (sosId: string) => {
    setActionLoading(true);
    setError(null);
    setSuccessNotice(null);
    try {
      const updated = await retrySosDeliveries(sosId);
      setEvents((prev) => prev.map((e) => (e.id === updated.id ? updated : e)));
      setSuccessNotice('Retry requested for failed/unknown SOS deliveries.');
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setActionLoading(false);
    }
  };

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-navy-950 flex items-center gap-2">
              <Siren className="h-6 w-6 text-sos-red" />
              Emergency SOS &amp; Helplines
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Trigger an SOS alert to notify your verified emergency contacts or dial Indian emergency services directly.
            </p>
          </div>
          <button
            type="button"
            onClick={() => void loadData()}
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

        {gpsNotice && (
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-4 text-sm text-amber-900 flex items-start gap-2">
            <MapPin className="h-4 w-4 shrink-0 mt-0.5" />
            <span>{gpsNotice}</span>
          </div>
        )}

        {successNotice && (
          <div className="rounded-xl bg-emerald-50 border border-emerald-200 p-4 text-sm text-emerald-800 flex items-start gap-2">
            <CheckCircle2 className="h-4 w-4 shrink-0 mt-0.5" />
            <span>{successNotice}</span>
          </div>
        )}

        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          {/* Left/Main Column: Active SOS or Activate Form */}
          <div className="lg:col-span-2 space-y-6">
            {activeSos ? (
              <div className="rounded-2xl bg-red-50/70 border-2 border-sos-red p-6 shadow-sm space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex items-center gap-2.5">
                    <span className="inline-flex items-center gap-1.5 rounded-full bg-sos-red px-3 py-1 text-xs font-bold uppercase text-white">
                      <ShieldAlert className="h-3.5 w-3.5" />
                      ACTIVE SOS
                    </span>
                    <span className="text-xs text-slate-600 flex items-center gap-1">
                      <Clock className="h-3.5 w-3.5" />
                      Activated {new Date(activeSos.activatedAt).toLocaleString()}
                    </span>
                  </div>
                  <span className="text-xs font-mono text-slate-500">ID: {activeSos.id.slice(0, 8)}</span>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-sm bg-white rounded-xl p-4 border border-red-200">
                  <div>
                    <div className="text-xs font-semibold uppercase text-slate-500">Location</div>
                    {activeSos.latitude != null && activeSos.longitude != null ? (
                      <div className="mt-1 font-mono text-xs text-navy-950">
                        {activeSos.latitude.toFixed(5)}, {activeSos.longitude.toFixed(5)}
                        {activeSos.accuracyMeters != null && ` (±${Math.round(activeSos.accuracyMeters)}m)`}
                      </div>
                    ) : (
                      <div className="mt-1 text-xs text-amber-800">No GPS coordinates attached</div>
                    )}
                  </div>
                  <div>
                    <div className="text-xs font-semibold uppercase text-slate-500">Trigger &amp; Note</div>
                    <div className="mt-1 text-xs text-navy-950">
                      {activeSos.triggerSource}
                      {activeSos.note ? ` — "${activeSos.note}"` : ''}
                    </div>
                  </div>
                </div>

                <div>
                  <h3 className="text-sm font-semibold text-navy-950 mb-2">
                    Emergency Contact Delivery Status
                  </h3>
                  <div className="bg-white rounded-xl p-4 border border-red-200">
                    <DeliveryTable deliveries={activeSos.deliveries} />
                  </div>
                </div>

                <div className="flex flex-wrap items-end gap-3 pt-2 border-t border-red-200">
                  <div className="flex-1 min-w-[200px]">
                    <label
                      htmlFor="cancel-reason"
                      className="block text-xs font-medium text-slate-700 mb-1"
                    >
                      Cancellation Reason (optional)
                    </label>
                    <input
                      id="cancel-reason"
                      type="text"
                      value={cancelReason}
                      onChange={(e) => setCancelReason(e.target.value)}
                      placeholder="e.g. Accidental tap, false alarm"
                      className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
                    />
                  </div>
                  <button
                    type="button"
                    onClick={() => void handleCancel()}
                    disabled={actionLoading}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-800 hover:bg-slate-100 cursor-pointer disabled:opacity-60"
                  >
                    <XCircle className="h-4 w-4 text-slate-600" />
                    Cancel SOS
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleResolve()}
                    disabled={actionLoading}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-700 cursor-pointer disabled:opacity-60"
                  >
                    <CheckCircle2 className="h-4 w-4" />
                    Resolve SOS
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleRetry(activeSos.id)}
                    disabled={actionLoading}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-navy-900 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800 cursor-pointer disabled:opacity-60"
                  >
                    <RefreshCw className="h-4 w-4" />
                    Retry Failed Deliveries
                  </button>
                </div>
              </div>
            ) : (
              <form
                onSubmit={(e) => void handleActivate(e)}
                className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4"
              >
                <h2 className="text-lg font-semibold text-navy-950">Activate Emergency SOS</h2>
                <p className="text-sm text-slate-600">
                  Activating SOS notifies your verified, consented emergency contacts and places an evidence hold on active journey records.
                </p>

                <label className="flex items-start gap-2.5 text-sm text-slate-700 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={includeGps}
                    onChange={(e) => setIncludeGps(e.target.checked)}
                    className="mt-1 h-4 w-4 rounded border-slate-300 text-sos-red focus:ring-sos-red"
                  />
                  <span>
                    Attach current device GPS location if available (never falls back to hardcoded coordinates if GPS fails)
                  </span>
                </label>

                <div>
                  <label htmlFor="sos-note" className="block text-sm font-medium text-slate-700 mb-1">
                    Emergency Note (optional)
                  </label>
                  <textarea
                    id="sos-note"
                    rows={2}
                    maxLength={500}
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                    placeholder="Briefly describe your situation or landmark..."
                    className="w-full rounded-xl border border-slate-300 px-3.5 py-2 text-sm focus:border-purple-soft focus:outline-none"
                  />
                </div>

                <button
                  type="submit"
                  disabled={submitting}
                  className="inline-flex items-center justify-center gap-2 rounded-xl bg-sos-red px-6 py-3 text-sm font-bold text-white hover:bg-red-700 transition-colors cursor-pointer disabled:opacity-60"
                >
                  <Siren className="h-4 w-4" />
                  {submitting ? 'Activating SOS...' : 'Activate SOS Now'}
                </button>
              </form>
            )}

            {/* SOS Event History */}
            <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4">
              <h2 className="text-lg font-semibold text-navy-950">SOS Event History</h2>
              {loading && events.length === 0 ? (
                <p className="text-sm text-slate-500">Loading SOS history...</p>
              ) : pastEvents.length === 0 ? (
                <p className="text-sm text-slate-500">No past SOS events recorded.</p>
              ) : (
                <div className="space-y-4">
                  {pastEvents.map((ev) => (
                    <div key={ev.id} className="rounded-xl border border-slate-200 p-4 space-y-3">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex items-center gap-2">
                          <span
                            className={`inline-flex rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                              ev.status === 'RESOLVED'
                                ? 'bg-emerald-50 text-emerald-800 border border-emerald-200'
                                : 'bg-slate-100 text-slate-700 border border-slate-200'
                            }`}
                          >
                            {ev.status}
                          </span>
                          <span className="text-xs text-slate-600">
                            {new Date(ev.activatedAt).toLocaleString()}
                          </span>
                        </div>
                        <span className="text-xs font-mono text-slate-400">{ev.id.slice(0, 8)}</span>
                      </div>
                      {ev.cancelReason && (
                        <p className="text-xs text-slate-600">Cancel reason: {ev.cancelReason}</p>
                      )}
                      <DeliveryTable deliveries={ev.deliveries} />
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Right Column: Indian Emergency Helplines */}
          <div className="space-y-4">
            <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="text-lg font-semibold text-navy-950">Indian Emergency Helplines</h2>
                <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
                  {resources.country}
                </span>
              </div>

              <div className="rounded-xl bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900">
                <strong>Important:</strong> {resources.disclaimer}
              </div>

              <a
                href="tel:112"
                className="w-full inline-flex items-center justify-center gap-2 rounded-xl bg-sos-red px-4 py-3 text-sm font-bold text-white hover:bg-red-700 transition-colors"
              >
                <PhoneCall className="h-4 w-4" />
                Call 112 (National Emergency)
              </a>

              <div className="space-y-3">
                {resources.resources.map((res) => (
                  <div
                    key={res.number}
                    className="rounded-xl border border-slate-200 p-3.5 flex items-start justify-between gap-3"
                  >
                    <div>
                      <div className="font-semibold text-sm text-navy-950">
                        {res.number} — {res.name}
                      </div>
                      <p className="mt-0.5 text-xs text-slate-600">{res.description}</p>
                    </div>
                    <a
                      href={`tel:${res.number}`}
                      className="shrink-0 inline-flex items-center gap-1 rounded-lg bg-navy-950 px-3 py-1.5 text-xs font-semibold text-white hover:bg-navy-800"
                    >
                      <PhoneCall className="h-3 w-3" />
                      Call
                    </a>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </div>
    </AppShell>
  );
}
