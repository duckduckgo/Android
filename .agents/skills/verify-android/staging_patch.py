#!/usr/bin/env python3
"""Finds the subscriptions staging patch on its Asana task and downloads it.

  staging_patch.py --out <dir> [--listing <attachments.json> --stories <stories.json>]
  staging_patch.py publish <patch> <PR number or url>
  staging_patch.py remind <patch> <PR number or url>

The listing is the task's attachments as Asana returns them ({"data": [{gid, name, created_at, download_url}]}),
the stories its comments ([{type, is_pinned, created_at}], bare or under "data"). An agent passes what its Asana
connector fetched; without them this fetches both itself with ASANA_ACCESS_TOKEN, else the macOS Keychain item
"asana-access-token". The team marks the patch to use by pinning its comment, which doesn't link to the file, so
this picks the .patch or .diff uploaded in the 5 minutes before the newest pinned comment, and falls back to the
newest one, with a warning, when nothing pinned matches. Prints the patch path; a <patch>.source.json beside it
names the attachment and how it was picked, for the build record.

publish <patch> <PR> posts a patch made by patch_refresh.py on the task, once that one PR is merged into develop:
it refuses a patch that wasn't made on that PR's code or from the patch pinned now, or that doesn't apply to
origin/develop, prints the draft, asks for "yes" on stdin, uploads the file, pins a comment naming the PR's Asana
task, checks pick() now picks it (unpinning the comment if not), and completes the PR task's "publish" subtask if
there is one.

remind <patch> <PR> adds that subtask while the PR is open: under the PR's Asana task, assigned to whoever runs it,
blocked by the PR's task so Asana tells them when it is done, with the steps to publish. It prints the draft and
asks for "yes" first.
"""
import hashlib, html, json, os, re, subprocess, sys, tempfile, urllib.error, urllib.parse, urllib.request, uuid
from datetime import datetime, timedelta

# python3 -I leaves this folder off sys.path.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from staging_common import EXCLUDES, die, short  # noqa: E402

TASK = "1210448620621729"
TASK_URL = f"https://app.asana.com/1/137249556945/project/1200163258163052/task/{TASK}"
API = "https://app.asana.com/api/1.0"


def token():
    if os.environ.get("ASANA_ACCESS_TOKEN"):
        return os.environ["ASANA_ACCESS_TOKEN"], "ASANA_ACCESS_TOKEN"
    if sys.platform == "darwin":
        p = subprocess.run(["security", "find-generic-password", "-s", "asana-access-token", "-w"],
                           capture_output=True, text=True)
        if p.returncode == 0 and p.stdout.strip():
            return p.stdout.strip(), "Keychain"
    die("no Asana access: use the Asana connector and pass --listing, set ASANA_ACCESS_TOKEN (CI has the secret of "
        "that name), or store a personal access token with: security add-generic-password -s asana-access-token -a \"$USER\" -w")


class AsanaError(RuntimeError):
    """An Asana read failed: main() reports it, so callers that can carry on catch it."""


def fetch_all(path, params, what):
    tok, source = token()
    data, offset = [], None
    while True:
        q = dict(params, limit="100")
        if offset:
            q["offset"] = offset
        req = urllib.request.Request(f"{API}/{path}?{urllib.parse.urlencode(q)}",
                                     headers={"Authorization": f"Bearer {tok}"})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                page = json.load(r)
        except Exception as e:
            raise AsanaError(f"listing the task's {what} failed with the {source} token: {e}")
        data += page.get("data", [])
        offset = (page.get("next_page") or {}).get("offset")
        if not offset:
            return data


def fetch_listing():
    return {"data": fetch_all("attachments", {"parent": TASK, "opt_fields": "name,created_at,download_url"}, "attachments")}


def fetch_stories():
    return fetch_all(f"tasks/{TASK}/stories", {"opt_fields": "type,is_pinned,created_at"}, "comments")


def at(item):
    return datetime.fromisoformat(item["created_at"].replace("Z", "+00:00"))


