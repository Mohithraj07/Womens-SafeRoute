import os
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch

OUT_DIR = "/Users/mohithrajs/Documents/My Projects/Womens-SafeRoute/artifacts/final/project-report/Report_Diagrams"
os.makedirs(OUT_DIR, exist_ok=True)
plt.rcParams["font.family"] = "DejaVu Serif"


def box(ax, x, y, w, h, text, fc="#EFF6FF", ec="#1E3A8A", tc="#0F172A", fs=8.2, bold=True, lw=1.4):
    p = FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0.012,rounding_size=0.012",
                       facecolor=fc, edgecolor=ec, linewidth=lw)
    ax.add_patch(p)
    ax.text(x + w / 2, y + h / 2, text, ha="center", va="center", fontsize=fs,
            color=tc, fontweight="bold" if bold else "normal")


def arrow(ax, x1, y1, x2, y2, label="", color="#334155", ls="-", fs=7.5, rad=0.0, ldy=0.012):
    ax.annotate("", xy=(x2, y2), xytext=(x1, y1),
                arrowprops=dict(arrowstyle="-|>", color=color, lw=1.3, linestyle=ls,
                                connectionstyle=f"arc3,rad={rad}"))
    if label:
        mx, my = (x1 + x2) / 2, (y1 + y2) / 2
        ax.text(mx, my + ldy, label, ha="center", va="center", fontsize=fs, color="#1E293B",
                bbox=dict(boxstyle="round,pad=0.14", facecolor="white", edgecolor="none", alpha=0.9))


def new_fig(w=10.5, h=6.2, title=""):
    fig, ax = plt.subplots(figsize=(w, h), dpi=300)
    ax.set_xlim(0, 1)
    ax.set_ylim(0, 1)
    ax.axis("off")
    if title:
        ax.text(0.5, 0.98, title, ha="center", va="top", fontsize=12, fontweight="bold", color="#7A1C1C")
    return fig, ax


# 1. System Architecture
fig, ax = new_fig(11, 6.4, "Figure 4.1: High-Level System Architecture — Women's SafeRoute")
box(ax, 0.04, 0.72, 0.27, 0.16, "React + TypeScript Web App\n(Vite, Tailwind, MapLibre GL)\nPort 5173", "#EFF6FF", "#1D4ED8")
box(ax, 0.365, 0.72, 0.27, 0.16, "Native Android App (Java)\n(17 Activities, Foreground Service,\nMapLibre, EncryptedPrefs)", "#EFF6FF", "#1D4ED8")
box(ax, 0.69, 0.72, 0.27, 0.16, "OpenFreeMap Vector Tiles\n(Client-Side Map Rendering)", "#F0FDF4", "#15803D")

box(ax, 0.10, 0.39, 0.80, 0.20,
    "Java 21 + Spring Boot 3.4.3 Backend API & WebSocket Server (Port 8080)\n"
    "Spring Security (JWT + Recipient Audience Isolation) | Auth & Contacts | Routing & Safety Scoring\n"
    "LocalOsmPbfSafetyImporter | Journey & Deviation Detector | SOS Outbox | RevocationBarrier",
    "#FDF2F8", "#831843", fs=8.5)

box(ax, 0.03, 0.07, 0.21, 0.18, "PostgreSQL 16 +\nPostGIS 3.4\n(Flyway V1–V7, :5434)", "#FEF3C7", "#92400E")
box(ax, 0.27, 0.07, 0.21, 0.18, "Redis 7\n(Nominatim Throttle,\nRate Limits, :6380)", "#FEF3C7", "#92400E")
box(ax, 0.51, 0.07, 0.22, 0.18, "Self-Hosted GraphHopper\n(Southern India PBF,\nFoot/Car, :8989)", "#ECFDF5", "#065F46")
box(ax, 0.76, 0.07, 0.21, 0.18, "External Adapters\n(Nominatim Geocoding,\nSMS / Webhook / FCM)", "#F3F4F6", "#374151")

