import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Shield, Navigation, PhoneCall, Activity } from 'lucide-react';
import { useAppStore } from '../store/useAppStore';
import { useAuthStore } from '../store/useAuthStore';

export function WelcomePage() {
  const { backendStatus, healthData, checkHealth } = useAppStore();
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);

  useEffect(() => {
    void checkHealth();
  }, [checkHealth]);

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col">
      <header className="bg-navy-950 text-white px-6 py-4 flex items-center justify-between shadow-sm">
        <div className="flex items-center gap-3">
          <div className="h-9 w-9 rounded-xl bg-purple-soft/20 border border-purple-soft/40 flex items-center justify-center">
            <Shield className="h-5 w-5 text-purple-300" />
          </div>
          <div>
            <h1 className="text-lg font-semibold tracking-tight">Women&apos;s SafeRoute</h1>
            <p className="text-xs text-slate-300">Intelligent Personal Safety &amp; Emergency Network</p>
          </div>
        </div>
        <div className="flex items-center gap-3">
          <span
            className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-medium ${
              backendStatus === 'up'
                ? 'bg-emerald-500/20 text-emerald-200 border border-emerald-400/30'
                : backendStatus === 'checking'
                  ? 'bg-amber-500/20 text-amber-200 border border-amber-400/30'
                  : 'bg-rose-500/20 text-rose-200 border border-rose-400/30'
            }`}
          >
            <Activity className="h-3.5 w-3.5" />
            API: {backendStatus === 'up' ? 'Connected' : backendStatus === 'checking' ? 'Checking' : 'Offline'}
          </span>
          <a
            href="tel:112"
            className="inline-flex items-center gap-1.5 rounded-lg bg-sos-red px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 transition-colors"
          >
            <PhoneCall className="h-3.5 w-3.5" />
            Call 112
          </a>
        </div>
      </header>

      <main className="flex-1 max-w-5xl w-full mx-auto px-6 py-12">
        <div className="rounded-2xl bg-white border border-slate-200 p-8 shadow-sm">
          <span className="inline-block rounded-full bg-purple-100 text-purple-800 px-3 py-1 text-xs font-semibold">
            Women&apos;s SafeRoute — Safety &amp; Emergency Platform
          </span>
          <h2 className="mt-4 text-3xl font-bold text-navy-950 tracking-tight">
            Safety-aware navigation &amp; trusted emergency response.
          </h2>
          <p className="mt-3 text-slate-600 max-w-2xl leading-relaxed">
            Women&apos;s SafeRoute connects your journey, trusted emergency contacts, safety check-ins, and
            incident-aware routing to a central Java 21 Spring Boot backend. No area or journey is guaranteed safe;
            the platform surfaces available data, confidence levels, and rapid emergency workflows.
          </p>

          <div className="mt-6 flex flex-wrap gap-3">
            {isAuthenticated ? (
              <Link
                to="/dashboard"
                className="rounded-lg bg-navy-950 px-5 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 transition-colors"
              >
                Open Dashboard
              </Link>
            ) : (
              <>
                <Link
                  to="/register"
                  className="rounded-lg bg-navy-950 px-5 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 transition-colors"
                >
                  Create Account
                </Link>
                <Link
                  to="/login"
                  className="rounded-lg border border-slate-300 px-5 py-2.5 text-sm font-semibold text-navy-950 hover:bg-slate-50 transition-colors"
                >
                  Sign In
                </Link>
              </>
            )}
          </div>

          <div className="mt-8 grid grid-cols-1 md:grid-cols-3 gap-4">
            <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-5">
              <Navigation className="h-5 w-5 text-purple-soft" />
              <h3 className="mt-3 font-semibold text-navy-900">Safety-Weighted Routing</h3>
              <p className="mt-1 text-sm text-slate-600">
                Compare fastest, shortest, balanced, and safety-weighted routes with data freshness indicators.
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-5">
              <Shield className="h-5 w-5 text-purple-soft" />
              <h3 className="mt-3 font-semibold text-navy-900">Trusted Contact Network</h3>
              <p className="mt-1 text-sm text-slate-600">
                Explicitly share live journey coordinates with verified contacts and track acknowledgements.
              </p>
            </div>
            <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-5">
              <PhoneCall className="h-5 w-5 text-sos-red" />
              <h3 className="mt-3 font-semibold text-navy-900">Durable SOS Workflow</h3>
              <p className="mt-1 text-sm text-slate-600">
                One-tap SOS activation with idempotent persistence, escalation rules, and 112 quick dial.
              </p>
            </div>
          </div>

          {healthData && (
            <div className="mt-8 rounded-xl bg-navy-950 text-slate-200 p-4 text-xs font-mono">
              Backend Health: {healthData.service} v{healthData.version} ({healthData.environment}) — {healthData.status}
            </div>
          )}
        </div>
      </main>
    </div>
  );
}
