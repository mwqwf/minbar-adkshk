"""اختبارات محلية لعقد النشر، بلا اتصال بحساب Google Play."""

import contextlib
import hashlib
import io
import json
import sys
import tempfile
import unittest
import urllib.error
from pathlib import Path
from unittest import mock

import play_publish
import play_review_release as review


CODE = 42
AAB = b"local bundle fixture"
DIGEST = hashlib.sha256(AAB).hexdigest()
BUNDLE = {"versionCode": CODE, "sha256": DIGEST}
BASE = f"{play_publish.API}/{review.PACKAGE}/edits"
EDIT = BASE + "/test-edit"
UPLOAD = EDIT.replace("/androidpublisher/", "/upload/androidpublisher/") + "/bundles?uploadType=media"


def release(code, status="completed", **fields):
    return {"versionCodes": [str(code)], "status": status, **fields}


def track(name, *releases):
    return {"track": name, "releases": list(releases)}


def tracks(*others):
    by_name = {name: track(name) for name in ("internal", "production")}
    by_name.update((item["track"], item) for item in others)
    return by_name


class CandidateTest(unittest.TestCase):
    def test_rejects_wrong_missing_or_duplicate_bundle_identity(self):
        internal = tracks(track("internal", release(CODE)))
        for action in ("stage", "promote"):
            for bundles in ([], [dict(BUNDLE, sha256="0" * 64)], [BUNDLE, BUNDLE],
                            [dict(BUNDLE, sha256="bad")]):
                with self.subTest(action=action, bundles=bundles), self.assertRaises(ValueError):
                    review.candidate_operation(action, CODE, DIGEST, bundles, internal)

    def test_stage_rejects_candidate_on_another_track(self):
        beta = tracks(track("beta", release(CODE)))
        for bundles in ([], [BUNDLE]):
            with self.subTest(bundles=bundles), self.assertRaises(ValueError):
                review.candidate_operation("stage", CODE, DIGEST, bundles, beta)

    def test_promote_requires_completed_internal_candidate(self):
        with self.assertRaises(ValueError):
            review.candidate_operation("promote", CODE, DIGEST, [BUNDLE],
                                       tracks(track("internal", release(CODE - 1))))

    def test_rejects_partial_draft_multi_release_or_multi_code_target(self):
        ambiguous = ([release(CODE, "inProgress", userFraction=.1)], [release(CODE, "draft")],
                     [release(CODE, "halted")], [release(40), release(41)],
                     [{"status": "completed", "versionCodes": ["40", "41"]}])
        for releases in ambiguous:
            for action, name in (("stage", "internal"), ("promote", "internal"),
                                 ("promote", "production")):
                with self.subTest(releases=releases, action=action, name=name), self.assertRaises(ValueError):
                    state = tracks(track("internal", release(CODE)), track(name, *releases))
                    review.candidate_operation(action, CODE, DIGEST, [BUNDLE], state)

    def test_rejects_downgrade_of_either_destination(self):
        for action, name in (("stage", "internal"), ("promote", "production")):
            with self.subTest(action=action), self.assertRaises(ValueError):
                state = tracks(track("internal", release(CODE)), track(name, release(CODE + 1)))
                review.candidate_operation(action, CODE, DIGEST, [BUNDLE], state)

    def test_stage_rejects_newer_code_on_any_production_release(self):
        state = tracks(track("production", release(41), release(43, "inProgress", userFraction=.2)))
        with self.assertRaises(ValueError):
            review.candidate_operation("stage", CODE, DIGEST, [], state)

    def test_preserves_special_release_settings_by_rejecting_replacement(self):
        for fields in ({"countryTargeting": {"countries": ["DZ"]}}, {"userFraction": .25},
                       {"inAppUpdatePriority": 2}):
            for action, name in (("stage", "internal"), ("promote", "internal"),
                                 ("promote", "production")):
                with self.subTest(fields=fields, action=action, name=name), self.assertRaises(ValueError):
                    version = CODE if name == "internal" and action == "promote" else CODE - 1
                    state = tracks(track("internal", release(CODE)), track(name, release(version, **fields)))
                    bundles = [BUNDLE] if action == "promote" else []
                    review.candidate_operation(action, CODE, DIGEST, bundles, state)


class ReviewCommandTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.bundle_path = Path(temporary.name) / "fixture.aab"
        self.bundle_path.write_bytes(AAB)

    def invoke(self, action, bundles, state, outcomes, extra=()):
        reads = [("POST", BASE, {"id": "test-edit"}), ("GET", EDIT + "/bundles", {"bundles": bundles}),
                 ("GET", EDIT + "/tracks", {"tracks": list(state.values())})]
        pending = iter(reads + outcomes)
        sent = {}

        def respond(method, url, body=None, headers=None):
            expected_method, expected_url, reply = next(pending)
            self.assertEqual((method, url), (expected_method, expected_url))
            if url == UPLOAD:
                self.assertEqual(headers["Content-Type"], "application/octet-stream")
                self.assertEqual(headers["Content-Length"], str(len(AAB)))
                self.assertEqual(body.read(), AAB)
            if method == "PUT":
                sent.update(json.loads(body))
            return reply

        source = ["--aab", str(self.bundle_path)] if action == "stage" else ["--sha256", DIGEST]
        args = ["play_review_release.py", action, "--version", str(CODE), "--sa", "fixture", *source, *extra]
        with mock.patch.object(sys, "argv", args), mock.patch.object(review, "access_token", return_value="fixture"), \
             mock.patch.object(review.PlayEdit, "request", side_effect=respond), contextlib.redirect_stdout(io.StringIO()):
            try:
                review.main()
            finally:
                self.assertIsNone(next(pending, None), "طلبات متوقعة لم تُنفّذ")
        return sent

    def test_stage_uploads_once_and_retry_discards_read_only_edit(self):
        state = tracks(track("production", release(41)))
        update = self.invoke("stage", [], state, [
            ("POST", UPLOAD, BUNDLE), ("PUT", EDIT + "/tracks/internal", {}),
            ("GET", EDIT + "/testers/internal", {}), ("POST", EDIT + ":commit", {}),
        ])
        self.assertEqual(update, track("internal", release(CODE, name=str(CODE))))
        state["internal"] = update
        self.invoke("stage", [BUNDLE], state, [("DELETE", EDIT, {})])

    def test_promote_reuses_reviewed_bundle_and_retry_discards_read_only_edit(self):
        tested = release(CODE, name="2.10.0", releaseNotes=[{"language": "ar", "text": "تحديث منبر"}])
        state = tracks(track("internal", tested), track("production", release(41)))
        update = self.invoke("promote", [BUNDLE], state, [
            ("PUT", EDIT + "/tracks/production", {}), ("POST", EDIT + ":commit", {}),
        ])
        self.assertEqual(update, track("production", tested))
        state["production"] = update
        self.invoke("promote", [BUNDLE], state, [("DELETE", EDIT, {})])

    def test_stage_attaches_arabic_release_notes(self):
        notes = "عناوين الدروس تظهر كاملة في القوائم دون قطع."
        state = tracks(track("production", release(41)))
        update = self.invoke("stage", [], state, [
            ("POST", UPLOAD, BUNDLE), ("PUT", EDIT + "/tracks/internal", {}),
            ("GET", EDIT + "/testers/internal", {}), ("POST", EDIT + ":commit", {}),
        ], ["--notes", notes])
        self.assertEqual(update, track("internal", release(
            CODE, name=str(CODE), releaseNotes=[{"language": "ar", "text": notes}],
        )))

    def test_stage_to_closed_alpha_uploads_then_is_idempotent(self):
        state = tracks(track("production", release(41)), track("alpha", release(9)))
        update = self.invoke("stage", [], state, [
            ("POST", UPLOAD, BUNDLE), ("PUT", EDIT + "/tracks/alpha", {}),
            ("GET", EDIT + "/testers/alpha", {"googleGroups": ["testers@example.com"]}), ("POST", EDIT + ":commit", {}),
        ], ["--track", "alpha"])
        self.assertEqual(update, track("alpha", release(CODE, name=str(CODE))))
        state["alpha"] = update
        self.invoke("stage", [BUNDLE], state, [("DELETE", EDIT, {})], ["--track", "alpha"])

    def test_stage_to_alpha_reuses_internal_bundle_without_upload(self):
        state = tracks(track("internal", release(CODE)), track("production", release(41)), track("alpha", release(9)))
        update = self.invoke("stage", [BUNDLE], state, [
            ("PUT", EDIT + "/tracks/alpha", {}), ("GET", EDIT + "/testers/alpha", {}), ("POST", EDIT + ":commit", {}),
        ], ["--track", "alpha"])
        self.assertEqual(update, track("alpha", release(CODE, name=str(CODE))))

    def test_track_option_never_reaches_production(self):
        cases = [("stage", ["--aab", str(self.bundle_path), "--track", "production"]),
                 ("stage", ["--aab", str(self.bundle_path), "--track", "beta"]),
                 ("promote", ["--sha256", DIGEST, "--track", "alpha"])]
        for action, extra in cases:
            args = ["play_review_release.py", action, "--version", str(CODE), "--sa", "fixture", *extra]
            with self.subTest(args=extra), mock.patch.object(sys, "argv", args), \
                 mock.patch.object(review.PlayEdit, "request", side_effect=AssertionError("لا اتصال")), \
                 contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                review.main()

    def test_alpha_rejects_downgrade_missing_track_and_bundle_elsewhere(self):
        with self.assertRaises(ValueError):
            review.candidate_operation("stage", CODE, DIGEST, [], tracks(track("alpha", release(CODE + 1))), "alpha")
        with self.assertRaises(ValueError):
            review.candidate_operation("stage", CODE, DIGEST, [], tracks(), "alpha")
        with self.assertRaises(ValueError):
            review.candidate_operation("stage", CODE, DIGEST, [BUNDLE],
                                       tracks(track("alpha", release(9)), track("beta", release(CODE))), "alpha")

    def test_alpha_with_empty_console_draft_is_replaced_but_draft_with_content_is_not(self):
        empty = {"status": "draft"}
        state = tracks(track("production", release(41)), track("alpha", empty, release(9)))
        self.assertEqual(review.candidate_operation("stage", CODE, DIGEST, [], state, "alpha"), "upload")
        for loaded in ({"status": "draft", "versionCodes": ["40"]},
                       {"status": "draft", "releaseNotes": [{"language": "ar", "text": "x"}]}):
            with self.subTest(draft=loaded), self.assertRaises(ValueError):
                review.candidate_operation("stage", CODE, DIGEST, [],
                                           tracks(track("alpha", loaded, release(9))), "alpha")

    def test_alpha_draft_keeps_completed_release_and_is_idempotent(self):
        state = tracks(track("production", release(41)), track("alpha", {"status": "draft"}, release(9)))
        update = self.invoke("stage", [], state, [
            ("POST", UPLOAD, BUNDLE), ("PUT", EDIT + "/tracks/alpha", {}),
            ("GET", EDIT + "/testers/alpha", {}), ("POST", EDIT + ":commit", {}),
        ], ["--track", "alpha", "--release-status", "draft"])
        self.assertEqual(update, track("alpha", release(9), release(CODE, "draft", name=str(CODE))))
        state["alpha"] = update
        self.invoke("stage", [BUNDLE], state, [("DELETE", EDIT, {})], ["--track", "alpha", "--release-status", "draft"])

    def test_versions_before_42_are_rejected(self):
        args = ["play_review_release.py", "stage", "--version", "41", "--sa", "fixture", "--aab", "x.aab"]
        with mock.patch.object(sys, "argv", args), contextlib.redirect_stderr(io.StringIO()), \
             mock.patch.object(review.PlayEdit, "request", side_effect=AssertionError("لا اتصال")), self.assertRaises(SystemExit):
            review.main()

    def test_draft_option_is_rejected_for_promote(self):
        args = ["play_review_release.py", "promote", "--version", str(CODE), "--sa", "fixture",
                "--sha256", DIGEST, "--release-status", "draft"]
        with mock.patch.object(sys, "argv", args), contextlib.redirect_stderr(io.StringIO()), \
             mock.patch.object(review.PlayEdit, "request", side_effect=AssertionError("لا اتصال")), self.assertRaises(SystemExit):
            review.main()

    def test_wrong_upload_receipt_discards_edit(self):
        for bad in (dict(BUNDLE, versionCode=43), dict(BUNDLE, sha256="f" * 64)):
            with self.subTest(receipt=bad), self.assertRaises(ValueError):
                self.invoke("stage", [], tracks(), [("POST", UPLOAD, bad), ("DELETE", EDIT, {})])


