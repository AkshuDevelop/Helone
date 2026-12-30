<div align="center">

<br />

# H E L O N E

### *Helmet + Phone — A ₹0, 100% Offline, Hands-Free Android Voice Assistant for Riders*

<br />

[![Version](https://img.shields.io/badge/VERSION-v1.5.0-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/AkshuDevelop/Helone/releases)
[![Android](https://img.shields.io/badge/ANDROID-12%2B%20(API%2031--35)-2ECC71?style=for-the-badge&labelColor=141414)](https://developer.android.com)
[![Offline AI](https://img.shields.io/badge/ASR-TINYASR%20INT4%20RUST%2BNEON-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/dkaraush/tinyasr)
[![Design](https://img.shields.io/badge/UI-TARMAC%20%26%20BRASS-FFFFFF?style=for-the-badge&labelColor=141414)](https://m3.material.io)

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

## On-Device ASR Lineup (3 Complementary Models)

All models can be downloaded, switched, deleted, and reinstalled inside **Settings → ASR Speech Models** with a built-in Info (`ⓘ`) guide and CSV benchmark runner:

| Model | Size | Engine | Best For |
|---|---:|---|---|
| **TinyASR English** *(Default)* | ~32 MiB | INT4 Rust + ARM NEON/dotprod (`libhelone_tinyasr.so`) | Primary everyday engine (~45 MB RAM, zero-dependency Rust, built-in context-phrase biasing for `BitChord`, `Mochy`, `Google Maps`, contacts, and saved places) |
| **Zipformer Indian-EN** | ~68 MB | int8 Sherpa-ONNX streaming transducer | Indian-accent English fallback with native `hotwords.txt` boosting |
| **Whisper Small EN** | ~240 MB | int8 Sherpa-ONNX offline encoder/decoder | Heavy highway wind (80–100 km/h) & helmet buffeting fallback |

---

## Tarmac & Brass UI

- **3 Themes**: System Gunmetal Dusk, pure **AMOLED Dark**, and **Chalk Light**.
- **5 Accent Swatches**: Brass, Orange, Emerald, Cobalt, and Mono.
- **Glanceable Ride Controls**: Live 24-bar vertical voice waveform, machined faders, speed readout (`KM/H`), single-tap **Start Ride Mode**, and calm non-bouncy transitions.
- **3 Translucent Glass Widgets**: Compact Pill, **4×1 Wide Bar**, and **2×2 Card**, plus a **Quick Settings Tile**.
- **3-Step First-Run Onboarding**: Welcome → How It Works → One-Tap Permissions Setup.

---

## Context-Adaptive Auto-SCO

Classic Bluetooth earbuds cannot stream stereo Hi-Fi A2DP music and keep the HFP/SCO mic open simultaneously. Helone adapts automatically:

- **Music Paused** → Earbud mic (`WAKE_WORD_SCO`) for effortless hands-free wake.
- **Music Playing + ≤ 35 km/h** → **Hi-Fi A2DP** stereo + handlebar phone-mic wake; opens 6s BT SCO on wake, then returns to stereo.
- **Music Playing + > 35 km/h** → Pure **Hi-Fi Cruise** (avoids highway wind false triggers), keeping incoming ODialer call auto-SCO and voice toggles (`"stay listening"` / `"music mode"`).
- **Parked / Idle Guard** → Releases SCO and wake lock after 3 min stationary or BT disconnect.

---

## Supported Apps & Hands-Free Commands

- **Core Apps**: **Google Maps** (`com.google.android.apps.maps`), **BitChord**, **Mochy Music**, **ODialer** (`com.oplus.dialer` remains default dialer).
- **Calls**: `"answer"`, `"decline"`, `"cut the call"`, `"call <name>"`, `"call back"` / `"redial"`.
- **Navigation**: `"take me to home"`, `"navigate to college"`, `"directions to <place>"`.
- **Media & System**: `"play"`, `"pause"`, `"next"`, `"previous"`, `"volume up/down"`, `"mute"`, `"battery percentage"`, `"what's the time"`, `"set alarm for 7 am"`, `"flashlight on/off"`, `"open gemini"`, `"read message"`, `"reply to whatsapp <msg>"`.
- **Indian-Accent Matching**: Custom phonetic normalization, contact alias map, disambiguation prompts, and 1-tap Contact Picker.

---

## Realme GT 2 + OnePlus Nord Buds 3 Setup Checklist

1. Grant **Microphone**, **Bluetooth**, **Phone**, **Contacts**, and **Location** permissions during onboarding.
2. Enable **Notification Access** (for incoming ODialer calls & opt-in message reading) and **Display Over Other Apps** (background app launch on Android 14/15).
3. Set Battery usage to **Unrestricted** and enable **Auto-launch** in ColorOS app info.
4. Keep **Phone calls** (HFP) enabled under Bluetooth settings for OnePlus Nord Buds 3.

---

## Build & Install

```bash
# 1. Run unit tests & build signed release APK
./gradlew testDebugUnitTest assembleRelease --no-daemon

# 2. Install on connected device
adb install -r releases/Helone-release.apk
```

---

<div align="center">
  <sub><b>Helone</b> • Version 1.5.0 • Designed & built by <b>AkshuDevelop</b></sub>
</div>
