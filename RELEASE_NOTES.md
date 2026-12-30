## Helone v1.6.1 — Hey Rider Wake Word Fix

### Fixed
- **Fixed `"Hey Rider"` Wake Word (0/4 → 3/4, 0/20 false positives on your calibration WAVs):**
  - Diagnosed actual ASR transcripts of your voice saying `"Hey Rider"` (`"Here I know"`, `"Here Iid do"`, `"Here I do"`).
  - Updated `app/src/main/assets/models/kws/keywords.txt` with voice-matched `HEY_RIDER` and `HEY_HELONE` BPE tokens (all validated against `tokens.txt`).
  - Tuned `SherpaKwsEngine.kt` (`KEYWORDS_SCORE = 3.0f`, `KEYWORDS_THRESHOLD = 0.005f`, `NUM_TRAILING_BLANKS = 1`).
  - Verified on `calibration_data/` WAVs: **`helm/hey_rider_normal.wav`**, **`room/hey_rider_casual.wav`**, and **`room/hey_rider_normal.wav`** all trigger `HEY_RIDER` with **0/20 false positives**.

> Prefer all legacy manual settings & the Record tab? Download **[Helone v1.5.0](https://github.com/AkshuDevelop/Helone/releases/tag/v1.5.0)**.

### Install
Download **`Helone-release.apk`** below (`127 MB`, signed, Android 12+, `arm64-v8a`).
