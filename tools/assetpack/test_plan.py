"""تحقق من أن خطة التحميل ولقطة الحزمة تبقيان على الجيل نفسه."""

import gzip
import hashlib
from io import BytesIO
import json
from pathlib import Path
import runpy
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.error import URLError

from validate_pad import expected


def catalog(ids):
    lessons = [{
        "id": str(i), "sha256": hashlib.sha256(str(i).encode()).hexdigest(),
        "sizeBytes": 25, "audioUrl": f"https://example.test/{i}.ogg",
    } for i in ids]
    return {"counts": {"lessons": len(lessons), "categories": 0, "subcategories": 0},
            "categories": [], "subcategories": [], "lessons": lessons}


class CatalogPlanTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.script = root / "tools" / "assetpack" / "plan.py"
        self.script.parent.mkdir(parents=True)
        self.script.write_bytes(Path(__file__).with_name("plan.py").read_bytes())
        self.manifest = root / "asset-packs" / "manifest.json"
        self.snapshot = root / "app" / "snapshot.jz"
        self.snapshot.parent.mkdir()
        self.old = gzip.compress(json.dumps(catalog([1])).encode(), mtime=0)
        self.snapshot.write_bytes(self.old)

    def plan(self, *flags):
        with patch.object(sys, "argv", [str(self.script), "--freeze-catalog", str(self.snapshot), *flags]):
            runpy.run_path(str(self.script), run_name="__main__")

    def assert_matching_plan(self, total):
        count, sizes, missing = expected(self.snapshot.read_bytes())
        entries = [e for group in json.loads(self.manifest.read_bytes())["packs"].values() for e in group]
        self.assertEqual((count, missing), (total, 0))
        self.assertEqual({e["sha"]: e["size"] for e in entries}, sizes)

    def test_one_fetch_freezes_exact_catalog(self):
        raw = json.dumps(catalog([1, 2])).encode()
        with patch("urllib.request.urlopen", side_effect=[BytesIO(raw)]) as request:
            self.plan()
        request.assert_called_once()
        self.assertEqual(gzip.decompress(self.snapshot.read_bytes()), raw)
        self.assert_matching_plan(2)

    def test_offline_snapshot(self):
        with patch("urllib.request.urlopen") as request:
            self.plan("--from-snapshot", str(self.snapshot))
        request.assert_not_called()
        self.assert_matching_plan(1)

    def test_failed_fetch_leaves_frozen_assets_intact(self):
        with patch("urllib.request.urlopen", side_effect=URLError("offline")), self.assertRaises(URLError):
            self.plan()
        self.assertEqual(self.snapshot.read_bytes(), self.old)
        self.assertFalse(self.manifest.exists())

    def test_inconsistent_counts_and_missing_hash_fail_before_write(self):
        for field in ("counts", "sha256"):
            data = catalog([1, 2])
            if field == "counts":
                data["counts"]["categories"] = 1
            else:
                data["lessons"][0]["sha256"] = None
            with self.subTest(field=field), patch("urllib.request.urlopen", return_value=BytesIO(json.dumps(data).encode())), self.assertRaises(SystemExit):
                self.plan()
            self.assertEqual(self.snapshot.read_bytes(), self.old)
            self.assertFalse(self.manifest.exists())


if __name__ == "__main__":
    unittest.main()
