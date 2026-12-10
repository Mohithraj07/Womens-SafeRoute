import { FormEvent, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { AppShell } from '../components/AppShell';
import { extractApiError, resendOtpCode, verifyOtpCode } from '../services/api';

interface LocationState {
  destination?: string;
  purpose?: 'REGISTRATION' | 'PASSWORD_RESET';
  devMockOtpAdapter?: boolean;
  devOtp?: string | null;
}

export function VerifyOtpPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const state = (location.state as LocationState | null) || {};

  const [destination, setDestination] = useState(state.destination || '');
  const [otp, setOtp] = useState('');
  const [devOtpNotice, setDevOtpNotice] = useState<string | null>(
    state.devMockOtpAdapter
      ? state.devOtp
        ? `Dev Mock OTP Adapter: ${state.devOtp}`
        : 'Dev Mock OTP Adapter active (real SMS/email is not sent in development).'
      : null,
  );
  const [loading, setLoading] = useState(false);
  const [resending, setResending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const purpose = state.purpose || 'REGISTRATION';

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSuccess(null);
    if (!/^\d{6}$/.test(otp.trim())) {
      setError('Please enter the 6-digit verification code.');
      return;
    }

    setLoading(true);
    try {
      await verifyOtpCode({ destination: destination.trim(), otp: otp.trim(), purpose });
      setSuccess('Verification successful! You can now sign in.');
      setTimeout(() => navigate('/login'), 1200);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  const handleResend = async () => {
    setError(null);
    setSuccess(null);
    setResending(true);
    try {
      const res = await resendOtpCode({ destination: destination.trim(), purpose });
      setSuccess(res.message);
      if (res.data?.devMockOtpAdapter) {
        setDevOtpNotice(
          res.data.devOtp
            ? `Dev Mock OTP Adapter: ${res.data.devOtp}`
            : 'Dev Mock OTP Adapter active (real SMS/email is not sent in development).',
        );
      }
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setResending(false);
    }
  };

  return (
    <AppShell>
      <div className="max-w-md mx-auto rounded-2xl bg-white border border-slate-200 p-8 shadow-sm">
        <h1 className="text-2xl font-bold text-navy-950">Verify your account</h1>
        <p className="mt-1 text-sm text-slate-600">
          Enter the 6-digit verification code sent to your registered destination.
        </p>

        {devOtpNotice && (
          <div className="mt-4 rounded-lg bg-amber-50 border border-amber-200 px-4 py-3 text-xs text-amber-900">
            {devOtpNotice}
          </div>
        )}
        {error && (
          <div role="alert" className="mt-4 rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
            {error}
          </div>
        )}
        {success && (
          <div className="mt-4 rounded-lg bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
            {success}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="mt-6 space-y-4">
          <div>
            <label htmlFor="destination" className="block text-sm font-medium text-slate-700">
              Mobile Number or Email
            </label>
            <input
              id="destination"
              type="text"
              required
              value={destination}
              onChange={(e) => setDestination(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              placeholder="+919876543210"
            />
          </div>

          <div>
            <label htmlFor="otp" className="block text-sm font-medium text-slate-700">6-Digit OTP</label>
            <input
              id="otp"
              type="text"
              inputMode="numeric"
              maxLength={6}
              required
              value={otp}
              onChange={(e) => setOtp(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm tracking-widest focus:border-purple-soft focus:outline-none"
              placeholder="123456"
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-lg bg-navy-950 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
          >
            {loading ? 'Verifying…' : 'Verify OTP'}
          </button>
        </form>

        <div className="mt-4 flex items-center justify-between text-sm">
          <button
            type="button"
            disabled={resending || !destination.trim()}
            onClick={() => void handleResend()}
            className="font-medium text-purple-soft hover:underline disabled:opacity-50 cursor-pointer"
          >
            {resending ? 'Sending…' : 'Resend OTP'}
          </button>
          <Link to="/login" className="text-slate-600 hover:underline">
            Back to Sign In
          </Link>
        </div>
      </div>
    </AppShell>
  );
}