def pick(listing, stories):
    patches = [a for a in listing.get("data", [])
               if a.get("created_at") and a.get("name", "").endswith((".patch", ".diff"))]
    if not patches:
        die(f"no .patch or .diff attached to task {TASK}")
    pinned = [s for s in stories if s.get("type") == "comment" and s.get("is_pinned") and s.get("created_at")]
    if pinned:
        comment = max(pinned, key=at)
        near = [a for a in patches if timedelta(0) <= at(comment) - at(a) <= timedelta(minutes=5)]
        if near:
            return max(near, key=at), "pinned"
    newest = max(patches, key=at)
    print(f"staging-patch: WARNING no patch found for a pinned comment; using the newest, {newest['name']}", file=sys.stderr)
    return newest, "newest (not pinned)"


def pr_info(ref):
    """The PR, with the Asana task its body names as task_url and task_gid."""
    p = subprocess.run(["gh", "pr", "view", ref, "--repo", "duckduckgo/Android", "--json",
                        "number,url,state,mergedAt,baseRefName,body,mergeCommit,commits"], capture_output=True, text=True)
    if p.returncode != 0:
        die(f"gh pr view {ref} failed: {p.stderr.strip()}")
    pr = json.loads(p.stdout)
    body = pr.get("body") or ""
    task = re.search(r"^(?:Asana|Task/Issue URL):\s*(https://app\.asana\.com/\S+)", body, re.M | re.I) \
        or re.search(r"https://app\.asana\.com/\S*/task/\d+\S*", body)
    if not task:
        die(f"{pr['url']} names no Asana task in its body: add its \"Asana:\" line to the PR description and run this again")
    pr["task_url"] = (task[1] if task.lastindex else task[0]).split("?")[0]
    gid = re.search(r"/task/(\d+)", pr["task_url"]) or re.search(r"(\d{12,})(?!.*\d{12,})", pr["task_url"])
    if not gid:
        die(f"no task id in {pr['task_url']}, the Asana link in {pr['url']}")
    pr["task_gid"] = gid[1]
    return pr


def pr_state(pr):
    """open, stacked (open on another branch), merged (into develop), merged_elsewhere or closed."""
    into_develop = pr.get("baseRefName") == "develop"
    if pr.get("state") == "MERGED":
        return "merged" if into_develop else "merged_elsewhere"
    if pr.get("state") == "OPEN":
        return "open" if into_develop else "stacked"
    return "closed"


def merged_elsewhere(pr):
    return (f"{pr['url']} was merged into {pr.get('baseRefName')}, not develop: publish with the PR that takes "
            f"{pr.get('baseRefName')} to develop, then complete this PR's publish subtask by hand")


def merged_pr(ref):
    """The one PR publish is for, merged into develop."""
    pr = pr_info(ref)
    state = pr_state(pr)
    if state == "merged_elsewhere":
        die(merged_elsewhere(pr))
    if state != "merged":
        die(f"{pr['url']} is {state}, not merged into develop" + (": publish after it merges" if state != "closed" else ""))
    return pr


def subtask_name(pr):
    return f"Publish the subscriptions staging patch after #{pr['number']} merges"


def open_subtasks(pr):
    """The PR task's unfinished publish subtasks."""
    subs = fetch_all(f"tasks/{pr['task_gid']}/subtasks", {"opt_fields": "name,completed"}, "subtasks")
    return [t for t in subs if t.get("name") == subtask_name(pr) and not t.get("completed")]


def diff_changes(text):
    """{(path, "+" or "-", line)} in a git diff, read from its headers so a "+++ " line of content isn't a path."""
    found, path, old_path, in_header = set(), None, None, False
    for line in text.splitlines():
        if line.startswith("diff --git "):
            in_header = True
        elif in_header and line.startswith("--- "):
            old_path = line[6:].split("\t")[0] if line.startswith("--- a/") else None
        elif in_header and line.startswith("+++ "):
            path = line[6:].split("\t")[0] if line.startswith("+++ b/") else old_path
        elif line.startswith("@@"):
            in_header = False
        elif not in_header and path and line[:1] in "+-":
            found.add((path, line[0], line[1:]))
    return found


