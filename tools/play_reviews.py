#!/usr/bin/env python3
"""قائمة مراجعات Play العامة والرد عليها بحساب الخدمة — بدون طباعة الأسرار.

  python tools/play_reviews.py --sa sa.json --mode list [--out reviews.json]
  python tools/play_reviews.py --sa sa.json --mode reply --replies replies.json
"""
from __future__ import annotations

import argparse
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from play_publish import access_token  # noqa: E402

PACKAGE = "com.ali.menbaradkshk"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
MAX_REPLY = 350


def _http(tok: str, url: str, method: str = "GET", data: bytes | None = None):
    req = urllib.request.Request(
        url,
        data=data,
        method=method,
        headers={"Authorization": "Bearer " + tok, "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=120) as res:
            raw = res.read()
            return res.status, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as error:
        body = error.read().decode("utf-8", "replace")
        return error.code, body


def _fail_permission(code: int, body) -> None:
    text = body if isinstance(body, str) else json.dumps(body, ensure_ascii=False)
    print(f"HTTP {code}", file=sys.stderr)
    print(text, file=sys.stderr)
    if code == 403:
        print("حساب الخدمة بلا صلاحية كافية (403). توقف دون المساس بأي إعداد آخر.", file=sys.stderr)
        raise SystemExit(1)


def _ts(value) -> str:
    if not value:
        return ""
    if isinstance(value, dict) and "seconds" in value:
        dt = datetime.fromtimestamp(int(value["seconds"]), tz=timezone.utc)
        return dt.strftime("%Y-%m-%dT%H:%M:%SZ")
    return str(value)


def _flatten(review: dict) -> dict:
    comments = review.get("comments") or []
    user = {}
    dev = {}
    for item in comments:
        if item.get("userComment") and not user:
            user = item["userComment"]
        if item.get("developerComment") and not dev:
            dev = item["developerComment"]
    return {
        "reviewId": review.get("reviewId", ""),
        "starRating": user.get("starRating"),
        "text": (user.get("text") or "").strip(),
        "originalText": (user.get("originalText") or "").strip(),
        "language": user.get("reviewerLanguage") or "",
        "appVersionCode": user.get("appVersionCode"),
        "appVersionName": user.get("appVersionName") or "",
        "lastModified": _ts(user.get("lastModified")),
        "developerComment": (dev.get("text") or "").strip(),
        "developerCommentLastModified": _ts(dev.get("lastModified")),
        "androidOsVersion": user.get("androidOsVersion"),
        "device": user.get("device") or "",
        "thumbsUpCount": user.get("thumbsUpCount"),
    }


def _print_review(item: dict) -> None:
    print("===== REVIEW")
    print(f"reviewId: {item['reviewId']}")
    print(f"starRating: {item['starRating']}")
    print(f"language: {item['language']}")
    print(f"appVersionCode: {item['appVersionCode']}")
    print(f"appVersionName: {item['appVersionName']}")
    print(f"lastModified: {item['lastModified']}")
    print(f"developerComment: {item['developerComment'] or '(none)'}")
    print(f"developerCommentLastModified: {item['developerCommentLastModified'] or '(none)'}")
    print("text:")
    print(item["text"] or "(empty)")
    if item["originalText"] and item["originalText"] != item["text"]:
        print("originalText:")
        print(item["originalText"])
    print("===== END")


def list_reviews(tok: str, translation: str, out: Path) -> int:
    reviews = []
    token = ""
    start_index = 0
    page = 0
    while True:
        page += 1
        query = {"maxResults": 100, "startIndex": start_index}
        if translation:
            query["translationLanguage"] = translation
        if token:
            query["token"] = token
        url = f"{API}/reviews?" + urllib.parse.urlencode(query)
        code, body = _http(tok, url)
        if code == 403 or (isinstance(code, int) and code >= 400):
            _fail_permission(code, body)
            if code >= 400:
                print(f"فشل قراءة المراجعات: HTTP {code}", file=sys.stderr)
                raise SystemExit(1)
        batch = body.get("reviews") or []
        reviews.extend(batch)
        print(f"صفحة {page}: {len(batch)} مراجعة (المجموع {len(reviews)})")
        token = (body.get("tokenPagination") or {}).get("nextPageToken") or ""
        info = body.get("pageInfo") or {}
        if token:
            start_index = 0
            continue
        # إن لم توجد صفحة تالية نتوقف، حتى لو بقي startIndex في pageInfo.
        next_start = info.get("startIndex")
        result_per_page = info.get("resultPerPage") or 0
        total = info.get("totalResults")
        if total is not None and len(reviews) >= int(total):
            break
        if result_per_page and len(batch) >= int(result_per_page):
            start_index = (int(next_start) if next_start is not None else start_index) + int(result_per_page)
            if start_index == query["startIndex"]:
                break
            continue
        break

    flat = [_flatten(r) for r in reviews]
    out.write_text(json.dumps(flat, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"عدد المراجعات: {len(flat)}")
    for item in flat:
        _print_review(item)
    return 0


def reply_reviews(tok: str, replies_path: Path) -> int:
    raw = json.loads(replies_path.read_text(encoding="utf-8"))
    if isinstance(raw, dict):
        pairs = list(raw.items())
    elif isinstance(raw, list):
        pairs = [(item["reviewId"], item["replyText"]) for item in raw]
    else:
        print("صيغة ملف الردود غير صالحة", file=sys.stderr)
        return 1

    failures = 0
    for review_id, text in pairs:
        text = (text or "").strip()
        if not review_id or not text:
            print(f"تخطي مدخل فارغ: {review_id!r}")
            continue
        if len(text) > MAX_REPLY:
            print(f"فشل {review_id}: الرد أطول من {MAX_REPLY} حرفاً ({len(text)})", file=sys.stderr)
            failures += 1
            continue
        url = f"{API}/reviews/{urllib.parse.quote(str(review_id), safe='')}:reply"
        code, body = _http(tok, url, "POST", json.dumps({"replyText": text}).encode("utf-8"))
        if code == 403:
            _fail_permission(code, body)
        if code >= 400:
            detail = body if isinstance(body, str) else json.dumps(body, ensure_ascii=False)
            print(f"فشل {review_id}: HTTP {code}: {detail[:800]}")
            failures += 1
            continue
        print(f"تم الرد على {review_id} ({len(text)} حرفاً)")
    print(f"انتهى الرد: نجاح {len(pairs) - failures} / {len(pairs)}")
    return 1 if failures else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sa", required=True)
    parser.add_argument("--mode", choices=("list", "reply"), required=True)
    parser.add_argument("--replies")
    parser.add_argument("--out", default="play-reviews-list.json")
    parser.add_argument("--translation-language", default="ar")
    args = parser.parse_args()
    tok = access_token(args.sa)
    if args.mode == "list":
        return list_reviews(tok, args.translation_language, Path(args.out))
    if not args.replies:
        print("mode=reply يحتاج --replies", file=sys.stderr)
        return 1
    return reply_reviews(tok, Path(args.replies))


if __name__ == "__main__":
    raise SystemExit(main())
