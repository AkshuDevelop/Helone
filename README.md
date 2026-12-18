<div align="center">

# 🏍️ Helone
### Your Hands-Free, 100% Offline Helmet Voice Assistant

[![Platform](https://img.shields.io/badge/Platform-Android%2012%2B%20(API%2031%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Sherpa-ONNX](https://img.shields.io/badge/Speech-Sherpa--ONNX%202.0.4-009688?style=for-the-badge)](https://github.com/k2-fsa/sherpa-onnx)
[![Offline](https://img.shields.io/badge/Mode-100%25%20Offline-orange?style=for-the-badge)](#-features-at-a-glance)
[![Release](https://img.shields.io/github/v/release/AkshuDevelop/Helone?style=for-the-badge&color=blue)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0)

**Talk to your phone from inside your helmet — no cell signal, no cloud, no touching the screen.**  
Built for motorcycle riders with Bluetooth headsets (HFP/SCO).

[⬇️ Download APK (v1.0.0)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0) · [✨ Features](#-features-at-a-glance) · [🗣️ Commands](#%EF%B8%8F-voice-command-cheat-sheet) · [🎛️ Fine-Tuning](#%EF%B8%8F-personal-calibration--fine-tuning) · [🚀 Build](#-build--releases)

</div>

---

## 👋 New Here? Here's Helone in 10 Seconds

Riding with a full-face helmet and gloves makes touching your phone dangerous—and cloud voice assistants love to stall right when you hit a dead zone or highway wind.

<table>
<tr>
<td align="center" width="38%">
  <img src="docs/screenshots/home.png" alt="Helone Main Dashboard" width="260" />
  <br />
  <sub><b>Helone Main Dashboard</b></sub>
</td>
<td width="62%">

### What happens when you say *"Hey Helone"*?

1. **🎧 Wind gets filtered out** — Low-frequency wind rumble and engine hum are cleaned up before speech recognition even starts.
2. **🧠 Double-check wake detection** — A tiny wake-word detector spots *"Hey Helone"*, then a second recognizer verifies it so wind gusts don't trigger accidental calls.
3. **⚡ Instant offline action** — Calls a friend, skips a song, toggles the flashlight, or opens Maps/WhatsApp right on your device.
4. **🔊 Spoken confirmation** — Helone talks back over your headset so your eyes stay on the road.

> [!TIP]
> **100% private by design:** No accounts, no subscriptions, no internet required. Your voice never leaves your phone.

</td>
</tr>
</table>

---

## 💡 Design Principles

| Principle | Why It Matters |
| :--- | :--- |
| **🛣️ Eyes-on-the-Road First** | Zero-touch voice control with spoken TTS confirmations (`VoiceFeedbackTts`) so you never need to look down. |
| **🔒 100% Offline & Private** | KWS, Whisper, and Parakeet all run locally on `arm64-v8a` via `sherpa-onnx`. Zero cloud latency. |
| **🎧 Helmet-Acoustics-Aware** | Built-in High-Pass & Notch DSP filters plus adaptive Bluetooth HFP/SCO routing made for inside-helmet mics. |
| **🎛️ Transparent & Tunable** | No black-box magic — every threshold, filter cutoff, and score weight can be tuned and benchmarked in-app. |

---

## ✨ Features at a Glance

- **🚀 Dual On-Device Speech Engines**:
  - **NeMo Parakeet TDT-CTC 110M** *(default)* — snappy, low-latency command decoding.
  - **Whisper `base.en`** — extra accuracy for accents and noisy highway environments.
- **🛡️ Two-Stage Wake Pipeline**: Choose `KWS` (lightweight), `VAD_ASR` (speech-verified), or `BOTH` (dual-stage fusion) to balance battery vs. false-trigger rejection.
- **🌬️ Helmet-Tuned Audio Front-End**: Adjustable High-Pass Filter (`hpfCutoffHz`), optional Notch Filter (`notchCenterHz`), denoiser, and pre-KWS gain normalization.
- **📶 Smart Bluetooth SCO Routing**: Automatically manages HFP/SCO mic routing based on riding speed and parked idle time — or override anytime with *"stay listening"* / *"music mode"*.
- **🛠️ Rider System Controls**: Adjust media volume, hear battery % or current time, launch Google Maps navigation, open Gemini, or toggle the flashlight hands-free.
- **🎨 Theme Modes**: Supports `SYSTEM`, battery-friendly `AMOLED_BLACK`, and `LIGHT_WHITE`.
- **🎙️ Built-In Dataset Recorder & Benchmark Suite**: Record takes inside your own helmet (`RecordDataScreen`) and compare Whisper vs. Parakeet directly on your phone (`DebugPipelineScreen`).

---

## 🗺️ How the Audio Pipeline Flows

```mermaid
flowchart LR
    Mic["🎧 Helmet Mic\n(16 kHz Mono)"] --> DSP["🌬️ DSP Front-End\nHPF · Notch · Denoise · Gain"]
    DSP --> KWS["⚡ Stage 1: KWS\nZipformer 3.3M"]
    DSP --> ASR["🧠 Stage 2: VAD/ASR\nParakeet / Whisper"]
    KWS --> Fuse["⚖️ FusionScorer\n+ Noise Penalty"]
    ASR --> Fuse
    Fuse -->|"Accepted"| NLU["📝 CommandParser\n+ FuzzyAliasMatcher"]
    NLU --> Act["✅ Android Action\n& Spoken TTS"]
```

---

## 🗣️ Voice Command Cheat Sheet

No robotic phrasing needed — `CommandParser` handles natural variations and checks commands in strict priority order:

| Category | Try Saying... | What Happens |
| :--- | :--- | :--- |
| **🎵 Music & Media** | `"next song"`, `"change song"`, `"previous song"`, `"pause"`, `"resume"`, `"stop music"` | Controls your active media player |
| **⏩ Seeking** | `"rewind 10 seconds"`, `"forward 10 seconds"` | Jumps playback backward or forward |
| **🎶 Mood / Genre** | `"play some Hindi song"`, `"play Punjabi song"` | Triggers music/genre search |
| **📞 Calls** | `"call Gunjan"`, `"call Vrinda"`, answer / decline / end call | Fuzzy-matches contacts via `ContactResolver` |
| **🛠️ System Controls** | `"volume up"`, `"volume down"`, battery readout, time readout, Maps navigation, Gemini, flashlight | Hands-free rider utilities (`SystemControlAction`) |
| **📱 App Launching** | `"open Maps"`, `"open Instagram for me"`, `"switch to WhatsApp"` | Launches apps via `FuzzyAliasMatcher` |
| **🎧 Audio Modes** | `"stay listening"`, `"music mode"`, `"hifi mode"`, `"stop"`, `"cancel"` | Overrides Bluetooth SCO mode or cancels |

---

## 📱 Inside the App (3 Simple Screens)

| Screen | What You Do Here |
| :--- | :--- |
| **🏠 Main Dashboard** (`MainActivity`) | Start/stop the assistant, check Bluetooth SCO status, and verify required permissions (`PermissionChecklist`). |
| **🎙️ Record Data** (`RecordDataScreen`) | Capture labeled voice takes inside your helmet (`visor_down`, `room_quiet`, etc.) and export them as a `.zip` dataset. |
| **🧪 Debug Pipeline** (`DebugPipelineScreen`) | View live telemetry & trigger history (`TriggerHistoryStore`), tune thresholds, and run `AsrBenchmarkRunner` to compare models. |

---

## 🎛️ Personal Calibration & Fine-Tuning

Want Helone tuned specifically to **your voice, your helmet, and your headset**? Follow these 3 easy steps:

### 1. Record a few takes on your phone
Open **Record Data** inside Helone, record takes across your real riding setups (`room_quiet`, `visor_down`, `highway_wind`), and export the `.zip` archive via `DatasetStorage`.

### 2. Run the desktop acoustic calibration script *(optional, Linux)*
Record 16 kHz mono WAVs directly from your Bluetooth headset (`bluez_input`), inspect RMS & spectral profiles, and test Sherpa-ONNX KWS + Whisper `base.en` offline:

```bash
python3 scripts/voice_calibration.py
```

### 3. Benchmark & tweak in-app
Open **Debug Pipeline**, run `AsrBenchmarkRunner` on your recorded takes, compare `PARAKEET` vs. `WHISPER`, and nudge your thresholds until false wakes drop to zero.

<details>
<summary><b>🔧 Click to expand: Full Tunable Metrics & Parameters Reference</b></summary>

All parameters live in `HeloneSettings` (`SharedPreferences`: `helone_settings`).

#### Two-Stage Wake & ASR

| Parameter | Default | Range / Options | Quick Tuning Tip |
| :--- | :--- | :--- | :--- |
| `wakeMode` | `VAD_ASR` | `KWS`, `VAD_ASR`, `BOTH` | Pick `BOTH` for maximum wind/exhaust rejection. |
| `asrBackend` | `PARAKEET` | `PARAKEET`, `WHISPER` | `PARAKEET` = faster; `WHISPER` = stronger on accents/noise. |
| `stage1Threshold` | `0.001f` *(init `0.01f`)* | `0.001f` – `0.50f` | Lower for quiet helmets; raise if wind triggers Stage 1. |
| `stage1KeywordScore` | `3.0f` *(init `2.0f`)* | `0.5f` – `10.0f` | Minimum KWS keyword confidence to pass Stage 1. |
| `stage2AcceptThreshold` | `0.65f` | `0.45f` – `0.90f` | Final fused score needed to accept a wake trigger. |
| `customWakeModelPath` | `""` | File path | Optional path to your own fine-tuned ONNX wake model. |

#### Helmet Audio Front-End DSP

| Parameter | Default | Range | Quick Tuning Tip |
| :--- | :--- | :--- | :--- |
| `hpfCutoffHz` | `150.0` Hz | `0.0` – `400.0` Hz | Bump to `200–250 Hz` on highways to cut wind buffeting. |
| `notchCenterHz` | `0.0` Hz *(off)* | `0.0` – `1000.0` Hz | Set to a drone/exhaust peak frequency if needed. |
| `denoiserEnabled` | `false` | `true` / `false` | Turns on frame denoising before recognition. |
| `gainNormBeforeKws` | `true` | `true` / `false` | Evens out loudness across different helmet mic distances. |

#### Adaptive Bluetooth SCO

| Parameter | Default | Range | Quick Tuning Tip |
| :--- | :--- | :--- | :--- |
| `voiceAlwaysSco` | `false` | `true` / `false` | Keeps SCO mic always open (zero wake lag, lower music quality). |
| `adaptiveSpeedThresholdKmh` | `35f` km/h | `10f` – `120f` | Speed threshold for switching riding audio profiles. |
| `adaptiveParkedIdleMinutes` | `3` min | `1` – `30` | Idle minutes before dropping back to hi-fi A2DP music. |

#### Voice Feedback, NLU & UI

| Parameter | Default | Range / Options | Description |
| :--- | :--- | :--- | :--- |
| `ttsSpeechRate` | `1.0f` | `0.8f` – `1.4f` | Speed of spoken TTS confirmations. |
| `spokenConfirmations` | `true` | `true` / `false` | Toggle spoken feedback after commands. |
| `contactMatchThreshold` | `0.62f` | `0.45f` – `0.85f` | Fuzzy matching strictness for `ContactResolver`. |
| `commandCaptureTimeoutSec` | `6` sec | `4` – `12` sec | How long Helone listens for a command after wake. |
| `themeMode` | `SYSTEM` | `SYSTEM`, `AMOLED_BLACK`, `LIGHT_WHITE` | Visual theme (AMOLED Black saves battery on OLED phones). |

#### Dataset & Storage

| Parameter | Default | Range | Description |
| :--- | :--- | :--- | :--- |
| `saveRideAudioClips` | `false` | `true` / `false` | Saves passive ride snippets via `PassiveClipRecorder`. |
| `recordingTakesCount` | `30` | `1` – `200` | Takes per session in `RecordDataScreen`. |
| `dailyStorageCapMb` | `500` MB | `50` – `5000` MB | Daily disk usage cap for recorded WAVs. |

</details>

<details>
<summary><b>🧮 Click to expand: How `FusionScorer` Makes the Final Call</b></summary>

When wind gets louder, Helone automatically gets a little stricter so false triggers stay low:

$$\text{fused} = (s_1 \times 0.35) + (\text{asr} \times 0.50) + (\text{spk} \times 0.15)$$

$$\text{noisePenalty} = \text{clamp}(\text{noiseEstimateRms} \times 2.0,\ 0,\ 0.20) \times 0.25 \times 4.0$$

$$\text{effectiveThreshold} = \text{clamp}(\text{baseThreshold} + \text{noisePenalty},\ 0.45,\ 0.90)$$

A wake trigger is **accepted** only when `fused >= effectiveThreshold` **and** `asrMatchScore >= 0.40f`.

</details>

---

## 🚀 Build & Releases

### 1. Download the speech models
```bash
./scripts/download_models.sh
```
This installs **KWS** (`zipformer-gigaspeech-3.3M`), **Whisper** (`base.en`), and **Parakeet** (`tdt_ctc_110m-int8`) into `app/src/main/assets/models/`.

> [!NOTE]
> Model binaries (`app/src/main/assets/models/`), `app/libs/*.aar`, and `calibration_data/` are gitignored to keep the repo fast and lightweight.

### 2. Compile the APK
```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk` (also archived under [`releases/`](releases/) and published on [GitHub Releases](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0)).

<details>
<summary><b>📂 Click to expand: Project Structure</b></summary>

```text
Helone/
├── app/src/main/java/com/helone/
│   ├── actions/          # AppLauncher, CallContact, CallControl, MediaControl, SystemControl
│   ├── audio/            # BluetoothAudioRouter, HelmetAudioPreprocessor, VoiceFeedbackTts
│   ├── core/             # Contracts & VoiceIntent definitions
│   ├── data/             # HeloneSettings, DatasetStorage, WakeDataRecorder, PassiveClipRecorder
│   ├── nlu/              # CommandParser, FuzzyAliasMatcher
│   ├── pipeline/         # AudioRingBuffer, FusionScorer, WakeDetector, WakePhoneticMatcher
│   ├── service/          # VoiceAgentForegroundService, AdaptiveScoStateMachine, AgentNotificationListener
│   ├── speech/           # SherpaKwsEngine, SherpaSttEngine, AsrBackend, AsrBenchmarkRunner
│   └── ui/               # MainActivity, DebugPipelineScreen, RecordDataScreen, PermissionChecklist
├── docs/screenshots/     # App screenshots
├── scripts/              # download_models.sh & voice_calibration.py
├── releases/             # Compiled APK releases
└── README.md
```

</details>