def made_on_pr(repo, source, pr):
    """None when refresh compared code that holds all of the PR with code from before it, else why not.

    Each line the merge added or removed must be changed the same way in refresh's diff; after the merge, only added
    lines still in head count, since later PRs may have changed them. GitHub's commit list can't say: after a squash
    merge a stacked PR lists its parent's commits too.
    """
    head, base = source.get("head") or "", source.get("base") or ""
    merge = (pr.get("mergeCommit") or {}).get("oid")
    if not (head and base and merge):
        return "its .source.json or the PR doesn't say which code it compared"
    if source.get("dirty") is not False:
        return "it was made with uncommitted changes in the checkout (or by a refresh that didn't record them)"

    def git(*args):
        return subprocess.run(["git", "-C", repo, *args], capture_output=True, text=True, errors="surrogateescape")
    for commit in (head, base, merge):
        if git("cat-file", "-e", f"{commit}^{{commit}}").returncode != 0:
            return (f"commit {commit[:10]} isn't in this checkout (fetch it with git fetch origin develop "
                    f"pull/{pr['number']}/head)")

    def has(commit, ancestor):
        rc = git("merge-base", "--is-ancestor", ancestor, commit).returncode
        if rc not in (0, 1):
            die(f"git merge-base --is-ancestor {ancestor[:10]} {commit[:10]} failed; nothing written")
        return rc == 0
    if base == head or not has(head, base):
        return f"its base {base[:10]} isn't an earlier commit than {head[:10]}, so refresh compared unrelated code"
    if has(base, merge):
        return f"its base {base[:10]} already has the PR, so refresh couldn't see what the PR adds"

    def changes(old, new):
        out = git("-c", "core.quotePath=false", "diff", "-U0", "--no-color", "--no-ext-diff", "--no-renames", old, new,
                  "--", ".", *EXCLUDES)
        if out.returncode != 0:
            die(f"git diff {old[:10]} {new[:10]} failed: {out.stderr.strip()}; nothing written")
        return diff_changes(out.stdout)
    missing = changes(f"{merge}^", merge) - changes(base, head)
    if has(head, merge):
        # Later PRs may have changed the PR's lines: only an added line still in head shows refresh missed it.
        def lines_at_head(path, cache={}):
            if path not in cache:
                shown = git("show", f"{head}:{path}")
                cache[path] = set(shown.stdout.splitlines()) if shown.returncode == 0 else set()
            return cache[path]
        missing = {(path, sign, text) for path, sign, text in missing if sign == "+" and text in lines_at_head(path)}
    if not missing:
        return None
    path, sign, text = sorted(missing)[0]
    commits = [c.get("oid") for c in pr.get("commits", [])]
    why = (f"an earlier commit of the PR ({head[:10]})" if head in commits[:-1] else
           f"{base[:10]}..{head[:10]}, which leaves out {len(missing)} line(s) the PR changed")
    return f"it was made on {why}, for example in {path}: {sign}{text.strip()[:80]!r}"


def post(path, body, content_type, tok, method="POST"):
    req = urllib.request.Request(f"{API}/{path}", data=body, method=method,
                                 headers={"Authorization": f"Bearer {tok}", "Content-Type": content_type})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.load(r)["data"]
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"{e.code} {e.read().decode(errors='replace')[:500]}")
    except Exception as e:
        raise RuntimeError(str(e))


def pinned_origin(source):
    """The task attachment a made patch descends from, through any refresh of a refresh."""
    seen = 0
    while isinstance(source, dict) and seen < 20:
        if source.get("attachment"):
            return source["attachment"]
        source, seen = source.get("from_source"), seen + 1
    return None


def repo_root():
    return subprocess.run(["git", "-C", os.path.dirname(os.path.abspath(__file__)), "rev-parse", "--show-toplevel"],
                          capture_output=True, text=True).stdout.strip()


def remake(pr):
    """How to make the patch again on develop: from the commit before the merge, or develop's changes hide the PR's."""
    merge = ((pr.get("mergeCommit") or {}).get("oid") or "<the PR's merge commit>")[:12]
    return (f"on develop: P=$(verify.sh staging-patch), then P=$(verify.sh staging-patch refresh \"$P\" --base {merge}^). "
            "Without --base, develop already has the PR's changes and refresh can't see the URLs it added. If the patch "
            "has a .resolve.json beside it, pass that too with --resolve")


