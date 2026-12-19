import { describe, it, expect, beforeEach } from 'vitest';
import { validateRegistrationForm } from '../pages/RegisterPage';
import { validateLoginForm } from '../pages/LoginPage';
import { useAuthStore } from '../store/useAuthStore';
import { extractApiError, initializeWebSession } from '../services/api';

describe('Web Auth Validation and State', () => {
  beforeEach(() => {
    useAuthStore.getState().clearSession();
  });

  it('validates registration form fields', () => {
    expect(
      validateRegistrationForm({
        fullName: 'Ananya Sharma',
        email: 'ananya@example.com',
        mobileNumber: '+919876543210',
        password: 'StrongPass@1',
        confirmPassword: 'StrongPass@1',
        termsAccepted: true,
      }),
    ).toBeNull();

    expect(
      validateRegistrationForm({
        fullName: 'Ananya Sharma',
        email: 'ananya@example.com',
        mobileNumber: '1234567890',
        password: 'StrongPass@1',
        confirmPassword: 'StrongPass@1',
        termsAccepted: true,
      }),
    ).toContain('Indian mobile');

    expect(
      validateRegistrationForm({
        fullName: 'Ananya Sharma',
        email: 'ananya@example.com',
        mobileNumber: '9876543210',
        password: 'StrongPass@1',
        confirmPassword: 'Mismatch@1',
        termsAccepted: true,
      }),
    ).toContain('match');
  });

  it('validates login form fields', () => {
    expect(validateLoginForm('', 'pass')).toBeTruthy();
    expect(validateLoginForm('user@example.com', '')).toBeTruthy();
    expect(validateLoginForm('user@example.com', 'pass')).toBeNull();
  });

  it('manages auth store session state without localStorage', () => {
    useAuthStore.getState().setSession('jwt-token-123', {
      id: 'u1',
      fullName: 'Ananya Sharma',
      email: 'ananya@example.com',
      mobileNumber: '+919876543210',
      accountStatus: 'ACTIVE',
      emailVerified: false,
      mobileVerified: true,
      roles: ['USER'],
      createdAt: '2026-12-09T00:00:00Z',
      lastLoginAt: null,
    });

    expect(useAuthStore.getState().isAuthenticated).toBe(true);
    expect(useAuthStore.getState().accessToken).toBe('jwt-token-123');

    useAuthStore.getState().clearSession();
    expect(useAuthStore.getState().isAuthenticated).toBe(false);
    expect(useAuthStore.getState().accessToken).toBeNull();
  });

  it('extracts fallback error message cleanly', () => {
    expect(extractApiError(new Error('boom'))).toBe('An unexpected error occurred');
  });

  it('preserves active session when initializeWebSession runs after login', async () => {
    useAuthStore.getState().setSession('active-jwt-token', {
      id: 'u2',
      fullName: 'Test User',
      email: 'test@example.com',
      mobileNumber: '+919876543210',
      accountStatus: 'ACTIVE',
      emailVerified: true,
      mobileVerified: true,
      roles: ['USER'],
      createdAt: '2026-12-10T00:00:00Z',
      lastLoginAt: null,
    });

    await initializeWebSession();

    expect(useAuthStore.getState().isAuthenticated).toBe(true);
    expect(useAuthStore.getState().accessToken).toBe('active-jwt-token');
    expect(useAuthStore.getState().isInitializing).toBe(false);
  });
});