arrow(ax, 0.175, 0.71, 0.25, 0.60, "HTTPS / REST / WS", ldy=0.018)
arrow(ax, 0.50, 0.71, 0.50, 0.60, "HTTPS / REST", ldy=0.018)
arrow(ax, 0.175, 0.89, 0.825, 0.89, "Vector Tiles (Client MapLibre)", ls="--", rad=-0.04, ldy=0.025)
arrow(ax, 0.22, 0.38, 0.135, 0.26, "JPA / Spatial", ldy=0.015)
arrow(ax, 0.40, 0.38, 0.375, 0.26, "Lua Throttle", ldy=0.015)
arrow(ax, 0.60, 0.38, 0.62, 0.26, "Route API", ldy=0.015)
arrow(ax, 0.78, 0.38, 0.865, 0.26, "Geocode / Alerts", ldy=0.015)
fig.savefig(os.path.join(OUT_DIR, "fig_01_system_architecture.png"), bbox_inches="tight")
plt.close(fig)

# 2. Module Classification
fig, ax = new_fig(11, 5.8, "Figure 4.2: Modular Architecture & Package Classification")
box(ax, 0.04, 0.73, 0.92, 0.14, "Client Layer: Web Frontend (17 React Pages, Zustand, Axios, MapLibre)  |  Android App (17 Java Activities, Foreground Service)", "#EFF6FF", "#1D4ED8", fs=8.8)
mods = [
    (0.04, 0.44, "auth & users\nBCrypt, HMAC OTP,\nJWT, Sessions, RBAC"),
    (0.275, 0.44, "contacts\n+91 Validation, Max 10,\nOTP, Consent Invites"),
    (0.51, 0.44, "geocoding & routing\nNominatim Redis Throttle,\nGraphHopper, 45/35/20"),
    (0.745, 0.44, "safety\nCommunity & OSM PBF,\nPENDING->APPROVED"),
    (0.04, 0.14, "journeys & incidents\nDeviation (75m x 3),\n24h Purge, 90d Hold"),
    (0.275, 0.14, "location (Recipient)\nAudience-Isolated JWT,\nWS /ws/recipient, Revoke"),
    (0.51, 0.14, "sos & notifications\nSMS/Email/Push Adapters,\nIdempotency, Auto-Retry"),
    (0.745, 0.14, "audit & infra\nKMS Pseudonymization,\nDocker, Flyway V1–V7"),
]
for mx, my, mt in mods:
    box(ax, mx, my, 0.215, 0.18, mt, "#FEF3C7" if my > 0.3 else "#FDF2F8", "#92400E" if my > 0.3 else "#831843", fs=8.0)
for mx in [0.147, 0.382, 0.617, 0.852]:
    arrow(ax, mx, 0.72, mx, 0.63)
    arrow(ax, mx, 0.43, mx, 0.33)
fig.savefig(os.path.join(OUT_DIR, "fig_02_module_classification.png"), bbox_inches="tight")
plt.close(fig)

# 3. DFD Level 0
fig, ax = new_fig(10, 5.2, "Figure 4.3: Data Flow Diagram — Level 0 (Context Diagram)")
box(ax, 0.36, 0.38, 0.28, 0.24, "0.0\nWomen's SafeRoute\nPlatform", "#FDF2F8", "#831843", fs=10.5)
box(ax, 0.04, 0.68, 0.22, 0.16, "Registered User\n(Web / Android)", "#EFF6FF", "#1D4ED8")
box(ax, 0.04, 0.14, 0.22, 0.16, "Emergency Contact /\nRecipient", "#EFF6FF", "#1D4ED8")
box(ax, 0.74, 0.68, 0.22, 0.16, "Administrator /\nModerator", "#FEF3C7", "#92400E")
box(ax, 0.74, 0.14, 0.22, 0.16, "External Services\n(GraphHopper, Nominatim,\nSMS / Email / Push)", "#F3F4F6", "#374151")

