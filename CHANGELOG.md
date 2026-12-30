# Changelog

All notable changes to **Helone** are documented in this file.

## [1.5.0] — 2026-12-30

### Added
- **Telegram TinyASR English (`arm64-v8a` Rust + NEON/dotprod)** as Helone's new default on-device ASR engine (`~32 MiB` INT4, `en-es-it-pt.tzf` + `silero_vad.onnx`), linked via `third_party/tinyasr_jni/helone_tinyasr_jni.c` into `app/src/main/jniLibs/arm64-v8a/libhelone_tinyasr.so`.
- **`TinyAsrEngine.kt`** implementing `AsrBackend` with 16 kHz mono float32 PCM (`[-1.0f, 1.0f]`), **250 ms leading & trailing silence padding**, `tinyasr_set_threads(m, 4)` (with Snapdragon 888 big-core pinning helper), `beam = 4`, and built-in **context-phrase biasing** (`BitChord`, `Mochy`, `Mochi`, `Google Maps`, custom contact nicknames, and saved places).
- **Single-file `.gz` + companion URL download support** in `ModelDownloadManager` for atomic installation of `en-es-it-pt.tzf` + `silero_vad.onnx`.
- **Signed Release build pipeline** with `helone-release.jks` (gitignored), `keystore.properties` (gitignored), and expanded R8/ProGuard `-keep` rules for `TinyAsrEngine`, Sherpa-ONNX, RNNoise, Silero VAD, Services, Widgets, and Data models.

### Changed
- Tightened `ModelRegistry` to a complementary **3-model lineup**: **TinyASR English** (default, ~32 MiB), **Zipformer Indian-EN** (~68 MB, hotwords), and **Whisper Small EN** (~240 MB, heavy wind).
- Updated `AsrBenchmarkRunner`, `ModelPackManager`, `HeloneSettings` (`AsrBackendType.TINYASR` default with automatic migration from `PARAKEET`), `OnboardingScreen`, `SettingsScreen`, and `DebugPipelineScreen` to reference TinyASR.
- Updated `ModelRegistryTest` for the 3-model lineup.
- Updated `.gitignore` to exclude `*.jks`, `*.keystore`, `keystore.properties`, `ui_backup_old/`, Rust `target/` directories, downloaded models, and `releases/*.apk`.

### Removed
- Removed bloated/redundant ASR models from `ModelRegistry`, `AsrBackend`, `AsrBenchmarkRunner`, and `app/src/main/assets/`: **Parakeet TDT (640 MB)**, **Parakeet TDT-CTC 110M** bundled assets (`128 MB`), **Moonshine v2 Small**, and **SenseVoice-Small**.

## [1.4.0] — 2026-12-21
### Added
- ASR Model Manager (`ModelRegistry`, `ModelDownloadManager`, `AsrModelManagerSheet`), `HotwordManager`, `AudioPaddingUtils`, and speech unit tests (`AudioPaddingUtilsTest`, `ModelRegistryTest`).
### Changed
- Upgraded `SherpaSttEngine`, `AsrBenchmarkRunner`, `BluetoothAudioRouter`, `AgentNotificationListener`, `VoiceAgentForegroundService`, `SettingsScreen`, and `MainActivity`.

## [1.3.2] — 2026-12-19
- Finishing touches and UI/pipeline polish.

## [1.3.1] — 2026-12-19
- Tarmac Dark `README.md` and cropped app-only screenshot gallery.

## [1.3.0] — 2026-12-18
- 3-step first-run `OnboardingScreen`, translucent multi-size glass widgets (`Compact Pill`, `4×1 Wide`, `2×2 Card`), and subtle non-bouncy Material 3 Expressive animations.
