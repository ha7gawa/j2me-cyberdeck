#!/usr/bin/env python3
"""
Офлайн-распознавание речи (русский + английский) на Raspberry Pi для голосовых промптов Antigravity.
Использует faster-whisper (int8, 4 потока CPU) + прямое чтение 16 кГц WAV через wave/numpy
(без PyAV — стабильно на любых версиях Python/av) — 0 сетевых запросов, 0 утечек.
Запуск: stt_whisper.py <audio_16k_mono.wav> [model=base] [lang=ru|auto]
"""
import os
import sys
import wave


def load_wav_16k(path):
    import numpy as np
    with wave.open(path, 'rb') as wf:
        raw = wf.readframes(wf.getnframes())
    return np.frombuffer(raw, dtype=np.int16).astype(np.float32) / 32768.0


def main():
    if len(sys.argv) < 2:
        sys.exit('usage: stt_whisper.py <wav_path> [model] [lang]')
    wav_path = sys.argv[1]
    model_name = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] else os.environ.get('AGY_STT_MODEL', 'base')
    lang = sys.argv[3] if len(sys.argv) > 3 and sys.argv[3] else os.environ.get('AGY_STT_LANG', 'ru')
    if lang.lower() in ('auto', 'none', ''):
        lang = None

    audio = load_wav_16k(wav_path)
    from faster_whisper import WhisperModel
    model = WhisperModel(model_name, device='cpu', compute_type='int8', cpu_threads=4, local_files_only=False)
    segments, _info = model.transcribe(
        audio,
        language=lang,
        beam_size=1,
        vad_filter=True,
        condition_on_previous_text=False,
    )
    text = ' '.join(s.text.strip() for s in segments if s.text and s.text.strip()).strip()
    sys.stdout.write(text)


if __name__ == '__main__':
    main()