def check_fits_develop(patch, source, pr, ours=frozenset()):
    """Another PR may publish first, or develop may move, between refresh and publish."""
    made_from = pinned_origin(source)
    if not made_from:
        die(f"{os.path.basename(patch)} doesn't say which task attachment it came from: get the pinned patch with "
            f"verify.sh staging-patch and make it again {remake(pr)}")
    pinned, how = pick(fetch_listing(), fetch_stories())
    if not current(how, pinned, source, ours):
        die(f"{os.path.basename(patch)} was made from {source.get('from')} ({made_from}), but the task now uses "
            f"{pinned.get('name')} ({pinned.get('gid')}, {how}): make it again from that patch {remake(pr)}. If refresh "
            "then says that patch fits, it already covers the PR: complete the PR task's publish subtask by hand")
    check_applies(patch, pr)


def check_applies(patch, pr):
    repo = repo_root()
    fetch = subprocess.run(["git", "-C", repo, "fetch", "-q", "origin", "develop"], capture_output=True, text=True)
    if fetch.returncode != 0:
        die(f"git fetch origin develop failed: {fetch.stderr.strip()}")
    # A throwaway index holding origin/develop lets git apply check the patch without a checkout.
    with tempfile.TemporaryDirectory() as tmp:
        env = dict(os.environ, GIT_INDEX_FILE=os.path.join(tmp, "index"))
        for cmd in (["read-tree", "origin/develop"], ["apply", "--cached", "--check", "--whitespace=nowarn", os.path.abspath(patch)]):
            p = subprocess.run(["git", "-C", repo, *cmd], capture_output=True, text=True, env=env)
            if p.returncode != 0:
                die(f"{os.path.basename(patch)} doesn't apply to origin/develop: {p.stderr.strip()}. Make it again "
                    f"{remake(pr)}")


def uploaded_before(listing, name, data, pinned_gid):
    """The task's attachments with this name and these bytes, left by earlier runs, newest first."""
    same = []
    for att in listing.get("data", []):
        if att.get("name") != name:
            continue
        try:
            with urllib.request.urlopen(att["download_url"], timeout=60) as r:
                bytes_there = r.read()
        except Exception as e:
            die(f"{name} is already on {TASK_URL} ({att.get('gid')}), and downloading it to compare failed: {e}")
        if bytes_there != data:
            live = ", the patch staging builds use now" if att.get("gid") == pinned_gid else ""
            die(f"another {name} is already on {TASK_URL} ({att.get('gid')}{live}): copy this patch and its "
                ".source.json to a new name, such as one ending -2.patch, and publish that")
        same.append(att)
    return sorted(same, key=at, reverse=True)


def current(how, picked, source, ours):
    """Whether the patch staging builds use now is the one this patch was made from. Without a pin marking a file
    they take the newest, which may be this patch's own upload from a failed run."""
    return picked.get("gid") == pinned_origin(source) or (how != "pinned" and picked.get("gid") in ours)


def complete_subtasks(pr, tok):
    try:
        for sub in open_subtasks(pr):
            post(f"tasks/{sub['gid']}", json.dumps({"data": {"completed": True}}).encode(), "application/json", tok, "PUT")
            print(f"completed the subtask \"{sub['name']}\" ({sub['gid']})")
    except RuntimeError as e:
        print(f"staging-patch: completing the publish subtask failed ({e}); run publish again, or complete it by hand",
              file=sys.stderr)


