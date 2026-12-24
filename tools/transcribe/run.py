#!/usr/bin/env python3
"""تفريغ مجموعة دروس بنموذج Whisper المفتوح (مجانيّ) وطباعة النصّ بين علامتين في السجلّ.

الاستعمال: run.py <jobs.json> <رقم المجموعة>
كلّ درس: تنزيل الصوت ← تفريغ بمقاطع زمنيّة ← سطر `@@T <id> <json>`.
"""
import json, os, subprocess, sys, time
import numpy as np

jobs = json.load(open(sys.argv[1], encoding="utf-8"))
group = jobs[int(sys.argv[2])]
os.makedirs("work", exist_ok=True)
def pcm(url, name):
    subprocess.run(["curl", "-fsSL", "--retry", "4", "-o", name, url], check=True)
    raw = subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-i", name, "-f", "f32le", "-ac", "1", "-ar", "8000", "-"],
                         check=True, stdout=subprocess.PIPE).stdout
    os.remove(name)
    return np.frombuffer(raw, dtype=np.float32)
if all("cmp" in it for it in group):
    # مقارنة صوتيّة بين تسجيلين: غلاف الطاقة كل ٠٫١ ث، وأفضل ارتباط عبر إزاحة ±٥ ث (لا نموذج ولا نصّ)
    import hashlib
    for it in group:
        a, b = pcm(it["cmp"][0], "work/a"), pcm(it["cmp"][1], "work/b")
        env = lambda x: np.sqrt(np.add.reduceat(x * x, np.arange(0, len(x), 800)) / 800)
        ea, eb = env(a), env(b)
        n = min(len(ea), len(eb)); best = (-1.0, 0)
        for lag in range(-50, 51):
            x = ea[max(0, lag):n + min(0, lag)]; y = eb[max(0, -lag):n - max(0, lag)]
            m = min(len(x), len(y))
            if m > 100: best = max(best, (float(np.corrcoef(x[:m], y[:m])[0, 1]), lag))
        same = hashlib.md5(a.tobytes()).hexdigest() == hashlib.md5(b.tobytes()).hexdigest()
        print("@@C", it["id"], json.dumps({"da": round(len(a) / 8000, 2), "db": round(len(b) / 8000, 2), "pcm_equal": same,
              "corr": round(best[0], 4), "lag_s": best[1] / 10}), flush=True)
    sys.exit(0)
from faster_whisper import WhisperModel

MODEL = os.environ.get("WHISPER_MODEL", "deepdml/faster-whisper-large-v3-turbo-ct2")
model = WhisperModel(MODEL, device="cpu", compute_type="int8", cpu_threads=4)
for item in group:
    lid, url = item["id"], item["url"]
    src = f"work/{lid}.src"
    t0 = time.time()
    subprocess.run(["curl", "-fsSL", "--retry", "4", "-o", src, url], check=True)
    raw = subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-i", src, "-f", "f32le", "-ac", "1", "-ar", "16000", "-"],
                         check=True, stdout=subprocess.PIPE).stdout
    audio = np.frombuffer(raw, dtype=np.float32)
    off = 0.0
    if item.get("head"):
        audio = audio[: int(item["head"] * 16000)]  # مطلع الدرس وحده: الشيخ ينشد فيه البيت الأول
    if item.get("tail"):
        off = max(0.0, len(audio) / 16000 - item["tail"])  # خاتمة الدرس وحدها: آخر بيت يُقرأ فيه
        audio = audio[int(off * 16000):]
    segs, info = model.transcribe(
        audio, language="ar", beam_size=5, vad_filter=item.get("vad", True),  # الإنشاد قد يُسقطه مرشّح الصمت
        initial_prompt=item.get("prompt"),  # تلقين النموذج نصّ المتن ليلتقط الأبيات المنشدة بدقّة
        condition_on_previous_text=False, temperature=(0.0, 0.2, 0.4),
        compression_ratio_threshold=2.0, no_repeat_ngram_size=5, repetition_penalty=1.1,
    )
    out = [{"s": round(s.start + off, 1), "e": round(s.end + off, 1), "t": s.text.strip()} for s in segs]
    print("@@T", lid, json.dumps({"dur": round(info.duration, 1), "segs": out}, ensure_ascii=False), flush=True)
    print(f"## {lid}: {info.duration:.0f}s صوت في {time.time()-t0:.0f}s", flush=True)
    os.remove(src)