arrow(ax, 0.26, 0.79, 0.36, 0.57, "Auth, Route Req, GPS, SOS", ldy=0.015)
arrow(ax, 0.36, 0.48, 0.26, 0.70, "Routes, Scores, Alerts", ldy=-0.025)
arrow(ax, 0.26, 0.25, 0.36, 0.43, "Consent, OTP", ldy=0.015)
arrow(ax, 0.36, 0.39, 0.26, 0.17, "Live Stream, SOS", ldy=-0.022)
arrow(ax, 0.74, 0.79, 0.64, 0.57, "PBF Import, Review", ldy=0.015)
arrow(ax, 0.64, 0.48, 0.74, 0.70, "Pending Queue, Runs", ldy=-0.025)
arrow(ax, 0.64, 0.43, 0.74, 0.25, "Route / Geocode / Alert", ldy=0.015)
arrow(ax, 0.74, 0.17, 0.64, 0.39, "Paths, Coords, Status", ldy=-0.022)
fig.savefig(os.path.join(OUT_DIR, "fig_03_dfd_level0.png"), bbox_inches="tight")
plt.close(fig)

# 4. DFD Level 1
fig, ax = new_fig(11, 6.4, "Figure 4.4: Data Flow Diagram — Level 1 (Processes & Data Stores)")
box(ax, 0.04, 0.68, 0.22, 0.16, "1.0 Authentication &\nEmergency Contacts", "#EFF6FF", "#1D4ED8")
box(ax, 0.39, 0.68, 0.22, 0.16, "2.0 Geocoding &\nSafeRoute Scoring", "#EFF6FF", "#1D4ED8")
box(ax, 0.74, 0.68, 0.22, 0.16, "3.0 Safety Intelligence\n& Local PBF Import", "#FEF3C7", "#92400E")
box(ax, 0.18, 0.38, 0.24, 0.16, "4.0 Journey Tracking &\nDeviation Detection", "#ECFDF5", "#065F46")
box(ax, 0.58, 0.38, 0.24, 0.16, "5.0 SOS, Outbox &\nLive Share Revocation", "#FDF2F8", "#831843")

box(ax, 0.04, 0.08, 0.17, 0.13, "D1: Users, Roles &\nContacts", "#F8FAFC", "#475569", fs=7.8)
box(ax, 0.23, 0.08, 0.17, 0.13, "D2: Safety Observations\n& Import Runs", "#F8FAFC", "#475569", fs=7.8)
box(ax, 0.42, 0.08, 0.17, 0.13, "D3: Journeys, Routes\n& GPS Updates", "#F8FAFC", "#475569", fs=7.8)
box(ax, 0.61, 0.08, 0.17, 0.13, "D4: SOS, Holds &\nLive Shares", "#F8FAFC", "#475569", fs=7.8)
box(ax, 0.80, 0.08, 0.16, 0.13, "D5: Redis Cache &\nThrottle Locks", "#F8FAFC", "#475569", fs=7.8)

arrow(ax, 0.15, 0.67, 0.125, 0.22, "Users / Contacts")
arrow(ax, 0.50, 0.67, 0.315, 0.22, "Approved Obs")
arrow(ax, 0.82, 0.67, 0.33, 0.22, "Pending / Review", ldy=-0.015)
arrow(ax, 0.30, 0.37, 0.49, 0.22, "GPS / Deviation")
arrow(ax, 0.70, 0.37, 0.695, 0.22, "SOS / Shares")
arrow(ax, 0.58, 0.67, 0.88, 0.22, "Lua Throttle", ldy=0.015)
arrow(ax, 0.27, 0.76, 0.38, 0.76, "User JWT")
arrow(ax, 0.43, 0.46, 0.57, 0.46, "Hold / Alert")
fig.savefig(os.path.join(OUT_DIR, "fig_04_dfd_level1.png"), bbox_inches="tight")
plt.close(fig)