class CountryStatusTest(unittest.TestCase):
    def test_country_restrictions_and_403_do_not_hide_other_tracks_or_leave_edit_open(self):
        restricted = {"countries": ["DZ"], "includeRestOfWorld": False}
        state = [track("production", release(41, countryTargeting=restricted)),
                 track("closed/test", release(40)), track("internal", release(CODE))]
        blocked_url = EDIT + "/countryAvailability/production"
        replies = [
            ("POST", BASE, {"id": "test-edit"}), ("GET", EDIT + "/tracks", {"tracks": state}),
            ("GET", blocked_url, urllib.error.HTTPError(blocked_url, 403, "Forbidden", {}, None)),
            ("GET", EDIT + "/countryAvailability/closed%2Ftest", {"countries": [{"countryCode": "ML"}]}),
            ("DELETE", EDIT, {}),
        ]
        requests = []

        def respond(token, url, method="GET", data=None):
            expected_method, expected_url, reply = replies[len(requests)]
            self.assertEqual((method, url), (expected_method, expected_url))
            requests.append((method, url))
            if isinstance(reply, Exception):
                raise reply
            return io.BytesIO(json.dumps(reply).encode())

        argv = ["play_publish.py", "--list", "--countries", "--package", review.PACKAGE]
        stdout, stderr = io.StringIO(), io.StringIO()
        with mock.patch.object(sys, "argv", argv), mock.patch.object(play_publish, "call", side_effect=respond), \
             mock.patch.object(play_publish, "access_token", return_value="fixture"), \
             contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            self.assertEqual(play_publish.main(), 1)
        self.assertEqual(len(requests), len(replies))
        self.assertIn(json.dumps(restricted, sort_keys=True), stdout.getvalue())
        self.assertIn("ML", stdout.getvalue())
        self.assertIn("403", stderr.getvalue())


if __name__ == "__main__":
    unittest.main()
