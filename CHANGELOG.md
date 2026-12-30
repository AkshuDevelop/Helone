# Changelog

All notable changes to **Helone** are documented in this file.

## [1.6.0] — 2026-12-30

### Added
- **Real-time live transcript readout** on the **Ride** screen (`RideScreen.kt`), showing `"Listening…"` while capturing and updating live as speech is transcribed.
- **Pure-Kotlin adaptive noise suppression** in `HelmetAudioPreprocessor.kt` (150 Hz Butterworth HPF + adaptive noise-floor estimator + soft RMS noise gate + adaptive AGC + `tanh` soft limiter), controlled by the denoiser toggle with an inline **Info Box**.
- **Earbud Triple-Tap Setup** step in `OnboardingScreen.kt` (skippable) and a dedicated row in `SettingsScreen.kt` opening Android's **Default Digital Assistant** settings with concise HeyMelody/OnePlus Buds instructions.
- **`ParakeetCtcAsrBackend`** loading `parakeet_tdt_ctc_110m` (`OfflineNemoEncDecCtcModelConfig`) from downloadable storage.
- **`-3 dBFS` peak normalization** (`normalizeForTinyAsr`, capped 8× gain) and `"Hey Helone"` / `"Hey Rider"` context biasing in `TinyAsrEngine.kt`.

### Changed
- **Wired `TinyAsrEngine` directly into `SherpaSttEngine.kt`** as the active live default engine (previously fell through to bundled Whisper).
- **Tightened 3-model `≤ 200 MB` lineup** (only **TinyASR English** bundled in APK; release APK shrunk from `281 MB` to **`127 MB`**):
  1. **TinyASR English** (~36 MB, **bundled default**)
  2. **Parakeet TDT-CTC 110M** (~131 MB, downloadable)
  3. **Whisper Base EN** (~160 MB, downloadable)
- **Simplified navigation to 2 tabs** (**Ride** | **Settings**) in `MainActivity.kt`.
- **Auto Control is now always on automatically**; legacy saved model IDs migrate cleanly to `tinyasr_en` in `HeloneSettings.kt`.
- **Dual wake phrases** (`"HEY HELONE"` + `"HEY RIDER"`) active and verified in `SherpaKwsEngine.kt`.

### Removed
- Removed the **Record** tab from bottom navigation.
- Removed **Advanced & Diagnostics**, the **Auto Control** toggle, and all 5 manual threshold sliders from `SettingsScreen.kt`.
- Removed bundled **Whisper `stt/` assets (~157 MB)** from `app/src/main/assets/` (Whisper Base EN is now downloadable/uninstallable).
- Removed `whisper_small_en` (240 MB) and `zipformer_indian_en` from `ModelRegistry.kt`.

> Prefer the previous full-settings layout with the Record tab and manual controls? Download **[Helone v1.5.0](https://github.com/AkshuDevelop/Helone/releases/tag/v1.5.0)**.

## [1.5.0] — 2026-12-30
- Integrated Telegram TinyASR English (`arm64-v8a` Rust+NEON), pruned Parakeet TDT (640 MB) / Moonshine / SenseVoice, added signed release build pipeline and GitHub Release.

## [1.4.0] — 2026-12-21
- ASR Model Manager, `HotwordManager`, `AudioPaddingUtils`, speech unit tests, and Bluetooth/STT pipeline upgrades.
