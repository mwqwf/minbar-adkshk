#!/usr/bin/env python3
"""رصد أبيات المتن في صوت الدرس بالمحاذاة القسرية (نموذج MMS_FA المفتوح) بدل التفريغ الحرّ.

الاستعمال: spot.py <jobs.json> <رقم المجموعة>
كلّ درس فيه `verses` (أشطر المتن المرشّحة): يُحسب لكلّ شطر أفضل موضع في الصوت
بمسار CTC حرّ البداية والنهاية، ويُطبع `@@F <id> <json>` بقائمة [رقم الشطر، الثانية، متوسّط الاحتمال].
"""
import json, subprocess, sys, os, re
import numpy as np, torch, torchaudio

M = {'ا':'a','أ':'a','إ':'i','آ':'a','ى':'a','ب':'b','ت':'t','ث':'th','ج':'j','ح':'h','خ':'kh','د':'d','ذ':'dh','ر':'r','ز':'z',
     'س':'s','ش':'sh','ص':'s','ض':'d','ط':'t','ظ':'z','ع':"'",'غ':'gh','ف':'f','ق':'q','ك':'k','ل':'l','م':'m','ن':'n','ه':'h',
     'ة':'h','و':'w','ي':'y','ء':"'",'ؤ':"'",'ئ':"'",'َ':'a','ِ':'i','ُ':'u',' ':' '}
bundle = torchaudio.pipelines.MMS_FA
model = bundle.get_model(with_star=False).eval()
D = bundle.get_dict(star=None)

def toks(s):
    r = ''.join(M.get(c, '') for c in s)
    return [D[c] for c in re.sub(r'\s+', '', r) if c in D]

def spot(lp, tk):
    """أفضل مسار CTC لرموز tk في أيّ مقطع من lp (T×C سجلّ احتمالات)، بداية ونهاية حرّتان."""
    ext = [0]
    for t in tk: ext += [t, 0]
    S = len(ext); ext = np.array(ext)
    NEG = -1e9
    prev = np.full(S, NEG); st = np.zeros(S, int)
    best, bt, bs = NEG, 0, 0
    skip = np.zeros(S, bool)
    skip[2:] = (ext[2:] != 0) & (ext[2:] != ext[:-2])
    for t in range(lp.shape[0]):
        e = lp[t, ext]
        a = prev.copy(); sa = st.copy()
        b = np.r_[NEG, prev[:-1]]; sb = np.r_[0, st[:-1]]
        c = np.r_[NEG, NEG, prev[:-2]]; sc = np.r_[0, 0, st[:-2]]; c[~skip] = NEG
        m = np.maximum(a, np.maximum(b, c))
        s = np.where(m == a, sa, np.where(m == b, sb, sc))
        # بداية حرّة: الدخول من أيّ إطار إلى الرمز الأوّل أو الفراغ الأوّل
        if 0 > m[0]: m[0], s[0] = 0, t
        if 0 > m[1]: m[1], s[1] = 0, t
        cur = m + e
        for k in (S - 1, S - 2):
            sc_ = cur[k] / max(1, (t - s[k] + 1))
            if t - s[k] >= len(tk) and cur[k] / len(tk) > best:
                best, bt, bs = cur[k] / len(tk), t, s[k]
        prev, st = cur, s
    return best, bs, bt

jobs = json.load(open(sys.argv[1], encoding='utf-8'))[int(sys.argv[2])]
for it in jobs:
    raw = subprocess.run(['sh', '-c', f"curl -fsSL --retry 4 '{it['url']}' | ffmpeg -nostdin -loglevel error -i - -f f32le -ac 1 -ar 16000 -"],
                         check=True, stdout=subprocess.PIPE).stdout
    wav = torch.from_numpy(np.frombuffer(raw, dtype=np.float32).copy())[None]
    lps = []
    with torch.inference_mode():
        for i in range(0, wav.shape[1], 16000 * 30):
            em, _ = model(wav[:, i:i + 16000 * 30])
            lps.append(torch.log_softmax(em[0], -1).numpy())
    lp = np.concatenate(lps)
    fps = lp.shape[0] / (wav.shape[1] / 16000)
    res = []
    for k, v in enumerate(it['verses']):
        tk = toks(v)
        if len(tk) < 6: continue
        sc, a, b = spot(lp, tk)
        res.append([k, round(a / fps, 1), round(float(sc), 3)])
    print('@@F', it['id'], json.dumps(res), flush=True)
