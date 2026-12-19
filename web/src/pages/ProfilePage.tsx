import { FormEvent, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { AppShell } from '../components/AppShell';
import {
  changePassword,
  extractApiError,
  fetchMyProfile,
  updateMyProfile,
} from '../services/api';
import { useAuthStore } from '../store/useAuthStore';

export function ProfilePage() {
  const navigate = useNavigate();
  const { user, setUser, clearSession } = useAuthStore();

  const [fullName, setFullName] = useState(user?.fullName || '');
  const [profileMsg, setProfileMsg] = useState<string | null>(null);
  const [profileErr, setProfileErr] = useState<string | null>(null);
  const [savingProfile, setSavingProfile] = useState(false);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmNewPassword, setConfirmNewPassword] = useState('');
  const [pwdMsg, setPwdMsg] = useState<string | null>(null);
  const [pwdErr, setPwdErr] = useState<string | null>(null);
  const [savingPwd, setSavingPwd] = useState(false);

  useEffect(() => {
    void fetchMyProfile()
      .then((res) => {
        if (res.success && res.data) {
          setUser(res.data);
          setFullName(res.data.fullName);
        }
      })
      .catch((err) => {
        setProfileErr(extractApiError(err));
      });
  }, [setUser]);

  const handleProfileUpdate = async (e: FormEvent) => {
    e.preventDefault();
    setProfileMsg(null);
    setProfileErr(null);
    setSavingProfile(true);
    try {
      const res = await updateMyProfile(fullName.trim());
      setUser(res.data);
      setProfileMsg('Profile updated.');
    } catch (err) {
      setProfileErr(extractApiError(err));
    } finally {
      setSavingProfile(false);
    }
  };

  const handleChangePassword = async (e: FormEvent) => {
    e.preventDefault();
    setPwdMsg(null);
    setPwdErr(null);
    if (newPassword !== confirmNewPassword) {
      setPwdErr('New passwords do not match.');
      return;
    }
    setSavingPwd(true);
    try {
      await changePassword({ currentPassword, newPassword });
      setPwdMsg('Password changed. Signing you out…');
      setTimeout(() => {
        clearSession();
        navigate('/login');
      }, 1000);
    } catch (err) {
      setPwdErr(extractApiError(err));
    } finally {
      setSavingPwd(false);
    }
  };

  return (
    <AppShell>
      <div className="max-w-3xl mx-auto space-y-6">
        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm">
          <h1 className="text-xl font-bold text-navy-950">Account Profile</h1>
          <div className="mt-4 grid grid-cols-1 sm:grid-cols-2 gap-4 text-sm">
            <div>
              <span className="text-slate-500">Email</span>
              <p className="font-medium text-navy-950">
                {user?.email}{' '}
                <span className="text-xs text-slate-500">
                  ({user?.emailVerified ? 'Verified' : 'Unverified'})
                </span>
              </p>
            </div>
            <div>
              <span className="text-slate-500">Mobile Number</span>
              <p className="font-medium text-navy-950">
                {user?.mobileNumber}{' '}
                <span className="text-xs text-slate-500">
                  ({user?.mobileVerified ? 'Verified' : 'Unverified'})
                </span>
              </p>
            </div>
            <div>
              <span className="text-slate-500">Account Status</span>
              <p className="font-medium text-navy-950">{user?.accountStatus}</p>
            </div>
            <div>
              <span className="text-slate-500">Roles</span>
              <p className="font-medium text-navy-950">{user?.roles.join(', ')}</p>
            </div>
            <div>
              <span className="text-slate-500">Member Since</span>
              <p className="font-medium text-navy-950">
                {user?.createdAt ? new Date(user.createdAt).toLocaleString() : '—'}
              </p>
            </div>
          </div>

          <form onSubmit={(e) => void handleProfileUpdate(e)} className="mt-6 space-y-4 border-t border-slate-100 pt-5">
            {profileErr && <div className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-800">{profileErr}</div>}
            {profileMsg && <div className="rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-800">{profileMsg}</div>}
            <div>
              <label htmlFor="fullName" className="block text-sm font-medium text-slate-700">Full Name</label>
              <input
                id="fullName"
                type="text"
                required
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                className="mt-1 w-full max-w-md rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <button
              type="submit"
              disabled={savingProfile}
              className="rounded-lg bg-navy-950 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
            >
              {savingProfile ? 'Saving…' : 'Update Name'}
            </button>
          </form>
        </div>

        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm">
          <h2 className="text-lg font-bold text-navy-950">Change Password</h2>
          <form onSubmit={(e) => void handleChangePassword(e)} className="mt-4 space-y-4 max-w-md">
            {pwdErr && <div className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-800">{pwdErr}</div>}
            {pwdMsg && <div className="rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-800">{pwdMsg}</div>}
            <div>
              <label htmlFor="currentPassword" className="block text-sm font-medium text-slate-700">Current Password</label>
              <input
                id="currentPassword"
                type="password"
                required
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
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
              <label htmlFor="confirmNewPassword" className="block text-sm font-medium text-slate-700">Confirm New Password</label>
              <input
                id="confirmNewPassword"
                type="password"
                required
                value={confirmNewPassword}
                onChange={(e) => setConfirmNewPassword(e.target.value)}
                className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-purple-soft focus:outline-none"
              />
            </div>
            <button
              type="submit"
              disabled={savingPwd}
              className="rounded-lg bg-navy-950 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
            >
              {savingPwd ? 'Updating…' : 'Change Password'}
            </button>
          </form>
        </div>
      </div>
    </AppShell>
  );
}
