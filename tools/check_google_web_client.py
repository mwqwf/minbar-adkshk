#!/usr/bin/env python3
"""حارس معرّف ويب Google لدخول المشرف في حزمة منبر.

فشل إصدار 2.9.0 لأن الحزمة وصلت للمتجر بمعرّف فارغ فصار زر Google صامتاً أو غائباً.
هذا الحارس يفشل البناء إن لم يُضمَّن معرّف صالح في الـAPK/AAB.
"""
from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

ID_RE = re.compile(rb"[0-9]{6,}-[A-Za-z0-9_-]+\.apps\.googleusercontent\.com")
# المعرّف الاحتياطي المعروف في app/build.gradle.kts — يكفي وجود أي معرّف صالح.
FALLBACK = b"502388954405-gak0aso996p37run9ohovjbinv31r3vk.apps.googleusercontent.com"


def ids_in_bytes(data: bytes) -> set[bytes]:
    return set(ID_RE.findall(data))


def scan_archive(path: Path) -> set[bytes]:
    found: set[bytes] = set()
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        # APK: classes*.dex · AAB: */dex/classes*.dex وأحياناً basemodule داخل zip
        candidates = [
            n for n in names
            if n.endswith(".dex") or n.endswith(".apk") or n.endswith(".jar")
        ]
        if not candidates:
            # ابحث في كل الملفات الصغيرة نسبياً احتياطاً
            candidates = names
        for name in candidates:
            info = z.getinfo(name)
            if info.file_size > 80_000_000:
                continue
            data = z.read(name)
            if name.endswith((".apk", ".jar", ".zip")):
                # وحدة داخل الـAAB
                from io import BytesIO
                try:
                    with zipfile.ZipFile(BytesIO(data)) as inner:
                        for inn in inner.namelist():
                            if inn.endswith(".dex"):
                                found |= ids_in_bytes(inner.read(inn))
                except zipfile.BadZipFile:
                    found |= ids_in_bytes(data)
            else:
                found |= ids_in_bytes(data)
    return found


def main() -> int:
    ap = argparse.ArgumentParser()
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--apk", type=Path)
    g.add_argument("--aab", type=Path)
    args = ap.parse_args()
    target = args.apk or args.aab
    if not target.is_file():
        print(f"⛔ لا ملف: {target}", file=sys.stderr)
        return 1
    found = scan_archive(target)
    if not found:
        print(
            f"⛔ حزمة {target} لا تحتوي معرّف ويب Google لدخول المشرف.\n"
            "بهذا يُخفى زر Google أو يصمت كما حدث في 2.9.0. أصلح ADMIN_GOOGLE_WEB_CLIENT_ID "
            "ثم أعد البناء.",
            file=sys.stderr,
        )
        return 1
    decoded = [i.decode("ascii") for i in sorted(found)]
    print("✅ معرّف ويب Google موجود في الحزمة:")
    for i in decoded:
        print(f"  {i}")
    if FALLBACK not in found:
        print("⚠️ المعرّف الاحتياطي المعروف غير موجود؛ تُقبل المعرّفات الصالحة الأخرى.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
