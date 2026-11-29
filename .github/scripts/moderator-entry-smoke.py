"""اختبار الدخول من واجهة المستمع على محاكٍ خالٍ من حسابات المشرفين."""
import re
import subprocess
import time
import unicodedata
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], timeout=30)


def hierarchy():
    adb("shell", "uiautomator", "dump", "/sdcard/minbar-window.xml")
    return ET.fromstring(adb("exec-out", "cat", "/sdcard/minbar-window.xml"))


def normalized(value):
    return "".join(ch for ch in value if not unicodedata.combining(ch))


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))


def find(tree, label):
    nodes = list(tree.iter("node"))
    if label in ("المكتبة", "الرئيسية"):
        nodes.sort(key=lambda node: bounds(node)[3] if len(bounds(node)) == 4 else 0, reverse=True)
    for node in nodes:
        labels = [node.get(key, "") for key in ("text", "content-desc")]
        if any(normalized(label) == normalized(part)
               for value in labels for part in value.splitlines()):
            box = bounds(node)
            if len(box) == 4 and box[2] > box[0] and box[3] > box[1]:
                return box
    return None


def tap(box):
    x1, y1, x2, y2 = box
    adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
    time.sleep(0.4)


def lookup(label, scroll=False):
    for _ in range(8):
        tree = hierarchy()
        if find(tree, "Pixel Launcher isn't responding"):
            close_launcher = find(tree, "Close app")
            if close_launcher:
                tap(close_launcher)
                continue
        for overlay in ("تخط", "لاحقاً", "متابعة الآن"):
            dismiss = find(tree, overlay)
            if dismiss:
                tap(dismiss)
                break
        else:
            box = find(tree, label)
            if box:
                return tree, box
            if scroll:
                area = next((bounds(node) for node in tree.iter("node")
                             if node.get("scrollable") == "true"), None)
                if area:
                    x1, y1, x2, y2 = area
                    x = (x1 + x2) // 2
                    adb("shell", "input", "swipe", x, (y1 + 3*y2)//4, x, (3*y1 + y2)//4, 280)
        time.sleep(0.4)
    visible = [node.get("text") or node.get("content-desc") for node in tree.iter("node")]
    raise AssertionError(f"لم يظهر {label}. العناصر الظاهرة: {[item for item in visible if item][:45]}")


tree, library = lookup("المكتبة")
assert find(tree, "قوائمي") is None
for _ in range(3):
    tap(library)
    tree = hierarchy()
    if find(tree, "المفضّلة"):
        break
    library = find(tree, "المكتبة") or library
for label in ("المفضّلة", "السجل", "قوائم التشغيل"):
    lookup(label)
tap(lookup("الرئيسية")[1])
tap(lookup("الإعدادات")[1])
tap(lookup("تسجيل الدخول كمشرف", scroll=True)[1])
tree, _ = lookup("المتابعة بحساب Google")
assert find(tree, "دخول المشرفين")
assert not find(tree, "فتح لوحة الإدارة الكاملة")
assert not find(tree, "تأكيد الرمز")
print("نجح مسار المكتبة والإعدادات وبوابة المشرف قبل المصادقة.")
