# Women's SafeRoute — Android Physical Device GPS & Tracking Test Procedure

## Prerequisites
- Physical Android device (Android 8.0+ / API 26+, target API 35) with USB debugging enabled.
- SafeRoute backend reachable from device (staging HTTPS URL or local LAN IP).
- Synthetic test account and synthetic emergency contact only (never trigger real SOS/112).

## Test Cases
1. **Location & Notification Permissions**:
   - Deny `ACCESS_FINE_LOCATION` → verify app does not crash and prompts cleanly.
   - Grant `ACCESS_FINE_LOCATION` and `POST_NOTIFICATIONS` (Android 13+).
   - Confirm `ACCESS_BACKGROUND_LOCATION` is **not** requested.
2. **Foreground Service & Notification**:
   - Plan and start a synthetic journey → confirm ongoing notification `"SafeRoute Journey Active"` appears.
3. **Screen Locked & App Backgrounded**:
   - Lock device screen for 3 minutes and background the app while walking >100m → confirm GPS updates continue uploading to `/api/v1/journeys/{id}/locations`.
4. **GPS Accuracy & Weak Connectivity**:
   - Enter indoor/weak-GPS area (accuracy >50m) → confirm server ignores inaccurate readings for deviation counting.
   - Toggle Airplane Mode on for 60s, then off → confirm app recovers without crashing.
5. **Route Deviation & Reset**:
   - Walk >75m off selected route for 3 consecutive qualifying readings (>5s & >10m apart) → confirm `deviation_active=true`.
   - Return within <=65m of route → confirm `deviation_active` resets to `false`.
6. **Journey Completion & Service Termination**:
   - Tap `Complete Journey` → confirm foreground notification disappears, `JourneyTrackingForegroundService` stops, and **zero** additional location uploads occur over the next 2 minutes.
