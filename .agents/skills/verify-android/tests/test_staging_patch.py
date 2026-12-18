"""Unit tests for staging_patch.py's publish gate and reruns: no device, no network, no Asana.

  python3 -m pytest .agents/skills/verify-android/tests/test_staging_patch.py
  python3 .agents/skills/verify-android/tests/test_staging_patch.py     (without pytest)
"""
import io, json, os, subprocess, sys, tempfile
from datetime import datetime, timedelta, timezone

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import staging_patch as sp  # noqa: E402


class Repo:
    """A throwaway git repo with squash merges, like duckduckgo/Android."""

    def __init__(self, path):
        self.path = path
        self.git("init", "-q", "-b", "develop")
        self.git("config", "user.email", "test@example.com")
        self.git("config", "user.name", "test")

    def git(self, *args):
        # The user's global config (signing, hooks) must not change or block these commits.
        env = dict(os.environ, GIT_CONFIG_GLOBAL=os.devnull, GIT_CONFIG_NOSYSTEM="1")
        return subprocess.run(["git", "-C", self.path, *args], capture_output=True, text=True, check=True,
                              env=env).stdout.strip()

    def commit(self, name, lines):
        with open(os.path.join(self.path, name), "w") as f:
            f.write("\n".join(lines) + "\n")
        self.git("add", ".")
        self.git("commit", "-qm", f"{name}: {lines[-1]}")
        return self.git("rev-parse", "HEAD")

    def squash(self, branch):
        self.git("checkout", "-q", "develop")
        self.git("merge", "-q", "--squash", branch)
        self.git("commit", "-qm", f"squash {branch}")
        return self.git("rev-parse", "HEAD")


def made_on(repo, head, base, merge, commits=(), dirty=False):
    pr = {"number": 1, "mergeCommit": {"oid": merge}, "commits": [{"oid": c} for c in commits]}
    return sp.made_on_pr(repo.path, {"head": head, "base": base, "dirty": dirty}, pr)


def with_pr(test):
    """develop d0, then a PR with two commits (the second adds a URL), squash-merged as m, then develop moves on."""
    def run():
        with tempfile.TemporaryDirectory() as tmp:
            r = Repo(tmp)
            d0 = r.commit("Api.kt", ["base"])
            r.git("checkout", "-qb", "pr")
            c1 = r.commit("Api.kt", ["base", "fun a()"])
            c2 = r.commit("Api.kt", ["base", "fun a()", "val url = \"https://quack.duckduckgo.com/new\""])
            m = r.squash("pr")
            later = r.commit("Api.kt", ["base", "fun a(x: Int)", "val url = \"https://quack.duckduckgo.com/new\""])
            test(r, d0, c1, c2, m, later)
    run.__name__ = test.__name__
    return run


@with_pr
def test_branch_last_commit_passes(r, d0, c1, c2, m, later):
    assert made_on(r, c2, d0, m, [c1, c2]) is None


@with_pr
def test_develop_after_merge_with_base_before_it_passes(r, d0, c1, c2, m, later):
    assert made_on(r, m, d0, m, [c1, c2]) is None
    assert made_on(r, later, d0, m, [c1, c2]) is None  # a later PR edited one of its lines


@with_pr
def test_develop_without_base_is_refused(r, d0, c1, c2, m, later):
    assert "isn't an earlier commit" in made_on(r, later, later, m, [c1, c2])
    assert "already has the PR" in made_on(r, later, m, m, [c1, c2])


@with_pr
def test_earlier_commit_or_partway_base_is_refused(r, d0, c1, c2, m, later):
    assert "an earlier commit of the PR" in made_on(r, c1, d0, m, [c1, c2])
    assert "leaves out" in made_on(r, c2, c1, m, [c1, c2])


@with_pr
def test_dirty_or_missing_commit_is_refused(r, d0, c1, c2, m, later):
    assert "uncommitted changes" in made_on(r, c2, d0, m, [c1, c2], dirty=True)
    assert "isn't in this checkout" in made_on(r, "0" * 40, d0, m, [c1, c2])


def test_stacked_pr_made_on_parent_branch_passes():
    with tempfile.TemporaryDirectory() as tmp:
        r = Repo(tmp)
        r.commit("Api.kt", ["base"])
        r.git("checkout", "-qb", "parent")
        p1 = r.commit("Parent.kt", ["parent"])
        r.git("checkout", "-qb", "child")
        c1 = r.commit("Child.kt", ["val url = \"https://quack.duckduckgo.com/child\""])
        r.squash("parent")
        m = r.squash("child")
        # After the parent's squash merge, GitHub lists the parent's commits in the child PR too.
        assert made_on(r, c1, p1, m, [p1, c1]) is None


