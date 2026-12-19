<div align="center">

<br />

# H E L O N E

### *Helmet + Phone — A ₹0, 100% Offline, Hands-Free Android Voice Assistant for Riders*

<br />

[![Version](https://img.shields.io/badge/VERSION-v1.3.0-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/AkshuDevelop/Helone/releases)
[![Android](https://img.shields.io/badge/ANDROID-12%2B%20(API%2031--35)-2ECC71?style=for-the-badge&labelColor=141414)](https://developer.android.com)
[![Offline AI](https://img.shields.io/badge/ASR-PARAKEET%20TDT--CTC%20110M-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/k2-fsa/sherpa-onnx)
[![Design](https://img.shields.io/badge/UI-TARMAC%20DARK%20%2F%20M3-FFFFFF?style=for-the-badge&labelColor=141414)](https://m3.material.io)

<br />

**No cloud. No subscription. No touching your phone at 80 km/h.**

<br />

</div>

---

## Gallery

<p align="center">
  <img src="docs/screenshots/ride.png" width="23%" alt="Helone Ride Dashboard" />
  &nbsp;
  <img src="docs/screenshots/record.png" width="23%" alt="Helone Record Data" />
  &nbsp;
  <img src="docs/screenshots/settings.png" width="23%" alt="Helone Settings" />
  &nbsp;
  <img src="docs/screenshots/settings_footer.png" width="23%" alt="Helone Settings & Controls" />
</p>

<p align="center">
  <sub>
    <b>Ride Dashboard</b> &nbsp;•&nbsp;
    <b>Guided Recording</b> &nbsp;•&nbsp;
    <b>Appearance & ASR</b> &nbsp;•&nbsp;
    <b>Aliases, Controls & Diagnostics</b>
  </sub>
</p>

---

## The Problem Helone Solves

Riding at 40–100 km/h with a full-face helmet and Bluetooth earbuds breaks mainstream voice assistants:

| Pain Point | How Helone Fixes It |
|---|---|
| **Dead mobile data on highways** | Runs **100% on-device** via `sherpa-onnx` (`Parakeet TDT-CTC 110M` & `Whisper base.en`) at **₹0** cost. |
| **Bluetooth A2DP vs. HFP conflict** | **Context-Adaptive Auto-SCO** keeps music in Hi-Fi stereo A2DP and opens BT SCO only when needed. |
| **Wind & breath noise inside helmet** | **Silero VAD** gating + optional **RNNoise / GTCRN** denoiser + 150 Hz high-pass filter. |
| **Mis-transcribed Indian names & apps** | Custom **Indian-phonetic normalizer**, alias map, and contact disambiguation for names like `Gungun`, `Berus`, `Hargun`, `Mochy`, and `BitChord`. |

---

## Design Principles

- **Tarmac Dark Aesthetic**: Pure obsidian surfaces, crisp hairline borders, warm **amber** active accents, and **Inter** + **JetBrains Mono** typography.
- **Glanceable Under a Visor**: High-contrast status pills, live speed readout (`KM/H`), single-tap **Start Ride Mode**, and calm non-bouncy transitions.
- **Opt-In Everything**: Every proactive feature—auto-read notifications, auto-start on Bluetooth connect, highway volume boost, disambiguation prompts, and TTS—can be toggled independently.

---

## Features (v1.3.0)

### On-Device Voice Engine
- **Parakeet TDT-CTC 110M (Default)** — ~4.5× faster than Whisper `base.en` in local benchmarks.
- **Whisper `base.en` (Fallback)** — switch anytime in **Settings**.
- **Two-Stage Wake Pipeline** — low-CPU Silero VAD + KWS so ASR only runs on speech.
- **Half-Duplex TTS** — ducks media cleanly and never triggers self-listening.

### Context-Adaptive Auto-SCO
- **Music Paused** → Earbud mic (`WAKE_WORD_SCO`) for effortless hands-free wake.
- **Music Playing + ≤ 35 km/h** → **Hi-Fi A2DP** stereo + phone-mic wake; opens 6s BT SCO on command, then returns to stereo.
- **Music Playing + > 35 km/h** → Pure **Hi-Fi Cruise** (avoids highway wind false triggers), keeping incoming-call auto-SCO and voice toggles (`"stay listening"` / `"music mode"`).
- **Parked / Idle Guard** → Releases SCO and wake lock after 3 min stationary or BT disconnect.

### Hands-Free Rider Actions
- **Calls**: `"answer"`, `"decline"`, `"cut the call"`, `"call <name>"`, `"call back"` / `"redial"`.
- **Navigation**: `"take me to home"`, `"navigate to college"`, `"directions to <place>"` (supports custom saved addresses).
- **Media & System**: `"play"`, `"pause"`, `"next"`, `"previous"`, `"volume up/down"`, `"mute"`, `"battery percentage"`, `"what's the time"`, `"set alarm for 7 am"`, `"flashlight on/off"`, `"open gemini"`, `"read message"`, `"reply to whatsapp <msg>"`.

### Personalization & Widgets
- **Contact Picker** for 1-tap nicknames (`mom`, `dad`, `bestie`).
- **Saved Places** & **Command Shortcuts** with friendly, zero-syntax editors.
- **3 Translucent Glass Widgets**: Compact Pill, **4×1 Wide Bar**, and **2×2 Card**, plus a **Quick Settings Tile**.
- **3-Step First-Run Onboarding**: Welcome → How It Works → Permissions Setup.
- **Auto Control Mode**: One switch automatically manages thresholds & timeouts, or flip it off to tune every slider manually.

---

## Tech Stack

| Layer | Technology |
|---|---|
| **Language & UI** | Kotlin, Jetpack Compose, Material 3 Expressive (`Inter` + `JetBrains Mono`) |
| **Speech & ML** | `sherpa-onnx` (`Parakeet TDT-CTC 110M` int8, `Whisper base.en` int8, Zipformer KWS, Silero VAD) |
| **Audio Routing** | `AudioManager.setCommunicationDevice()` (API 31+), BT SCO / A2DP, `TextToSpeech` |
| **Android System** | `LocationManager`, `TelecomManager`, `NotificationListenerService`, `MediaSession`, `TileService`, `AppWidgetProvider` |
| **Target** | Android 12–15 (`minSdk 31`, `targetSdk 35`, `arm64-v8a`) — tested on Realme GT 2 + OnePlus Nord Buds 3 |

---

## Build & Install

```bash
# 1. Download offline Sherpa-ONNX models
bash scripts/download_models.sh

# 2. Run unit tests & build debug APK
./gradlew testDebugUnitTest assembleDebug --no-daemon

# 3. Install on connected device
adb install -r -d app/build/outputs/apk/debug/app-debug.apk
```

---

<div align="center">
  <sub><b>Helone</b> • Version 1.3.0 • Designed & built by <b>AkshuDevelop</b></sub>
</div>
