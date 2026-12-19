import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { extractApiError, respondToContactInvitation } from '../services/api';

export function RespondInvitationPage() {
  const [searchParams] = useSearchParams();
  const [token, setToken] = useState(searchParams.get('token') || '');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [doneMessage, setDoneMessage] = useState<string | null>(null);

  const handleRespond = async (action: 'ACCEPT' | 'DECLINE') => {
    setError(null);
    setDoneMessage(null);
    if (!token.trim()) {
      setError('Invitation token is required.');
      return;
    }
    setLoading(true);
    try {
      const res = await respondToContactInvitation({ token: token.trim(), action });
      setDoneMessage(res.message || 'Your response has been recorded.');
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AppShell>
      <div className="max-w-lg mx-auto rounded-2xl bg-white border border-slate-200 p-8 shadow-sm space-y-5">
        <div className="flex items-center gap-3">
          <ShieldCheck className="h-6 w-6 text-purple-soft" />
          <h1 className="text-2xl font-bold text-navy-950">Emergency Contact Consent</h1>
        </div>

        <div className="rounded-xl bg-slate-50 border border-slate-200 p-4 text-sm text-slate-700 space-y-2">
          <p className="font-semibold text-navy-950">What you are consenting to:</p>
          <ul className="list-disc pl-5 space-y-1">
            <li>
              <strong>One-Time SOS Alerts:</strong> When the user triggers an SOS emergency, verified contacts
              may receive the user&apos;s name, emergency ID, activation timestamp, and snapshot location link.
            </li>
            <li>
              <strong>Continuous Live-Location Sharing:</strong> Ongoing live-location updates during an active
              journey or emergency require your explicit accepted consent <em>and</em> a verified phone number,
              and only occur when the user actively initiates sharing.
            </li>
            <li>
              <strong>Revocable Anytime:</strong> Accepting this invitation does not automatically start live
              tracking, and consent can be revoked at any time.
            </li>
          </ul>
        </div>

        {error && (
          <div role="alert" className="rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
            {error}
          </div>
        )}
        {doneMessage && (
          <div className="rounded-lg bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
            {doneMessage}
          </div>
        )}

        <div>
          <label htmlFor="inviteToken" className="block text-sm font-medium text-slate-700">
            Invitation Token
          </label>
          <input
            id="inviteToken"
            type="text"
            value={token}
            onChange={(e) => setToken(e.target.value)}
            placeholder="Paste invitation token"
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </div>

        <div className="flex flex-wrap gap-3">
          <button
            type="button"
            disabled={loading}
            onClick={() => void handleRespond('ACCEPT')}
            className="flex-1 rounded-lg bg-navy-950 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-50 cursor-pointer"
          >
            Accept Consent
          </button>
          <button
            type="button"
            disabled={loading}
            onClick={() => void handleRespond('DECLINE')}
            className="flex-1 rounded-lg border border-slate-300 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50 cursor-pointer"
          >
            Decline
          </button>
        </div>
      </div>
    </AppShell>
  );
}