def test_diff_changes_reads_paths_from_headers():
    diff = "\n".join([
        "diff --git a/a.kt b/a.kt", "--- a/a.kt", "+++ b/a.kt", "@@ -1,0 +2,2 @@",
        "+++ not a header", "+val url = 1",
        "diff --git a/gone.kt b/gone.kt", "--- a/gone.kt", "+++ /dev/null", "@@ -1 +0,0 @@", "-old",
        "diff --git a/café b.kt b/café b.kt", "--- a/café b.kt\t", "+++ b/café b.kt\t", "@@ -0,0 +1 @@", "+x",
    ])
    assert sp.diff_changes(diff) == {("a.kt", "+", "++ not a header"), ("a.kt", "+", "val url = 1"),
                                     ("gone.kt", "-", "old"), ("café b.kt", "+", "x")}


T0 = datetime(2026, 12, 4, 10, tzinfo=timezone.utc)


def iso(t):
    return t.isoformat().replace("+00:00", "Z")


class Body(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *exc):
        pass


class Asana:
    """The staging patch task, its PR task's subtasks and a clock, as publish sees them through the API."""

    def __init__(self):
        self.now, self.atts, self.files, self.stories, self.writes = T0, [], {}, [], []
        self.open_subtasks = [{"gid": "s1", "name": "publish"}]
        self.fail_comment, self.lose_comment_reply, self.on_comment = False, False, None

    def attach(self, name, data, when, pin=False):
        gid = f"a{len(self.atts) + 1}"
        self.atts.append({"gid": gid, "name": name, "created_at": iso(when), "download_url": gid})
        self.files[gid] = data
        if pin:
            self.comment(when + timedelta(seconds=5))
        return gid

    def comment(self, when):
        story = {"gid": f"c{len(self.stories) + 1}", "type": "comment", "is_pinned": True, "created_at": iso(when)}
        self.stories.append(story)
        return story

    def picked(self):
        return sp.pick({"data": self.atts}, self.stories)

    def post(self, path, body, content_type, tok, method="POST"):
        if path == "attachments":
            name = body.split(b'filename="')[1].split(b'"')[0].decode()
            data = body.split(b"Content-Type: text/plain\r\n\r\n")[1].rsplit(b"\r\n--", 1)[0]
            gid = self.attach(name, data, self.now)
            self.writes.append(("upload", gid))
            return dict(self.atts[-1])
        if path == f"tasks/{sp.TASK}/stories":
            if self.fail_comment:
                raise RuntimeError("500")
            if self.on_comment:
                self.on_comment()
            story = self.comment(self.now)
            self.writes.append(("pin", story["gid"]))
            if self.lose_comment_reply:
                raise RuntimeError("timed out")
            return dict(story)
        if path.startswith("stories/"):
            gid = path.split("/")[1]
            next(s for s in self.stories if s["gid"] == gid)["is_pinned"] = False
            self.writes.append(("unpin", gid))
            return {}
        if path.startswith("tasks/"):
            self.open_subtasks = []
            self.writes.append(("complete", path.split("/")[1]))
            return {}
        raise AssertionError(path)


def publish(asana, patch, pr, made_on_pr=lambda repo, source, pr: None, stories=None):
    """Runs publish, answering yes; returns its stderr, or None when it succeeded."""
    stubs = {
        "merged_pr": lambda ref: pr,
        "fetch_listing": lambda: {"data": [dict(a) for a in asana.atts]},
        "fetch_stories": stories or (lambda: [dict(s) for s in asana.stories]),
        "token": lambda: ("token", "test"),
        "post": asana.post,
        "open_subtasks": lambda pr: list(asana.open_subtasks),
        "check_applies": lambda patch, pr: None,
        "made_on_pr": made_on_pr,
        "repo_root": lambda: "",
    }
    saved = {k: getattr(sp, k) for k in stubs}
    saved_io = sys.stdin, sys.stdout, sys.stderr, sp.urllib.request.urlopen
    for k, v in stubs.items():
        setattr(sp, k, v)
    sys.stdin, sys.stdout, sys.stderr = io.StringIO("yes\n"), io.StringIO(), io.StringIO()
    sp.urllib.request.urlopen = lambda url, timeout=0: Body(asana.files[url])
    try:
        sp.publish([patch, "1"])
        return None
    except SystemExit:
        return sys.stderr.getvalue()
    finally:
        for k, v in saved.items():
            setattr(sp, k, v)
        sys.stdin, sys.stdout, sys.stderr, sp.urllib.request.urlopen = saved_io


