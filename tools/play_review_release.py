"""رفع النسخة الموقعة للاختبار الداخلي أو المغلق (alpha) أو ترقية الحزمة المختبرة نفسها بعد المراجعة."""

import argparse
import hashlib
import json
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

from play_publish import API, access_token

PACKAGE = "com.ali.menbaradkshk"
# مسارات الاختبار المسموح الرفع إليها؛ الإنتاج لا يُبلغ إلا بالترقية من الداخلي.
STAGE_TRACKS = ("internal", "alpha")


def validated_digest(value):
    if not re.fullmatch(r"[a-fA-F0-9]{64}", value or ""):
        raise ValueError("أدخل بصمة SHA-256 الكاملة للحزمة المختبرة")
    return value.lower()


def empty_draft(release):
    """مسودّة فارغة تنشئها Play Console: لا أرقام بناء ولا ملاحظات ولا استهداف — لا تحمل شيئاً يضيع."""
    return release.get("status") == "draft" and not any(
        release.get(k) for k in ("versionCodes", "releaseNotes", "userFraction", "countryTargeting", "inAppUpdatePriority"))


def current_single_release(track):
    releases = [r for r in track.get("releases", []) if not empty_draft(r)]
    if not releases:
        return None
    if len(releases) != 1 or releases[0].get("status") != "completed" or len(releases[0].get("versionCodes", [])) != 1:
        raise ValueError("يحتوي المسار على إصدار مرحلي أو إصدارات متعددة؛ يلزم التحقق منها قبل استبدالها")
    release = releases[0]
    if release.get("countryTargeting") or release.get("userFraction") or release.get("inAppUpdatePriority", 0):
        raise ValueError("للمسار استهداف جغرافي أو مرحلي أو أولوية تحديث خاصة؛ يلزم مراجعتها قبل التغيير")
    return release


def candidate_operation(action, code, digest, bundles, tracks, stage_track="internal"):
    if stage_track not in STAGE_TRACKS:
        raise ValueError("مسار اختبار غير مسموح")
    existing = [b for b in bundles if str(b["versionCode"]) == str(code)]
    matched = len(existing) == 1 and validated_digest(existing[0].get("sha256")) == digest
    if existing and not matched:
        raise ValueError("رقم البناء مسجّل ببصمة مختلفة؛ لم تُعدّ أي حزمة أو مسار")
    source = current_single_release(tracks["internal"])
    internal_match = source and source["versionCodes"] == [str(code)]
    if action == "stage" and stage_track not in tracks:
        raise ValueError("لم تعد Google مسار الاختبار المطلوب")
    target = tracks[stage_track if action == "stage" else "production"]
    previous = current_single_release(target)
    if previous and int(previous["versionCodes"][0]) > code:
        raise ValueError("الإصدار الموجود على المسار أحدث من المرشح")
    if action == "stage":
        if any(int(number) > code for release in tracks["production"].get("releases", []) for number in release.get("versionCodes", [])):
            raise ValueError("يوجد إصدار إنتاجي أحدث من المرشح")
        if previous and previous["versionCodes"] == [str(code)]:
            if not matched:
                raise ValueError("تعذرت مطابقة بصمة الحزمة على مسار الاختبار")
            return "unchanged"
        if existing:
            # الحزمة نفسها (بالبصمة) على الداخلي تُسند إلى المغلق بلا إعادة رفع.
            if stage_track != "internal" and internal_match and matched:
                return "assign"
            raise ValueError("سُجّل رقم البناء من قبل خارج النسخة الداخلية المتوقعة")
        if any(str(code) in rel.get("versionCodes", []) for track in tracks.values() for rel in track.get("releases", [])):
            raise ValueError("الرقم موجود على مسار ولم يمكن إثبات هوية الحزمة")
        return "upload"
    if not matched or not internal_match:
        raise ValueError("لم يثبت وجود الحزمة المختبرة بالبصمة نفسها على المسار الداخلي")
    if previous and previous["versionCodes"] == [str(code)]:
        return "unchanged"
    return "promote"


