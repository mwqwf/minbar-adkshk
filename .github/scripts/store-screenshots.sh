#!/usr/bin/env bash
# لقطات صفحة المتجر من التطبيق العام فقط. ⛔ لا يفتح لوحة الإشراف ولا أي شاشة دخول/رمز.
set -euo pipefail

OUT="${STORE_SHOT_DIR:-store-screenshots}"
mkdir -p "$OUT"
APK=app/build/outputs/apk/debug/app-debug.apk
adb install -r "$APK"

PKG=$(adb shell pm list packages | tr -d '\r' | grep -oE 'com\.ali\.menbaradkshk[A-Za-z0-9._]*' | head -1)
[ -n "$PKG" ] || { echo '⛔ لم تُثبَّت الحزمة'; exit 1; }
echo "الحزمة: $PKG"
# حارس: لا نلتقط إن لم تكن حزمة التطبيق العام
case "$PKG" in
  com.ali.menbaradkshk|com.ali.menbaradkshk.dev) ;;
  *) echo "⛔ حزمة غير متوقعة: $PKG"; exit 1 ;;
esac

adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
adb shell settings put global window_animation_scale 0 || true
adb shell settings put global transition_animation_scale 0 || true
adb shell settings put global animator_duration_scale 0 || true
adb shell settings put system accelerometer_rotation 0 || true
adb shell svc power stayon true || true

# تفضيلات تخفي الترحيب وتذكير مصحفك، وتثبّت الوضع الفاتح أولاً
adb shell am start -n "$PKG/com.ali.menbaradkshk.MainActivity" >/dev/null
sleep 8
adb shell am force-stop "$PKG" || true
sleep 1

write_prefs() {
  local theme="$1"
  local tmp=/data/local/tmp
  printf "%s\n" "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" \
    "<map>" \
    "    <boolean name=\"onboarding_done\" value=\"true\" />" \
    "    <string name=\"theme_mode\">${theme}</string>" \
    "</map>" > /tmp/minbar_native_preferences.xml
  printf "%s\n" "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>" \
    "<map>" \
    "    <boolean name=\"clicked\" value=\"true\" />" \
    "</map>" > /tmp/mushafak_promo.xml
  adb push /tmp/minbar_native_preferences.xml $tmp/minbar_native_preferences.xml >/dev/null
  adb push /tmp/mushafak_promo.xml $tmp/mushafak_promo.xml >/dev/null
  adb shell "run-as $PKG mkdir -p /data/data/$PKG/shared_prefs" || true
  adb shell "run-as $PKG cp $tmp/minbar_native_preferences.xml /data/data/$PKG/shared_prefs/minbar_native_preferences.xml" || true
  adb shell "run-as $PKG cp $tmp/mushafak_promo.xml /data/data/$PKG/shared_prefs/mushafak_promo.xml" || true
}

write_prefs light

# أدوات النقر واللقطات
PY=/tmp/store_shot_tools.py
cat > "$PY" << 'PY'
#!/usr/bin/env python3
import re, sys, time, subprocess, os
from pathlib import Path
import xml.etree.ElementTree as E
from PIL import Image

OUT = Path(os.environ.get("STORE_SHOT_DIR", "store-screenshots"))
OUT.mkdir(parents=True, exist_ok=True)

FORBIDDEN = (
    "لوحة", "الإشراف", "المشرف", "رمز الربط", "رمز الدخول",
    "تسجيل الدخول", "حساب Google", "Google", "تبديل الجلسة",
)

def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, capture_output=True)

def dump():
    adb("shell", "uiautomator", "dump", "/data/local/tmp/u.xml")
    adb("pull", "/data/local/tmp/u.xml", "/tmp/u.xml")
    return E.parse("/tmp/u.xml").getroot()

def nodes():
    try:
        root = dump()
    except Exception as e:
        print("dump failed", e)
        return []
    items = []
    for n in root.iter("node"):
        b = n.get("bounds") or ""
        m = re.findall(r"\d+", b)
        if len(m) != 4:
            continue
        x1, y1, x2, y2 = map(int, m)
        items.append({
            "text": (n.get("text") or "").strip(),
            "desc": (n.get("content-desc") or "").strip(),
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
            "y1": y1,
            "h": y2 - y1,
            "w": x2 - x1,
            "clickable": n.get("clickable") == "true",
            "selected": n.get("selected") == "true",
        })
    return items