PR = {"number": 2, "url": "https://github.com/duckduckgo/Android/pull/2", "task_url": "https://app.asana.com/0/0/2",
      "mergeCommit": {"oid": "m"}, "commits": []}


def with_patch(test, pinned=True):
    """A made patch p.patch, from the origin attachment, pinned unless the task has no pinned patch."""
    def run():
        with tempfile.TemporaryDirectory() as tmp:
            asana = Asana()
            origin = asana.attach("staging.patch", b"old", T0 - timedelta(hours=1), pin=pinned)
            patch = os.path.join(tmp, "p.patch")
            with open(patch, "wb") as f:
                f.write(b"applicationId com.duckduckgo.dev.android\n")
            with open(patch + ".source.json", "w") as f:
                json.dump({"generated": True, "attachment": origin, "head": "h", "base": "b", "dirty": False}, f)
            test(asana, patch, origin)
    run.__name__ = test.__name__
    return run


@with_patch
def test_published_patch_must_still_cover_a_later_pr(asana, patch, origin):
    with tempfile.TemporaryDirectory() as tmp:
        r = Repo(tmp)
        d0 = r.commit("Api.kt", ["base"])
        r.git("checkout", "-qb", "a")
        a1 = r.commit("Api.kt", ["base", "val a = \"https://quack.duckduckgo.com/a\""])
        m_a = r.squash("a")
        r.git("checkout", "-qb", "b")
        b1 = r.commit("Api.kt", ["base", "val a = \"https://quack.duckduckgo.com/a\"", "val b = \"https://quack.duckduckgo.com/b\""])
        m_b = r.squash("b")
        with open(patch + ".source.json") as f:
            source = json.load(f)
        source.update(head=a1, base=d0)
        with open(patch + ".source.json", "w") as f:
            json.dump(source, f)
        asana.attach("p-pr2.patch", open(patch, "rb").read(), T0 - timedelta(minutes=30), pin=True)
        made = sp.made_on_pr
        real = lambda repo, source, pr: made(r.path, source, pr)
        later = dict(PR, mergeCommit={"oid": m_b}, commits=[{"oid": b1}])
        assert "doesn't cover all of" in publish(asana, patch, later, real)
        assert asana.writes == []
        assert publish(asana, patch, dict(PR, mergeCommit={"oid": m_a}, commits=[{"oid": a1}]), real) is None
        assert asana.writes == [("complete", "s1")]


@with_patch
def test_rerun_after_comment_failure_uploads_again_then_says_published(asana, patch, origin):
    asana.fail_comment = True
    assert "posting the pinned comment failed" in publish(asana, patch, PR)
    asana.fail_comment, asana.now = False, asana.now + timedelta(minutes=2)
    assert publish(asana, patch, PR) is None
    assert [w[0] for w in asana.writes] == ["upload", "upload", "pin", "complete"]
    assert asana.picked() == (asana.atts[-1], "pinned")
    asana.open_subtasks = [{"gid": "s1", "name": "publish"}]
    assert publish(asana, patch, PR) is None
    assert [w[0] for w in asana.writes] == ["upload", "upload", "pin", "complete", "complete"]


def test_rerun_after_comment_failure_with_nothing_pinned():
    def body(asana, patch, origin):
        asana.fail_comment = True
        assert "posting the pinned comment failed" in publish(asana, patch, PR)
        assert asana.picked() == (asana.atts[-1], "newest (not pinned)")
        asana.fail_comment, asana.now = False, asana.now + timedelta(minutes=2)
        assert publish(asana, patch, PR) is None
        assert [w[0] for w in asana.writes] == ["upload", "upload", "pin", "complete"]
        assert asana.picked() == (asana.atts[-1], "pinned")
    with_patch(body, pinned=False)()


def test_rollback_names_what_builds_use_after_unpinning():
    def body(asana, patch, origin):
        def race():
            asana.attach("q.patch", b"x", asana.now + timedelta(seconds=1))
            asana.now += timedelta(seconds=2)
        asana.on_comment = race
        assert "staging builds now use q.patch" in publish(asana, patch, PR)
    with_patch(body, pinned=False)()


