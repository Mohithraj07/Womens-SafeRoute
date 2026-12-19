# Women's SafeRoute — Privacy Policy (DPDP Act Aligned)

**Effective Date:** 2026-12-18

## 1. Purpose & Scope
Women's SafeRoute is a personal safety and route-planning platform. We collect and process only the minimum personal data necessary to provide route planning, emergency contact notifications, SOS evidence preservation, and restricted live location sharing.

## 2. Data We Collect
- **Account Data:** Full name, normalized Indian mobile number (`+91`), email address, and salted BCrypt password hash.
- **Emergency Contacts:** Contact name, phone number, email (optional), priority tier, OTP verification status, and explicit live-sharing consent status.
- **Journey & Location Data:** Origin/destination labels and coordinates, planned routes, and live GPS coordinates (`latitude`, `longitude`, `accuracyMeters`, `speedMps`) during active journeys or SOS events.
- **Safety Observations:** User-submitted safety factor observations, provenance, and evidence notes.

## 3. Data Retention & Automatic Purge
- **Raw GPS Readings:** Automatically purged **24 hours** after journey completion or cancellation, unless an active **SOS Incident Evidence Hold** is placed (default 90-day preservation).
- **Geocoding & Routing:** Place searches are proxied through our backend to OpenStreetMap Nominatim with Redis-enforced global throttling (`1,050 ms`). Raw user search queries and precise coordinates are never written to application logs.
- **Audit Logs:** Recipient access audit logs use KMS-managed pseudonymization and are retained for security and accountability.

## 4. Consent & User Rights
- Live location sharing requires **explicit opt-in consent** from each emergency contact and can be **revoked immediately** at any time (with multi-node WebSocket barrier enforcement).
- Emergency SOS alerts override non-emergency `DO_NOT_DISTURB` contact preferences only when the user explicitly activates SOS.
- Users may view active sessions, revoke sessions, edit or delete contacts, and cancel journeys at any time.
