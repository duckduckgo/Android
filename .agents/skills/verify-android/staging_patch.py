#!/usr/bin/env python3
"""Finds the subscriptions staging patch on its Asana task and downloads it.

  staging_patch.py --out <dir> [--listing <attachments.json> --stories <stories.json>]
  staging_patch.py publish <patch> <PR number or url>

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
task, and checks pick() now picks it.
"""
import hashlib, json, os, re, subprocess, sys, tempfile, urllib.error, urllib.parse, urllib.request, uuid
from datetime import datetime, timedelta

TASK = "1210448620621729"
TASK_URL = f"https://app.asana.com/1/137249556945/project/1200163258163052/task/{TASK}"
API = "https://app.asana.com/api/1.0"


def die(msg):
    print(f"staging-patch: {msg}", file=sys.stderr)
    sys.exit(1)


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
            die(f"listing the task's {what} failed with the {source} token: {e}")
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


def merged_pr(ref):
    """The one PR publish is for, merged into develop, and the Asana task its body names."""
    p = subprocess.run(["gh", "pr", "view", ref, "--repo", "duckduckgo/Android", "--json",
                        "number,url,state,mergedAt,baseRefName,body,mergeCommit,commits"], capture_output=True, text=True)
    if p.returncode != 0:
        die(f"gh pr view {ref} failed: {p.stderr.strip()}")
    pr = json.loads(p.stdout)
    if pr.get("state") != "MERGED" or pr.get("baseRefName") != "develop":
        die(f"{pr['url']} is {pr.get('state', '?').lower()} into {pr.get('baseRefName')}, not merged into develop; "
            "publish after it merges")
    body = pr.get("body") or ""
    task = re.search(r"^(?:Asana|Task/Issue URL):\s*(https://app\.asana\.com/\S+)", body, re.M | re.I) \
        or re.search(r"https://app\.asana\.com/\S*/task/\d+\S*", body)
    if not task:
        die(f"{pr['url']} names no Asana task in its body, so there is nothing to name in the comment")
    pr["task_url"] = (task[1] if task.lastindex else task[0]).split("?")[0]
    return pr


def made_on_pr(repo, source, pr):
    """The patch was made on one of the PR's commits, or on code that already has the merged PR."""
    head = source.get("head") or ""
    if head in {c.get("oid") for c in pr.get("commits", [])}:
        return True
    merge = (pr.get("mergeCommit") or {}).get("oid")
    return bool(head and merge) and subprocess.run(
        ["git", "-C", repo, "merge-base", "--is-ancestor", merge, head], capture_output=True).returncode == 0


def post(path, body, content_type, tok):
    req = urllib.request.Request(f"{API}/{path}", data=body, method="POST",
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
            "Without --base, develop already has the PR's changes and refresh can't see the URLs it added")


def check_fits_develop(patch, source, pr):
    """Another PR may publish first, or develop may move, between refresh and publish."""
    made_from = pinned_origin(source)
    if not made_from:
        die(f"{os.path.basename(patch)} doesn't say which task attachment it came from: get the pinned patch with "
            f"verify.sh staging-patch and make it again {remake(pr)}")
    pinned, how = pick(fetch_listing(), fetch_stories())
    if pinned.get("gid") != made_from:
        die(f"{os.path.basename(patch)} was made from {source.get('from')} ({made_from}), but the task now uses "
            f"{pinned.get('name')} ({pinned.get('gid')}, {how}): make it again from that patch {remake(pr)}")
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
            "only a made patch is published")
    check_fits_develop(patch, source, pr)
    if not made_on_pr(repo_root(), source, pr):
        die(f"{os.path.basename(patch)} was made on {(source.get('head') or '?')[:10]}, which is neither a commit of "
            f"{pr['url']} nor after its merge: make it again {remake(pr)}")
    name = os.path.basename(patch)
    text = f"Updated patch after {pr['task_url']}"
    print(f"""Draft for {TASK_URL}
  file: {name}
  size: {len(data)} bytes
  sha256: {hashlib.sha256(data).hexdigest()}
  merged PR: {pr['url']} ({pr.get('mergedAt')})
  comment: {text}
  the comment is pinned, so verify.sh staging-patch picks this file from now on""")
    tok, source = token()
    print("Type yes to upload the patch and post the pinned comment: ", end="", flush=True)
    if sys.stdin.readline().strip() != "yes":
        die("nothing written")
    boundary = f"verify-android-{uuid.uuid4().hex}"
    safe = name.replace('"', "_").replace("\r", "_").replace("\n", "_")
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"parent\"\r\n\r\n{TASK}\r\n"
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{safe}\"\r\n"
            f"Content-Type: text/plain\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
    try:
        att = post("attachments", body, f"multipart/form-data; boundary={boundary}", tok)
    except RuntimeError as e:
        die(f"uploading {name} with the {source} token failed: {e}; nothing written")
    try:
        post(f"tasks/{TASK}/stories", json.dumps({"data": {"text": text, "is_pinned": True}}).encode(),
             "application/json", tok)
    except RuntimeError as e:
        die(f"uploaded {name} as attachment {att['gid']} but posting the pinned comment failed: {e}. "
            f"Pin a comment on {TASK_URL} by hand, or delete the attachment")
    stories = fetch_stories()
    picked, how = pick(fetch_listing(), stories)
    if picked.get("gid") != att["gid"] or how != "pinned":
        die(f"posted, but staging-patch now picks {picked.get('name')} ({picked.get('gid')}, {how}), not the upload "
            f"{att['gid']}: check {TASK_URL}")
    print(f"published {name} as attachment {att['gid']} with a pinned comment on {TASK_URL}")


def main(args):
    if args[:1] == ["publish"]:
        publish(args[1:])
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