def visible(text_or_desc, items=None):
    items = items if items is not None else nodes()
    for n in items:
        if text_or_desc in n["text"] or text_or_desc in n["desc"]:
            return n
    return None

def forbidden_hit(n):
    blob = n["text"] + " " + n["desc"]
    return any(f in blob for f in FORBIDDEN)

TAB_LABELS = ("الرئيسية", "المكتبة", "المصحف", "الأذكار")

def tap_label(label, require_clickable=False, tab_bar=False):
    items = nodes()
    # أزرار الشريط السفلي فقط: بطاقة «المكتبة» في الرئيسية ليست التبويب.
    if tab_bar or label in TAB_LABELS:
        tabs = [n for n in items if n["text"] == label and n["y1"] >= 1500]
        if tabs:
            n = tabs[0]
            adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))
            print(f"tapped tab {label!r} at {n['cx']},{n['cy']}")
            return True
        if tab_bar:
            print(f"NOT FOUND TAB: {label!r}")
            return False
    for n in items:
        if forbidden_hit(n):
            continue
        if label == n["text"] or label == n["desc"] or label in n["text"] or label in n["desc"]:
            if require_clickable and not n["clickable"]:
                pass
            adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))
            print(f"tapped {label!r} at {n['cx']},{n['cy']} text={n['text']!r} desc={n['desc']!r}")
            return True
    print(f"NOT FOUND: {label!r}")
    return False

def dismiss_overlays():
    items = nodes()
    for label in ("لاحقاً", "تخطَّ", "لا", "حسناً", "حسنًا", "إغلاق", "لاحقا"):
        for n in items:
            if n["text"] == label or n["desc"] == label:
                if forbidden_hit(n):
                    continue
                adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))
                print("dismissed", label)
                time.sleep(0.8)
                return True
    return False

def wait_label(label, seconds=25):
    t0 = time.time()
    while time.time() - t0 < seconds:
        if visible(label):
            return True
        time.sleep(1.2)
    return False

def crop_play(im: Image.Image) -> Image.Image:
    rgb = im.convert("RGB")
    w, h = rgb.size
    # 9:16 preferred; max side <= 2 * min side
    if h >= w:
        target_h = min(h, 2 * w)
        # exact 9:16 if possible
        ideal = int(round(w * 16 / 9))
        if ideal <= h and ideal <= 3840 and w >= 320:
            target_h = ideal
        if target_h < h:
            # keep the top (app bars / content), drop extra bottom/cutout slack if any
            # if phone is taller, crop equally from bottom mostly (status bar stays)
            top = 0
            rgb = rgb.crop((0, top, w, top + target_h))
    else:
        target_w = min(w, 2 * h)
        ideal = int(round(h * 16 / 9))
        if ideal <= w:
            target_w = ideal
        if target_w < w:
            left = (w - target_w) // 2
            rgb = rgb.crop((left, 0, left + target_w, h))
    w, h = rgb.size
    if min(w, h) < 320 or max(w, h) > 3840 or max(w, h) > 2 * min(w, h):
        raise SystemExit(f"invalid size {w}x{h}")
    return rgb

def unique_colors(im, step=8):
    w, h = im.size
    s = set()
    px = im.load()
    for y in range(0, h, step):
        for x in range(0, w, step):
            s.add(px[x, y])
            if len(s) > 30:
                return len(s)
    return len(s)

def screenshot(name):
    raw = Path("/tmp") / f"{name}.raw.png"
    subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, stdout=open(raw, "wb"))
    im = Image.open(raw)
    rgb = crop_play(im)
    n = unique_colors(rgb)
    if n < 8:
        print(f"WARN {name}: nearly blank unique={n}")
        return False
    dest = OUT / f"{name}.png"
    rgb.save(dest, "PNG", optimize=True)
    print(f"wrote {dest} {rgb.size[0]}x{rgb.size[1]} unique~{n} bytes={dest.stat().st_size}")
    return True

