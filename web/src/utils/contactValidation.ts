import type { NotificationChannel, PriorityTier } from '../services/api';

export interface ContactFormFields {
  fullName: string;
  relationship: string;
  phoneNumber: string;
  email: string;
  priorityTier: PriorityTier;
  preferredChannel: NotificationChannel;
}

export function isValidContactPhone(raw: string): boolean {
  const cleaned = raw.replace(/[\s\-()]/g, '').trim();
  if (!cleaned) return false;
  if (cleaned.startsWith('+')) {
    if (cleaned.startsWith('+91')) {
      return /^\+91[6-9]\d{9}$/.test(cleaned);
    }
    return /^\+[1-9]\d{7,14}$/.test(cleaned);
  }
  if (/^0[6-9]\d{9}$/.test(cleaned)) return true;
  if (/^91[6-9]\d{9}$/.test(cleaned)) return true;
  return /^[6-9]\d{9}$/.test(cleaned);
}

export function validateContactForm(fields: ContactFormFields): string | null {
  if (fields.fullName.trim().length < 2 || fields.fullName.trim().length > 150) {
    return 'Full name must be between 2 and 150 characters.';
  }
  if (fields.relationship.trim().length < 2 || fields.relationship.trim().length > 50) {
    return 'Relationship must be between 2 and 50 characters.';
  }
  if (!isValidContactPhone(fields.phoneNumber)) {
    return 'Enter a valid Indian (+91) or international E.164 phone number.';
  }
  const email = fields.email.trim();
  if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    return 'Please enter a valid email address.';
  }
  if (fields.preferredChannel === 'EMAIL' && !email) {
    return 'An email address is required when preferred channel is EMAIL.';
  }
  return null;
}