# 5. Class Diagram
fig, ax = new_fig(11.5, 6.8, "Figure 4.5: UML Class Diagram — Core Entities, Services & Controllers")
box(ax, 0.03, 0.70, 0.21, 0.19, "User\n- id: UUID\n- normalizedEmail: String\n- normalizedMobile: String\n- passwordHash: String\n- accountStatus: AccountStatus\n- roles: Set<Role>", "#FEF3C7", "#92400E", fs=7.6, bold=False)
box(ax, 0.28, 0.70, 0.21, 0.19, "EmergencyContact\n- id: UUID\n- ownerUserId: UUID\n- phoneNumber: String\n- verificationStatus\n- consentStatus\n+ isSosEligible()", "#FEF3C7", "#92400E", fs=7.6, bold=False)
box(ax, 0.53, 0.70, 0.21, 0.19, "Journey & JourneyRoute\n- id: UUID\n- status: JourneyStatus\n- selectedRouteId: UUID\n- deviationCount: int\n- incidentHold: boolean\n- balancedScore: double", "#FEF3C7", "#92400E", fs=7.6, bold=False)
box(ax, 0.77, 0.70, 0.20, 0.19, "SafetyFactorObservation\n- id: UUID\n- provenance: String\n- sourceOsmId: String\n- verificationStatus\n- lightingScore, cctvScore\n- expiresAt: OffsetDateTime", "#FEF3C7", "#92400E", fs=7.6, bold=False)

box(ax, 0.03, 0.39, 0.21, 0.17, "RoutingService\n+ calculateRoutes()\n- scoreRoute()\n(45% Safety, 35% Time,\n20% Distance)", "#EFF6FF", "#1D4ED8", fs=7.6, bold=False)
box(ax, 0.28, 0.39, 0.21, 0.17, "SosService\n+ activateSos()\n+ cancelSos()\n+ processPendingRetries()", "#EFF6FF", "#1D4ED8", fs=7.6, bold=False)
box(ax, 0.53, 0.39, 0.21, 0.17, "RouteDeviationDetector\n+ evaluate()\n- minDistanceToRouteMeters()\n(75m x 3, 65m hysteresis)", "#EFF6FF", "#1D4ED8", fs=7.6, bold=False)
box(ax, 0.77, 0.39, 0.20, 0.17, "LocalOsmPbfSafetyImporter\n+ startImport()\n+ getCoverage()\n- streamPass1NodesAndWays()", "#EFF6FF", "#1D4ED8", fs=7.6, bold=False)

box(ax, 0.08, 0.09, 0.25, 0.16, "JourneyController\n/api/v1/journeys\n+ plan(), start(), complete()\n+ cancel(), ingestLocation()", "#FDF2F8", "#831843", fs=7.6, bold=False)
box(ax, 0.38, 0.09, 0.25, 0.16, "SosController\n/api/v1/sos\n+ activate(), cancel()\n+ retry(), emergencyResources()", "#FDF2F8", "#831843", fs=7.6, bold=False)
box(ax, 0.68, 0.09, 0.25, 0.16, "SafetyObservationController\n/api/v1/safety/observations\n+ submit(), listPending()\n+ review(), ingestPbf()", "#FDF2F8", "#831843", fs=7.6, bold=False)

arrow(ax, 0.245, 0.79, 0.275, 0.79, "1..10")
arrow(ax, 0.495, 0.79, 0.525, 0.79, "shares")
arrow(ax, 0.18, 0.26, 0.135, 0.38, "uses")
arrow(ax, 0.24, 0.26, 0.60, 0.38, "uses", ldy=-0.015)
arrow(ax, 0.50, 0.26, 0.385, 0.38, "uses")
arrow(ax, 0.82, 0.26, 0.87, 0.38, "uses")
arrow(ax, 0.635, 0.57, 0.635, 0.69, "evaluates")
arrow(ax, 0.87, 0.57, 0.87, 0.69, "persists")
fig.savefig(os.path.join(OUT_DIR, "fig_05_class_diagram.png"), bbox_inches="tight")
plt.close(fig)

# 6. Use Case Diagram
fig, ax = new_fig(10.5, 6.0, "Figure 4.6: Use Case Diagram — User, Recipient & Administrator")
box(ax, 0.24, 0.08, 0.52, 0.82, "", "#F8FAFC", "#334155")
ax.text(0.50, 0.87, "Women's SafeRoute System", ha="center", va="top", fontsize=10, fontweight="bold", color="#1E293B")
ucs = [
    (0.28, 0.73, "Register, Verify OTP & Login"),
    (0.28, 0.61, "Manage Contacts & Invites"),
    (0.28, 0.49, "Plan SafeRoute & Score"),
    (0.28, 0.37, "Track Journey & Live Share"),
    (0.28, 0.25, "Trigger / Cancel SOS"),
    (0.28, 0.13, "Submit Safety Observation"),
    (0.53, 0.61, "Accept / Decline Consent"),
    (0.53, 0.49, "Activate Recipient OTP & View"),
    (0.53, 0.30, "Moderate Pending Queue"),
    (0.53, 0.16, "Run Local PBF Import"),
]
for ux, uy, ut in ucs:
    box(ax, ux, uy, 0.20, 0.075, ut, "#EFF6FF", "#1D4ED8", fs=7.5)
