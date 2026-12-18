<div align="center">

# 🏍️ Helone
### Offline-First Helmet Voice Assistant for Android

[![Platform](https://img.shields.io/badge/Platform-Android%2012%2B%20(API%2031%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Sherpa-ONNX](https://img.shields.io/badge/Speech-Sherpa--ONNX%202.0.4-009688?style=for-the-badge)](https://github.com/k2-fsa/sherpa-onnx)
[![Offline](https://img.shields.io/badge/Mode-100%25%20Offline-orange?style=for-the-badge)](#features)
[![Release](https://img.shields.io/github/v/release/AkshuDevelop/Helone?style=for-the-badge&color=blue)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0)

**Hands-free voice control engineered for motorcycle riders and Bluetooth helmet headsets (HFP/SCO).**  
Two-stage wake detection · Helmet-tuned DSP · On-device Whisper & Parakeet ASR · Acoustic calibration suite

[Download APK (v1.0.0)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0) · [Features](#features) · [Screenshots](#screenshots) · [Metrics & Tuning](#tunable-metrics--accuracy-parameters) · [Calibration Guide](#fine-tuning--personal-calibration-guide)

</div>

---

## Screenshots

<div align="center">
  <img src="docs/screenshots/home.png" alt="Helone Home Screen" width="320" />
  <br />
  <sub><b>Helone Main Dashboard</b> — Wake pipeline status, Bluetooth SCO routing, and quick controls</sub>
</div>

---

## Why Helone? (For Newcomers)

Riding a motorcycle with a full-face helmet and Bluetooth headset makes touching your phone impossible—and cloud voice assistants often fail when cell signal drops or wind noise kicks in.

**Helone solves this in plain English:**
1. **It listens locally on your phone** — no internet, no cloud servers, no waiting.
2. **It filters out wind & engine rumble first** — so your voice comes through clearly even at highway speeds.
3. **It double-checks before acting** — a fast wake-word detector hears *"Hey Helone"*, and a second speech recognizer confirms it so wind gusts don't trigger accidental calls.
4. **It runs your command immediately** — call a contact, skip a song, rewind 10 seconds, or open Maps/WhatsApp hands-free.

---

## Design Principles

| Principle | What It Means in Practice |
| :--- | :--- |
| **🛣️ Eyes-on-the-Road First** | Zero-touch voice operation with spoken TTS confirmation (`VoiceFeedbackTts`) so you never look down at the screen. |
| **🔒 100% Offline & Private** | Every model (KWS, Whisper, Parakeet) runs on-device via `sherpa-onnx`. Your voice never leaves your phone. |
| **🎧 Helmet-Acoustics-Aware** | Built-in High-Pass & Notch DSP filters + adaptive Bluetooth HFP/SCO routing tailored for inside-helmet microphones. |
| **🎛️ Transparent & Tunable** | No black-box magic—every threshold, filter cutoff, and fusion weight is exposed and benchmarkable in-app. |

---

## App UI & Screens

- **🏠 Main Dashboard (`MainActivity`)**: One-tap service toggle, live wake-pipeline status, Bluetooth SCO indicator, and quick access to permissions (`PermissionChecklist`).
- **🎙️ Record Data (`RecordDataScreen`)**: Guided take recorder for capturing your own voice inside your helmet (`visor_down`, `room_quiet`, etc.) and exporting `.zip` datasets.
- **🧪 Debug Pipeline (`DebugPipelineScreen`)**: Live telemetry, trigger history (`TriggerHistoryStore`), and on-device `AsrBenchmarkRunner` to test Whisper vs. Parakeet and tune thresholds.

---

## Table of Contents

- [Features](#features)
- [Architecture](#architecture)
- [Supported Voice Commands](#supported-voice-commands)
- [Tunable Metrics & Accuracy Parameters](#tunable-metrics--accuracy-parameters)
  - [Two-Stage Wake & Fusion Scoring](#two-stage-wake--fusion-scoring)
  - [Helmet Audio Front-End DSP](#helmet-audio-front-end-dsp)
  - [Adaptive Bluetooth SCO State Machine](#adaptive-bluetooth-sco-state-machine)
  - [Dataset & Storage Controls](#dataset--storage-controls)
- [Model Setup](#model-setup)
- [Fine-Tuning & Personal Calibration Guide](#fine-tuning--personal-calibration-guide)
  - [1. On-Device Dataset Collection (`RecordDataScreen`)](#1-on-device-dataset-collection-recorddatascreen)
  - [2. Desktop Acoustic Calibration (`scripts/voice_calibration.py`)](#2-desktop-acoustic-calibration-scriptsvoice_calibrationpy)
  - [3. In-App ASR Benchmarking (`AsrBenchmarkRunner`)](#3-in-app-asr-benchmarking-asrbenchmarkrunner)
- [Building & Releases](#building--releases)
- [Project Structure](#project-structure)

---

## Features

- **100% On-Device Speech Pipeline**: Runs completely offline using `sherpa-onnx` (`2.0.4`) on `arm64-v8a` — no cloud APIs, no network latency, and no subscription required.
- **Two-Stage Wake Detection**:
  - **Stage 1 (KWS)**: Ultra-lightweight Zipformer GigaSpeech 3.3M keyword spotter (`Hey Helone`, `Hey Rider`, or custom wake models).
  - **Stage 2 (VAD + ASR Verification)**: Phonetic & transcript verification via `WakePhoneticMatcher` and `FusionScorer` to eliminate false triggers from wind or exhaust noise.
  - **Three Wake Modes**: `KWS`, `VAD_ASR`, or `BOTH` (dual-stage fusion).
- **Dual ASR Backends**:
  - **NeMo Parakeet TDT-CTC 110M** (`int8`, default) for fast, low-latency transducer decoding.
  - **Whisper `base.en`** (`encoder.int8.onnx`, `decoder.int8.onnx`) for high-accuracy general transcription.
- **Helmet-Tuned Audio Front-End (`HelmetAudioPreprocessor`)**:
  - Configurable High-Pass Filter (HPF) to strip low-frequency wind rumble.
  - Optional Notch Filter to suppress engine/exhaust resonance.
  - Optional Denoiser & pre-KWS Gain Normalization.
- **Adaptive Bluetooth SCO Routing (`AdaptiveScoStateMachine`)**:
  - Automatically manages HFP/SCO audio routing based on riding speed, parked idle timeout, or manual voice overrides (`"stay listening"`, `"music mode"`).
- **Deterministic NLU (`CommandParser` + `FuzzyAliasMatcher`)**:
  - Priority-ordered grammar parser for calls, media playback, seeking, and fuzzy app launching.
- **On-Device Dataset Recorder & Benchmark Suite**:
  - Record labeled wake takes (`visor_down`, `room_quiet`, etc.) and passive ride clips, export ZIP datasets, and run `AsrBenchmarkRunner` directly on the phone.

---

## Architecture

```text
Bluetooth Headset Mic (16 kHz Mono PCM)
        │
        ▼
┌───────────────────────────────────────┐
│   HelmetAudioPreprocessor             │
│   • High-Pass Filter (hpfCutoffHz)    │
│   • Notch Filter (notchCenterHz)      │
│   • Denoiser (denoiserEnabled)        │
│   • Gain Norm (gainNormBeforeKws)     │
└───────────────────────────────────────┘
        │
        ├───────────────────────────────┐
        ▼                               ▼
┌───────────────────┐         ┌───────────────────┐
│ Stage 1: KWS      │         │ Stage 2: VAD/ASR  │
│ SherpaKwsEngine   │         │ SherpaSttEngine   │
│ (Zipformer 3.3M)  │         │ (Whisper/Parakeet)│
└───────────────────┘         └───────────────────┘
        │                               │
        └──────────────┬────────────────┘
                       ▼
        ┌──────────────────────────────┐
        │ FusionScorer                 │
        │ • Stage 1 + ASR + Speaker    │
        │ • Dynamic Noise Penalty      │
        └──────────────────────────────┘
                       │ (Accepted)
                       ▼
        ┌──────────────────────────────┐
        │ CommandParser +              │
        │ FuzzyAliasMatcher            │
        └──────────────────────────────┘
                       │
                       ▼
        ┌──────────────────────────────┐
        │ Android Actions & TTS        │
        │ • AppLauncherAction          │
        │ • CallContactAction          │
        │ • CallControlAction          │
        │ • MediaControlAction         │
        │ • VoiceFeedbackTts           │
        └──────────────────────────────┘
```

---

## Supported Voice Commands

`CommandParser` enforces a strict priority order:

1. **Media Stop / Cancel**:
   - `"stop music"` → `PauseMedia`
   - `"stop"`, `"cancel"` → `Cancel`
2. **Active / Incoming Call Control**:
   - Answer, decline, or end calls (`AnswerCall`, `DeclineCall`, `EndCall`).
3. **Outgoing Contact Calling**:
   - `"call <contact name>"` (e.g., `"Call Gunjan"`, `"Call Vrinda"`) → `CallContact` via `ContactResolver`.
4. **Relative Media Seeking**:
   - `"rewind 10 seconds"`, `"forward 10 seconds"` → `SeekRelative`.
5. **Media & Mode Controls**:
   - `"next song"`, `"change song"`, `"previous song"`, `"pause"`, `"resume"`
   - `"stay listening"`, `"keep listening"`, `"always listen"` → `StayListening`
   - `"music mode"`, `"hifi mode"` → `MusicMode`
6. **Song / Genre Search**:
   - `"play some Hindi song"`, `"play Punjabi song"` → `PlayMediaQuery`.
7. **System & Rider Controls (`SystemControlAction`)**:
   - Media volume (`"volume up"`, `"volume down"`), battery & time readouts, Google Maps navigation, Gemini launch, and flashlight toggle.
8. **App Launching**:
   - `"open <app>"`, `"switch to <app>"`, `"launch <app>"` (e.g., `"Open Maps"`, `"Open Instagram for me"`, `"Switch to WhatsApp"`) → `LaunchApp` via `FuzzyAliasMatcher`.

---

## Tunable Metrics & Accuracy Parameters

All parameters below are persisted in `HeloneSettings` (`SharedPreferences`: `helone_settings`) and can be tuned in-app via the **Debug Pipeline** screen or programmatically.

### Two-Stage Wake & Fusion Scoring

| Parameter | Default | Range / Options | Description & Tuning Guidance |
| :--- | :--- | :--- | :--- |
| `wakeMode` | `VAD_ASR` | `KWS`, `VAD_ASR`, `BOTH` | Selects Stage 1 only, Stage 2 only, or dual-stage fusion. Use `BOTH` for maximum false-trigger rejection in high wind. |
| `asrBackend` | `PARAKEET` | `PARAKEET`, `WHISPER` | `PARAKEET` (110M TDT-CTC) offers lower latency; `WHISPER` (`base.en`) offers higher accuracy on accents/noisy speech. |
| `stage1Threshold` | `0.001f` (init `0.01f`) | `0.001f` – `0.50f` | Stage 1 KWS energy/activation threshold. Lower values increase sensitivity in quiet helmets; raise if wind triggers Stage 1 too often. |
| `stage1KeywordScore` | `3.0f` (init `2.0f`) | `0.5f` – `10.0f` | Minimum KWS keyword score required to pass Stage 1. |
| `stage2AcceptThreshold` | `0.65f` | `0.45f` – `0.90f` | Minimum fused confidence required to accept a wake trigger. |
| `customWakeModelPath` | `""` | File path | Optional path to a custom/fine-tuned ONNX wake-word model. |

#### `FusionScorer` Weights & Dynamic Noise Penalty

`FusionScorer` computes a weighted sum and applies a dynamic threshold penalty when low-frequency wind/helmet noise is high:

$$\text{fused} = (s_1 \times 0.35) + (\text{asr} \times 0.50) + (\text{spk} \times 0.15)$$

$$\text{noisePenalty} = \text{clamp}(\text{noiseEstimateRms} \times 2.0,\ 0,\ 0.20) \times 0.25 \times 4.0$$

$$\text{effectiveThreshold} = \text{clamp}(\text{baseThreshold} + \text{noisePenalty},\ 0.45,\ 0.90)$$

A trigger is **accepted** only when `fused >= effectiveThreshold` **and** `asrMatchScore >= 0.40f`.

### Helmet Audio Front-End DSP

| Parameter | Default | Range | Description & Tuning Guidance |
| :--- | :--- | :--- | :--- |
| `hpfCutoffHz` | `150.0` Hz | `0.0` – `400.0` Hz | High-pass filter cutoff. Removes low-frequency wind buffeting and engine rumble. Increase to `200–250 Hz` for highway riding. |
| `notchCenterHz` | `0.0` Hz (off) | `0.0` – `1000.0` Hz | Optional notch filter center frequency to attenuate a specific helmet/exhaust resonance peak. |
| `denoiserEnabled` | `false` | `true` / `false` | Enables spectral/frame denoising before speech recognition. |
| `gainNormBeforeKws` | `true` | `true` / `false` | Normalizes input gain before Stage 1 KWS to compensate for varying mic distances inside different helmets. |

### Adaptive Bluetooth SCO State Machine

| Parameter | Default | Range | Description & Tuning Guidance |
| :--- | :--- | :--- | :--- |
| `voiceAlwaysSco` | `false` | `true` / `false` | Forces Bluetooth HFP/SCO microphone link to stay open continuously (higher battery/lower audio quality, zero wake-up lag). |
| `adaptiveSpeedThresholdKmh` | `35f` km/h | `10f` – `120f` | Speed threshold used by `AdaptiveScoStateMachine` to switch audio routing profiles while riding. |
| `adaptiveParkedIdleMinutes` | `3` min | `1` – `30` | Idle timeout when parked before releasing SCO back to A2DP hi-fi music mode. |

### Voice Feedback, NLU & UI Preferences

| Parameter | Default | Range / Options | Description |
| :--- | :--- | :--- | :--- |
| `ttsSpeechRate` | `1.0f` | `0.8f` – `1.4f` | Speech rate for spoken TTS confirmations. |
| `spokenConfirmations` | `true` | `true` / `false` | Enables or mutes spoken TTS feedback after executing commands. |
| `contactMatchThreshold` | `0.62f` | `0.45f` – `0.85f` | Fuzzy matching threshold for `ContactResolver` when calling contacts. |
| `commandCaptureTimeoutSec` | `6` sec | `4` – `12` sec | Maximum listening window after wake before timing out. |
| `themeMode` | `SYSTEM` | `SYSTEM`, `AMOLED_BLACK`, `LIGHT_WHITE` | App theme mode (includes battery-saving AMOLED Black for OLED dashboards). |

### Dataset & Storage Controls

| Parameter | Default | Range | Description |
| :--- | :--- | :--- | :--- |
| `saveRideAudioClips` | `false` | `true` / `false` | Enables `PassiveClipRecorder` to save ride audio snippets for offline analysis. |
| `recordingTakesCount` | `30` | `1` – `200` | Number of takes per session in `RecordDataScreen`. |
| `dailyStorageCapMb` | `500` MB | `50` – `5000` MB | Maximum daily disk usage for recorded WAVs and metadata. |

---

## Model Setup

Run the model download script to fetch and install the required Sherpa-ONNX models into `app/src/main/assets/models/`:

```bash
./scripts/download_models.sh
```

This downloads:
- **KWS**: `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` → `app/src/main/assets/models/kws/`
- **Whisper STT**: `sherpa-onnx-whisper-base.en` → `app/src/main/assets/models/stt/`
- **Parakeet STT**: `sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8` → `app/src/main/assets/models/parakeet/`

> **Note**: Model binaries (`app/src/main/assets/models/`), `app/libs/*.aar`, and `calibration_data/` are gitignored to keep the repository lightweight.

---

## Fine-Tuning & Personal Calibration Guide

To maximize wake-word and command accuracy for your specific **voice, helmet acoustics, and Bluetooth headset**:

### 1. On-Device Dataset Collection (`RecordDataScreen`)
1. Open Helone and navigate to **Record Data**.
2. Record takes across your real riding environments (e.g., `visor_down`, `room_quiet`, `highway_wind`).
3. Export the dataset as a `.zip` archive via `DatasetStorage` (e.g., `helone_dataset_*.zip`).

### 2. Desktop Acoustic Calibration (`scripts/voice_calibration.py`)
Use the interactive Python calibration tool on Linux (PipeWire/PulseAudio) to record 16 kHz mono WAVs directly from your Bluetooth headset (`bluez_input`), inspect spectral/RMS profiles, and test Sherpa-ONNX KWS + Whisper `base.en` offline:

```bash
python3 scripts/voice_calibration.py
```

It evaluates:
- Wake phrases (`Hey Helone`, `Hey Rider` in normal and fast/casual tones)
- App launch commands (`Open Mochy`, `Open BitChord`, `Open Maps`, `Open Instagram for me`, `Switch to WhatsApp`)
- Media & call commands (`Change song`, `Rewind 10 seconds`, `Play some Hindi song`, `Call Gunjan`, `Call Vrinda`)
- Outputs `analysis.json` with per-clip RMS, spectral profile, and recognition results.

### 3. In-App ASR Benchmarking (`AsrBenchmarkRunner`)
Use the **Debug Pipeline** screen (`DebugPipelineScreen.kt`) to run `AsrBenchmarkRunner` against your recorded takes, compare `WHISPER` vs `PARAKEET` latency/accuracy, and tune `hpfCutoffHz`, `stage1Threshold`, `stage1KeywordScore`, and `stage2AcceptThreshold` until false positives and missed wakes are minimized.

---

## Building & Releases

Build the debug APK using Gradle:

```bash
./gradlew assembleDebug
```

The compiled APK is output to:
`app/build/outputs/apk/debug/app-debug.apk`

Pre-built release APKs are tracked in the [`releases/`](releases/) directory (and updated on each new compilation).

---

## Project Structure

```text
Helone/
├── app/src/main/java/com/helone/
│   ├── actions/          # AppLauncherAction, CallContactAction, CallControlAction, MediaControlAction
│   ├── audio/            # BluetoothAudioRouter, HelmetAudioPreprocessor, VoiceFeedbackTts
│   ├── core/             # Contracts & VoiceIntent definitions
│   ├── data/             # HeloneSettings, DatasetStorage, WakeDataRecorder, PassiveClipRecorder
│   ├── nlu/              # CommandParser, FuzzyAliasMatcher
│   ├── pipeline/         # AudioRingBuffer, FusionScorer, WakeDetector, WakePhoneticMatcher
│   ├── service/          # VoiceAgentForegroundService, AdaptiveScoStateMachine, AgentNotificationListener
│   ├── speech/           # SherpaKwsEngine, SherpaSttEngine, AsrBackend, AsrBenchmarkRunner
│   └── ui/               # MainActivity, DebugPipelineScreen, RecordDataScreen, PermissionChecklist
├── scripts/
│   ├── download_models.sh
│   └── voice_calibration.py
├── releases/             # Compiled APK releases
└── README.md
```
