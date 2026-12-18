#!/usr/bin/env python3
"""
Interactive voice calibration & acoustic pattern analyzer for Helone.
Records 16 kHz mono WAVs from OnePlus Nord Buds 3 (PipeWire/PulseAudio bluez_input),
analyzes spectral/RMS profile, and tests Sherpa-ONNX KWS + Whisper base.en directly.
"""

import argparse
import datetime
import json
import math
import os
import subprocess
import sys
import time
import wave
from pathlib import Path

import numpy as np
import sherpa_onnx

ROOT_DIR = Path(__file__).resolve().parent.parent
KWS_DIR = ROOT_DIR / "app/src/main/assets/models/kws"
STT_DIR = ROOT_DIR / "app/src/main/assets/models/stt"
CAL_ROOT = ROOT_DIR / "calibration_data"

PROMPTS = [
    ("hey_helone_normal", "Say: 'Hey Helone' (normal voice)", "kws"),
    ("hey_helone_casual", "Say: 'Hey Helone' (fast / casual tone)", "kws"),
    ("hey_rider_normal", "Say: 'Hey Rider' (normal voice)", "kws"),
    ("hey_rider_casual", "Say: 'Hey Rider' (fast / casual tone)", "kws"),
    ("open_mochy", "Say: 'Open Mochy'", "stt"),
    ("open_bitchord", "Say: 'Open BitChord'", "stt"),
    ("open_maps", "Say: 'Open Maps'", "stt"),
    ("open_instagram_for_me", "Say: 'Open Instagram for me'", "stt"),
    ("switch_to_whatsapp", "Say: 'Switch to WhatsApp'", "stt"),
    ("change_song", "Say: 'Change song'", "stt"),
    ("rewind_10s", "Say: 'Rewind 10 seconds'", "stt"),
    ("play_hindi_song", "Say: 'Play some Hindi song'", "stt"),
    ("call_gunjan", "Say: 'Call Gunjan'", "stt"),
    ("call_vrinda", "Say: 'Call Vrinda'", "stt"),
]


def detect_bluez_source() -> str | None:
    try:
        out = subprocess.check_output(["pactl", "list", "sources", "short"], text=True)
        for line in out.splitlines():
            parts = line.split("\t")
            if len(parts) >= 2 and "bluez_input" in parts[1]:
                return parts[1].strip()
    except Exception:
        pass
    return None


def record_wav(source: str | None, out_path: Path, duration_sec: float = 3.5) -> None:
    cmd = [
        "parecord",
        "--rate=16000",
        "--channels=1",
        "--format=s16le",
        "--file-format=wav",
    ]
    if source:
        cmd.append(f"--device={source}")
    cmd.append(str(out_path))

    proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        time.sleep(duration_sec)
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=2)
        except subprocess.TimeoutExpired:
            proc.kill()


def load_wav_floats(wav_path: Path) -> np.ndarray:
    with wave.open(str(wav_path), "rb") as wf:
        frames = wf.readframes(wf.getnframes())
    pcm = np.frombuffer(frames, dtype=np.int16).astype(np.float32) / 32768.0
    return pcm


def butterworth_hpf_120hz(samples: np.ndarray, sample_rate: int = 16000) -> np.ndarray:
    if len(samples) == 0:
        return samples
    omega = 2.0 * math.pi * 120.0 / sample_rate
    cos_w = math.cos(omega)
    alpha = math.sin(omega) / (2.0 * 0.70710678)
    a0 = 1.0 + alpha
    b0 = (1.0 + cos_w) / 2.0 / a0
    b1 = -(1.0 + cos_w) / a0
    b2 = b0
    a1 = -2.0 * cos_w / a0
    a2 = (1.0 - alpha) / a0

    out = np.empty_like(samples)
    x1 = x2 = y1 = y2 = 0.0
    for i, x0 in enumerate(samples):
        y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2, x1 = x1, float(x0)
        y2, y1 = y1, y0
        out[i] = max(-1.0, min(1.0, y0))
    return out


def audio_metrics(samples: np.ndarray, sample_rate: int = 16000) -> dict:
    if len(samples) == 0:
        return {"rms": 0.0, "peak": 0.0, "low_band_ratio": 0.0, "speech_band_ratio": 0.0}
    rms = float(np.sqrt(np.mean(samples ** 2)))
    peak = float(np.max(np.abs(samples)))
    fft_mag = np.abs(np.fft.rfft(samples)) ** 2
    freqs = np.fft.rfftfreq(len(samples), d=1.0 / sample_rate)
    total_energy = float(np.sum(fft_mag)) + 1e-12
    low_energy = float(np.sum(fft_mag[freqs < 120.0]))
    speech_energy = float(np.sum(fft_mag[(freqs >= 300.0) & (freqs <= 3400.0)]))
    return {
        "rms": round(rms, 5),
        "peak": round(peak, 5),
        "low_band_ratio": round(low_energy / total_energy, 4),
        "speech_band_ratio": round(speech_energy / total_energy, 4),
    }