def list_public_titles():
    """عناوين دروس قابلة للنقر في الشاشة الحالية، بلا دخول الإدارة."""
    items = nodes()
    titles = []
    skip_exact = {
        "الرئيسية", "المكتبة", "المصحف", "الأذكار", "الإعدادات",
        "البحث", "التنزيلات", "منبر ادكصهك", "مختارات المنبر ⭐",
        "مختارات المنبر", "الأكثر استماعاً هذا الأسبوع", "شارك درساً",
        "إذاعة منبر", "وضع القيادة", "حصادك",
    }
    for n in items:
        if forbidden_hit(n):
            continue
        t = n["text"]
        if not t or t in skip_exact:
            continue
        if len(t) < 4:
            continue
        if n["h"] < 40:
            continue
        # تجنّب شريط التنقّل السفلي
        if n["y1"] > 1700:
            continue
        titles.append(n)
    return titles

def cmd(argv):
    c = argv[1]
    if c == "tap":
        ok = tap_label(argv[2])
        sys.exit(0 if ok else 2)
    if c == "tap-tab":
        ok = tap_label(argv[2], tab_bar=True)
        sys.exit(0 if ok else 2)
    if c == "wait":
        ok = wait_label(argv[2], int(argv[3]) if len(argv) > 3 else 25)
        sys.exit(0 if ok else 2)
    if c == "dismiss":
        dismiss_overlays()
        sys.exit(0)
    if c == "shot":
        ok = screenshot(argv[2])
        sys.exit(0 if ok else 3)
    if c == "prepare-player":
        # انتظر النص وأزرار النسخ/المشاركة، ثم أوقف التشغيل كي لا يقفز الزمن.
        # عنوان القسم وحده لا يكفي: الدرس الفارغ يعرض «النص المشروح» فوق
        # «لا يوجد نص مشروح لهذا الدرس بعد.»
        if visible("لا يوجد نص مشروح"):
            print("empty annotated text placeholder")
            sys.exit(2)
        if not wait_label("النص المشروح", 20):
            print("no annotated text")
            sys.exit(2)
        if visible("لا يوجد نص مشروح"):
            print("empty annotated text placeholder")
            sys.exit(2)
        if not (wait_label("نسخ النص المشروح", 12) or wait_label("مشاركة النص المشروح", 4)):
            print("no copy/share actions")
            sys.exit(2)
        subprocess.run(["adb", "shell", "input", "keyevent", "127"], check=False)  # MEDIA_PAUSE
        time.sleep(0.8)
        sys.exit(0)
    if c == "open-annotated-player":
        # من الرئيسية: جرّب عدّة دروس ظاهرة (مع تمرير) حتى يظهر نص مشروح للنسخ/المشاركة.
        tap_label("الرئيسية", tab_bar=True)
        time.sleep(1.5)
        dismiss_overlays()
        tried = set()
        for round_i in range(4):
            titles = list_public_titles()
            titles.sort(key=lambda n: (-len(n["text"]), abs(n["cy"] - 900)))
            for n in titles:
                key = n["text"]
                if key in tried or len(key) < 6:
                    continue
                tried.add(key)
                print("try lesson", key, n["cx"], n["cy"])
                adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))
                time.sleep(5)
                dismiss_overlays()
                if visible("لا يوجد نص مشروح"):
                    print("no transcript, back")
                    adb("shell", "input", "keyevent", "4")
                    time.sleep(1.2)
                    continue
                if visible("نسخ النص المشروح") or visible("مشاركة النص المشروح"):
                    subprocess.run(["adb", "shell", "input", "keyevent", "127"], check=False)
                    time.sleep(0.8)
                    print("annotated player ready")
                    sys.exit(0)
                adb("shell", "input", "keyevent", "4")
                time.sleep(1.2)
            # اكشف بطاقات أسفل الشاشة
            adb("shell", "input", "swipe", "540", "1400", "540", "500", "300")
            time.sleep(1.2)
        print("no annotated lesson found")
        sys.exit(2)
    if c == "assert-public":
        items = nodes()
        hits = [n for n in items if forbidden_hit(n)]
        if hits:
            print("forbidden on screen:")
            for n in hits[:8]:
                print(n["text"] or n["desc"])
            sys.exit(2)
        sys.exit(0)
    if c == "dump-texts":
        for n in nodes():
            if n["text"] or n["desc"]:
                print(f"{n['text']!s:40} | {n['desc']} | ({n['cx']},{n['cy']})")
        sys.exit(0)
    if c == "tap-lesson":
        titles = list_public_titles()
        if not titles:
            print("no lesson titles")
            sys.exit(2)
        # فضّل عنواناً طويلاً في منتصف الشاشة (بطاقات المختارات أو صفوف القائمة)
        titles.sort(key=lambda n: (-len(n["text"]), -min(n["h"], 400), abs(n["cy"] - 900)))
        n = titles[0]
        print("lesson", n["text"], n["cx"], n["cy"])
        adb("shell", "input", "tap", str(n["cx"]), str(n["cy"]))
        sys.exit(0)
    if c == "open-lesson-list":
        # من تبويب المكتبة إلى قسم ففرع تظهر فيه صفوف دروس بعناوين كاملة.
        if not tap_label("المكتبة", tab_bar=True):
            print("no library tab")
            sys.exit(2)
        time.sleep(2)
        dismiss_overlays()
        cats = ("الفقه", "التزكية", "العقيدة", "الحديث", "التفسير", "السيرة", "اللغة", "الفتاوى")
        opened = False
        for cat in cats:
            if visible(cat):
                if tap_label(cat):
                    opened = True
                    print("opened category", cat)
                    break
        if not opened:
            print("no known category")
            sys.exit(2)
        time.sleep(2.5)
        dismiss_overlays()
        skip = set(TAB_LABELS) | {
            "الإعدادات", "البحث", "التنزيلات", "منبر ادكصهك",
            "تحميل القسم", "تحميل القسم كاملاً", "شهادة الإتمام",
            "أتممت السلسلة ✓",
        } | set(cats)
        # لا ننقر جرس المتابعة
        subs = []
        for n in nodes():
            if forbidden_hit(n):
                continue
            t = n["text"]
            if not t or t in skip:
                continue
            if "متابعة" in t or t.startswith("اضغط") or t.isdigit():
                continue
            if n["y1"] > 1700 or n["y1"] < 140:
                continue
            if n["h"] < 28 or len(t) < 3:
                continue
            if n["desc"] in ("متابعة القسم", "إلغاء متابعة القسم", "شهادة الإتمام"):
                continue
            subs.append(n)
        if not subs:
            print("no subcategories")
            sys.exit(2)
        subs.sort(key=lambda n: (-len(n["text"]), abs(n["cy"] - 800)))
        s = subs[0]
        print("subcategory", s["text"], s["cx"], s["cy"])
        adb("shell", "input", "tap", str(s["cx"]), str(s["cy"]))
        time.sleep(3)
        dismiss_overlays()
        # نجاح: زر تشغيل أو عنوان درس ظاهر
        items = nodes()
        if visible("تشغيل", items) or any(
            n["text"] and len(n["text"]) >= 8 and n["y1"] < 1700 and n["text"] not in skip
            for n in items
        ):
            print("lesson list ready")
            sys.exit(0)
        print("lesson list not ready")
        sys.exit(2)
    if c == "open-appearance":
        if not tap_label("الرئيسية", tab_bar=True):
            tap_label("الرئيسية")
        time.sleep(1.5)
        if not tap_label("الإعدادات"):
            print("no settings button")
            sys.exit(2)
        time.sleep(1.2)
        if not wait_label("المظهر وحجم النص والحركة", 8):
            print("settings drawer missing appearance")
            sys.exit(2)
        if not tap_label("المظهر وحجم النص والحركة"):
            print("could not open appearance")
            sys.exit(2)
        time.sleep(1)
        if wait_label("فاتح", 6) and (visible("داكن") or visible("اتّباع النظام")):
            print("appearance dialog ready")
            sys.exit(0)
        print("appearance dialog not ready")
        sys.exit(2)
    print("unknown", c)
    sys.exit(1)