class PlayEdit:
    def __init__(self, token):
        self.token = token
        self.base = f"{API}/{PACKAGE}/edits"
        self.url = None
        self.committed = False

    def request(self, method, url, body=None, headers=None):
        req = urllib.request.Request(url, data=body, method=method, headers={
            "Authorization": "Bearer " + self.token,
            "Content-Type": "application/json", **(headers or {}),
        })
        try:
            with urllib.request.urlopen(req, timeout=1200) as res:
                raw = res.read()
        except urllib.error.HTTPError as error:
            # نصّ خطأ Google وحده (بلا الرمز ولا بيانات الحساب) — كان 403 يظهر بلا سبب.
            detail = error.read()[:600].decode("utf-8", "replace")
            print(f"⛔ Google Play {method} {url.rsplit('/', 1)[-1]} → HTTP {error.code}: {detail}", file=sys.stderr)
            raise
        return json.loads(raw) if raw else {}

    def __enter__(self):
        edit = self.request("POST", self.base, b"{}")
        self.url = f"{self.base}/{edit['id']}"
        return self

    def __exit__(self, typ, value, traceback):
        if not self.committed:
            try:
                self.request("DELETE", self.url)
            except urllib.error.HTTPError as error:
                if error.code != 404:
                    raise

    def commit(self):
        result = self.request("POST", self.url + ":commit", b"")
        self.committed = True
        if result:
            print("استجابة اعتماد التعديل:", json.dumps(result, ensure_ascii=False)[:800])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["stage", "promote"])
    parser.add_argument("--version", required=True, type=int)
    parser.add_argument("--sa", required=True)
    parser.add_argument("--aab", type=Path)
    parser.add_argument("--sha256")
    parser.add_argument("--track", default="internal", choices=STAGE_TRACKS)
    # draft: يُحفظ الإصدار مسودّةً على مسار الاختبار بلا طرح، ويبقى إصدار المسار المكتمل كما هو.
    parser.add_argument("--release-status", default="completed", choices=("completed", "draft"))
    parser.add_argument("--notes", default="", help="ملاحظات «ما الجديد» بالعربية (تُقصّ إلى 500 حرف)")
    args = parser.parse_args()
    if args.action != "stage" and args.notes:
        parser.error("الملاحظات تُرفق عند الاختبار الداخلي؛ الترقية تنسخها من ذلك الإصدار")
    if args.version < 42:
        parser.error("تخص إجراءات المراجعة الإصدار 42 فصاعدًا")
    if args.action != "stage" and (args.track != "internal" or args.release_status != "completed"):
        parser.error("الترقية إلى الإنتاج وحدها؛ لا تقبل مسار اختبار")
    if args.action == "stage":
        if not args.aab or args.sha256:
            parser.error("يحتاج الاختبار الداخلي ملف حزمة واحداً")
        with args.aab.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
    else:
        if args.aab:
            parser.error("ترقية نسخة داخلية لا تقبل إعادة رفع ملف")
        digest = validated_digest(args.sha256)
    code = str(args.version)
    with PlayEdit(access_token(args.sa)) as edit:
        bundles = edit.request("GET", edit.url + "/bundles").get("bundles", [])
        tracks = {t["track"]: t for t in edit.request("GET", edit.url + "/tracks").get("tracks", [])}
        if not {"internal", "production"} <= tracks.keys():
            raise ValueError("لم تعد Google المسارين الداخلي والإنتاجي")
        draft = args.action == "stage" and args.release_status == "draft"
        if draft:
            mine = [r for r in tracks.get(args.track, {}).get("releases", [])
                    if r.get("status") == "draft" and r.get("versionCodes") == [code]]
            if mine:
                existing = [b for b in bundles if str(b["versionCode"]) == code]
                if len(existing) == 1 and validated_digest(existing[0].get("sha256")) == digest:
                    print(f"المسودّة نفسها موجودة على {args.track}. {PACKAGE} {code} SHA-256={digest}")
                    return
                raise ValueError("على المسار مسودّة بالرقم نفسه وبصمة مختلفة")
        operation = candidate_operation(args.action, args.version, digest, bundles, tracks, args.track)
        if operation == "unchanged":
            print(f"المسار يحمل الحزمة نفسها بالفعل. {PACKAGE} {code} SHA-256={digest}")
            return
        notes = [{"language": "ar", "text": args.notes.strip()[:500]}] if args.notes.strip() else None
        if operation == "upload":
            endpoint = edit.url.replace("/androidpublisher/v3/", "/upload/androidpublisher/v3/") + "/bundles?uploadType=media"
            with args.aab.open("rb") as stream:
                received = edit.request("POST", endpoint, stream, {
                    "Content-Type": "application/octet-stream", "Content-Length": str(args.aab.stat().st_size),
                })
            if str(received.get("versionCode")) != code or validated_digest(received.get("sha256")) != digest:
                raise ValueError("لم تطابق استجابة Google رقم البناء وبصمته")
            target = args.track
            release = {"name": code, "versionCodes": [code], "status": "completed"}
            if notes:
                release["releaseNotes"] = notes
        elif operation == "assign":
            target = args.track
            release = {"name": code, "versionCodes": [code], "status": "completed"}
            if notes:
                release["releaseNotes"] = notes
        else:
            target = "production"
            internal = current_single_release(tracks["internal"])
            release = {key: internal[key] for key in ("name", "releaseNotes", "versionCodes", "status") if key in internal}
        releases = [release]
        if draft and target != "production":
            release["status"] = "draft"
            kept = current_single_release(tracks[target])
            releases = ([kept] if kept else []) + [release]
        body = json.dumps({"track": target, "releases": releases}).encode()
        edit.request("PUT", f"{edit.url}/tracks/{target}", body)
        if target != "production":
            try:
                groups = edit.request("GET", f"{edit.url}/testers/{target}").get("googleGroups", [])
                print(f"مجموعات المختبرين على {target}: {len(groups)}" + (" — " + ", ".join(groups) if groups else ""))
            except urllib.error.HTTPError as error:
                print(f"تعذرت قراءة مختبري {target}: HTTP {error.code}")
        edit.commit()
        print(f"تأكد حفظ المسار {target} ({release['status']}). {PACKAGE} {code} SHA-256={digest}")


if __name__ == "__main__":
    main()
