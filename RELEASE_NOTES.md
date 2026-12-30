## Helone v1.5.0 — TinyASR & Tarmac UI

### Highlights
- **New Default Engine — Telegram TinyASR English (~32 MiB INT4 Rust+NEON):** Zero-dependency Rust speech engine cross-compiled for `arm64-v8a` with ARM NEON/dotprod, 16 kHz mono float32 PCM, 250 ms leading/trailing silence padding, 4-thread Snapdragon 888 big-core pinning, `beam = 4`, and built-in **context-phrase biasing** (`BitChord`, `Mochy`, `Mochi`, `Google Maps`, contacts, saved places).
- **Pruned 3-Model Lineup:** Removed **Parakeet TDT (640 MB)**, bundled Parakeet assets (`128 MB`), **Moonshine v2 Small**, and **SenseVoice-Small**. Kept only:
  1. **TinyASR English** (Default — ~32 MiB INT4)
  2. **Zipformer Indian-EN** (~68 MB int8, native `hotwords.txt`)
  3. **Whisper Small EN** (~240 MB int8, heavy highway wind 80–100 km/h)
- **Tarmac & Brass UI + Context-Adaptive Auto-SCO:** System/AMOLED/Light themes, 5 accent swatches, live waveform, machined faders, and automatic A2DP/SCO switching based on music playback, GPS speed, and incoming ODialer calls.
- **Signed Release Build:** Added ProGuard/R8 `-keep` rules for JNI (`TinyAsrEngine`, Sherpa-ONNX, RNNoise, Silero VAD) and local release signing.

### Install
Download **`Helone-release.apk`** below and install on Android 12+ (API 31–35, `arm64-v8a`).
*(If upgrading from an older debug APK, uninstall the debug build once before installing the signed release APK.)*
