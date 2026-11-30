#!/usr/bin/env python3
"""Finds the subscriptions staging patch on its Asana task and downloads it.

  staging_patch.py --out <dir> [--listing <attachments.json>]

The listing is the task's attachments as Asana returns them ({"data": [{gid, name, created_at, download_url}]}).
An agent passes the one its Asana connector fetched; without it this fetches the listing itself with
ASANA_ACCESS_TOKEN, else the macOS Keychain item "asana-access-token". Both paths pick the same patch: the newest
subscriptions-staging-YYYY-MM-DD.patch by the date in its name, then by upload time (the task holds two for one
day). Prints the patch path; a <patch>.source.json beside it names the attachment, for the build record.
"""
import json, os, re, subprocess, sys, urllib.parse, urllib.request

TASK = "1210448620621729"
NAME = re.compile(r"^subscriptions-staging-(\d{4}-\d{2}-\d{2})\.patch$")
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


def fetch_listing():
    tok, source = token()
    data, offset = [], None
    while True:
        q = {"parent": TASK, "opt_fields": "name,created_at,download_url", "limit": "100"}
        if offset:
            q["offset"] = offset
        req = urllib.request.Request(f"{API}/attachments?{urllib.parse.urlencode(q)}",
                                     headers={"Authorization": f"Bearer {tok}"})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                page = json.load(r)
        except Exception as e:
            die(f"listing the task's attachments failed with the {source} token: {e}")
        data += page.get("data", [])
        offset = (page.get("next_page") or {}).get("offset")
        if not offset:
            return {"data": data}


def pick(listing):
    found = [(NAME.match(a.get("name", "")).group(1), a.get("created_at", ""), a)
             for a in listing.get("data", []) if NAME.match(a.get("name", ""))]
    if not found:
        die(f"no subscriptions-staging-YYYY-MM-DD.patch on task {TASK}")
    return max(found, key=lambda f: (f[0], f[1]))[2]


def main(args):
    out, listing = None, None
    it = iter(args)
    for a in it:
        if a == "--out":
            out = next(it, None)
        elif a == "--listing":
            listing = next(it, None)
        else:
            die("usage: staging_patch.py --out <dir> [--listing <attachments.json>]")
    if not out:
        die("usage: staging_patch.py --out <dir> [--listing <attachments.json>]")
    data = json.load(open(listing)) if listing else fetch_listing()
    att = pick(data)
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
    json.dump({"task": TASK, "attachment": att["gid"], "name": att["name"], "created_at": att.get("created_at")},
              open(path + ".source.json", "w"))
    print(path)


if __name__ == "__main__":
    main(sys.argv[1:])