if __name__ == "__main__":
    cmd(sys.argv)
PY

export STORE_SHOT_DIR="$OUT"
chmod +x "$PY"

shot() { python3 "$PY" shot "$1" || echo "shot failed $1"; }
tap() { python3 "$PY" tap "$1"; }
waitl() { python3 "$PY" wait "$1" "${2:-25}"; }
dismiss() { python3 "$PY" dismiss || true; }
dump_texts() { python3 "$PY" dump-texts || true; }

launch() {
  adb shell am force-stop "$PKG" || true
  sleep 1
  adb shell am start -W -n "$PKG/com.ali.menbaradkshk.MainActivity" >/dev/null
  sleep 6
  dismiss
  dismiss
}

# --- الوضع الفاتح ---
launch
waitl "الرئيسية" 40 || true
dismiss
# إن بقي الترحيب
tap "تخطَّ" || true
sleep 1
dump_texts > "$OUT/ui-home.txt" || true
shot phone-01-home

python3 "$PY" tap-tab "المكتبة" || tap "المكتبة" || true
sleep 3
dismiss
waitl "المكتبة" 20 || true
python3 "$PY" assert-public || { dump_texts > "$OUT/ui-phone-02.txt" || true; echo "forbidden on phone-02"; }
shot phone-02-library

