"""Unit tests for patch_refresh.py's --resolve: the engineer's choice for a step refresh can't carry. No git, no device.

  python3 -m pytest .agents/skills/verify-android/tests/test_patch_refresh.py
  python3 .agents/skills/verify-android/tests/test_patch_refresh.py     (without pytest)
"""
import io, json, os, sys, tempfile

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import patch_refresh as pr  # noqa: E402

FILE = "app/App.kt"
# The pinned patch switches off .penaltyDeath(); develop has since rewritten it as a listener that still kills the app.
PATCH = f"""--- a/{FILE}
+++ b/{FILE}
@@ -2,3 +2,3 @@
     .penaltyLog()
-    .penaltyDeath()
+    // .penaltyDeath()
     .build()
"""
DEVELOP = "    .detectAll()\n    .penaltyLog()\n    .penaltyListener { kill() }\n    .build()\n"
FIX = f"""--- a/{FILE}
+++ b/{FILE}
@@ -3 +3 @@
-    .penaltyListener {{ kill() }}
+    // .penaltyListener {{ kill() }}
"""


def run(steps, code=DEVELOP):
    """make() on a repo holding `code`, with these --resolve steps: (patched file, resolved) or the reason it stopped."""
    with tempfile.TemporaryDirectory() as repo:
        os.makedirs(os.path.join(repo, "app"))
        with open(os.path.join(repo, FILE), "w") as f:
            f.write(code)
        path = os.path.join(repo, "resolve.json")
        with open(path, "w") as f:
            json.dump({"steps": steps}, f)
        saved, sys.stderr = sys.stderr, io.StringIO()
        try:
            resolve = pr.read_resolve(path) if steps is not None else {}
            _, patched, _, resolved, _ = pr.make(repo, pr.parse(PATCH), {}, {}, resolve)
            return "".join(patched[FILE]), resolved
        except pr.Stop as e:
            return None, e.args[0][2]
        except SystemExit:
            return None, sys.stderr.getvalue()
        finally:
            sys.stderr = saved


def step(**kw):
    return {"file": FILE, "line": 2, "choice": "replace", "diff": FIX, "why": "listener still kills the app", **kw}


def test_without_a_choice_refresh_stops():
    code, why = run(None)
    assert code is None and "not a host rewrite" in why


def test_replace_applies_the_engineers_fix_and_records_it():
    code, resolved = run([step()])
    assert code == DEVELOP.replace("    .penaltyListener", "    // .penaltyListener")
    assert resolved == [f"{FILE} @@ -2: replaced by hand: listener still kills the app"]


def test_drop_leaves_the_code_as_it_is():
    code, resolved = run([step(choice="drop", diff=None, why="check removed")])
    assert code == DEVELOP and resolved == [f"{FILE} @@ -2: dropped by hand: check removed"]


def test_a_fix_that_no_longer_fits_stops():
    code, why = run([step()], code=DEVELOP.replace("kill()", "exit()"))
    assert code is None and "--resolve diff doesn't apply" in why


def test_a_step_refresh_did_not_need_is_refused():
    code, why = run([step()], code=DEVELOP.replace(".penaltyListener { kill() }", ".penaltyDeath()"))
    assert code is None and "steps refresh didn't need: app/App.kt:2" in why


def test_bad_resolve_files_are_refused():
    for bad in (step(choice="skip"), step(why=" "), step(diff=FIX.replace(FILE, "other.kt"))):
        code, why = run([bad])
        assert code is None and "can't read --resolve" in why


if __name__ == "__main__":
    tests = [(n, f) for n, f in sorted(globals().items()) if n.startswith("test_") and callable(f)]
    for n, f in tests:
        f()
        print(f"ok  {n}")
    print(f"{len(tests)} passed")