@with_patch
def test_rerun_pins_a_new_upload_over_an_older_copy_and_a_newer_unpinned_patch(asana, patch, origin):
    data = open(patch, "rb").read()
    asana.attach("p-pr2.patch", data, T0)
    other = asana.attach("q.patch", b"applicationId com.duckduckgo.dev.android other", T0 + timedelta(minutes=1))
    asana.now = T0 + timedelta(minutes=3)
    assert publish(asana, patch, PR) is None
    picked, how = asana.picked()
    assert asana.writes[0][0] == "upload" and picked["gid"] == asana.writes[0][1] and picked["gid"] != other


@with_patch
def test_comment_that_landed_without_a_reply_is_not_uploaded_again(asana, patch, origin):
    asana.lose_comment_reply = True
    assert "checks whether the comment landed" in publish(asana, patch, PR)
    asana.lose_comment_reply = False
    assert publish(asana, patch, PR) is None
    assert [w[0] for w in asana.writes] == ["upload", "pin", "complete"]


@with_patch
def test_someone_pinning_this_file_during_the_wait_is_not_overwritten(asana, patch, origin):
    asana.attach("p-pr2.patch", open(patch, "rb").read(), T0)
    calls = {"n": 0}

    def fetch_stories():
        calls["n"] += 1
        if calls["n"] == 3:  # the read after yes: someone pinned the earlier upload meanwhile
            asana.comment(T0 + timedelta(seconds=10))
        return [dict(s) for s in asana.stories]
    assert "someone pinned p-pr2.patch" in publish(asana, patch, PR, stories=fetch_stories)
    assert asana.writes == []


@with_patch
def test_unpins_when_the_pin_marks_another_patch(asana, patch, origin):
    def race():
        asana.attach("q.patch", b"x", asana.now + timedelta(seconds=1))
        asana.now += timedelta(seconds=2)
    asana.on_comment = race
    assert "unpinned the comment" in publish(asana, patch, PR)
    assert [w[0] for w in asana.writes] == ["upload", "pin", "unpin"]
    assert asana.picked() == (asana.atts[0], "pinned")


def test_uploaded_before_matches_name_and_bytes():
    files = {"1": b"same", "2": b"other"}
    real = sp.urllib.request.urlopen
    sp.urllib.request.urlopen = lambda url, timeout=0: Body(files[url])
    try:
        listing = {"data": [{"gid": "1", "name": "p.patch", "download_url": "1", "created_at": "2026-12-04T10:00:00Z"},
                            {"gid": "2", "name": "q.patch", "download_url": "2", "created_at": "2026-12-04T10:00:00Z"}]}
        assert [a["gid"] for a in sp.uploaded_before(listing, "p.patch", b"same", None)] == ["1"]
        assert sp.uploaded_before(listing, "r.patch", b"same", None) == []
        try:
            sp.uploaded_before(listing, "q.patch", b"same", "2")
            assert False, "a same-name file with other bytes must be refused"
        except SystemExit:
            pass
    finally:
        sp.urllib.request.urlopen = real


def test_asana_read_failures_end_at_main():
    def failing(*args, **kwargs):
        raise sp.AsanaError("listing the task's subtasks failed")
    saved, saved_err = sp.fetch_all, sys.stderr
    sp.fetch_all, sys.stderr = failing, io.StringIO()
    try:
        sp.complete_subtasks({"task_gid": "1", "number": 1}, "token")  # reports and carries on
        assert "complete it by hand" in sys.stderr.getvalue()
        try:
            sp.main(["--out", tempfile.gettempdir()])
            assert False, "main must stop on an Asana read failure"
        except SystemExit:
            assert "listing the task's subtasks failed" in sys.stderr.getvalue()
    finally:
        sp.fetch_all, sys.stderr = saved, saved_err


def test_pr_state():
    assert sp.pr_state({"state": "OPEN", "baseRefName": "develop"}) == "open"
    assert sp.pr_state({"state": "OPEN", "baseRefName": "feature/parent"}) == "stacked"
    assert sp.pr_state({"state": "MERGED", "baseRefName": "develop"}) == "merged"
    assert sp.pr_state({"state": "MERGED", "baseRefName": "feature/parent"}) == "merged_elsewhere"
    assert sp.pr_state({"state": "CLOSED", "baseRefName": "develop"}) == "closed"


if __name__ == "__main__":
    tests = [(n, f) for n, f in sorted(globals().items()) if n.startswith("test_") and callable(f)]
    for n, f in tests:
        f()
        print(f"ok  {n}")
    print(f"{len(tests)} passed")