# قائمة دروس بعناوين كاملة ملتفّة (من قسم فرعي في المكتبة)
if ! python3 "$PY" open-lesson-list; then
  dump_texts > "$OUT/ui-lesson-list-fail.txt" || true
  echo "open-lesson-list failed; retry via العقيدة"
  python3 "$PY" tap-tab "المكتبة" || true
  sleep 2
  tap "العقيدة" || true
  sleep 3
  python3 "$PY" open-lesson-list || true
fi
python3 "$PY" assert-public || { dump_texts > "$OUT/ui-phone-03.txt" || true; echo "forbidden on phone-03"; }
dump_texts > "$OUT/ui-phone-03-lesson-list.txt" || true
shot phone-03-lesson-list

# إعادة إقلاع بعد قائمة الدروس: المشغّل المصغّر يحجب شريط التبويبات.
# المشغّل يُفتح من الرئيسية حتى نجد درساً فيه نص مشروح للنسخ/المشاركة.
launch
waitl "الرئيسية" 40 || true
dismiss
if ! python3 "$PY" open-annotated-player; then
  dump_texts > "$OUT/ui-after-lesson.txt" || true
  echo "player transcript not ready"
fi
python3 "$PY" assert-public || true
dump_texts > "$OUT/ui-phone-04-player.txt" || true
shot phone-04-player

# المصحف — إقلاع نظيف بلا مشغّل مصغّر يغطي التبويبات
launch
waitl "الرئيسية" 30 || true
python3 "$PY" tap-tab "المصحف" || tap "المصحف" || true
sleep 4
dismiss
waitl "المصحف" 20 || true
shot phone-05-mushaf

# الأذكار
python3 "$PY" tap-tab "الأذكار" || tap "الأذكار" || true
sleep 3
dismiss
waitl "الأذكار" 20 || true
shot phone-06-azkar

# حوار المظهر العام (فاتح/داكن/حجم النص) — إقلاع نظيف ثم درج الإعدادات
launch
waitl "الرئيسية" 30 || true
dismiss
if ! python3 "$PY" open-appearance; then
  dump_texts > "$OUT/ui-appearance-fail.txt" || true
  echo "appearance dialog failed"
fi
# لا assert-public هنا: درج الإعدادات يبقى في شجرة الوصول وفيه بلاط المشرف
# ولو غطّاه الحوار. الفحص البصري للصورة هو الحكم.
dump_texts > "$OUT/ui-phone-07-appearance.txt" || true
shot phone-07-settings-appearance

# --- لقطة واحدة في الوضع الداكن: الرئيسية ---
adb shell am force-stop "$PKG" || true
sleep 1
write_prefs dark
launch
waitl "الرئيسية" 40 || true
dismiss
python3 "$PY" assert-public || { dump_texts > "$OUT/ui-phone-08.txt" || true; echo "forbidden on phone-08"; }
shot phone-08-home-dark

# فهرس اللقطات
python3 - << 'PY'
from pathlib import Path
from PIL import Image
out = Path(__import__("os").environ.get("STORE_SHOT_DIR", "store-screenshots"))
ok = []
for p in sorted(out.glob("phone-*.png")):
    im = Image.open(p)
    w, h = im.size
    valid = im.mode == "RGB" and min(w,h) >= 320 and max(w,h) <= 3840 and max(w,h) <= 2*min(w,h)
    print(f"{p.name} {w}x{h} {im.mode} {p.stat().st_size} valid={valid}")
    if valid:
        ok.append(p)
print(f"valid_count={len(ok)}")
if len(ok) < 4:
    raise SystemExit("fewer than 4 valid store screenshots")
PY

echo "✅ لقطات المتجر في $OUT"
