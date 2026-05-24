# Acesso Livre - Accessibility Launcher System Instructions

## 1. Core Mission
Designed for users with severe motor and visual impairments. The UI must remain ultra-stable, using large hit targets, high-contrast visuals, and advanced motor stabilization filters to ensure digital autonomy.

## 2. UI Architecture (Immutable Structure)
- **Engine:** 100% Native Android Jetpack Compose (MVVM Architecture).
- **Design Language:** One UI 8.5 Futurista (Samsung Easy Mode Refined).
- **Visual Core:** Authentic Squircle Shape (math-based curvature) for all interactive elements.
- **Trackpad Layer:** Bottom-aligned assistive area (230dp height) with an overlay cursor (Z-index: 5000f).
- **Z-Index Stack:** Cursor (5000f) > Trackpad (4000f) > Modals (2000f) > Reading Guide (1000f) > Home (0f).

## 3. Interaction & Motor Assistance (Shield Protocol)
- **Sticky Focus (Magnetism):** Pad sensitivity drops from 1.8x to 0.5x when the cursor enters a button area to stabilize dwell-clicks.
- **Universal Dwell Click:** Support for stay-to-click on all UI elements with visual pulse/glow feedback.
- **Cursor Stabilization:** 
  - Low-pass filter (Alpha: 0.04f - 0.18f).
  - **Jitter Deadzone:** Movement < 1.0px is ignored to prevent unnecessary UI recompositions.
- **Reading Guide:** Drag-to-move or **Tap-to-reposition** (WCAG 2.2 2.5.7 compliant).

## 4. System Injection (One UI 8.5 Framework)
- **DPI/Font Injection:** Forces 1.45x scale global injection to trigger "Responsive Easy Layouts" in external apps (WhatsApp, Banks, etc.).
- **Text Engine Overriding:** Globally forces bold weight and high contrast borders via `high_contrast_text` system flag.
- **Configuration Nudging:** Triggers system-wide redraws to ensure third-party apps adapt to assistive density immediately.

## 5. Safety & Navigation Rules
- **Caregiver Lock:** Access to critical areas (Settings/Edit) requires a 3-second dwell hold.
- **Kiosk Readiness:** Integrated `AdminReceiver` for device administrator capabilities.
- **Event-Driven UI:** Uses `BroadcastReceivers` for Time, Battery, and Package changes (Zero-polling architecture).

## 6. Persistence & Data Integrity
- **Storage:** 100% `androidx.datastore` (Preferences/Proto). **STRICT PROHIBITION** on synchronous `SharedPreferences`.
- **Contact Security:** Secure extraction via `ContentResolver` using `.use {}` pattern with index validation.
- **Direct Dial:** One-tap calling (ACTION_CALL) with permission-based fallback.

```
Status Snap: Golden Build (One UI 8.5 Integrated).
Architecture: MVVM + DataStore + Framework Injection.
WCAG 2.2: AAA Compliant (Target Size 56dp, Pointer Stacking, Dragging Alternatives).
```