box(ax, 0.03, 0.48, 0.16, 0.14, "Registered\nUser\n(Web / Android)", "#FEF3C7", "#92400E", fs=8.5)
box(ax, 0.81, 0.58, 0.16, 0.14, "Emergency\nContact /\nRecipient", "#ECFDF5", "#065F46", fs=8.5)
box(ax, 0.81, 0.22, 0.16, 0.14, "Administrator /\nModerator", "#FDF2F8", "#831843", fs=8.5)
for uy in [0.768, 0.648, 0.528, 0.408, 0.288, 0.168]:
    arrow(ax, 0.195, 0.55, 0.275, uy)
arrow(ax, 0.805, 0.65, 0.735, 0.648)
arrow(ax, 0.805, 0.65, 0.735, 0.528)
arrow(ax, 0.805, 0.29, 0.735, 0.338)
arrow(ax, 0.805, 0.29, 0.735, 0.198)
fig.savefig(os.path.join(OUT_DIR, "fig_06_use_case_diagram.png"), bbox_inches="tight")
plt.close(fig)


def seq_diagram(filename, title, actors, steps):
    fig, ax = new_fig(10.5, 5.6, title)
    for name, x in actors:
        box(ax, x - 0.08, 0.78, 0.16, 0.11, name, "#EFF6FF", "#1D4ED8", fs=8.0)
        ax.plot([x, x], [0.08, 0.78], linestyle="--", color="#94A3B8", lw=1.1)
    for y, x1, x2, lbl in steps:
        arrow(ax, x1, y, x2, y, lbl, fs=7.6)
    fig.savefig(os.path.join(OUT_DIR, filename), bbox_inches="tight")
    plt.close(fig)


# 7. Auth Sequence Diagram
seq_diagram("fig_07_seq_auth.png", "Figure 4.7: Sequence Diagram — User Registration, OTP Verification & Login",
            [("Client\n(Web/Android)", 0.12), ("AuthController", 0.37), ("AuthService &\nOtpService", 0.63), ("PostgreSQL &\nRedis", 0.88)],
            [
                (0.70, 0.12, 0.37, "1. POST /auth/register"),
                (0.62, 0.37, 0.63, "2. BCrypt hash + HMAC OTP"),
                (0.54, 0.63, 0.88, "3. Save User (PENDING) & OTP"),
                (0.45, 0.12, 0.37, "4. POST /auth/verify-otp"),
                (0.37, 0.63, 0.88, "5. Verify HMAC & activate"),
                (0.28, 0.12, 0.37, "6. POST /auth/login"),
                (0.20, 0.63, 0.88, "7. Issue JWT + Refresh Token"),
                (0.12, 0.37, 0.12, "8. 200 Access JWT + Cookie"),
            ])

# 8. Journey Planning Sequence Diagram
seq_diagram("fig_08_seq_journey_routing.png", "Figure 4.8: Sequence Diagram — Explicit Geocoding & SafeRoute Calculation",
            [("Client\n(Web/Android)", 0.12), ("Geocoding /\nJourneyCtrl", 0.37), ("Nominatim /\nRoutingService", 0.63), ("Redis / GraphHopper\n/ PostGIS", 0.88)],
            [
                (0.70, 0.12, 0.37, "1. GET /geocoding/search (Search click)"),
                (0.61, 0.63, 0.88, "2. Redis Lua global throttle (1,050ms)"),
                (0.52, 0.37, 0.12, "3. Return resolved coordinates"),
                (0.42, 0.12, 0.37, "4. POST /journeys (origin, dest, mode)"),
                (0.33, 0.63, 0.88, "5. GraphHopper routes + APPROVED obs"),
                (0.24, 0.63, 0.63, "6. Score (45% Safety, 35% Time, 20% Dist)"),
                (0.14, 0.37, 0.12, "7. 201 Ranked routes + confidence/warnings"),
            ])

