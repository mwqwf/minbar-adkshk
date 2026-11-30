#!/usr/bin/env python3
"""يخطّط حزم أصول Play (on-demand) من كتالوج minbar-api:
- core: الدروس الأكثر استماعاً حتى 480 م.ب (حدّ Play للحزمة 512 م.ب).
- rest: الدفعة التالية حتى 492 م.ب.
- more: بقيّة المكتبة حتى 492 م.ب.
الناتج: asset-packs/manifest.json — {packs:{core:[...], rest:[...], more:[...]}}.
لا يُنزَّل هنا شيء؛ التنزيل في fetch.py (يجري في CI حيث الشبكة مجانية).
"""
import argparse
import gzip
import json
import os
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import urllib.request

from validate_pad import MAX_CATALOG, catalog_inventory

API = os.environ.get("MINBAR_API", "https://minbar-api.mushafak.workers.dev")
CAP_CORE = int(os.environ.get("CORE_CAP_MB", "480")) * 1024 * 1024
CAP_REST = int(os.environ.get("REST_CAP_MB", "492")) * 1024 * 1024
CAP_MORE = int(os.environ.get("MORE_CAP_MB", "492")) * 1024 * 1024
OUT = Path(__file__).resolve().parents[2] / "asset-packs" / "manifest.json"


def write_atomic(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=path.parent) as temp_dir:
        temp_path = Path(temp_dir) / "ready"
        temp_path.write_bytes(data)
        temp_path.replace(path)


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--freeze-catalog", type=Path, help="احفظ في الحزمة نفس كتالوج خطة الصوت المضغوط")
parser.add_argument("--from-snapshot", type=Path, help="خطّط من لقطة مضغوطة محددة في بناء دون شبكة")
args = parser.parse_args()

if args.from_snapshot:
    source = gzip.open(args.from_snapshot, "rb")
else:
    req = urllib.request.Request(API + "/v1/catalog", headers={"User-Agent": "Mozilla/5.0 minbar-assetpack"})
    source = urllib.request.urlopen(req, timeout=120)
with source:
    raw = source.read(MAX_CATALOG + 1)
if len(raw) > MAX_CATALOG:
    parser.exit(2, "تجاوز الكتالوج الحجم المسموح.\n")
cat = json.loads(raw)
lessons = [l for l in cat["lessons"] if l.get("sha256") and l.get("sizeBytes") and l.get("audioStatus", "ready") == "ready"]
if args.freeze_catalog:
    for field in ("categories", "subcategories", "lessons"):
        rows = cat.get(field)
        count = cat.get("counts", {}).get(field)
        if not isinstance(rows, list) or type(count) is not int or count != len(rows):
            parser.exit(2, f"لا تتطابق أعداد الكتالوج في {field}.\n")
    _, sizes, missing = catalog_inventory(cat)
    if missing or not all(sizes.values()) or len(lessons) != len(cat["lessons"]):
        parser.exit(2, "تضم اللقطة درساً دون تسجيل جاهز موصوف بالحجم والبصمة.\n")
lessons.sort(key=lambda l: (-(l.get("views") or 0), -(l.get("createdAtMs") or 0)))

core, rest, more = [], [], []
used_core = used_rest = used_more = 0
seen = set()
for l in lessons:
    sha = l["sha256"]
    if sha in seen:  # دروس تتشارك الصوت نفسه — ملفّ واحد يكفي
        continue
    seen.add(sha)
    entry = {"id": l["id"], "sha": sha, "size": int(l["sizeBytes"]), "url": l["audioUrl"]}
    if used_core + entry["size"] <= CAP_CORE:
        core.append(entry); used_core += entry["size"]
    elif used_rest + entry["size"] <= CAP_REST:
        rest.append(entry); used_rest += entry["size"]
    elif used_more + entry["size"] <= CAP_MORE:
        more.append(entry); used_more += entry["size"]
    else:
        print("⛔ تجاوزت المكتبة سعة الحزم الثلاث (480+492+492 م.ب)", file=sys.stderr)
        sys.exit(2)

manifest = {
    "generatedAt": cat.get("generatedAt"),
    "coreBytes": used_core,
    "restBytes": used_rest,
    "moreBytes": used_more,
    "packs": {"core": core, "rest": rest, "more": more},
}
if args.freeze_catalog:
    write_atomic(args.freeze_catalog, gzip.compress(raw, mtime=0))
write_atomic(OUT, json.dumps(manifest, ensure_ascii=False, indent=1).encode("utf-8"))
print(
    f"core={len(core)} files/{used_core/1e6:.1f}MB  "
    f"rest={len(rest)} files/{used_rest/1e6:.1f}MB  "
    f"more={len(more)} files/{used_more/1e6:.1f}MB -> {OUT}"
)
