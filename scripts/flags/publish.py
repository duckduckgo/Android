#!/usr/bin/env python3
"""Publish a flag snapshot to the dedicated Git data branch without switching checkouts."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile


def encode(value):
    return (json.dumps(value, separators=(",", ":"), ensure_ascii=False) + "\n").encode("utf-8")


def version_order(version):
    match = re.fullmatch(r"(\d+)\.(\d+)\.(\d+)\.(\d+)-internal", version)
    if not match:
        raise ValueError(f"Unexpected Internal Release runtime version {version!r}")
    return tuple(int(part) for part in match.groups())


def latest_from_history(history):
    observed = {}
    for position, snapshot in enumerate(history):
        version = snapshot["version"]
        flags = []
        for flag in snapshot["flags"]:
            key = flag["feature"], flag["subfeature"]
            defaults = flag["default"], flag["internalAlwaysEnabled"]
            first_seen, last_changed, previous = observed.get(key, (None if position == 0 else version, None, defaults))
            if defaults != previous:
                last_changed = version
            observed[key] = first_seen, last_changed, defaults
            flags.append({**flag, "firstSeenVersion": first_seen, "lastChangedVersion": last_changed})
    return {**snapshot, "flags": flags}


def git(root, *args, data=None, index_path=None, allowed_codes=(0,)):
    env = None if index_path is None else {**os.environ, "GIT_INDEX_FILE": str(index_path)}
    result = subprocess.run(
        ["git", "-C", root, *args], input=data, capture_output=True, env=env,
    )
    if result.returncode not in allowed_codes:
        error = re.sub(r"https://[^/\s@]+@", "https://", result.stderr.decode("utf-8", errors="replace"))
        raise RuntimeError(f"git {args[0]} failed: {error.strip()}")
    return result


def remote_head(root, ref):
    result = git(root, "ls-remote", "--exit-code", "origin", ref, allowed_codes=(0, 2))
    return result.stdout.decode().split()[0] if result.returncode == 0 else None


def read_history(root, parent):
    if parent is None:
        return {}
    files = git(root, "ls-tree", "-r", "--name-only", parent, "--", "history").stdout.decode().splitlines()
    return {Path(path).stem: json.loads(git(root, "show", f"{parent}:{path}").stdout) for path in files}


def data_commit(root, parent, files, version):
    with tempfile.TemporaryDirectory() as temp_dir:
        index = Path(temp_dir) / "index"
        if parent:
            git(root, "read-tree", parent, index_path=index)
        for path, content in files.items():
            blob = git(root, "hash-object", "-w", "--stdin", data=encode(content)).stdout.decode().strip()
            git(root, "update-index", "--add", "--cacheinfo", "100644", blob, path, index_path=index)
        tree = git(root, "write-tree", index_path=index).stdout.decode().strip()
    if parent and tree == git(root, "rev-parse", f"{parent}^{{tree}}").stdout.decode().strip():
        return parent
    parent_arg = ("-p", parent) if parent else ()
    return git(root, "commit-tree", tree, *parent_arg, "-m", f"Index flags for {version}").stdout.decode().strip()


def publish(root, snapshot, preview):
    ref = "refs/heads/flags-data-preview" if preview else "refs/heads/flags-data"
    version = snapshot["version"]
    if not preview:
        version_order(version)

    for _ in range(5):
        parent = remote_head(root, ref)
        if parent:
            git(root, "fetch", "--no-tags", "--no-write-fetch-head", "origin", parent)

        files = {"latest.json": snapshot}
        if not preview:
            history = read_history(root, parent)
            if version in history and history[version] != snapshot:
                raise ValueError(f"Different snapshot already indexed for {version}")
            history[version] = snapshot
            files[f"history/{version}.json"] = snapshot
            files["latest.json"] = latest_from_history(history[key] for key in sorted(history, key=version_order))

        commit = data_commit(root, parent, files, version)
        if commit == parent:
            return

        # A regular push rejects the update if another publisher moved the branch.
        try:
            git(root, "push", "--quiet", "origin", f"{commit}:{ref}")
            return
        except RuntimeError:
            if remote_head(root, ref) == parent:
                raise
    raise RuntimeError(f"Could not publish {version}: {ref} kept changing")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("."))
    parser.add_argument("--snapshot", type=Path, required=True)
    parser.add_argument("--preview", action="store_true")
    args = parser.parse_args()
    snapshot = json.loads(args.snapshot.read_bytes())
    if snapshot["schemaVersion"] != 1 or not snapshot["flags"]:
        raise ValueError("Expected a non-empty schema version 1 snapshot")
    if args.preview and snapshot["version"] != f"preview-{snapshot['sha'][:12]}":
        raise ValueError("Expected a synthetic preview snapshot")
    publish(args.root, snapshot, args.preview)


if __name__ == "__main__":
    main()
