import { FormEvent, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowDown,
  ArrowUp,
  CheckCircle2,
  Mail,
  Phone,
  Plus,
  ShieldAlert,
  ShieldCheck,
  Trash2,
  UserCheck,
  UserX,
} from 'lucide-react';
import { AppShell } from '../components/AppShell';
import {
  AvailabilityStatus,
  confirmContactVerificationOtp,
  ContactInvitationResult,
  createContact,
  deleteContact,
  EmergencyContact,
  extractApiError,
  listContacts,
  NotificationChannel,
  PriorityTier,
  reorderContactPriorities,
  revokeContactConsent,
  sendContactInvitation,
  sendContactVerificationOtp,
  updateContact,
} from '../services/api';
import { validateContactForm } from '../utils/contactValidation';

interface FormState {
  fullName: string;
  relationship: string;
  phoneNumber: string;
  email: string;
  priorityTier: PriorityTier;
  availabilityStatus: AvailabilityStatus;
  preferredChannel: NotificationChannel;
  notifyOnSos: boolean;
  notifyOnJourney: boolean;
  notifyOnMissedCheckin: boolean;
}

const INITIAL_FORM: FormState = {
  fullName: '',
  relationship: 'PARENT',
  phoneNumber: '',
  email: '',
  priorityTier: 'PRIMARY',
  availabilityStatus: 'AVAILABLE',
  preferredChannel: 'SMS',
  notifyOnSos: true,
  notifyOnJourney: false,
  notifyOnMissedCheckin: true,
};

