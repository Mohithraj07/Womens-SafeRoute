import { FormEvent, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { AppShell } from '../components/AppShell';
import { extractApiError, resetPassword } from '../services/api';

interface LocationState {
  destination?: string;
  devMockOtpAdapter?: boolean;
  devOtp?: string | null;
}

export function ResetPasswordPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const state = (location.state as LocationState | null) || {};

  const [destination, setDestination] = useState(state.destination || '');
  const [otp, setOtp] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    if (newPassword !== confirmPassword) {
      setError('Passwords do not match.');
      return;
    }

    setLoading(true);
    try {
      await resetPassword({
        destination: destination.trim(),
        otp: otp.trim(),
        newPassword,
      });
      setSuccess('Password reset successful. Please sign in with your new password.');
      setTimeout(() => navigate('/login'), 1200);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AppShell>
      <div className="max-w-md mx-auto rounded-2xl bg-white border border-slate-200 p-8 shadow-sm">
        <h1 className="text-2xl font-bold text-navy-950">Set a new password</h1>
        <p className="mt-1 text-sm text-slate-600">
          Enter your verification code and choose a strong new password. All active sessions will be signed out.
        </p>

        {state.devMockOtpAdapter && (
          <div className="mt-4 rounded-lg bg-amber-50 border border-amber-200 px-4 py-3 text-xs text-amber-900">
            {state.devOtp
              ? `Dev Mock OTP Adapter: ${state.devOtp}`
              : 'Dev Mock OTP Adapter active (real SMS/email is not sent in development).'}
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
              Email or Mobile Number
            </label>
            <input
              id="destination"
              type="text"
              required
              value={destination}
              onChange={(e) => setDestination(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="otp" className="block text-sm font-medium text-slate-700">6-Digit OTP</label>
            <input
              id="otp"
              type="text"
              maxLength={6}
              required
              value={otp}
              onChange={(e) => setOtp(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm tracking-widest focus:border-purple-soft focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="newPassword" className="block text-sm font-medium text-slate-700">New Password</label>
            <input
              id="newPassword"
              type="password"
              required
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="confirmPassword" className="block text-sm font-medium text-slate-700">Confirm New Password</label>
            <input
              id="confirmPassword"
              type="password"
              required
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-lg bg-navy-950 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
          >
            {loading ? 'Resetting…' : 'Reset Password'}
          </button>
        </form>

        <p className="mt-5 text-center text-sm text-slate-600">
          <Link to="/login" className="font-medium text-purple-soft hover:underline">
            Back to Sign In
          </Link>
        </p>
      </div>
    </AppShell>
  );
}