def publish(args):
    if len(args) != 2:
        die("usage: staging_patch.py publish <patch> <PR number or url>")
    patch, ref = args
    if not os.path.isfile(patch):
        die(f"no patch at {patch}")
    pr = merged_pr(ref)
    data = open(patch, "rb").read()
    if b"com.duckduckgo.dev.android" not in data:
        die(f"{patch} doesn't set applicationId com.duckduckgo.dev.android: not a subscriptions staging patch")
    source = json.load(open(patch + ".source.json")) if os.path.isfile(patch + ".source.json") else {}
    if not source.get("generated"):
        die(f"{patch} wasn't made by verify.sh staging-patch refresh (no generated .source.json beside it); "
            "only a made patch is published. If refresh said the pinned patch fits, there is nothing to publish")
    # The PR in the name keeps two PRs published on the same day apart.
    base, ext = os.path.splitext(os.path.basename(patch))
    name = f"{base}-pr{pr['number']}{ext}"
    listing = fetch_listing()
    pinned, how = pick(listing, fetch_stories())
    earlier = uploaded_before(listing, name, data, pinned.get("gid"))
    if how == "pinned" and pinned.get("gid") in {a["gid"] for a in earlier}:
        # A file published for an earlier PR can match too: it must still cover this one.
        why = made_on_pr(repo_root(), source, pr)
        if why:
            die(f"{name} is the patch staging builds use now, but it doesn't cover all of {pr['url']}: {why}. "
                f"Make one that does {remake(pr)}")
        print(f"{name} is already published as attachment {pinned['gid']} with a pinned comment on {TASK_URL}")
        if open_subtasks(pr):
            tok, _ = token()
            print("Type yes to complete the PR task's publish subtask: ", end="", flush=True)
            if sys.stdin.readline().strip() != "yes":
                die("nothing written")
            complete_subtasks(pr, tok)
        return
    ours = {a["gid"] for a in earlier}
    check_fits_develop(patch, source, pr, ours)
    why = made_on_pr(repo_root(), source, pr)
    if why:
        die(f"{name} doesn't cover all of {pr['url']}: {why}. Make it again {remake(pr)}")
    text = f"Updated patch after {pr['task_url']}"
    print(f"""Draft for {TASK_URL}
  file: {name}
  size: {len(data)} bytes
  sha256: {hashlib.sha256(data).hexdigest()}
  merged PR: {pr['url']} ({pr.get('mergedAt')})
  comment: {text}
  the comment is pinned, so verify.sh staging-patch picks this file from now on""")
    if earlier:
        print(f"  an earlier run left {name} on the task ({', '.join(a['gid'] for a in earlier)}): this uploads it "
              "again, and you can delete the old one")
    tok, tok_source = token()
    print("Type yes to upload the patch and post the pinned comment: ", end="", flush=True)
    if sys.stdin.readline().strip() != "yes":
        die("nothing written")
    listing = fetch_listing()
    pinned, how = pick(listing, fetch_stories())
    earlier = uploaded_before(listing, name, data, pinned.get("gid"))
    if how == "pinned" and pinned.get("gid") in {a["gid"] for a in earlier}:
        die(f"while waiting for yes, someone pinned {name} ({pinned.get('gid')}): nothing written. Run publish again "
            "to complete the PR task's publish subtask")
    if not current(how, pinned, source, ours | {a["gid"] for a in earlier}):
        die(f"while waiting for yes, the task started using {pinned.get('name')} ({pinned.get('gid')}, {how}): "
            f"nothing written. Make it again from that patch {remake(pr)}")
    boundary = f"verify-android-{uuid.uuid4().hex}"
    safe = name.replace('"', "_").replace("\r", "_").replace("\n", "_")
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"parent\"\r\n\r\n{TASK}\r\n"
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{safe}\"\r\n"
            f"Content-Type: text/plain\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
    try:
        att = post("attachments", body, f"multipart/form-data; boundary={boundary}", tok)
    except RuntimeError as e:
        die(f"uploading {name} with the {tok_source} token failed: {e}. Nothing is pinned: run publish again (if "
            "Asana stored the file anyway, it names the copy you can delete)")
    try:
        story = post(f"tasks/{TASK}/stories", json.dumps({"data": {"text": text, "is_pinned": True}}).encode(),
                     "application/json", tok)
    except RuntimeError as e:
        die(f"{name} is attachment {att['gid']} but posting the pinned comment failed: {e}. Run publish again: it "
            "checks whether the comment landed, and uploads the patch again if not")
    picked, how = pick(fetch_listing(), fetch_stories())
    if picked.get("gid") != att["gid"] or how != "pinned":
        try:
            post(f"stories/{story['gid']}", json.dumps({"data": {"is_pinned": False}}).encode(), "application/json",
                 tok, "PUT")
            undone = "so it unpinned the comment"
            try:
                now, now_how = pick(fetch_listing(), fetch_stories())
                undone += f": staging builds now use {now.get('name')} ({now.get('gid')}, {now_how})"
            except AsanaError:
                pass
        except (RuntimeError, KeyError) as e:
            undone = f"and unpinning the comment failed ({e}): unpin it by hand"
        die(f"after posting, staging-patch picked {picked.get('name')} ({picked.get('gid')}, {how}), not the upload "
            f"{att['gid']}, {undone}. Check {TASK_URL}, then run publish again")
    print(f"published {name} as attachment {att['gid']} with a pinned comment on {TASK_URL}")
    complete_subtasks(pr, tok)


