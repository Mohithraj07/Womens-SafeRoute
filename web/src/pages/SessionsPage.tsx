import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { AppShell } from '../components/AppShell';
import {
  extractApiError,
  fetchActiveSessions,
  logoutAllSessions,
  revokeOtherSessions,
  revokeSession,
  SessionItem,
} from '../services/api';

export function SessionsPage() {
  const navigate = useNavigate();
  const [sessions, setSessions] = useState<SessionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadSessions = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await fetchActiveSessions();
      setSessions(res.data || []);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadSessions();
  }, []);

  const handleRevoke = async (sessionId: string) => {
    setError(null);
    try {
      await revokeSession(sessionId);
      await loadSessions();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const handleRevokeOthers = async () => {
    setError(null);
    try {
      await revokeOtherSessions();
      await loadSessions();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const handleLogoutAll = async () => {
    await logoutAllSessions();
    navigate('/login');
  };

  return (
    <AppShell>
      <div className="max-w-3xl mx-auto rounded-2xl bg-white border border-slate-200 p-6 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-xl font-bold text-navy-950">Active Sessions &amp; Devices</h1>
            <p className="text-sm text-slate-600">
              Manage devices currently signed in to your SafeRoute account.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => void handleRevokeOthers()}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
            >
              Revoke Other Sessions
            </button>
            <button
              type="button"
              onClick={() => void handleLogoutAll()}
              className="rounded-lg bg-sos-red px-3 py-1.5 text-xs font-semibold text-white hover:bg-red-700 cursor-pointer"
            >
              Logout All Devices
            </button>
          </div>
        </div>

        {error && (
          <div className="mt-4 rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
            {error}
          </div>
        )}

        {loading ? (
          <p className="mt-6 text-sm text-slate-500">Loading active sessions…</p>
        ) : sessions.length === 0 ? (
          <p className="mt-6 text-sm text-slate-500">No active sessions found.</p>
        ) : (
          <ul className="mt-6 divide-y divide-slate-100">
            {sessions.map((s) => (
              <li key={s.sessionId} className="py-4 flex items-center justify-between gap-4">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-medium text-navy-950 text-sm">{s.deviceName}</span>
                    <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-600">
                      {s.deviceType}
                    </span>
                    {s.current && (
                      <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-xs font-semibold text-emerald-800">
                        Current
                      </span>
                    )}
                  </div>
                  <p className="mt-1 text-xs text-slate-500">
                    Created: {new Date(s.createdAt).toLocaleString()} • Last used:{' '}
                    {s.lastUsedAt ? new Date(s.lastUsedAt).toLocaleString() : '—'}
                  </p>
                </div>
                {!s.current && (
                  <button
                    type="button"
                    onClick={() => void handleRevoke(s.sessionId)}
                    className="rounded-lg border border-rose-200 px-3 py-1.5 text-xs font-medium text-rose-700 hover:bg-rose-50 cursor-pointer"
                  >
                    Revoke
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
    </AppShell>
  );
}
