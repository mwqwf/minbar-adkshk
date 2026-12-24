#!/usr/bin/env python3
"""مطابقة مقاطع التفريغ بالمتن: لكلّ درس يُستخرج أوّل موضع وآخر موضع من المتن قرأهما الشيخ.
الاستعمال: align.py <ملف_المتن> <ملف_السجل أو أكثر> ... بترتيب الدروس
يُخرج JSON: لكلّ درس (معرّفه) نطاق الحروف في المتن المطبَّع وتفصيل المطابقات."""
import json, re, sys
from rapidfuzz import fuzz

DIAC = re.compile(r'[ؐ-ًؚ-ٰٟۖ-ۭـ]')
def norm(s):
    s = DIAC.sub('', s)
    s = re.sub('[أإآٱ]', 'ا', s).replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
    return re.sub(r'[^ء-ي ]', ' ', s)

def load_matn(path):
    """يُرجع: قائمة الوحدات (أسطر) الأصلية، والنصّ المطبَّع الكامل، وخريطة بداية كلّ وحدة."""
    units = []
    for l in open(path, encoding='utf-8'):
        l = l.rstrip('\n')
        if not l.strip() or l.startswith('#') and not l.startswith('##'):
            continue
        units.append(l)
    full, starts = '', []
    for u in units:
        starts.append(len(full)); full += re.sub(r'\s+', ' ', norm(u)).strip() + ' '
    return units, full, starts

def unit_of(pos, starts):
    import bisect
    return max(0, bisect.bisect_right(starts, pos) - 1)

def parse_log(path):
    out = {}
    for l in open(path, encoding='utf-8', errors='replace'):
        if l.startswith('@@T '):
            _, lid, js = l.split(' ', 2); out[lid] = json.loads(js)
    return out

def align_lesson(segs, full, minlen=14, minscore=78):
    hits = []
    for s in segs:
        t = re.sub(r'\s+', ' ', norm(s['t'])).strip()
        if len(t) < minlen: continue
        r = fuzz.partial_ratio_alignment(t, full)
        if r.score >= minscore:
            hits.append({'s': s['s'], 'score': round(r.score, 1), 'a': r.dest_start, 'b': r.dest_end, 't': s['t']})
    # أطول متتالية متزايدة بالموضع (لإسقاط المطابقات الشاذّة)
    n = len(hits)
    if not n: return [], hits
    best, prev = [1] * n, [-1] * n
    for i in range(n):
        for j in range(i):
            if hits[j]['a'] <= hits[i]['a'] + 20 and best[j] + 1 > best[i]:
                best[i], prev[i] = best[j] + 1, j
    k = max(range(n), key=lambda i: best[i]); seq = []
    while k != -1: seq.append(k); k = prev[k]
    return [hits[i] for i in reversed(seq)], hits

if __name__ == '__main__':
    units, full, starts = load_matn(sys.argv[1])
    logs = {}
    for p in sys.argv[2:]: logs.update(parse_log(p))
    for lid, d in logs.items():
        seq, hits = align_lesson(d['segs'], full)
        if seq:
            print(lid, 'مطابقات', len(seq), '/', len(hits), 'من', len(d['segs']), '| الوحدات', unit_of(seq[0]['a'], starts), '→', unit_of(seq[-1]['b'], starts))
        else:
            print(lid, 'لا مطابقات', len(d['segs']))
