import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, History, Navigation, RefreshCw, ShieldAlert } from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { extractApiError } from '../services/api';
import { JourneyDto, listJourneys } from '../services/journeysApi';

function JourneyStatusBadge({ status }: { status: JourneyDto['status'] }) {
  switch (status) {
    case 'ACTIVE':
      return (
        <span className="inline-flex rounded-full bg-emerald-50 border border-emerald-200 px-2.5 py-0.5 text-xs font-semibold text-emerald-800">
          ACTIVE
        </span>
      );
    case 'PLANNED':
      return (
        <span className="inline-flex rounded-full bg-indigo-50 border border-indigo-200 px-2.5 py-0.5 text-xs font-semibold text-indigo-800">
          PLANNED
        </span>
      );
    case 'COMPLETED':
      return (
        <span className="inline-flex rounded-full bg-slate-100 border border-slate-200 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
          COMPLETED
        </span>
      );
    case 'CANCELLED':
      return (
        <span className="inline-flex rounded-full bg-red-50 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
          CANCELLED
        </span>
      );
  }
}

export function JourneyHistoryPage() {
  const [journeys, setJourneys] = useState<JourneyDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadJourneys = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await listJourneys();
      setJourneys(data);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadJourneys();
  }, [loadJourneys]);

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-navy-950 flex items-center gap-2">
              <History className="h-6 w-6 text-purple-soft" />
              Journey History
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Review your planned, active, completed, and cancelled journeys along with deviation and incident hold flags.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <Link
              to="/journeys"
              className="inline-flex items-center gap-1.5 rounded-xl bg-purple-soft px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-500 transition-colors"
            >
              <Navigation className="h-4 w-4" />
              Open Journey Planner
            </Link>
            <button
              type="button"
              onClick={() => void loadJourneys()}
              disabled={loading}
              className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
            >
              <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        </div>

        {error && (
          <div className="rounded-xl bg-red-50 border border-red-200 p-4 text-sm text-red-800 flex items-start gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
        )}

        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm">
          {loading ? (
            <p className="text-sm text-slate-500">Loading journey history...</p>
          ) : journeys.length === 0 ? (
            <div className="text-center py-8 space-y-3">
              <p className="text-sm text-slate-600">No journeys recorded yet.</p>
              <Link
                to="/journeys"
                className="inline-flex items-center gap-1.5 rounded-xl bg-navy-950 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800"
              >
                <Navigation className="h-4 w-4" />
                Plan Your First Journey
              </Link>
            </div>
          ) : (
            <div className="space-y-3">
              {journeys.map((j) => (
                <div
                  key={j.id}
                  className="rounded-xl border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-4"
                >
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <JourneyStatusBadge status={j.status} />
                      {j.deviationActive && (
                        <span className="inline-flex items-center gap-1 rounded-full bg-orange-50 border border-orange-200 px-2.5 py-0.5 text-xs font-semibold text-orange-800">
                          <AlertTriangle className="h-3 w-3" />
                          Deviation Active ({j.deviationCount})
                        </span>
                      )}
                      {!j.deviationActive && j.deviationCount > 0 && (
                        <span className="inline-flex rounded-full bg-amber-50 border border-amber-200 px-2.5 py-0.5 text-xs font-medium text-amber-800">
                          {j.deviationCount} Deviation(s)
                        </span>
                      )}
                      {j.incidentHold && (
                        <span className="inline-flex items-center gap-1 rounded-full bg-red-50 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
                          <ShieldAlert className="h-3 w-3" />
                          Incident Hold
                        </span>
                      )}
                    </div>

                    <div className="text-sm font-semibold text-navy-950">
                      {j.originLabel || `${j.originLat.toFixed(4)}, ${j.originLng.toFixed(4)}`}
                      <span className="mx-2 text-slate-400">→</span>
                      {j.destinationLabel ||
                        `${j.destinationLat.toFixed(4)}, ${j.destinationLng.toFixed(4)}`}
                    </div>

                    <div className="text-xs text-slate-500 flex flex-wrap gap-3">
                      <span>ID: {j.id.slice(0, 8)}</span>
                      {j.startedAt && <span>Started: {new Date(j.startedAt).toLocaleString()}</span>}
                      {j.endedAt && <span>Ended: {new Date(j.endedAt).toLocaleString()}</span>}
                    </div>
                  </div>

                  <Link
                    to={`/journeys?journeyId=${encodeURIComponent(j.id)}`}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-navy-950 hover:bg-slate-50 transition-colors"
                  >
                    <Navigation className="h-3.5 w-3.5" />
                    View in Planner
                  </Link>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </AppShell>
  );
}
