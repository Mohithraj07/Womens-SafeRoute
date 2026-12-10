import { describe, it, expect, vi, beforeEach } from 'vitest';
import { isValidContactPhone, validateContactForm } from '../utils/contactValidation';
import {
  apiClient,
  confirmContactVerificationOtp,
  createContact,
  deleteContact,
  listContacts,
  reorderContactPriorities,
  respondToContactInvitation,
  revokeContactConsent,
  sendContactInvitation,
  sendContactVerificationOtp,
  updateContact,
} from '../services/api';

describe('Web Emergency Contacts Validation & API Integration', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('validates Indian +91 and international E.164 phone numbers', () => {
    expect(isValidContactPhone('9876543210')).toBe(true);
    expect(isValidContactPhone('09876543210')).toBe(true);
    expect(isValidContactPhone('+91 98765-43210')).toBe(true);
    expect(isValidContactPhone('+1 (415) 555-2671')).toBe(true);
    expect(isValidContactPhone('+442079460958')).toBe(true);
    expect(isValidContactPhone('12345')).toBe(false);
    expect(isValidContactPhone('+911234567890')).toBe(false);
  });

  it('requires email when preferredChannel is EMAIL', () => {
    expect(
      validateContactForm({
        fullName: 'Meera Sharma',
        relationship: 'PARENT',
        phoneNumber: '+919876543210',
        email: '',
        priorityTier: 'PRIMARY',
        preferredChannel: 'EMAIL',
      }),
    ).toContain('email address is required');

    expect(
      validateContactForm({
        fullName: 'Meera Sharma',
        relationship: 'PARENT',
        phoneNumber: '+919876543210',
        email: 'meera@example.com',
        priorityTier: 'PRIMARY',
        preferredChannel: 'EMAIL',
      }),
    ).toBeNull();
  });

  it('calls all /api/v1/contacts endpoints with expected payloads', async () => {
    const getSpy = vi.spyOn(apiClient, 'get').mockResolvedValue({ data: { success: true, data: [] } });
    const postSpy = vi.spyOn(apiClient, 'post').mockResolvedValue({ data: { success: true, data: {} } });
    const patchSpy = vi.spyOn(apiClient, 'patch').mockResolvedValue({ data: { success: true, data: {} } });
    const delSpy = vi.spyOn(apiClient, 'delete').mockResolvedValue({ data: { success: true, data: null } });

    await listContacts();
    expect(getSpy).toHaveBeenCalledWith('/contacts');

    await createContact({
      fullName: 'Meera',
      relationship: 'PARENT',
      phoneNumber: '+919876543210',
      priorityTier: 'PRIMARY',
    });
    expect(postSpy).toHaveBeenCalledWith('/contacts', expect.objectContaining({ priorityTier: 'PRIMARY' }));

    await updateContact('c1', { active: false });
    expect(patchSpy).toHaveBeenCalledWith('/contacts/c1', { active: false });

    await reorderContactPriorities(['c2', 'c1']);
    expect(patchSpy).toHaveBeenCalledWith('/contacts/priorities', { orderedContactIds: ['c2', 'c1'] });

    await sendContactVerificationOtp('c1');
    expect(postSpy).toHaveBeenCalledWith('/contacts/c1/verify/send');

    await confirmContactVerificationOtp('c1', '123456');
    expect(postSpy).toHaveBeenCalledWith('/contacts/c1/verify/confirm', { otp: '123456' });

    await sendContactInvitation('c1');
    expect(postSpy).toHaveBeenCalledWith('/contacts/c1/invite');

    await revokeContactConsent('c1');
    expect(postSpy).toHaveBeenCalledWith('/contacts/c1/consent/revoke');

    await respondToContactInvitation({ token: 'tok', action: 'ACCEPT' });
    expect(postSpy).toHaveBeenCalledWith('/contacts/invitations/respond', { token: 'tok', action: 'ACCEPT' });

    await deleteContact('c1');
    expect(delSpy).toHaveBeenCalledWith('/contacts/c1');
  });
});