def remind(args):
    if len(args) != 2:
        die("usage: staging_patch.py remind <patch> <PR number or url>")
    patch, ref = args
    if not os.path.isfile(patch):
        die(f"no patch at {patch}")
    source = json.load(open(patch + ".source.json")) if os.path.isfile(patch + ".source.json") else {}
    if not source.get("generated"):
        die(f"{patch} wasn't made by verify.sh staging-patch refresh: this PR doesn't need a new patch")
    pr = pr_info(ref)
    state = pr_state(pr)
    if state == "merged":
        die(f"{pr['url']} is already merged into develop: publish the patch now with verify.sh staging-patch publish")
    if state == "merged_elsewhere":
        die(f"{pr['url']} was merged into {pr.get('baseRefName')}, not develop: no subtask needed, publish with the PR "
            f"that takes {pr.get('baseRefName')} to develop")
    if state == "closed":
        die(f"{pr['url']} is closed: it needs no subtask")
    stacked = state == "stacked"
    if stacked:
        print(f"staging-patch: {pr['url']} is stacked on {pr.get('baseRefName')}: publish with it once GitHub moves it "
              "to develop and it merges there; the subtask says so", file=sys.stderr)
    name = subtask_name(pr)
    existing = open_subtasks(pr)
    if existing:
        sub = existing[0]
        url = f"https://app.asana.com/0/0/{sub['gid']}/f"
        deps = fetch_all(f"tasks/{sub['gid']}/dependencies", {"opt_fields": "gid"}, "publish subtask's blockers")
        if any(d.get("gid") == pr["task_gid"] for d in deps):
            print(f"already there: \"{name}\" {url}")
            return
        print(f"already there: \"{name}\" {url}, but not blocked by the PR's task")
        tok, _ = token()
        print("Type yes to block it by the PR's task: ", end="", flush=True)
        if sys.stdin.readline().strip() != "yes":
            die("nothing written")
        block(sub["gid"], pr, url, tok)
        return
    v = ".agents/skills/verify-android/verify.sh"
    why = "; ".join(f"{r['rule']}, {short(r['detail'])}" for r in source.get("rules", [])[:3]) or "the pinned patch doesn't fit"
    e = lambda t: html.escape(t, quote=False)
    base = f"--base &quot;$(gh pr view {pr['number']} --repo duckduckgo/Android --json mergeCommit -q .mergeCommit.oid)^&quot;"
    notes = (f"<body>{e(pr['url'])} needs a new subscriptions staging patch ({e(why)}). After it merges, publish the "
             "patch so everyone's staging builds pick it up:\n<ol>"
             f"<li>Publish the patch made on the PR's branch: <code>{v} staging-patch publish &quot;{e(os.path.abspath(patch))}&quot; "
             f"{pr['number']}</code>. It shows a preview, posts only after you type yes, and then completes this subtask.</li>"
             "<li>If that file is gone, or publish refuses it, make it again on develop from the commit before the merge, "
             f"then publish it: <code>P=$({v} staging-patch)</code>, <code>P=$({v} staging-patch refresh &quot;$P&quot; {base})"
             f"</code>, <code>{v} staging-patch publish &quot;$P&quot; {pr['number']}</code>. Without --base, develop already "
             "has the PR's changes and refresh can't see what it added.</li></ol>"
             + (f"This PR is stacked on <code>{e(pr.get('baseRefName'))}</code>. When the PR below it merges, GitHub moves "
                "it to develop; publish with it once it merges there. If it was merged into that branch instead, publish "
                "with the PR that took it to develop and complete this subtask by hand: that publish only completes its "
                "own PR's subtask.\n" if stacked else "")
             + "If the PR is closed without merging, complete this subtask.</body>")
    print(f"""Draft for {pr['task_url']}
  subtask: {name}
  assignee: you (the Asana token's owner)
  blocked by: the PR's task, so Asana tells you when it is completed
  notes: {pr['url']} needs a new subscriptions staging patch ({why}), then how to publish it: the patch made on the branch, or one made again on develop with --base""")
    tok, source_name = token()
    print("Type yes to create the subtask: ", end="", flush=True)
    if sys.stdin.readline().strip() != "yes":
        die("nothing written")
    try:
        sub = post(f"tasks/{pr['task_gid']}/subtasks",
                   json.dumps({"data": {"name": name, "html_notes": notes, "assignee": "me"}}).encode(), "application/json", tok)
    except RuntimeError as err:
        die(f"creating the subtask with the {source_name} token failed: {err}; nothing written")
    url = f"https://app.asana.com/0/0/{sub['gid']}/f"
    print(f"created {url}, assigned to you")
    block(sub["gid"], pr, url, tok)


