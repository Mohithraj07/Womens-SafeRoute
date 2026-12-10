import { FormEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AppShell } from '../components/AppShell';
import { extractApiError, registerUser } from '../services/api';

export function validateRegistrationForm(fields: {
  fullName: string;
  email: string;
  mobileNumber: string;
  password: string;
  confirmPassword: string;
  termsAccepted: boolean;
}): string | null {
  if (fields.fullName.trim().length < 2) return 'Full name must be at least 2 characters.';
  if (!fields.email.includes('@')) return 'Please enter a valid email address.';
  const cleaned = fields.mobileNumber.replace(/[\s\-()]/g, '');
  if (!/^(\+91|91|0)?[6-9]\d{9}$/.test(cleaned)) {
    return 'Please enter a valid Indian mobile number.';
  }
  if (fields.password.length < 8) return 'Password must be at least 8 characters.';
  if (!/[A-Z]/.test(fields.password) || !/[a-z]/.test(fields.password) || !/\d/.test(fields.password) || !/[^A-Za-z0-9]/.test(fields.password)) {
    return 'Password must include uppercase, lowercase, number, and special character.';
  }
  if (fields.password !== fields.confirmPassword) return 'Passwords do not match.';
  if (!fields.termsAccepted) return 'You must accept the terms and privacy policy.';
  return null;
}

export function RegisterPage() {
  const navigate = useNavigate();
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [mobileNumber, setMobileNumber] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [termsAccepted, setTermsAccepted] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    const validationError = validateRegistrationForm({
      fullName,
      email,
      mobileNumber,
      password,
      confirmPassword,
      termsAccepted,
    });
    if (validationError) {
      setError(validationError);
      return;
    }

    setLoading(true);
    try {
      const res = await registerUser({
        fullName,
        email,
        mobileNumber,
        password,
        termsAccepted,
      });
      navigate('/verify-otp', {
        state: {
          destination: res.data.otpDestination,
          purpose: 'REGISTRATION',
          devMockOtpAdapter: res.data.devMockOtpAdapter,
          devOtp: res.data.devOtp,
        },
      });
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AppShell>
      <div className="max-w-md mx-auto rounded-2xl bg-white border border-slate-200 p-8 shadow-sm">
        <h1 className="text-2xl font-bold text-navy-950">Create your SafeRoute account</h1>
        <p className="mt-1 text-sm text-slate-600">
          Your personal details and emergency contacts are protected by privacy-by-design controls.
        </p>

        {error && (
          <div role="alert" className="mt-4 rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
            {error}
          </div>
        )}

        <form onSubmit={(e) => void handleSubmit(e)} className="mt-6 space-y-4">
          <div>
            <label htmlFor="fullName" className="block text-sm font-medium text-slate-700">Full Name</label>
            <input
              id="fullName"
              type="text"
              required
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              placeholder="Ananya Sharma"
            />
          </div>

          <div>
            <label htmlFor="email" className="block text-sm font-medium text-slate-700">Email Address</label>
            <input
              id="email"
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              placeholder="ananya@example.com"
            />
          </div>

          <div>
            <label htmlFor="mobileNumber" className="block text-sm font-medium text-slate-700">Indian Mobile Number</label>
            <input
              id="mobileNumber"
              type="tel"
              required
              value={mobileNumber}
              onChange={(e) => setMobileNumber(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              placeholder="+919876543210"
            />
          </div>

          <div>
            <label htmlFor="password" className="block text-sm font-medium text-slate-700">Password</label>
            <input
              id="password"
              type="password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              placeholder="Min 8 chars, upper, lower, digit & symbol"
            />
          </div>

          <div>
            <label htmlFor="confirmPassword" className="block text-sm font-medium text-slate-700">Confirm Password</label>
            <input
              id="confirmPassword"
              type="password"
              required
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
            />
          </div>

          <label className="flex items-start gap-2.5 text-xs text-slate-600">
            <input
              type="checkbox"
              checked={termsAccepted}
              onChange={(e) => setTermsAccepted(e.target.checked)}
              className="mt-0.5 rounded border-slate-300"
            />
            <span>
              I accept the Terms of Service and Privacy Policy (DPDP Act consent for safety &amp; emergency processing).
            </span>
          </label>

          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-lg bg-navy-950 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
          >
            {loading ? 'Creating account…' : 'Create Account'}
          </button>
        </form>

        <p className="mt-5 text-center text-sm text-slate-600">
          Already registered?{' '}
          <Link to="/login" className="font-medium text-purple-soft hover:underline">
            Sign in
          </Link>
        </p>
      </div>
    </AppShell>
  );
}
