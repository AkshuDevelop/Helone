<div align="center">

# Helone

**Helmet + Phone — A ₹0, 100% Offline, Hands-Free Android Voice Assistant for Motorcycle Riding**

[![Version](https://img.shields.io/badge/version-v1.3.0-0B57D0?style=flat-square)](https://github.com/AkshuDevelop/Helone/releases)
[![Platform](https://img.shields.io/badge/Android-12%2B%20(API%2031--35)-146C2E?style=flat-square)](https://developer.android.com)
[![Offline AI](https://img.shields.io/badge/ASR-Parakeet%20TDT--CTC%20110M%20%7C%20Whisper-5E35B1?style=flat-square)](https://github.com/k2-fsa/sherpa-onnx)
[![Design](https://img.shields.io/badge/UI-Material%203%20Expressive-1F1F1F?style=flat-square)](https://m3.material.io)

*Built by **AkshuDevelop** for riders who cannot touch their phone on the handlebar.*

</div>

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/ride.png" width="30%" alt="Helone Ride Dashboard" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/record.png" width="30%" alt="Helone Record Data" />
  &nbsp;&nbsp;
  <img src="docs/screenshots/settings.png" width="30%" alt="Helone Settings" />
</p>

<p align="center">
  <sub><b>Ride Dashboard</b> &nbsp;•&nbsp; <b>Record Data & Calibration</b> &nbsp;•&nbsp; <b>Settings & Personalization</b></sub>
</p>

---

## Why Helone Exists

Riding at 40–100 km/h with a full-face helmet and Bluetooth earbuds breaks every mainstream voice assistant:
- **No cloud, no dead zones**: Rides happen on highways where mobile data drops. Helone runs **100% on-device** with zero API costs.
- **Classic Bluetooth A2DP vs. HFP conflict**: Standard earbuds cannot stream Hi-Fi stereo music and keep the mic open simultaneously. Helone solves this with a **Context-Adaptive Auto-SCO State Machine**.
- **Indian-accent & wind-noise recognition**: Off-the-shelf models constantly mis-transcribe Indian names and apps (`"Mochy"`, `"BitChord"`, `"Gungun"`, `"Berus"`). Helone combines **Parakeet TDT-CTC 110M** with a custom **Indian-phonetic normalizer + alias map**.

---

## Key Features (v1.3.0)

### Voice & AI Pipeline
- **Parakeet TDT-CTC 110M (Default)** via `sherpa-onnx` int8 — ~4.5× faster than Whisper `base.en` in local benchmarks, with **Whisper** kept as a selectable fallback.
- **Two-Stage Wake Detection**: Low-CPU Silero VAD + KWS front end so ASR only runs when speech is detected.
- **Half-Duplex TTS**: `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` audio focus with automatic ducking and cooldown so Helone never listens to itself.
- **On-Device Dataset & Benchmarking**: Built-in **Record Data** screen with prompted recording (`manifest.jsonl`), storage usage meter, ZIP export, and side-by-side **Whisper vs. Parakeet** latency/memory CSV benchmark.

### Context-Adaptive Auto-SCO
Automatically balances Hi-Fi stereo music and hands-free control:
- **Music Paused**: Uses earbud mic (`WAKE_WORD_SCO`) for effortless hands-free wake.
- **Music Playing + Speed ≤ 35 km/h**: Keeps **Mochy / BitChord** in **Hi-Fi A2DP stereo** and listens on the handlebar phone mic; opens BT SCO for 6 seconds on wake, then returns to A2DP.
- **Music Playing + Speed > 35 km/h**: Pure **Hi-Fi Cruise** (avoids highway wind false triggers) while keeping incoming-call auto-SCO and voice commands (`"stay listening"` / `"music mode"`).
- **Parked / Idle Guard**: Releases SCO and wake lock after 3 minutes stationary or on Bluetooth disconnect.

### Indian-Accent Name & App Recognition
- **Phonetic Normalization**: Handles Indic/English ASR shifts (`bh→b`, `ph→f`, `dh→d`, `th→t`, `kh→k`, `gh→g`, `sh→s`, `ch→c`, `v/w`, `ee/i`, `oo/u`, `aa/a`, `ae/e`, trailing vowels).
- **Contact Alias Map & Disambiguation**: Pre-tuned for real Indian phonebook confusions plus `resolveCandidates()` disambiguation when multiple contacts share a first name.
- **Contact Picker UI**: Pick any contact directly and assign nicknames (`"mom"`, `"dad"`, `"bestie"`) with one tap.
- **Fuzzy App Matching**: Reliable voice launching for **Google Maps**, **BitChord**, **Mochy Music**, and **Gemini**.

### Hands-Free Rider Actions
- **Calls**: `"answer"`, `"decline"`, `"cut the call"`, `"call <name>"`, `"call back"` / `"redial"`.
- **Navigation**: `"take me to home"`, `"navigate to college"`, `"directions to <place>"` (supports custom saved addresses in Settings).
- **Media & System**: `"play"`, `"pause"`, `"next"`, `"previous"`, `"volume up/down"`, `"mute"`, `"battery percentage"`, `"what's the time"`, `"set alarm for 7 am"`, `"flashlight on/off"`, `"open gemini"`, `"read message"`, `"reply to whatsapp <msg>"`.

### Design & Convenience
- **Material 3 Expressive UI**: Calm, non-bouncy transitions (`DampingRatioNoBouncy`), generous rounded corners, glove-friendly controls, and pure **AMOLED Black**, **White**, and **System** themes.
- **3-Step First-Run Onboarding**: Welcome → How It Works → One-tap Permissions Setup (replayable from Settings).
- **Opt-In Everything**: Auto-read notifications, auto-start on Bluetooth connect, highway volume boost, disambiguation prompts, and spoken TTS can each be toggled independently.
- **Quick Settings Tile & Translucent Widgets**: Pull-down tile plus **Compact Pill**, **4×1 Wide Bar**, and **2×2 Card** translucent glass home-screen widgets.
- **Auto Control Mode**: One switch automatically manages adaptive thresholds & timeouts, or flip it off to tune every slider manually.

---

## Tech Stack

| Layer | Technology |
|---|---|
| **Language & UI** | Kotlin, Jetpack Compose, Material 3 Expressive |
| **On-Device Speech** | `sherpa-onnx` (Parakeet TDT-CTC 110M int8, Whisper `base.en` int8, Zipformer KWS, Silero VAD) |
| **Audio & Routing** | `AudioManager.setCommunicationDevice()` (API 31+), BT SCO / A2DP, `TextToSpeech` |
| **Location & System** | `LocationManager` (GPS speed), `TelecomManager`, `NotificationListenerService`, `MediaSession`, `TileService`, `AppWidgetProvider` |
| **Target Device** | Android 12–15 (`minSdk 31`, `targetSdk 35`, `arm64-v8a`) — tested on Realme GT 2 + OnePlus Nord Buds 3 |

---

## Build & Install

```bash
# 1. Download offline Sherpa-ONNX models (KWS, Whisper, Parakeet)
bash scripts/download_models.sh

# 2. Run unit tests and build debug APK
./gradlew testDebugUnitTest assembleDebug --no-daemon

# 3. Install on connected device
adb install -r -d app/build/outputs/apk/debug/app-debug.apk
```

---

<div align="center">
  <sub><b>Helone</b> • Version 1.3.0 • by <b>AkshuDevelop</b></sub>
</div>