# 9. SOS Sequence Diagram
seq_diagram("fig_09_seq_sos.png", "Figure 4.9: Sequence Diagram — SOS Activation, Evidence Hold & Dispatch",
            [("User\n(Web/Android)", 0.12), ("SosController", 0.37), ("SosService", 0.63), ("Postgres /\nNotification Adapters", 0.88)],
            [
                (0.70, 0.12, 0.37, "1. POST /sos/activate (lat, lng, journeyId)"),
                (0.60, 0.37, 0.63, "2. Validate coords & save SosEvent"),
                (0.50, 0.63, 0.88, "3. Create 90-day IncidentEvidenceHold"),
                (0.40, 0.63, 0.88, "4. Select active verified contacts (no DND)"),
                (0.30, 0.63, 0.88, "5. Dispatch SMS/Email/Push (idempotent)"),
                (0.20, 0.63, 0.88, "6. Persist SosNotificationDelivery rows"),
                (0.11, 0.37, 0.12, "7. 201 SosEvent + delivery statuses + 112 info"),
            ])


def act_diagram(filename, title, steps, fc="#EFF6FF", ec="#1D4ED8"):
    fig, ax = new_fig(6.8, 6.4, title)
    n = len(steps)
    ys = [0.83 - i * (0.72 / max(1, n - 1)) for i in range(n)]
    for y, lbl in zip(ys, steps):
        box(ax, 0.18, y - 0.042, 0.64, 0.084, lbl, fc, ec, fs=8.5)
    for i in range(n - 1):
        arrow(ax, 0.50, ys[i] - 0.044, 0.50, ys[i + 1] + 0.044)
    fig.savefig(os.path.join(OUT_DIR, filename), bbox_inches="tight")
    plt.close(fig)


# 10, 11, 12 Activity Diagrams (Clean individual diagrams!)
act_diagram("fig_10_act_journey_tracking.png", "Figure 4.10: Activity Diagram — Journey Tracking & Deviation Detection",
            [
                "Acquire GPS (Runtime Permission) or Explicit Search",
                "Plan Journey & Select Ranked Route (45/35/20)",
                "Start Journey & Launch Foreground / Watch Tracking",
                "Validate GPS Accuracy (<=50m) & Staleness (<=60s)",
                "Check Distance to Corridor (>75m x 3 => Alert; <=65m => Reset)",
                "Complete or Cancel Journey (Revoke Shares, 24h GPS Purge)",
            ], "#ECFDF5", "#065F46")

act_diagram("fig_11_act_moderation.png", "Figure 4.11: Activity Diagram — Observation Moderation & PBF Import",
            [
                "Community Submission OR Admin Local OSM PBF Batch Import",
                "Persist Observation as verificationStatus = PENDING",
                "Admin Reviews Pending Queue on /safety",
                "Decision: APPROVE (with Review Note) OR REJECT",
                "Approved & Unexpired Observations Influence Route Scoring",
                "Pending, Rejected & Expired Observations Excluded from Scoring",
            ], "#FEF3C7", "#92400E")

act_diagram("fig_12_act_sos.png", "Figure 4.12: Activity Diagram — Emergency SOS & Evidence Preservation",
            [
                "User Activates SOS (Attach Valid GPS + Optional Journey ID)",
                "Persist SosEvent & Create 90-Day IncidentEvidenceHold",
                "Query Active Phone-Verified Contacts (Exempt from DND)",
                "Dispatch Idempotent SMS, Email & Push Alerts",
                "Auto-Retry Failed / Unknown Deliveries (Max 3 Attempts)",
                "Display Indian 112/181/1091/108 Helplines; User Cancels/Resolves",
            ], "#FDF2F8", "#831843")

print("ALL_12_DIAGRAMS_GENERATED:", len(os.listdir(OUT_DIR)))
