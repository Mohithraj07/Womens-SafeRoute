import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, Bell, RefreshCw } from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { extractApiError } from '../services/api';
import {
  getNotificationHistory,
  getUnreadNotificationCount,
  markAllNotificationsAsRead,
  markNotificationAsRead,
  NotificationHistoryItemDto,
  SosDeliveryStatus,
} from '../services/sosApi';

function StatusBadge({ status }: { status: SosDeliveryStatus }) {
  switch (status) {
    case 'DELIVERED':
    case 'SENT':
      return (
        <span className="inline-flex rounded-full bg-emerald-50 border border-emerald-200 px-2.5 py-0.5 text-xs font-semibold text-emerald-800">
          {status}
        </span>
      );
    case 'MOCK_SENT':
      return (
        <span
          title="Simulated delivery in mock/development mode — not a real dispatch"
          className="inline-flex rounded-full bg-amber-50 border border-amber-300 px-2.5 py-0.5 text-xs font-semibold text-amber-800"
        >
          MOCK_SENT (Simulated)
        </span>
      );
    case 'FAILED':
      return (
        <span className="inline-flex rounded-full bg-red-50 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
          FAILED
        </span>
      );
    default:
      return (
        <span className="inline-flex rounded-full bg-slate-100 border border-slate-200 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
          {status}
        </span>
      );
  }
}

export function NotificationsPage() {
  const [items, setItems] = useState<NotificationHistoryItemDto[]>([]);
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [loading, setLoading] = useState(true);
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadHistory = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [data, unread] = await Promise.all([
        getNotificationHistory(),
        getUnreadNotificationCount(),
      ]);
      setItems(data);
      setUnreadCount(unread);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  }, []);

  const handleMarkRead = async (id: string) => {
    setUpdatingId(id);
    setError(null);
    try {
      const updated = await markNotificationAsRead(id);
      setItems((prev) => prev.map((item) => (item.id === id ? updated : item)));
      setUnreadCount((c) => Math.max(0, c - 1));
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setUpdatingId(null);
    }
  };

  const handleMarkAllRead = async () => {
    setMarkingAll(true);
    setError(null);
    try {
      await markAllNotificationsAsRead();
      const nowIso = new Date().toISOString();
      setItems((prev) => prev.map((item) => ({ ...item, readAt: item.readAt || nowIso })));
      setUnreadCount(0);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setMarkingAll(false);
    }
  };

  useEffect(() => {
    void loadHistory();
  }, [loadHistory]);

  const hasMock = items.some((i) => i.status === 'MOCK_SENT');

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-navy-950 flex items-center gap-2">
              <Bell className="h-6 w-6 text-purple-soft" />
              Notification Delivery History
              {unreadCount > 0 && (
                <span className="inline-flex items-center rounded-full bg-red-100 border border-red-200 px-2.5 py-0.5 text-xs font-semibold text-red-700">
                  {unreadCount} unread
                </span>
              )}
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              Audit trail of SOS alert dispatches to your emergency contacts.
            </p>
          </div>
          <div className="flex items-center gap-2">
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={() => void handleMarkAllRead()}
                disabled={markingAll || loading}
                className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-medium text-navy-950 hover:bg-slate-50 cursor-pointer disabled:opacity-60"
              >
                {markingAll ? 'Marking...' : 'Mark All Read'}
              </button>
            )}
            <button
              type="button"
              onClick={() => void loadHistory()}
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

        {hasMock && (
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-4 text-xs text-amber-900">
            <strong>Simulation Notice:</strong> Entries marked{' '}
            <code className="font-mono">MOCK_SENT</code> were handled by a non-production mock adapter and do not represent real SMS, email, or push delivery.
          </div>
        )}

        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm">
          {loading ? (
            <p className="text-sm text-slate-500">Loading notification history...</p>
          ) : items.length === 0 ? (
            <p className="text-sm text-slate-500">No SOS notifications have been dispatched yet.</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm border-collapse">
                <thead>
                  <tr className="border-b border-slate-200 text-xs uppercase text-slate-500">
                    <th className="py-2.5 pr-3">Time</th>
                    <th className="py-2.5 pr-3">Contact</th>
                    <th className="py-2.5 pr-3">Channel</th>
                    <th className="py-2.5 pr-3">Destination</th>
                    <th className="py-2.5 pr-3">Status</th>
                    <th className="py-2.5 pr-3">Provider</th>
                    <th className="py-2.5 pr-3">Retries</th>
                    <th className="py-2.5 pr-3">Details</th>
                    <th className="py-2.5">Read State</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {items.map((item) => (
                    <tr key={item.id} className={!item.readAt ? 'bg-slate-50/80' : ''}>
                      <td className="py-3 pr-3 text-xs text-slate-600 whitespace-nowrap">
                        {new Date(item.createdAt).toLocaleString()}
                      </td>
                      <td className="py-3 pr-3 font-medium text-navy-950">{item.contactName}</td>
                      <td className="py-3 pr-3 text-slate-700">{item.channel}</td>
                      <td className="py-3 pr-3 font-mono text-xs text-slate-600">
                        {item.destinationMasked}
                      </td>
                      <td className="py-3 pr-3">
                        <StatusBadge status={item.status} />
                      </td>
                      <td className="py-3 pr-3 text-xs text-slate-600">
                        {item.providerName || '—'}
                      </td>
                      <td className="py-3 pr-3 text-slate-700">{item.retryCount}</td>
                      <td className="py-3 pr-3 text-xs text-slate-600">
                        {item.sanitizedErrorCode
                          ? `Error: ${item.sanitizedErrorCode}`
                          : item.confirmedAt
                            ? `Confirmed ${new Date(item.confirmedAt).toLocaleTimeString()}`
                            : '—'}
                      </td>
                      <td className="py-3 text-xs">
                        {item.readAt ? (
                          <span className="text-slate-500">Read</span>
                        ) : (
                          <button
                            type="button"
                            onClick={() => void handleMarkRead(item.id)}
                            disabled={updatingId === item.id}
                            className="rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs font-medium text-navy-950 hover:bg-slate-100 cursor-pointer disabled:opacity-60"
                          >
                            {updatingId === item.id ? 'Saving...' : 'Mark Read'}
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    </AppShell>
  );
}