def build_kws(threshold: float, score: float) -> sherpa_onnx.KeywordSpotter:
    enc = sorted(KWS_DIR.glob("encoder*.int8.onnx"))[0]
    dec = sorted(KWS_DIR.glob("decoder*.onnx"))[0]
    joiner = sorted(KWS_DIR.glob("joiner*.int8.onnx"))[0]
    return sherpa_onnx.KeywordSpotter(
        tokens=str(KWS_DIR / "tokens.txt"),
        encoder=str(enc),
        decoder=str(dec),
        joiner=str(joiner),
        num_threads=2,
        keywords_file=str(KWS_DIR / "keywords.txt"),
        keywords_score=score,
        keywords_threshold=threshold,
        num_trailing_blanks=2,
        max_active_paths=8,
    )


def build_whisper() -> sherpa_onnx.OfflineRecognizer:
    return sherpa_onnx.OfflineRecognizer.from_whisper(
        encoder=str(STT_DIR / "encoder.int8.onnx"),
        decoder=str(STT_DIR / "decoder.int8.onnx"),
        tokens=str(STT_DIR / "tokens.txt"),
        language="en",
        task="transcribe",
        num_threads=4,
        tail_paddings=800,
    )


def test_kws_on_samples(kws: sherpa_onnx.KeywordSpotter, samples: np.ndarray) -> str:
    stream = kws.create_stream()
    stream.accept_waveform(16000, samples)
    tail_paddings = np.zeros(int(0.4 * 16000), dtype=np.float32)
    stream.accept_waveform(16000, tail_paddings)
    stream.input_finished()
    detected = []
    while kws.is_ready(stream):
        kws.decode_stream(stream)
        res = kws.get_result(stream)
        if res:
            detected.append(res)
            kws.reset_stream(stream)
    return ", ".join(detected)


def test_whisper_on_samples(rec: sherpa_onnx.OfflineRecognizer, samples: np.ndarray) -> str:
    stream = rec.create_stream()
    stream.accept_waveform(16000, samples)
    rec.decode_stream(stream)
    return stream.result.text.strip()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", default="room", choices=["room", "helmet"])
    parser.add_argument("--source", default=None, help="PulseAudio/PipeWire source name")
    parser.add_argument("--duration", type=float, default=3.5, help="Recording seconds per prompt")
    args = parser.parse_args()

    source = args.source or detect_bluez_source()
    print(f"\n=== Helone Voice Calibration ({args.mode.upper()}) ===")
    print(f"Audio source: {source or 'system default mic'}")

    stamp = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
    session_dir = CAL_ROOT / f"{args.mode}_{stamp}"
    session_dir.mkdir(parents=True, exist_ok=True)

    print("Loading Sherpa-ONNX KWS & Whisper base.en models...")
    kws_strict = build_kws(threshold=0.01, score=2.0)
    kws_sensitive = build_kws(threshold=0.001, score=2.5)
    whisper = build_whisper()

    results = []
    for key, prompt_text, kind in PROMPTS:
        ans = input(f"\n[{key}] {prompt_text}\nPress ENTER to record ({args.duration}s), 's' to skip, 'q' to finish: ").strip().lower()
        if ans == "q":
            break
        if ans == "s":
            continue

        print("  Recording NOW...")
        wav_path = session_dir / f"{key}.wav"
        record_wav(source, wav_path, duration_sec=args.duration)
        print("  Analyzing...")

        raw = load_wav_floats(wav_path)
        hpf = butterworth_hpf_120hz(raw, 16000)
        metrics_raw = audio_metrics(raw)
        metrics_hpf = audio_metrics(hpf)

        kws_raw_01 = test_kws_on_samples(kws_strict, raw)
        kws_hpf_01 = test_kws_on_samples(kws_strict, hpf)
        kws_hpf_001 = test_kws_on_samples(kws_sensitive, hpf)

        whisper_raw = test_whisper_on_samples(whisper, raw)
        whisper_hpf = test_whisper_on_samples(whisper, hpf)

        entry = {
            "key": key,
            "prompt": prompt_text,
            "kind": kind,
            "wav": str(wav_path),
            "metrics_raw": metrics_raw,
            "metrics_hpf": metrics_hpf,
            "kws_raw_thresh_0.01": kws_raw_01,
            "kws_hpf_thresh_0.01": kws_hpf_01,
            "kws_hpf_thresh_0.001": kws_hpf_001,
            "whisper_raw": whisper_raw,
            "whisper_hpf": whisper_hpf,
        }
        results.append(entry)

        print(f"  RMS={metrics_raw['rms']:.4f} Peak={metrics_raw['peak']:.3f} Low(<120Hz)={metrics_raw['low_band_ratio']*100:.1f}%")
        if kind == "kws":
            print(f"  KWS(raw@0.01)='{kws_raw_01}' | KWS(hpf@0.01)='{kws_hpf_01}' | KWS(hpf@0.001)='{kws_hpf_001}'")
        print(f"  Whisper(raw)='{whisper_raw}' | Whisper(hpf)='{whisper_hpf}'")

    analysis_path = session_dir / "analysis.json"
    with open(analysis_path, "w", encoding="utf-8") as f:
        json.dump(
            {
                "mode": args.mode,
                "source": source,
                "timestamp": stamp,
                "results": results,
            },
            f,
            indent=2,
        )
    print(f"\nSaved {len(results)} recordings and analysis to: {analysis_path}")


if __name__ == "__main__":
    main()
