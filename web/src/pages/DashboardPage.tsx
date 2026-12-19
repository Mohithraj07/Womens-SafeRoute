import { Link } from 'react-router-dom';
import {
  ShieldCheck,
  User,
  MonitorSmartphone,
  PhoneCall,
  Users,
  Siren,
  Navigation,
  History,
  Bell,
  Shield,
} from 'lucide-react';
import { AppShell } from '../components/AppShell';
import { useAuthStore } from '../store/useAuthStore';

export function DashboardPage() {
  const user = useAuthStore((s) => s.user);

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm flex flex-wrap items-center justify-between gap-4">
          <div>
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 border border-emerald-200 px-3 py-1 text-xs font-semibold text-emerald-800">
              <ShieldCheck className="h-3.5 w-3.5" />
              Account Status: {user?.accountStatus ?? 'UNKNOWN'}
            </span>
            <h1 className="mt-3 text-2xl font-bold text-navy-950">
              Welcome back, {user?.fullName}
            </h1>
            <p className="mt-1 text-sm text-slate-600">
              {user?.email} • {user?.mobileNumber}
            </p>
          </div>

          <a
            href="tel:112"
            className="inline-flex items-center gap-2 rounded-xl bg-sos-red px-5 py-3 text-sm font-semibold text-white hover:bg-red-700 transition-colors"
          >
            <PhoneCall className="h-4 w-4" />
            Emergency Helpline 112
          </a>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <Link
            to="/sos"
            className="rounded-2xl bg-red-50/60 border border-red-200 p-6 shadow-sm hover:border-sos-red transition-colors"
          >
            <Siren className="h-5 w-5 text-sos-red" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">SOS &amp; Emergency</h2>
            <p className="mt-1 text-sm text-slate-600">
              Activate SOS, manage active alerts, inspect delivery status, and access Indian helplines.
            </p>
          </Link>

          <Link
            to="/journeys"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <Navigation className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Safe Journey Planner</h2>
            <p className="mt-1 text-sm text-slate-600">
              Compare route safety scores, start live tracking, and share your journey with contacts.
            </p>
          </Link>

          <Link
            to="/safety"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <Shield className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Safety Observations</h2>
            <p className="mt-1 text-sm text-slate-600">
              Report street lighting, CCTV, police/hospital presence, or hazards for community review.
            </p>
          </Link>

          <Link
            to="/history"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <History className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Journey History</h2>
            <p className="mt-1 text-sm text-slate-600">
              Review past journeys, route deviation counts, and incident hold statuses.
            </p>
          </Link>

          <Link
            to="/notifications"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <Bell className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Notification History</h2>
            <p className="mt-1 text-sm text-slate-600">
              View SOS notification dispatch logs, channel statuses, and retry counts.
            </p>
          </Link>

          <Link
            to="/contacts"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <Users className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Emergency Contacts</h2>
            <p className="mt-1 text-sm text-slate-600">
              Manage trusted contacts, verify phones via OTP, set priorities, and manage consent.
            </p>
          </Link>
          <Link
            to="/profile"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <User className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Profile &amp; Password</h2>
            <p className="mt-1 text-sm text-slate-600">
              View account verification status, roles, and update your profile or password.
            </p>
          </Link>

          <Link
            to="/sessions"
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm hover:border-purple-soft transition-colors"
          >
            <MonitorSmartphone className="h-5 w-5 text-purple-soft" />
            <h2 className="mt-3 text-lg font-semibold text-navy-950">Active Sessions &amp; Devices</h2>
            <p className="mt-1 text-sm text-slate-600">
              Inspect active devices and revoke individual or all other sessions.
            </p>
          </Link>
        </div>
      </div>
    </AppShell>
  );
}