export function ContactsPage() {
  const [contacts, setContacts] = useState<EmergencyContact[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // Add / Edit form
  const [showForm, setShowForm] = useState(false);
  const [editingContact, setEditingContact] = useState<EmergencyContact | null>(null);
  const [form, setForm] = useState<FormState>(INITIAL_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  // OTP modal
  const [otpContact, setOtpContact] = useState<EmergencyContact | null>(null);
  const [otpCode, setOtpCode] = useState('');
  const [otpCooldown, setOtpCooldown] = useState(0);
  const [otpNotice, setOtpNotice] = useState<string | null>(null);
  const [otpError, setOtpError] = useState<string | null>(null);
  const [otpSubmitting, setOtpSubmitting] = useState(false);

  // Invitation banner
  const [inviteBanner, setInviteBanner] = useState<ContactInvitationResult | null>(null);

  // Confirmation dialogs
  const [confirmDelete, setConfirmDelete] = useState<EmergencyContact | null>(null);
  const [confirmRevoke, setConfirmRevoke] = useState<EmergencyContact | null>(null);

  const loadContacts = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await listContacts();
      setContacts(res.data || []);
    } catch (err) {
      setError(extractApiError(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadContacts();
  }, []);

  useEffect(() => {
    if (otpCooldown <= 0) return;
    const timer = setInterval(() => setOtpCooldown((c) => Math.max(0, c - 1)), 1000);
    return () => clearInterval(timer);
  }, [otpCooldown]);

  const activeContacts = useMemo(() => contacts.filter((c) => c.active), [contacts]);
  const inactiveContacts = useMemo(() => contacts.filter((c) => !c.active), [contacts]);

  const openAddForm = () => {
    setEditingContact(null);
    setForm(INITIAL_FORM);
    setFormError(null);
    setShowForm(true);
  };

  const openEditForm = (c: EmergencyContact) => {
    setEditingContact(c);
    setForm({
      fullName: c.fullName,
      relationship: c.relationship,
      phoneNumber: c.phoneNumber,
      email: c.email || '',
      priorityTier: c.priorityTier,
      availabilityStatus: c.availabilityStatus,
      preferredChannel: c.preferredChannel,
      notifyOnSos: c.notifyOnSos,
      notifyOnJourney: c.notifyOnJourney,
      notifyOnMissedCheckin: c.notifyOnMissedCheckin,
    });
    setFormError(null);
    setShowForm(true);
  };

  const handleSaveContact = async (e: FormEvent) => {
    e.preventDefault();
    setFormError(null);
    const validationError = validateContactForm({
      fullName: form.fullName,
      relationship: form.relationship,
      phoneNumber: form.phoneNumber,
      email: form.email,
      priorityTier: form.priorityTier,
      preferredChannel: form.preferredChannel,
    });
    if (validationError) {
      setFormError(validationError);
      return;
    }

    setSaving(true);
    try {
      if (editingContact) {
        await updateContact(editingContact.id, {
          fullName: form.fullName.trim(),
          relationship: form.relationship.trim(),
          phoneNumber: form.phoneNumber.trim(),
          email: form.email.trim() || '',
          priorityTier: form.priorityTier,
          availabilityStatus: form.availabilityStatus,
          preferredChannel: form.preferredChannel,
          notifyOnSos: form.notifyOnSos,
          notifyOnJourney: form.notifyOnJourney,
          notifyOnMissedCheckin: form.notifyOnMissedCheckin,
        });
        setNotice('Emergency contact updated.');
      } else {
        await createContact({
          fullName: form.fullName.trim(),
          relationship: form.relationship.trim(),
          phoneNumber: form.phoneNumber.trim(),
          email: form.email.trim() || null,
          priorityTier: form.priorityTier,
          preferredChannel: form.preferredChannel,
          notifyOnSos: form.notifyOnSos,
          notifyOnJourney: form.notifyOnJourney,
          notifyOnMissedCheckin: form.notifyOnMissedCheckin,
        });
        setNotice('Emergency contact added.');
      }
      setShowForm(false);
      await loadContacts();
    } catch (err) {
      setFormError(extractApiError(err));
    } finally {
      setSaving(false);
    }
  };

  const handleMove = async (index: number, direction: -1 | 1) => {
    const targetIdx = index + direction;
    if (targetIdx < 0 || targetIdx >= activeContacts.length) return;
    if (activeContacts[index].priorityTier !== activeContacts[targetIdx].priorityTier) return;

    const reordered = [...activeContacts];
    const [moved] = reordered.splice(index, 1);
    reordered.splice(targetIdx, 0, moved);

    setError(null);
    try {
      await reorderContactPriorities(reordered.map((c) => c.id));
      await loadContacts();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const handleToggleActive = async (c: EmergencyContact) => {
    setError(null);
    setNotice(null);
    try {
      await updateContact(c.id, { active: !c.active });
      setNotice(c.active ? 'Contact deactivated.' : 'Contact reactivated.');
      await loadContacts();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const handleDelete = async () => {
    if (!confirmDelete) return;
    setError(null);
    try {
      await deleteContact(confirmDelete.id);
      setConfirmDelete(null);
      setNotice('Emergency contact deleted.');
      await loadContacts();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const openOtpModal = (c: EmergencyContact) => {
    setOtpContact(c);
    setOtpCode('');
    setOtpNotice(null);
    setOtpError(null);
  };

  const handleSendOtp = async () => {
    if (!otpContact) return;
    setOtpError(null);
    setOtpNotice(null);
    setOtpSubmitting(true);
    try {
      const res = await sendContactVerificationOtp(otpContact.id);
      setOtpCooldown(60);
      if (res.data?.devMockOtpAdapter) {
        setOtpNotice(
          res.data.devOtp
            ? `Dev Mock Notification Adapter (no real SMS sent). Development OTP: ${res.data.devOtp}`
            : 'Dev Mock Notification Adapter active (no real SMS sent).',
        );
      } else {
        setOtpNotice('Verification code dispatched.');
      }
      await loadContacts();
    } catch (err) {
      setOtpError(extractApiError(err));
    } finally {
      setOtpSubmitting(false);
    }
  };

  const handleConfirmOtp = async (e: FormEvent) => {
    e.preventDefault();
    if (!otpContact) return;
    setOtpError(null);
    if (!/^\d{6}$/.test(otpCode.trim())) {
      setOtpError('Enter the 6-digit verification code.');
      return;
    }
    setOtpSubmitting(true);
    try {
      await confirmContactVerificationOtp(otpContact.id, otpCode.trim());
      setOtpContact(null);
      setNotice('Contact phone number verified.');
      await loadContacts();
    } catch (err) {
      setOtpError(extractApiError(err));
    } finally {
      setOtpSubmitting(false);
    }
  };

  const handleSendInvitation = async (c: EmergencyContact) => {
    setError(null);
    setNotice(null);
    try {
      const res = await sendContactInvitation(c.id);
      setInviteBanner(res.data);
      setNotice('Invitation dispatched.');
      await loadContacts();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  const handleRevokeConsent = async () => {
    if (!confirmRevoke) return;
    setError(null);
    try {
      await revokeContactConsent(confirmRevoke.id);
      setConfirmRevoke(null);
      setNotice('Consent revoked. Continuous live-location sharing is now disabled for this contact.');
      await loadContacts();
    } catch (err) {
      setError(extractApiError(err));
    }
  };

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-navy-950">Emergency Contacts Network</h1>
            <p className="mt-1 text-sm text-slate-600">
              {activeContacts.length} / 10 active contacts • SOS alerts require a verified phone; continuous
              live-location sharing requires both verified phone and accepted consent.
            </p>
          </div>

          <button
            type="button"
            disabled={activeContacts.length >= 10}
            onClick={openAddForm}
            className="inline-flex items-center gap-2 rounded-xl bg-navy-950 px-4 py-2.5 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-50 cursor-pointer"
          >
            <Plus className="h-4 w-4" />
            Add Emergency Contact
          </button>
        </div>

        {error && (
          <div role="alert" className="rounded-xl bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
            {error}
          </div>
        )}
        {notice && (
          <div className="rounded-xl bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
            {notice}
          </div>
        )}

        {inviteBanner && (
          <div className="rounded-xl bg-amber-50 border border-amber-200 p-4 text-sm text-amber-950 space-y-1">
            <div className="font-semibold">
              {inviteBanner.devMockNotificationAdapter
                ? 'Dev Mock Notification Adapter (no real SMS/email sent)'
                : 'Invitation Dispatched'}
            </div>
            {inviteBanner.devInvitationToken && (
              <div className="text-xs break-all">
                Development Invitation Link:{' '}
                <Link
                  to={`/contacts/invite/respond?token=${encodeURIComponent(inviteBanner.devInvitationToken)}`}
                  className="underline font-medium text-navy-950"
                >
                  /contacts/invite/respond?token={inviteBanner.devInvitationToken}
                </Link>
              </div>
            )}
          </div>
        )}

        {showForm && (
          <form
            onSubmit={(e) => void handleSaveContact(e)}
            className="rounded-2xl bg-white border border-slate-200 p-6 shadow-sm space-y-4"
          >
            <h2 className="text-lg font-bold text-navy-950">
              {editingContact ? 'Edit Emergency Contact' : 'Add Emergency Contact'}
            </h2>
            {formError && (
              <div role="alert" className="rounded-lg bg-rose-50 border border-rose-200 px-3 py-2 text-sm text-rose-800">
                {formError}
              </div>
            )}

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div>
                <label className="block text-sm font-medium text-slate-700">Full Name</label>
                <input
                  type="text"
                  required
                  value={form.fullName}
                  onChange={(e) => setForm({ ...form, fullName: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                  placeholder="Meera Sharma"
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700">Relationship</label>
                <select
                  value={form.relationship}
                  onChange={(e) => setForm({ ...form, relationship: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                >
                  <option value="PARENT">Parent</option>
                  <option value="SPOUSE">Spouse / Partner</option>
                  <option value="SIBLING">Sibling</option>
                  <option value="FRIEND">Friend</option>
                  <option value="COLLEAGUE">Colleague</option>
                  <option value="GUARDIAN">Guardian</option>
                  <option value="OTHER">Other</option>
                </select>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700">
                  Phone Number (+91 or E.164 international)
                </label>
                <input
                  type="tel"
                  required
                  value={form.phoneNumber}
                  onChange={(e) => setForm({ ...form, phoneNumber: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                  placeholder="+919876543210 or +14155552671"
                />
                {editingContact && (
                  <p className="mt-1 text-xs text-amber-700">
                    Changing the phone number will require re-verification via OTP.
                  </p>
                )}
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700">Email (optional)</label>
                <input
                  type="email"
                  value={form.email}
                  onChange={(e) => setForm({ ...form, email: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                  placeholder="meera@example.com"
                />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700">Priority Tier</label>
                <select
                  value={form.priorityTier}
                  onChange={(e) => setForm({ ...form, priorityTier: e.target.value as PriorityTier })}
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                >
                  <option value="PRIMARY">PRIMARY (Always precedes SECONDARY)</option>
                  <option value="SECONDARY">SECONDARY</option>
                </select>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700">Preferred Channel</label>
                <select
                  value={form.preferredChannel}
                  onChange={(e) =>
                    setForm({ ...form, preferredChannel: e.target.value as NotificationChannel })
                  }
                  className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                >
                  <option value="SMS">SMS</option>
                  <option value="EMAIL">EMAIL</option>
                  <option value="PUSH">PUSH</option>
                  <option value="ALL">ALL</option>
                </select>
              </div>
              {editingContact && (
                <div>
                  <label className="block text-sm font-medium text-slate-700">Availability Status</label>
                  <select
                    value={form.availabilityStatus}
                    onChange={(e) =>
                      setForm({ ...form, availabilityStatus: e.target.value as AvailabilityStatus })
                    }
                    className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                  >
                    <option value="AVAILABLE">AVAILABLE</option>
                    <option value="BUSY">BUSY</option>
                    <option value="UNAVAILABLE">UNAVAILABLE</option>
                    <option value="DO_NOT_DISTURB">DO_NOT_DISTURB (Never suppresses SOS)</option>
                  </select>
                </div>
              )}
            </div>

            <div className="flex flex-wrap gap-6 pt-2 text-sm text-slate-700">
              <label className="inline-flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={form.notifyOnSos}
                  onChange={(e) => setForm({ ...form, notifyOnSos: e.target.checked })}
                />
                Notify on SOS
              </label>
              <label className="inline-flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={form.notifyOnJourney}
                  onChange={(e) => setForm({ ...form, notifyOnJourney: e.target.checked })}
                />
                Notify on Journey Start (requires accepted consent)
              </label>
              <label className="inline-flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={form.notifyOnMissedCheckin}
                  onChange={(e) => setForm({ ...form, notifyOnMissedCheckin: e.target.checked })}
                />
                Notify on Missed Check-in
              </label>
            </div>

            <div className="flex items-center gap-3 pt-2">
              <button
                type="submit"
                disabled={saving}
                className="rounded-lg bg-navy-950 px-4 py-2 text-sm font-semibold text-white hover:bg-navy-800 disabled:opacity-60 cursor-pointer"
              >
                {saving ? 'Saving…' : 'Save Contact'}
              </button>
              <button
                type="button"
                onClick={() => setShowForm(false)}
                className="rounded-lg border border-slate-300 px-4 py-2 text-sm text-slate-700 hover:bg-slate-50 cursor-pointer"
              >
                Cancel
              </button>
            </div>
          </form>
        )}

        {loading ? (
          <div className="rounded-2xl bg-white border border-slate-200 p-8 text-center text-sm text-slate-500">
            Loading emergency contacts…
          </div>
        ) : contacts.length === 0 ? (
          <div className="rounded-2xl bg-white border border-slate-200 p-8 text-center">
            <p className="text-sm text-slate-600">
              You have not added any emergency contacts yet. Add up to 10 trusted contacts to receive SOS
              alerts and authorized location sharing.
            </p>
          </div>
        ) : (
          <div className="space-y-4">
            {activeContacts.map((c, idx) => (
              <div
                key={c.id}
                className="rounded-2xl bg-white border border-slate-200 p-5 shadow-sm flex flex-col gap-4"
              >
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="inline-flex items-center rounded-md bg-navy-950 px-2 py-0.5 text-xs font-bold text-white">
                        #{c.priorityOrder} {c.priorityTier}
                      </span>
                      <h3 className="text-lg font-semibold text-navy-950">{c.fullName}</h3>
                      <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                        {c.relationship}
                      </span>
                      <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                        {c.availabilityStatus}
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-4 text-sm text-slate-600">
                      <span className="inline-flex items-center gap-1">
                        <Phone className="h-3.5 w-3.5" /> {c.phoneNumber}
                      </span>
                      {c.email && (
                        <span className="inline-flex items-center gap-1">
                          <Mail className="h-3.5 w-3.5" /> {c.email}
                        </span>
                      )}
                      <span className="text-xs text-slate-500">Channel: {c.preferredChannel}</span>
                    </div>

                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      <span
                        className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          c.verificationStatus === 'VERIFIED'
                            ? 'bg-emerald-100 text-emerald-800'
                            : 'bg-amber-100 text-amber-900'
                        }`}
                      >
                        {c.verificationStatus === 'VERIFIED' ? (
                          <CheckCircle2 className="h-3.5 w-3.5" />
                        ) : (
                          <ShieldAlert className="h-3.5 w-3.5" />
                        )}
                        Phone: {c.verificationStatus}
                      </span>

                      <span
                        className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                          c.consentStatus === 'ACCEPTED'
                            ? 'bg-emerald-100 text-emerald-800'
                            : c.consentStatus === 'REVOKED' || c.consentStatus === 'DECLINED'
                              ? 'bg-rose-100 text-rose-800'
                              : 'bg-slate-100 text-slate-700'
                        }`}
                      >
                        {c.consentStatus === 'ACCEPTED' ? (
                          <UserCheck className="h-3.5 w-3.5" />
                        ) : (
                          <UserX className="h-3.5 w-3.5" />
                        )}
                        Consent: {c.consentStatus}
                      </span>

                      {c.sosEligible ? (
                        <span className="inline-flex items-center gap-1 rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-medium text-indigo-800">
                          <ShieldCheck className="h-3.5 w-3.5" /> SOS Eligible
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 rounded-full bg-rose-50 px-2.5 py-0.5 text-xs font-medium text-rose-800">
                          Not SOS Eligible (Verify Phone)
                        </span>
                      )}

                      {c.liveLocationSharingEligible && (
                        <span className="inline-flex items-center gap-1 rounded-full bg-purple-100 px-2.5 py-0.5 text-xs font-medium text-purple-900">
                          Live Sharing Eligible
                        </span>
                      )}
                    </div>
                  </div>

                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      aria-label={`Move ${c.fullName} up`}
                      disabled={idx === 0 || activeContacts[idx - 1].priorityTier !== c.priorityTier}
                      onClick={() => void handleMove(idx, -1)}
                      className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:bg-slate-50 disabled:opacity-30 cursor-pointer"
                    >
                      <ArrowUp className="h-4 w-4" />
                    </button>
                    <button
                      type="button"
                      aria-label={`Move ${c.fullName} down`}
                      disabled={
                        idx === activeContacts.length - 1 ||
                        activeContacts[idx + 1].priorityTier !== c.priorityTier
                      }
                      onClick={() => void handleMove(idx, 1)}
                      className="rounded-lg border border-slate-200 p-1.5 text-slate-600 hover:bg-slate-50 disabled:opacity-30 cursor-pointer"
                    >
                      <ArrowDown className="h-4 w-4" />
                    </button>
                  </div>
                </div>

                <div className="flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3 text-xs">
                  {c.verificationStatus !== 'VERIFIED' && (
                    <button
                      type="button"
                      onClick={() => openOtpModal(c)}
                      className="rounded-lg bg-purple-soft px-3 py-1.5 font-semibold text-white hover:bg-indigo-500 cursor-pointer"
                    >
                      Verify Phone OTP
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => void handleSendInvitation(c)}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    {c.consentStatus === 'ACCEPTED' ? 'Resend Consent Invite' : 'Send Consent Invite'}
                  </button>
                  {c.consentStatus === 'ACCEPTED' && (
                    <button
                      type="button"
                      onClick={() => setConfirmRevoke(c)}
                      className="rounded-lg border border-amber-300 px-3 py-1.5 font-medium text-amber-800 hover:bg-amber-50 cursor-pointer"
                    >
                      Revoke Consent
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => openEditForm(c)}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    Edit
                  </button>
                  <button
                    type="button"
                    onClick={() => void handleToggleActive(c)}
                    className="rounded-lg border border-slate-300 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
                  >
                    Deactivate
                  </button>
                  <button
                    type="button"
                    onClick={() => setConfirmDelete(c)}
                    className="inline-flex items-center gap-1 rounded-lg border border-rose-200 px-3 py-1.5 font-medium text-rose-700 hover:bg-rose-50 cursor-pointer"
                  >
                    <Trash2 className="h-3.5 w-3.5" /> Delete
                  </button>
                </div>
              </div>
            ))}

            {inactiveContacts.length > 0 && (
              <div className="pt-4 space-y-3">
                <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-500">
                  Inactive Contacts ({inactiveContacts.length})
                </h2>
                {inactiveContacts.map((c) => (
                  <div
                    key={c.id}
                    className="rounded-xl bg-slate-100 border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-4"
                  >
                    <div>
                      <div className="font-medium text-slate-800">
                        {c.fullName} ({c.relationship}) — {c.phoneNumber}
                      </div>
                      <div className="text-xs text-slate-500">Inactive (excluded from SOS &amp; sharing)</div>
                    </div>
                    <div className="flex items-center gap-2 text-xs">
                      <button
                        type="button"
                        onClick={() => void handleToggleActive(c)}
                        className="rounded-lg bg-white border border-slate-300 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50 cursor-pointer"
                      >
                        Reactivate
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmDelete(c)}
                        className="rounded-lg bg-white border border-rose-200 px-3 py-1.5 font-medium text-rose-700 hover:bg-rose-50 cursor-pointer"
                      >
                        Delete
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* OTP Verification Modal */}
        {otpContact && (
          <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
            <div className="max-w-md w-full rounded-2xl bg-white p-6 shadow-xl space-y-4">
              <h2 className="text-lg font-bold text-navy-950">
                Verify {otpContact.fullName}&apos;s Phone
              </h2>
              <p className="text-sm text-slate-600">
                Send a 6-digit OTP to <strong>{otpContact.phoneNumber}</strong> (300s expiry, max 5 attempts).
              </p>

              {otpNotice && (
                <div className="rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-xs text-amber-900">
                  {otpNotice}
                </div>
              )}
              {otpError && (
                <div role="alert" className="rounded-lg bg-rose-50 border border-rose-200 px-3 py-2 text-xs text-rose-800">
                  {otpError}
                </div>
              )}

              <button
                type="button"
                disabled={otpSubmitting || otpCooldown > 0}
                onClick={() => void handleSendOtp()}
                className="w-full rounded-lg border border-slate-300 py-2 text-sm font-medium text-navy-950 hover:bg-slate-50 disabled:opacity-50 cursor-pointer"
              >
                {otpCooldown > 0 ? `Resend available in ${otpCooldown}s` : 'Send Verification OTP'}
              </button>

              <form onSubmit={(e) => void handleConfirmOtp(e)} className="space-y-3">
                <input
                  type="text"
                  maxLength={6}
                  inputMode="numeric"
                  value={otpCode}
                  onChange={(e) => setOtpCode(e.target.value)}
                  placeholder="Enter 6-digit OTP"
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm tracking-widest"
                />
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setOtpContact(null)}
                    className="rounded-lg border border-slate-300 px-4 py-2 text-sm text-slate-700 cursor-pointer"
                  >
                    Close
                  </button>
                  <button
                    type="submit"
                    disabled={otpSubmitting || otpCode.trim().length !== 6}
                    className="rounded-lg bg-navy-950 px-4 py-2 text-sm font-semibold text-white disabled:opacity-50 cursor-pointer"
                  >
                    Confirm OTP
                  </button>
                </div>
              </form>
            </div>
          </div>
        )}

        {/* Delete Confirmation Modal */}
        {confirmDelete && (
          <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
            <div className="max-w-md w-full rounded-2xl bg-white p-6 shadow-xl space-y-4">
              <h2 className="text-lg font-bold text-navy-950">Delete Emergency Contact?</h2>
              <p className="text-sm text-slate-600">
                Removing <strong>{confirmDelete.fullName}</strong> will immediately cancel any pending
                invitations and verifications.
              </p>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setConfirmDelete(null)}
                  className="rounded-lg border border-slate-300 px-4 py-2 text-sm text-slate-700 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => void handleDelete()}
                  className="rounded-lg bg-sos-red px-4 py-2 text-sm font-semibold text-white cursor-pointer"
                >
                  Delete Contact
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Revoke Consent Confirmation Modal */}
        {confirmRevoke && (
          <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
            <div className="max-w-md w-full rounded-2xl bg-white p-6 shadow-xl space-y-4">
              <h2 className="text-lg font-bold text-navy-950">Revoke Live-Location Sharing Consent?</h2>
              <p className="text-sm text-slate-600">
                Revoking consent for <strong>{confirmRevoke.fullName}</strong> immediately disables all future
                continuous live-location sharing with this contact.
              </p>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setConfirmRevoke(null)}
                  className="rounded-lg border border-slate-300 px-4 py-2 text-sm text-slate-700 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  onClick={() => void handleRevokeConsent()}
                  className="rounded-lg bg-sos-red px-4 py-2 text-sm font-semibold text-white cursor-pointer"
                >
                  Revoke Consent
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </AppShell>
  );
}