def block(sub_gid, pr, url, tok):
    try:
        post(f"tasks/{sub_gid}/addDependencies", json.dumps({"data": {"dependencies": [pr["task_gid"]]}}).encode(),
             "application/json", tok)
    except RuntimeError as err:
        die(f"blocking {url} by the PR's task failed ({err}): run remind again to retry")
    print(f"blocked {url} by the PR's task")


def main(args):
    try:
        run(args)
    except AsanaError as e:
        die(str(e))


def run(args):
    if args[:1] == ["publish"]:
        publish(args[1:])
        return
    if args[:1] == ["remind"]:
        remind(args[1:])
        return
    usage = "usage: staging_patch.py --out <dir> [--listing <attachments.json> --stories <stories.json>]"
    out, listing, stories = None, None, None
    it = iter(args)
    for a in it:
        if a == "--out":
            out = next(it, None)
        elif a == "--listing":
            listing = next(it, None)
        elif a == "--stories":
            stories = next(it, None)
        else:
            die(usage)
    if not out or bool(listing) != bool(stories):
        die(usage + " (--listing and --stories go together)")
    data = json.load(open(listing)) if listing else fetch_listing()
    comments = json.load(open(stories)) if stories else fetch_stories()
    if isinstance(comments, dict):
        comments = comments.get("data", [])
    att, picked = pick(data, comments)
    if not att.get("download_url"):
        die(f"attachment {att.get('gid')} has no download_url (list it with opt_fields name,created_at,download_url)")
    # Each attachment in its own folder: a downloaded file is untrusted data and never shares a folder with scripts.
    folder = os.path.join(out, att["gid"])
    os.makedirs(folder, exist_ok=True)
    path = os.path.join(folder, att["name"])
    if not os.path.exists(path):
        try:
            with urllib.request.urlopen(att["download_url"], timeout=60) as r, open(path + ".part", "wb") as f:
                f.write(r.read())
        except Exception as e:
            die(f"downloading {att['name']} failed: {e} (download URLs expire; list the attachments again)")
        os.replace(path + ".part", path)
    if "com.duckduckgo.dev.android" not in open(path, errors="replace").read():
        die(f"{path} doesn't set applicationId com.duckduckgo.dev.android: not the staging patch this tool expects")
    json.dump({"task": TASK, "attachment": att["gid"], "name": att["name"], "created_at": att.get("created_at"),
               "picked": picked},
              open(path + ".source.json", "w"))
    print(path)


if __name__ == "__main__":
    main(sys.argv[1:])
