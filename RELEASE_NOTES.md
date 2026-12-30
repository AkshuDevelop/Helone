## Helone v1.6.0 — Simplicity, Live Transcript & TinyASR Accuracy

> **Want all legacy manual settings & the Record tab?**
> We're moving toward simplicity. Download **[Helone v1.5.0](https://github.com/AkshuDevelop/Helone/releases/tag/v1.5.0)** if you prefer manual threshold sliders, Advanced & Diagnostics, and the Record tab.

### Highlights
- **TinyASR Accuracy Fix (Now Truly Live):** Wired `TinyAsrEngine` directly into `SherpaSttEngine` (live rides previously fell back to bundled Whisper), added `-3 dBFS` peak normalization (capped 8× gain), 250 ms silence padding, and `"Hey Helone"` / `"Hey Rider"` context biasing.
- **Much Smaller APK (`127 MB`, down from `281 MB`):** Only **TinyASR English** (~36 MB) is bundled inside the APK. Both optional engines are downloadable, deletable, and reinstallable inside **Settings → ASR Speech Models** (every model `≤ 200 MB`):
  1. **TinyASR English** (~36 MB, **bundled default**)
  2. **Parakeet TDT-CTC 110M** (~131 MB, downloadable)
  3. **Whisper Base EN** (~160 MB, downloadable)
- **Dual Wake Phrases:** Active support for both **`"Hey Helone"`** and **`"Hey Rider"`**.
- **Real-Time Live Transcript:** Live transcript bar right under the Ride waveform shows `"Listening…"` while capturing and updates as you speak.
- **Noise Suppression + Info Box:** Pure-Kotlin 150 Hz Butterworth HPF + adaptive noise-floor gate + AGC + soft limiter, with a clear info box explaining when to enable/disable it.
- **Cleaner 2-Tab UI:** Kept only **Ride** and **Settings**. Removed the **Record** tab, **Advanced & Diagnostics**, the **Auto Control** toggle, and manual threshold sliders.
- **Earbud Triple-Tap Setup:** Added a skippable onboarding step and a **Settings** row opening Android's **Default Digital Assistant** settings with HeyMelody/OnePlus Buds instructions.

### Install
Download **`Helone-release.apk`** below (`127 MB`, signed, Android 12+, `arm64-v8a`).
