"""يجلب صفحات كتابٍ مرقّمة ويطبع نصّها المجرّد سطراً بسطر في السجلّ: @@P <الكتاب> <الصفحة> <json>."""
import html, json, re, sys, time, urllib.request

def get(url):
    for i in range(3):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=40) as r:
                raw = r.read()
                cs = r.headers.get_content_charset()
            if not cs:
                m = re.search(rb'charset=["\']?([\w-]+)', raw[:3000])
                cs = m.group(1).decode() if m else "utf-8"
            return raw.decode(cs, "replace")
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
        except Exception:
            pass
        time.sleep(3 * (i + 1))
    return ""

def text(h):
    h = re.sub(r"(?is)<(script|style|head)[^>]*>.*?</\1>", " ", h)
    h = re.sub(r"(?i)<br\s*/?>|</p>|</div>|</h\d>|</tr>|</li>", "\n", h)
    t = html.unescape(re.sub(r"<[^>]+>", " ", h))
    return "\n".join(l.strip() for l in t.splitlines() if l.strip())

for job in json.load(open(sys.argv[1])):
    miss = 0
    for n in range(job.get("from", 1), job["to"] + 1):
        h = get(job["url"].format(n=n))
        if h is None:
            miss += 1
            if miss >= 3:
                break
            continue
        miss = 0
        print("@@P", job["name"], n, json.dumps(text(h), ensure_ascii=False), flush=True)
        time.sleep(job.get("sleep", 0.5))
