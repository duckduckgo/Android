"""Unit tests for patch_refresh.py's carry of hunks that no longer apply: no git, no device.

  python3 -m pytest .agents/skills/verify-android/tests/test_patch_refresh.py
  python3 .agents/skills/verify-android/tests/test_patch_refresh.py     (without pytest)
"""
import io, os, sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import patch_refresh as pr  # noqa: E402

HOSTS = {"quack.duckduckgo.com": "quackdev.duckduckgo.com"}


def hunk(*lines):
    return pr.Hunk(1, 1, [pr.Line(x[0], x[1:] + "\n") for x in lines])


def carry(lines, h):
    saved, sys.stderr = sys.stderr, io.StringIO()
    try:
        return pr.carry("A.kt", lines, h, HOSTS), sys.stderr.getvalue()
    finally:
        sys.stderr = saved


DISABLE = hunk(" .penaltyLog()", "-    .penaltyDeath()", "+    // .penaltyDeath()", " .build()")


def test_commented_out_line_is_carried_when_the_line_is_there():
    lines = ["    .detectAll()\n", "    .penaltyDeath()\n", "    .build()\n"]
    summary, _ = carry(lines, DISABLE)
    assert lines[1] == "    // .penaltyDeath()\n"
    assert "1 rewritten" in summary


def test_commented_out_line_is_dropped_when_the_branch_deleted_it():
    lines = ["    .detectAll()\n", "    .penaltyLog()\n", "    .build()\n"]
    summary, err = carry(lines, DISABLE)
    assert lines == ["    .detectAll()\n", "    .penaltyLog()\n", "    .build()\n"]
    assert "1 missing" in summary and "line gone, not carried: .penaltyDeath()" in err


def test_host_rewrite_is_still_carried():
    lines = ['    @GET("https://quack.duckduckgo.com/api/a")\n']
    carry(lines, hunk('-    @GET("https://quack.duckduckgo.com/api/a")', '+    @GET("https://quackdev.duckduckgo.com/api/a")'))
    assert lines == ['    @GET("https://quackdev.duckduckgo.com/api/a")\n']


def test_other_edits_still_stop():
    for h in (hunk("-    .penaltyDeath()", "+    .penaltyLog()"),
              hunk("-    .penaltyDeath()", "+// .penaltyDeath()"),
              hunk("-    .penaltyDeath()", "+    // .penaltyDeath() // off")):
        try:
            carry(["    .penaltyDeath()\n"], h)
            assert False, "carry must stop"
        except pr.Stop as e:
            assert "not a host rewrite or a commented-out line" in e.args[0][2]


if __name__ == "__main__":
    tests = [(n, f) for n, f in sorted(globals().items()) if n.startswith("test_") and callable(f)]
    for n, f in tests:
        f()
        print(f"ok  {n}")
    print(f"{len(tests)} passed")
