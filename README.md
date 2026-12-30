<div align="center">

<br />

# H E L O N E

### *Helmet + Phone — A ₹0, 100% Offline, Hands-Free Android Voice Assistant for Riders*

<br />

[![Version](https://img.shields.io/badge/VERSION-v1.6.0-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/AkshuDevelop/Helone/releases)
[![Android](https://img.shields.io/badge/ANDROID-12%2B%20(API%2031--35)-2ECC71?style=for-the-badge&labelColor=141414)](https://developer.android.com)
[![Offline AI](https://img.shields.io/badge/ASR-TINYASR%20INT4%20RUST%2BNEON-F5B041?style=for-the-badge&labelColor=141414)](https://github.com/dkaraush/tinyasr)
[![Design](https://img.shields.io/badge/UI-TARMAC%20%26%20BRASS-FFFFFF?style=for-the-badge&labelColor=141414)](https://m3.material.io)

<br />

**No cloud. No subscription. No touching your phone at 80 km/h.**

<br />

</div>

> **Looking for the Record tab, Advanced & Diagnostics, or manual threshold sliders?**
> Helone **v1.6.0** moves toward simplicity. If you prefer all legacy manual settings and data-recording tools, you can download **[Helone v1.5.0](https://github.com/AkshuDevelop/Helone/releases/tag/v1.5.0)**.

---

## On-Device ASR Lineup (All ≤ 200 MB, Only TinyASR Bundled)

Only **TinyASR English** is bundled inside the APK (`127 MB` total signed release!). Optional engines can be downloaded, switched, deleted, and reinstalled anytime in **Settings → ASR Speech Models**:

| Model | Size | Delivery | Engine & Best For |
|---|---:|---|---|
| **TinyASR English** *(Default)* | ~36 MB | **Bundled** | INT4 Rust + ARM NEON/dotprod (`libhelone_tinyasr.so`) — wired directly into live rides with `-3 dBFS` peak normalization, 250 ms silence padding, 4-thread Snapdragon 888 pinning, and context biasing |
| **Parakeet TDT-CTC 110M** | ~131 MB | Downloadable | int8 NeMo CTC via Sherpa-ONNX — virtually instant on CPU with strong accuracy |
| **Whisper Base EN** | ~160 MB | Downloadable | int8 offline encoder/decoder — resilient fallback in windy riding conditions |

---

## What's New in v1.6.0

- **Live TinyASR Accuracy Fix**: Wired `TinyAsrEngine` directly into `SherpaSttEngine` (live rides previously fell back to bundled Whisper), added `-3 dBFS` peak normalization (capped 8× gain), and included `"Hey Helone"` + `"Hey Rider"` in context biasing.
- **Dual Wake Phrases**: Active support for both **`"Hey Helone"`** and **`"Hey Rider"`**.
- **Real-Time Live Transcript**: Live transcript bar on the **Ride** screen displays `"Listening…"` while capturing and updates in real time as you speak.
- **Pure-Kotlin Noise Suppression + Info Box**: Upgraded `HelmetAudioPreprocessor` with a 150 Hz Butterworth HPF, adaptive noise-floor estimator, soft RMS noise gate (behind the denoiser toggle with an info box explaining ON for wind / OFF for quiet rooms), smooth AGC, and `tanh` soft limiter.
- **Simplified 2-Tab UI**: Clean **Ride** | **Settings** bottom bar. Removed the **Record** tab, **Advanced & Diagnostics**, the **Auto Control** toggle, and manual threshold sliders (Auto Control is always on automatically).
- **Earbud Triple-Tap Setup**: Added a skippable onboarding step and a **Settings** row with one-tap access to Android's **Default Digital Assistant** settings and HeyMelody/OnePlus Buds instructions.

---

## Context-Adaptive Auto-SCO

- **Music Paused** → Earbud mic (`WAKE_WORD_SCO`) for effortless hands-free wake.
- **Music Playing + ≤ 35 km/h** → **Hi-Fi A2DP** stereo + handlebar phone-mic wake; opens 6s BT SCO on wake, then returns to stereo.
- **Music Playing + > 35 km/h** → Pure **Hi-Fi Cruise** (avoids highway wind false triggers), keeping incoming ODialer call auto-SCO and voice toggles (`"stay listening"` / `"music mode"`).
- **Parked / Idle Guard** → Releases SCO and wake lock after 3 min stationary or BT disconnect.

---

## Supported Apps & Hands-Free Commands

- **Core Apps**: **Google Maps**, **BitChord**, **Mochy Music**, **ODialer** (remains default dialer).
- **Calls**: `"answer"`, `"decline"`, `"cut the call"`, `"call <name>"`, `"call back"` / `"redial"`.
- **Navigation**: `"take me to home"`, `"navigate to college"`, `"directions to <place>"`.
- **Media & System**: `"play"`, `"pause"`, `"next"`, `"previous"`, `"volume up/down"`, `"mute"`, `"battery percentage"`, `"what's the time"`, `"set alarm for 7 am"`, `"flashlight on/off"`, `"open gemini"`, `"read message"`, `"reply to whatsapp <msg>"`.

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
  <sub><b>Helone</b> • Version 1.6.0 • Designed & built by <b>AkshuDevelop</b></sub>
</div>
