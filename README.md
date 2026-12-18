<div align="center">

# Helone

**Offline-first voice assistant for Android, built for motorcycle helmets and Bluetooth headsets.**

[![Platform](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-2ea44f?style=flat-square)](https://developer.android.com)
[![Stack](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square)](https://kotlinlang.org)
[![Speech](https://img.shields.io/badge/Sherpa--ONNX-2.0.4-009688?style=flat-square)](https://github.com/k2-fsa/sherpa-onnx)
[![Privacy](https://img.shields.io/badge/Inference-100%25%20On--Device-333333?style=flat-square)](#overview)
[![Release](https://img.shields.io/github/v/release/AkshuDevelop/Helone?style=flat-square&color=0969da)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0)

[Download APK (v1.0.0)](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0) &nbsp;|&nbsp; [Overview](#overview) &nbsp;|&nbsp; [Commands](#voice-commands) &nbsp;|&nbsp; [Calibration](#calibration-and-tuning) &nbsp;|&nbsp; [Build](#build-and-releases)

</div>

---

## Overview

Riding with a full-face helmet and gloves makes touching a phone impractical, and cloud voice assistants frequently stall when cellular coverage drops or wind noise rises. Helone runs its entire speech pipeline locally on the device so voice commands work reliably with no network connection.

<table>
<tr>
<td align="center" width="36%">
  <img src="docs/screenshots/home.png" alt="Helone Main Dashboard" width="250" />
  <br />
  <sub>Main Dashboard — service toggle, Bluetooth SCO state, and quick actions</sub>
</td>
<td width="64%" valign="top">

**How a command executes**

1. **DSP front-end** — High-pass and optional notch filtering strip low-frequency wind buffeting and engine resonance from the 16 kHz headset microphone stream.
2. **Two-stage wake detection** — A lightweight keyword spotter (*"Hey Helone"*) flags candidate audio, and an on-device speech recognizer verifies it before accepting the trigger.
3. **Deterministic command parsing** — Recognized text is matched against a priority-ordered grammar for calls, media, navigation, system controls, and fuzzy app launching.
4. **Spoken confirmation** — Actions return concise TTS feedback over the headset so riders never need to look at the screen.

</td>
</tr>
</table>

---

## Design Principles

| Principle | Implementation |
| :--- | :--- |
| **Eyes-on-the-road operation** | Hands-free execution with optional spoken confirmations (`VoiceFeedbackTts`) designed for Bluetooth helmet headsets. |
| **Fully offline and private** | Keyword spotting, Whisper, and Parakeet models run locally on `arm64-v8a` via `sherpa-onnx`. Audio never leaves the device. |
| **Helmet-acoustics aware** | Configurable high-pass/notch DSP filtering, pre-KWS gain normalization, and adaptive HFP/SCO routing tuned for enclosed microphones. |
| **Transparent and measurable** | Every threshold, filter cutoff, and fusion weight is exposed in settings and testable against recorded takes in-app. |

---

## Architecture

```mermaid
flowchart LR
    Mic["Headset Mic\n16 kHz Mono PCM"] --> DSP["HelmetAudioPreprocessor\nHPF · Notch · Denoise · Gain"]
    DSP --> KWS["Stage 1: KWS\nZipformer 3.3M"]
    DSP --> ASR["Stage 2: VAD/ASR\nParakeet / Whisper"]
    KWS --> Fuse["FusionScorer\nDynamic Noise Penalty"]
    ASR --> Fuse
    Fuse -->|"Accepted"| NLU["CommandParser\nFuzzyAliasMatcher"]
    NLU --> Act["Android Actions\n& Spoken TTS"]
```

---

## Key Capabilities

- **Dual on-device ASR backends** — **NeMo Parakeet TDT-CTC 110M** (`int8`, default) for low-latency decoding, and **Whisper `base.en`** for higher accuracy on accents and noisy speech.
- **Configurable two-stage wake pipeline** — Switch between `KWS` (lowest power), `VAD_ASR` (speech-verified), or `BOTH` (dual-stage fusion) to trade off responsiveness against false triggers.
- **Adaptive Bluetooth SCO routing** — `AdaptiveScoStateMachine` manages HFP/SCO audio links based on riding speed and parked idle timeout, with manual voice overrides (`"stay listening"`, `"music mode"`).
- **Rider system controls** — `SystemControlAction` handles media volume, battery and time readouts, Google Maps navigation, Gemini launch, and flashlight toggling.
- **Theme modes** — `SYSTEM`, `AMOLED_BLACK`, and `LIGHT_WHITE`.
- **In-app dataset recorder and benchmark suite** — Record labeled takes inside a helmet (`RecordDataScreen`) and compare models on-device (`DebugPipelineScreen`).

---

## Voice Commands

`CommandParser` evaluates transcripts in strict priority order:

| Category | Example Phrases | Action |
| :--- | :--- | :--- |
| **Media playback** | `"next song"`, `"change song"`, `"previous song"`, `"pause"`, `"resume"`, `"stop music"` | Controls the active media player |
| **Relative seeking** | `"rewind 10 seconds"`, `"forward 10 seconds"` | Seeks playback backward or forward |
| **Genre / track search** | `"play some Hindi song"`, `"play Punjabi song"` | Launches a media search query |
| **Calls** | `"call Gunjan"`, `"call Vrinda"`, answer / decline / end call | Resolves contacts via `ContactResolver` |
| **System controls** | `"volume up"`, `"volume down"`, battery readout, time readout, Maps navigation, Gemini, flashlight | Executes `SystemControlAction` |
| **App launching** | `"open Maps"`, `"open Instagram for me"`, `"switch to WhatsApp"` | Launches apps via `FuzzyAliasMatcher` |
| **Audio modes** | `"stay listening"`, `"music mode"`, `"hifi mode"`, `"stop"`, `"cancel"` | Overrides Bluetooth SCO or cancels |

---

## Application Screens

| Screen | Purpose |
| :--- | :--- |
| **Main Dashboard** (`MainActivity`) | Start or stop the foreground service, inspect Bluetooth SCO status, and check required permissions (`PermissionChecklist`). |
| **Record Data** (`RecordDataScreen`) | Capture labeled wake-word takes (`room_quiet`, `visor_down`, etc.) and export `.zip` datasets via `DatasetStorage`. |
| **Debug Pipeline** (`DebugPipelineScreen`) | Monitor live telemetry and trigger history (`TriggerHistoryStore`), tune thresholds, and run `AsrBenchmarkRunner`. |

---

## Calibration and Tuning

To adapt Helone to a specific voice, helmet shell, and headset microphone:

1. **Collect on-device takes** — Use **Record Data** to capture samples across real environments (`room_quiet`, `visor_down`, `highway_wind`) and export the `.zip` archive.
2. **Run offline acoustic analysis (optional, Linux)** — Record 16 kHz mono WAVs directly from a Bluetooth headset (`bluez_input`), inspect RMS and spectral profiles, and evaluate Sherpa-ONNX KWS + Whisper `base.en`:
   ```bash
   python3 scripts/voice_calibration.py
   ```
3. **Benchmark and adjust thresholds** — Open **Debug Pipeline**, run `AsrBenchmarkRunner` against your takes, compare `PARAKEET` vs. `WHISPER`, and tune filter cutoffs and acceptance thresholds.

<details>
<summary><strong>Full Configuration Reference (<code>HeloneSettings</code>)</strong></summary>

Stored in `SharedPreferences` (`helone_settings`).

#### Two-Stage Wake & ASR

| Parameter | Default | Range / Options | Description |
| :--- | :--- | :--- | :--- |
| `wakeMode` | `VAD_ASR` | `KWS`, `VAD_ASR`, `BOTH` | Selects Stage 1 only, Stage 2 only, or dual-stage fusion. Use `BOTH` for maximum wind rejection. |
| `asrBackend` | `PARAKEET` | `PARAKEET`, `WHISPER` | `PARAKEET` favors low latency; `WHISPER` favors robustness on accents and noise. |
| `stage1Threshold` | `0.001f` (init `0.01f`) | `0.001f` – `0.50f` | Stage 1 KWS energy/activation threshold. |
| `stage1KeywordScore` | `3.0f` (init `2.0f`) | `0.5f` – `10.0f` | Minimum KWS keyword score required to pass Stage 1. |
| `stage2AcceptThreshold` | `0.65f` | `0.45f` – `0.90f` | Minimum fused confidence required to accept a wake trigger. |
| `customWakeModelPath` | `""` | File path | Optional path to a custom ONNX wake-word model. |

#### Helmet Audio Front-End DSP

| Parameter | Default | Range | Description |
| :--- | :--- | :--- | :--- |
| `hpfCutoffHz` | `150.0` Hz | `0.0` – `400.0` Hz | High-pass filter cutoff. Increase to `200–250 Hz` for highway riding. |
| `notchCenterHz` | `0.0` Hz (off) | `0.0` – `1000.0` Hz | Optional notch filter center frequency for engine/exhaust resonance. |
| `denoiserEnabled` | `false` | `true` / `false` | Enables frame denoising prior to recognition. |
| `gainNormBeforeKws` | `true` | `true` / `false` | Normalizes input gain before Stage 1 KWS to compensate for mic placement. |

#### Adaptive Bluetooth SCO

| Parameter | Default | Range | Description |
| :--- | :--- | :--- | :--- |
| `voiceAlwaysSco` | `false` | `true` / `false` | Keeps HFP/SCO open continuously (lower wake lag, reduced music quality). |
| `adaptiveSpeedThresholdKmh` | `35f` km/h | `10f` – `120f` | Speed threshold for switching riding audio profiles. |
| `adaptiveParkedIdleMinutes` | `3` min | `1` – `30` | Idle time when parked before releasing SCO back to A2DP. |

#### Voice Feedback, NLU & UI

| Parameter | Default | Range / Options | Description |
| :--- | :--- | :--- | :--- |
| `ttsSpeechRate` | `1.0f` | `0.8f` – `1.4f` | Speech rate for spoken TTS confirmations. |
| `spokenConfirmations` | `true` | `true` / `false` | Enables or mutes spoken feedback after commands. |
| `contactMatchThreshold` | `0.62f` | `0.45f` – `0.85f` | Fuzzy matching threshold for `ContactResolver`. |
| `commandCaptureTimeoutSec` | `6` sec | `4` – `12` sec | Maximum listening window after wake before timeout. |
| `themeMode` | `SYSTEM` | `SYSTEM`, `AMOLED_BLACK`, `LIGHT_WHITE` | Visual theme selection. |

#### Dataset & Storage

| Parameter | Default | Range | Description |
| :--- | :--- | :--- | :--- |
| `saveRideAudioClips` | `false` | `true` / `false` | Saves passive ride snippets via `PassiveClipRecorder`. |
| `recordingTakesCount` | `30` | `1` – `200` | Takes per session in `RecordDataScreen`. |
| `dailyStorageCapMb` | `500` MB | `50` – `5000` MB | Daily disk usage cap for recorded WAVs. |

</details>

<details>
<summary><strong>Scoring Formula (<code>FusionScorer</code>)</strong></summary>

`FusionScorer` weights Stage 1, Stage 2 ASR, and speaker scores while raising the effective threshold as low-frequency noise increases:

$$\text{fused} = (s_1 \times 0.35) + (\text{asr} \times 0.50) + (\text{spk} \times 0.15)$$

$$\text{noisePenalty} = \text{clamp}(\text{noiseEstimateRms} \times 2.0,\ 0,\ 0.20) \times 0.25 \times 4.0$$

$$\text{effectiveThreshold} = \text{clamp}(\text{baseThreshold} + \text{noisePenalty},\ 0.45,\ 0.90)$$

A trigger is accepted only when `fused >= effectiveThreshold` and `asrMatchScore >= 0.40f`.

</details>

---

## Build and Releases

1. **Download speech models** into `app/src/main/assets/models/`:
   ```bash
   ./scripts/download_models.sh
   ```
   Installs **KWS** (`zipformer-gigaspeech-3.3M`), **Whisper** (`base.en`), and **Parakeet** (`tdt_ctc_110m-int8`). Model binaries, `app/libs/*.aar`, and `calibration_data/` are gitignored.

2. **Compile the debug APK**:
   ```bash
   ./gradlew assembleDebug
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`. Compiled releases are published on [GitHub Releases](https://github.com/AkshuDevelop/Helone/releases/tag/v1.0.0) and archived locally in `releases/`.

<details>
<summary><strong>Project Structure</strong></summary>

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
├── releases/             # Local APK archive
└── README.md
```

</details>
