#!/usr/bin/env python3
"""Finds the subscriptions staging patch on its Asana task and downloads it.

  staging_patch.py --out <dir> [--listing <attachments.json> --stories <stories.json>]

The listing is the task's attachments as Asana returns them ({"data": [{gid, name, created_at, download_url}]}),
the stories its comments ([{type, is_pinned, created_at}], bare or under "data"). An agent passes what its Asana
connector fetched; without them this fetches both itself with ASANA_ACCESS_TOKEN, else the macOS Keychain item
"asana-access-token". The team marks the patch to use by pinning its comment, which doesn't link to the file, so
this picks the .patch or .diff uploaded in the 5 minutes before the newest pinned comment, and falls back to the
newest one, with a warning, when nothing pinned matches. Prints the patch path; a <patch>.source.json beside it
names the attachment and how it was picked, for the build record.
"""
import json, os, subprocess, sys, urllib.parse, urllib.request
from datetime import datetime, timedelta

TASK = "1210448620621729"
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


def main(args):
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
