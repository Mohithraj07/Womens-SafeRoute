import { ReactNode } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  Shield,
  PhoneCall,
  LogOut,
  User,
  MonitorSmartphone,
  LayoutDashboard,
  Users,
  Navigation,
  Siren,
  Bell,
  History,
  ShieldCheck,
} from 'lucide-react';
import { useAuthStore } from '../store/useAuthStore';
import { logoutUser } from '../services/api';

interface AppShellProps {
  children: ReactNode;
}

export function AppShell({ children }: AppShellProps) {
  const { isAuthenticated, user } = useAuthStore();
  const navigate = useNavigate();

  const handleLogout = async () => {
    await logoutUser();
    navigate('/login');
  };

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col">
      <header className="bg-navy-950 text-white px-4 sm:px-6 py-3.5 shadow-sm">
        <div className="max-w-6xl mx-auto flex flex-wrap items-center justify-between gap-3 sm:gap-4">
          <Link to={isAuthenticated ? '/dashboard' : '/'} className="flex items-center gap-3 min-w-0">
            <div className="h-9 w-9 shrink-0 rounded-xl bg-purple-soft/20 border border-purple-soft/40 flex items-center justify-center">
              <Shield className="h-5 w-5 text-purple-300" />
            </div>
            <div className="min-w-0">
              <div className="text-base font-semibold tracking-tight truncate">Women&apos;s SafeRoute</div>
              <div className="text-xs text-slate-300 truncate">Personal Safety &amp; Emergency Network</div>
            </div>
          </Link>

          <nav className="flex flex-wrap items-center gap-1.5 sm:gap-3 text-sm max-w-full">
            {isAuthenticated ? (
              <>
                <Link
                  to="/dashboard"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <LayoutDashboard className="h-4 w-4" />
                  Dashboard
                </Link>
                <Link
                  to="/journeys"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <Navigation className="h-4 w-4" />
                  Journeys
                </Link>
                <Link
                  to="/history"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <History className="h-4 w-4" />
                  History
                </Link>
                <Link
                  to="/sos"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-red-300 hover:bg-navy-800 transition-colors font-medium"
                >
                  <Siren className="h-4 w-4" />
                  SOS
                </Link>
                <Link
                  to="/safety"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <ShieldCheck className="h-4 w-4" />
                  Safety
                </Link>
                <Link
                  to="/notifications"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <Bell className="h-4 w-4" />
                  Notifications
                </Link>
                <Link
                  to="/contacts"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <Users className="h-4 w-4" />
                  Contacts
                </Link>
                <Link
                  to="/profile"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <User className="h-4 w-4" />
                  {user?.fullName?.split(' ')[0] || 'Profile'}
                </Link>
                <Link
                  to="/sessions"
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  <MonitorSmartphone className="h-4 w-4" />
                  Sessions
                </Link>
                <button
                  type="button"
                  onClick={() => void handleLogout()}
                  className="inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors cursor-pointer"
                >
                  <LogOut className="h-4 w-4" />
                  Logout
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  className="rounded-lg px-3 py-1.5 text-slate-200 hover:bg-navy-800 transition-colors"
                >
                  Sign In
                </Link>
                <Link
                  to="/register"
                  className="rounded-lg bg-purple-soft px-3.5 py-1.5 font-medium text-white hover:bg-indigo-500 transition-colors"
                >
                  Create Account
                </Link>
              </>
            )}

            <a
              href="tel:112"
              className="inline-flex items-center gap-1.5 rounded-lg bg-sos-red px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-red-700 transition-colors"
            >
              <PhoneCall className="h-3.5 w-3.5" />
              Call 112
            </a>
          </nav>
        </div>
      </header>

      <main className="flex-1 max-w-6xl w-full mx-auto px-6 py-8">{children}</main>
    </div>
  );
}
