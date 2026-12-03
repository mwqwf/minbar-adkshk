#!/usr/bin/env python3
"""تفريغ مجموعة دروس بنموذج Whisper المفتوح (مجانيّ) وطباعة النصّ بين علامتين في السجلّ.

الاستعمال: run.py <jobs.json> <رقم المجموعة>
كلّ درس: تنزيل الصوت ← تحويل إلى 16kHz أحاديّ ← تفريغ بمقاطع زمنيّة ← سطر `@@T <id> <json>`.
"""
import json, os, subprocess, sys, time

jobs = json.load(open(sys.argv[1], encoding="utf-8"))
group = jobs[int(sys.argv[2])]
from faster_whisper import WhisperModel

MODEL = os.environ.get("WHISPER_MODEL", "deepdml/faster-whisper-large-v3-turbo-ct2")
model = WhisperModel(MODEL, device="cpu", compute_type="int8", cpu_threads=4)
os.makedirs("work", exist_ok=True)
for item in group:
    lid, url = item["id"], item["url"]
    src, wav = f"work/{lid}.src", f"work/{lid}.wav"
    t0 = time.time()
    subprocess.run(["curl", "-fsSL", "--retry", "4", "-o", src, url], check=True)
    subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-i", src, "-ar", "16000", "-ac", "1", wav], check=True)
    segs, info = model.transcribe(
        wav, language="ar", beam_size=5, vad_filter=True,
        condition_on_previous_text=False, temperature=0.0,
    )
    out = [{"s": round(s.start, 1), "e": round(s.end, 1), "t": s.text.strip()} for s in segs]
    print("@@T", lid, json.dumps({"dur": round(info.duration, 1), "segs": out}, ensure_ascii=False), flush=True)
    print(f"## {lid}: {info.duration:.0f}s صوت في {time.time()-t0:.0f}s", flush=True)
    os.remove(src); os.remove(wav)
