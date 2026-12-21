from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


PUBLISH = Path(__file__).resolve().with_name("publish.py")
PRODUCTION = "refs/heads/flags-data"
PREVIEW = "refs/heads/flags-data-preview"
VERSION_1 = "5.3.0.1-internal"
VERSION_2 = "5.3.0.2-internal"
VERSION_10 = "5.3.0.10-internal"


def git(root, *args):
    return subprocess.check_output(["git", "-C", root, *args], text=True, stderr=subprocess.PIPE).strip()


def flag(feature, default="FALSE", forced=False):
    return {
        "feature": feature,
        "subfeature": None,
        "default": default,
        "internalAlwaysEnabled": forced,
        "file": "module/src/main/kotlin/Feature.kt",
        "sourceSet": "main",
        "bundled": False,
        "firstSeenVersion": None,
        "lastChangedVersion": None,
    }


class PublishTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.remote = self.root / "origin.git"
        self.checkout = self.root / "android"
        git(self.root, "init", "--bare", self.remote)
        git(self.root, "init", self.checkout)
        git(self.checkout, "config", "user.name", "Fixture")
        git(self.checkout, "config", "user.email", "fixture@example.test")
        git(self.checkout, "remote", "add", "origin", self.remote)
        git(self.checkout, "commit", "--allow-empty", "-m", "Android source")
        self.source = git(self.checkout, "rev-parse", "HEAD")

    def publish(self, version, *flags, preview=False, check=True):
        snapshot = self.root / f"{version}.json"
        snapshot.write_text(json.dumps({"schemaVersion": 1, "version": version, "sha": self.source, "flags": flags}))
        options = ["--preview"] if preview else []
        return subprocess.run(
            [sys.executable, PUBLISH, "--root", self.checkout, "--snapshot", snapshot, *options],
            check=check, capture_output=True,
        )

    def read(self, ref, path="latest.json"):
        return json.loads(git(self.remote, "show", f"{ref}:{path}"))

    def test_history_replays_older_uploads_and_preserves_flags_that_return(self):
        self.publish(VERSION_10, flag("A", forced=True), flag("B", "INTERNAL"), flag("X", "TRUE"))
        self.publish(VERSION_1, flag("A"), flag("X"))
        self.publish(VERSION_2, flag("A", forced=True), flag("B", "INTERNAL"))
        latest = self.read(PRODUCTION)
        self.assertEqual(latest["version"], VERSION_10)
        self.assertEqual(
            {row["feature"]: (row["firstSeenVersion"], row["lastChangedVersion"]) for row in latest["flags"]},
            {"A": (None, VERSION_2), "B": (VERSION_2, None), "X": (None, VERSION_10)},
        )
        self.assertEqual(self.read(PRODUCTION, f"history/{VERSION_1}.json")["flags"], [flag("A"), flag("X")])
        head = git(self.remote, "rev-parse", PRODUCTION)
        self.publish(VERSION_2, flag("A", forced=True), flag("B", "INTERNAL"))
        self.assertEqual(git(self.remote, "rev-parse", PRODUCTION), head)
        self.assertNotEqual(self.publish(VERSION_2, flag("A"), check=False).returncode, 0)
        self.assertEqual(git(self.remote, "rev-parse", PRODUCTION), head)
        self.assertEqual(git(self.checkout, "rev-parse", "HEAD"), self.source)
        self.assertEqual(git(self.checkout, "status", "--porcelain"), "")

    def test_preview_has_an_independent_branch(self):
        self.publish(VERSION_1, flag("production"))
        production = git(self.remote, "rev-parse", PRODUCTION)
        version = f"preview-{self.source[:12]}"
        self.publish(version, flag("preview"), preview=True)

        self.assertEqual(git(self.remote, "rev-parse", PRODUCTION), production)
        self.assertEqual(git(self.remote, "ls-tree", "--name-only", PREVIEW), "latest.json")
        self.assertEqual(self.read(PREVIEW)["version"], version)
        self.assertEqual(self.read(PREVIEW)["flags"], [flag("preview")])

    def test_concurrent_publications_retain_both_versions(self):
        hook = self.remote / "hooks/pre-receive"
        hook.write_text("#!/bin/sh\nsleep 1\n")
        hook.chmod(0o755)
        with ThreadPoolExecutor(max_workers=2) as workers:
            first = workers.submit(self.publish, VERSION_1, flag("first"))
            second = workers.submit(self.publish, VERSION_2, flag("second"))
            first.result()
            second.result()
        self.assertEqual(self.read(PRODUCTION, f"history/{VERSION_1}.json")["flags"], [flag("first")])
        self.assertEqual(self.read(PRODUCTION, f"history/{VERSION_2}.json")["flags"], [flag("second")])
        self.assertEqual(self.read(PRODUCTION)["version"], VERSION_2)


if __name__ == "__main__":
    unittest.main()
