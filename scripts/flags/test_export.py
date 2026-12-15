import json
from pathlib import Path
import subprocess
import sys
import tempfile
import textwrap
import unittest

from export import BUNDLED_CONFIG


SCRIPTS = Path(__file__).resolve().parent


def git(root, *args):
    return subprocess.check_output(["git", "-C", root, *args], text=True, stderr=subprocess.PIPE).strip()


class ExportTest(unittest.TestCase):
    def write(self, name, content):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(textwrap.dedent(content), encoding="utf-8")

    def test_internal_source_declarations(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.root = Path(tmp)
            git(self.root, "init")
            git(self.root, "config", "user.name", "Fixture")
            git(self.root, "config", "user.email", "fixture@example.test")

            self.write("trigger/src/main/java/Trigger.kt", """
                package fixture.trigger

                import com.duckduckgo.codegen.annotations.ContributesRemoteFeature as Remote
                import fixture.api.Actual as Bound
                import fixture.keys.KEY

                @Remote(
                    scope = AppScope::class,
                    boundType = Bound::class,
                    featureName = KEY,
                )
                interface Trigger
            """)
            self.write("keys/src/main/kotlin/Keys.kt", """
                package fixture.keys

                const val KEY = "CaseSensitive"
            """)
            binding = "api/src/internal/kotlin/api/Actual.kt"
            self.write(binding, """
                package fixture.api

                import com.duckduckgo.feature.toggles.api.Toggle
                import com.duckduckgo.feature.toggles.api.Toggle.DefaultValue as Default
                import com.duckduckgo.feature.toggles.api.Toggle.InternalAlwaysEnabled as Always

                interface Actual {
                    @Toggle.DefaultValue(defaultValue = Toggle.DefaultFeatureValue.INTERNAL)
                    fun self(): Toggle

                    @Always
                    @Default(Toggle.DefaultFeatureValue.FALSE)
                    fun Marker(): Toggle

                    @Default(Toggle.DefaultFeatureValue.TRUE)
                    fun unbundled(): Toggle
                }
            """)
            local = "trigger/src/release/java/Own.kt"
            self.write(local, """
                package fixture.trigger

                import com.duckduckgo.codegen.annotations.ContributesRemoteFeature
                import com.duckduckgo.feature.toggles.api.Toggle
                import com.duckduckgo.feature.toggles.api.Toggle.DefaultFeatureValue.TRUE as ON

                // @ContributesRemoteFeature(AppScope::class, Unit::class, "comment")
                @ContributesRemoteFeature(AppScope::class, Unit::class, "own")
                interface Own {
                    @Toggle.DefaultValue(ON)
                    fun self(): Toggle
                }
            """)
            for excluded in ("test", "androidTest", "testInternal", "play", "fdroid", "debug", "internalDebug"):
                self.write(f"api/src/{excluded}/kotlin/api/Actual.kt", (self.root / binding).read_text())
                self.write(f"trigger/src/{excluded}/java/Own.kt", (self.root / local).read_text())
            self.write(BUNDLED_CONFIG, '{"features":{"CaseSensitive":{"features":{"Marker":{"state":"disabled"}}}}}')
            git(self.root, "add", ".")
            git(self.root, "commit", "-m", "Create Kotlin source fixture")
            source_sha = git(self.root, "rev-parse", "HEAD")
            output = self.root / "snapshot.json"
            version_file = self.root / "version.txt"
            version_file.write_text("5.100.0.21-internal\n")

            subprocess.run(
                [sys.executable, SCRIPTS / "export.py", "--root", self.root, "--version-file", version_file, "--output", output],
                check=True,
            )
            snapshot = json.loads(output.read_bytes())
            self.assertEqual((snapshot["schemaVersion"], snapshot["sha"], snapshot["version"]), (1, source_sha, "5.100.0.21-internal"))
            self.assertEqual(
                [(row["feature"], row["subfeature"], row["default"], row["internalAlwaysEnabled"],
                  row["file"], row["sourceSet"], row["bundled"]) for row in snapshot["flags"]],
                [
                    ("CaseSensitive", None, "INTERNAL", False, binding, "internal", True),
                    ("CaseSensitive", "Marker", "FALSE", True, binding, "internal", True),
                    ("CaseSensitive", "unbundled", "TRUE", False, binding, "internal", False),
                    ("own", None, "TRUE", False, local, "release", False),
                ],
            )
            self.assertTrue(all(row["firstSeenVersion"] is None and row["lastChangedVersion"] is None for row in snapshot["flags"]))


if __name__ == "__main__":
    unittest.main()
