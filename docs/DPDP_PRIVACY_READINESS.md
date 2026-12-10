# Women's SafeRoute — DPDP Act 2023 Technical Readiness & Legal Review Checklist

> **Disclaimer**: This document describes technical privacy engineering controls implemented in SafeRoute. It does **not** constitute legal advice or legal certification under India's Digital Personal Data Protection Act, 2023 (DPDP Act) or its Rules.

## 1. Personal Data Flows & Purpose Limitation

| Data Category | Collection Purpose | Minimization & Storage | Retention / Erasure |
|---|---|---|---|
| Registration (`fullName`, `email`, `mobileNumber`, `passwordHash`) | Account authentication & safety identity | Normalized, BCrypt(12) password, `termsAccepted` recorded | Retained while account active; sessions revocable via `/users/me/sessions` |
| OTP & Rate-Limit Identifiers | Verification & anti-abuse | 6-digit OTP hashed with HMAC-SHA256; AES-256-GCM encrypted outbox; Phase 1–3 Redis rate-limit keys HMAC-pseudonymized | OTP expires in 300s; rate-limit keys expire in 5–15 min |
| Emergency Contacts | SOS & authorized live-location sharing | Phone verification & consent tracked independently | Contact deletion/deactivation cancels pending OTPs/invitations; consent revocation immediately halts sharing |
| Raw GPS (`location_updates`) | Active journey tracking & deviation detection | Collected only during active foreground journey; `ACCESS_FINE_LOCATION` + `FOREGROUND_SERVICE_LOCATION` only (no background location) | Auto-purged 24h after journey completion (`GpsRetentionService`), except active `incident_evidence_holds` |
| Recipient Access & Audit Logs | Security & tamper-evident accountability | HMAC-pseudonymized (`AuditPseudonymizationService`); re-identification requires `ROLE_ADMIN` + external KMS + logged reason | 365-day retention (`AUDIT_RETENTION_DAYS`); backups age out per `BACKUP_RETENTION_DAYS` |

## 2. Implemented Technical Controls
- **Consent & Withdrawal**: Explicit invitation acceptance (`ACCEPT` + consent) and immediate revocation (`POST /api/v1/contacts/{id}/consent/revoke`, `POST /api/v1/journeys/{id}/shares/{shareId}/revoke`) with WebSocket barrier termination.
- **Data Correction**: `PATCH /api/v1/users/me` and `PATCH /api/v1/contacts/{id}`.
- **Data Access & Session Control**: `GET /api/v1/users/me`, `GET /api/v1/users/me/sessions`, individual/all session revocation.
- **Incident Hold Exception**: `incident_evidence_holds` protects SOS/safety evidence from premature 24h purge.
- **Breach/Access Auditing**: `audit_pseudonym_access_logs` records every `ALLOWED`, `DENIED`, `DENIED_KEY_UNAVAILABLE`, `KEY_ROTATION`, `KEY_RETIRE`, and `KEY_DESTROY` event with correlation IDs.

## 3. Legal & Organizational Checklist (Requires Qualified Review)
1. Publish DPDP-compliant Notice in English and Eighth Schedule languages prior to production onboarding.
2. Appoint Data Protection Officer (DPO) / Grievance Officer and publish contact/SLA workflow.
3. Execute Data Processing Agreements (DPAs) with SMS/DLT provider, external KMS/cloud provider, and vector tile/OSM host.
4. Define formal account-erasure SLA reconciling user deletion requests with `incident_evidence_holds` and backup aging windows.
5. Define regulatory breach-notification timelines (CERT-In / Data Protection Board of India).
