#!/usr/bin/env python3
"""Makes a subscriptions staging patch that fits this branch, when the pinned one doesn't.

  patch_refresh.py --repo <repo> --out <dir> <patch> [--base <ref>] [--resolve <file.json>]

Three rules say the pinned patch doesn't fit: it doesn't apply to the working tree, the branch removes a line
the patch removes too, or the branch adds a URL on a host the patch points at staging, in a module the patch edits.
Two warnings change nothing: such a URL in another module, and a URL added to a file where the patch adds
environment=staging. The branch is the working tree against <base> (default: the merge-base with origin/develop),
untracked files included, agent tooling folders left out. With no rule fired this prints the pinned patch's path.
Otherwise it applies the patch in Python, carries a failing hunk only when all its changes are host rewrites, points
every remaining URL on a rewritten host at staging (in the patched files and on the branch's added lines in the
modules the patch edits), and writes <out>/subscriptions-staging-<today>.patch with a .source.json and a
.pr-note.md beside it: a Description line for whoever merges and Steps to test for reviewers, to paste into the PR.
Anything unclear stops and writes nothing. A step it can't carry stops with `can't carry`; the engineer's choice
for it, in a --resolve file, replaces or drops that step, and is recorded in the .source.json and the PR note.
No network: it reads the repo and runs git.
"""
import datetime, difflib, json, os, re, subprocess, sys, tempfile
from typing import NamedTuple

# python3 -I leaves this folder off sys.path.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from staging_common import EXCLUDES, die, short  # noqa: E402

RULES = ("doesn't apply", "edits a patched line", "adds a URL on a rewritten host")
WARNINGS = ("URL on a rewritten host outside the patched modules", "URL added where the patch adds environment=staging")
STAGING_QUERY = "environment=staging"
URL_LIKE = re.compile(r"https://|\$\{[^}]*url[^}]*\}", re.IGNORECASE)
URL_HOST = re.compile(r"https://([^/\"'?:\s]+)")
HUNK_HEADER = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")


class Line(NamedTuple):
    tag: str   # ' ', '-' or '+'
    text: str  # with its line ending; none on a last line without one


class Hunk(NamedTuple):
    old_start: int
    new_start: int
    lines: list


class FilePatch(NamedTuple):
    path: str
    hunks: list
    creates: bool
    deletes: bool


class Finding(NamedTuple):
    rule: str
    detail: str


class Stop(Exception):
    pass


def split_lines(text):
    parts = text.split("\n")
    return [p + "\n" for p in parts[:-1]] + ([parts[-1]] if parts[-1] else [])


def read_text(path):
    with open(path, encoding="utf-8", errors="surrogateescape", newline="") as f:
        return f.read()


def header_path(raw, index_path):
    p = raw.rstrip("\r\n").split("\t")[0].strip()
    if p == "/dev/null" or p == index_path:
        return p
    return p[2:] if p.startswith(("a/", "b/")) else p


def parse(text):
    """FilePatches of a git or IntelliJ ("Index:", "(revision ...)") unified diff."""
    lines, files, index_path, i = split_lines(text), [], None, 0
    while i < len(lines):
        line = lines[i]
        if line.startswith("Index: "):
            index_path = line[7:].strip()
        elif line.startswith("diff --git "):
            index_path = None
        elif line.startswith("--- ") and i + 1 < len(lines) and lines[i + 1].startswith("+++ "):
            old, new = header_path(line[4:], index_path), header_path(lines[i + 1][4:], index_path)
            files.append(FilePatch(new if new != "/dev/null" else old, [], old == "/dev/null", new == "/dev/null"))
            i += 2
            continue
        elif (m := HUNK_HEADER.match(line)) and files:
            old_left = int(m[2]) if m[2] is not None else 1
            new_left = int(m[4]) if m[4] is not None else 1
            body, i = [], i + 1
            while (old_left > 0 or new_left > 0) and i < len(lines):
                raw = lines[i]
                if raw.startswith("\\"):
                    i += 1
                    continue
                tag, text_ = (raw[0], raw[1:]) if raw[:1] in (" ", "-", "+") else (" ", raw[len(raw.rstrip("\r\n")):])
                body.append(Line(tag, text_))
                old_left -= tag != "+"
                new_left -= tag != "-"
                i += 1
            if old_left > 0 or new_left > 0:
                raise ValueError(f"{files[-1].path}: hunk @@ -{m[1]} ends early")
            if i < len(lines) and lines[i].startswith("\\") and body:
                body[-1] = Line(body[-1].tag, body[-1].text.rstrip("\n"))
                i += 1
            files[-1].hunks.append(Hunk(int(m[1]), int(m[3]), body))
            continue
        i += 1
    return files


def host_map(patch):
    """{old host: new host} from the patch's -/+ pairs that differ only by their https hosts."""
    hosts = {}
    for fp in patch:
        for h in fp.hunks:
            for minus, plus in pairs(h):
                a, b = URL_HOST.findall(minus), URL_HOST.findall(plus)
                if len(a) != len(b) or a == b:
                    continue
                swap = dict((x, y) for x, y in zip(a, b) if x != y)
                if URL_HOST.sub(lambda m: "https://" + swap.get(m[1], m[1]), minus) != plus:
                    continue
                for old, new in swap.items():
                    if hosts.setdefault(old, new) != new:
                        die(f"the patch points {old} at both {hosts[old]} and {new}")
    return hosts


def runs(hunk):
    """Each change in a hunk as (removed lines, added lines)."""
    out, minus, plus = [], [], []
    for line in hunk.lines + [Line(" ", "")]:
        if line.tag == "-" and plus:
            out.append((minus, plus))
            minus, plus = [], []
        if line.tag == "-":
            minus.append(line.text)
        elif line.tag == "+":
            plus.append(line.text)
        elif minus or plus:
            out.append((minus, plus))
            minus, plus = [], []
    return out


def modules(patch):
    """Top-level folders the patch edits, such as app and subscriptions."""
    return {fp.path.split("/")[0] for fp in patch}


def staging_query_files(patch):
    """Files where the patch adds environment=staging to web URLs."""
    return {fp.path for fp in patch for h in fp.hunks for x in h.lines if x.tag == "+" and STAGING_QUERY in x.text}


def pairs(hunk):
    return [p for minus, plus in runs(hunk) if len(minus) == len(plus) for p in zip(minus, plus)]


def rewrite(text, hosts):
    return URL_HOST.sub(lambda m: "https://" + hosts.get(m[1], m[1]), text)


def git(repo, *args, check=True):
    p = subprocess.run(["git", "-C", repo, *args], capture_output=True, text=True, errors="surrogateescape")
    if check and p.returncode != 0:
        die(f"git {' '.join(args)} failed: {p.stderr.strip()}")
    return p


def branch_changes(repo, base):
    """(removed, added) by the branch: removed {path: [text]}, added {path: [(line number, text)]}."""
    diff = git(repo, "diff", "-U0", "--no-color", "--no-ext-diff", "--no-renames", base, "--", ".", *EXCLUDES).stdout
    removed, added = {}, {}
    for fp in parse(diff):
        for h in fp.hunks:
            n = h.new_start
            for line in h.lines:
                if line.tag == "-":
                    removed.setdefault(fp.path, []).append(line.text)
                else:
                    added.setdefault(fp.path, []).append((n, line.text))
                    n += 1
    untracked = git(repo, "ls-files", "-z", "--others", "--exclude-standard", "--", ".", *EXCLUDES).stdout
    for path in filter(None, untracked.split("\0")):
        text = read_text(os.path.join(repo, path))
        if "\0" not in text:
            added[path] = list(enumerate(split_lines(text), 1))
    return removed, added


def detect(repo, patch_path, patch, hosts, removed, added):
    """(findings, warnings): findings make a new patch, warnings are for a person to check."""
    findings, warnings, mods, query_files = [], [], modules(patch), staging_query_files(patch)
    check = git(repo, "apply", "--check", "--whitespace=nowarn", patch_path, check=False)
    if check.returncode != 0:
        failed = re.findall(r"patch failed: (\S+)", check.stderr) or [check.stderr.strip()]
        findings += [Finding(RULES[0], f) for f in failed]
    for fp in patch:
        theirs = {t.rstrip("\r\n") for h in fp.hunks for t in (x.text for x in h.lines if x.tag == "-")}
        for t in removed.get(fp.path, []):
            if t.rstrip("\r\n") in theirs:
                findings.append(Finding(RULES[1], f"{fp.path}: {t.strip()}"))
    for path, lines in added.items():
        for n, t in lines:
            for host in URL_HOST.findall(t):
                if host in hosts:
                    if path.split("/")[0] in mods:
                        findings.append(Finding(RULES[2], f"{path}:{n} https://{host}"))
                    else:
                        warnings.append(Finding(WARNINGS[0], f"{path}:{n} https://{host} stays as it is"))
            if path in query_files and URL_LIKE.search(t) and STAGING_QUERY not in t:
                warnings.append(Finding(WARNINGS[1], f"{path}:{n} {t.strip()}"))
    return findings, warnings


def find_block(lines, block, want):
    hits = [i for i in range(len(lines) - len(block) + 1) if lines[i:i + len(block)] == block]
    return min(hits, key=lambda i: abs(i - want)) if hits else None


def carry(path, lines, hunk, hosts):
    """Replays a hunk that no longer applies, when all its changes are 1:1 host rewrites."""
    def stop(reason):
        raise Stop((path, hunk, reason))
    todo = []
    for minus, plus in runs(hunk):
        if len(minus) != len(plus):
            stop(f"{len(minus)} removed and {len(plus)} added lines are not one host rewrite each")
        for m, p in zip(minus, plus):
            if m == p or rewrite(m, hosts) != p:
                stop(f"not a host rewrite: {m.strip()}")
            todo.append((m, p))
    done = {"rewritten": 0, "already": 0, "missing": 0}
    for m, p in todo:
        n = lines.count(m)
        if n == 1:
            lines[lines.index(m)] = p
            done["rewritten"] += 1
        elif n == 0 and p in lines:
            done["already"] += 1
        elif n == 0:
            done["missing"] += 1
            print(f"staging-patch: {path} hunk @@ -{hunk.old_start}: line gone, not carried: {m.strip()}", file=sys.stderr)
        else:
            stop(f"the line is there {n} times: {m.strip()}")
    return f"{path} @@ -{hunk.old_start}: " + ", ".join(f"{v} {k}" for k, v in done.items() if v)


def read_resolve(path):
    """{(file, line): step} from a --resolve file: the engineer's choice for each step refresh couldn't carry."""
    try:
        steps = json.load(open(path))["steps"]
        out = {}
        for st in steps:
            if st["choice"] not in ("replace", "drop") or not str(st.get("why", "")).strip():
                raise ValueError(f"step {st.get('file')}:{st.get('line')} needs choice replace or drop, and why")
            if st["choice"] == "replace":
                st["fix"] = [fp for fp in parse(st["diff"]) if fp.hunks]
                if not st["fix"] or any(fp.path != st["file"] for fp in st["fix"]):
                    raise ValueError(f"step {st['file']}:{st['line']}: diff must edit {st['file']} only")
            out[(st["file"], int(st["line"]))] = st
        return out
    except (OSError, KeyError, TypeError, ValueError) as e:
        die(f"can't read --resolve {path}: {e}")


def resolve_step(path, lines, hunk, step):
    """Applies the engineer's choice in place of a step refresh couldn't carry."""
    if step["choice"] == "replace":
        for fix in step["fix"][0].hunks:
            old = [x.text for x in fix.lines if x.tag != "+"]
            at = find_block(lines, old, fix.old_start - 1)
            if at is None:
                raise Stop((path, hunk, f"the --resolve diff doesn't apply at @@ -{fix.old_start}"))
            lines[at:at + len(old)] = [x.text for x in fix.lines if x.tag != "-"]
    done = {"replace": "replaced", "drop": "dropped"}[step["choice"]]
    return f"{path} @@ -{hunk.old_start}: {done} by hand: {step['why'].strip()}"


def make(repo, patch, hosts, added, resolve=None):
    """(original, patched) contents by path, carried hunks, steps resolved by hand and sweep rewrites."""
    original, patched, carried, rewrites, mods = {}, {}, [], [], modules(patch)
    resolve, resolved = dict(resolve or {}), []
    for fp in patch:
        if fp.creates or fp.deletes:
            raise Stop((fp.path, fp.hunks[0], "the patch creates or deletes this file; refresh handles edits only"))
        full = os.path.join(repo, fp.path)
        if fp.path not in patched:
            if not os.path.isfile(full):
                raise Stop((fp.path, fp.hunks[0], "the file is gone"))
            original[fp.path] = split_lines(read_text(full))
            patched[fp.path] = list(original[fp.path])
        lines, delta = patched[fp.path], 0
        for h in fp.hunks:
            old = [x.text for x in h.lines if x.tag != "+"]
            new = [x.text for x in h.lines if x.tag != "-"]
            at = find_block(lines, old, h.old_start - 1 + delta)
            if at is None and (fp.path, h.old_start) in resolve:
                resolved.append(resolve_step(fp.path, lines, h, resolve.pop((fp.path, h.old_start))))
            elif at is None:
                carried.append(carry(fp.path, lines, h, hosts))
            else:
                lines[at:at + len(old)] = new
                delta += len(new) - len(old)

    def sweep(path, numbers):
        lines = patched[path]
        for n in numbers:
            new = rewrite(lines[n - 1], hosts)
            if new != lines[n - 1]:
                for a, b in zip(URL_HOST.findall(lines[n - 1]), URL_HOST.findall(new)):
                    if a != b:
                        rewrites.append(f"{path}:{n} {a}->{b}")
                lines[n - 1] = new

    for path in list(patched):
        sweep(path, range(1, len(patched[path]) + 1))
    for path, lines in sorted(added.items()):
        if path in patched or path.split("/")[0] not in mods or not any(h in hosts for _, t in lines for h in URL_HOST.findall(t)):
            continue
        original[path] = split_lines(read_text(os.path.join(repo, path)))
        patched[path] = list(original[path])
        sweep(path, [n for n, _ in lines])
    if resolve:
        die("--resolve has steps refresh didn't need: " + ", ".join(f"{f}:{n}" for f, n in resolve) +
            ". Use the file and line from the can't carry message")
    return original, patched, carried, resolved, rewrites


def range_of(start, length):
    begin = start + 1 if length else start
    return f"{begin}" if length == 1 else f"{begin},{length}"


def render(original, patched, order, title):
    out = [f"{title}\n"]
    for path in order:
        a, b = original[path], patched[path]
        if a == b:
            continue
        out += [f"diff --git a/{path} b/{path}\n", f"--- a/{path}\n", f"+++ b/{path}\n"]
        for group in difflib.SequenceMatcher(None, a, b, autojunk=False).get_grouped_opcodes(3):
            i1, i2, j1, j2 = group[0][1], group[-1][2], group[0][3], group[-1][4]
            out.append(f"@@ -{range_of(i1, i2 - i1)} +{range_of(j1, j2 - j1)} @@\n")
            for op, x1, x2, y1, y2 in group:
                body = [(" ", t) for t in a[x1:x2]] if op == "equal" else \
                    [("-", t) for t in a[x1:x2]] + [("+", t) for t in b[y1:y2]]
                for tag, t in body:
                    out.append(tag + t if t.endswith("\n") else f"{tag}{t}\n\\ No newline at end of file\n")
    return "".join(out)


def pr_note(findings, warnings, resolved=()):
    v = ".agents/skills/verify-android/verify.sh"
    fired = [f"{f.rule}, `{short(f.detail)}`" for f in findings[:3]] + \
        ([f"and {len(findings) - 3} more"] if len(findings) > 3 else [])
    lines = ["### Description (or Scope)", "",
             f"**Staging patch:** this PR needs a new subscriptions staging patch ({'; '.join(fired)}). After merge, "
             f"publish the patch made on this branch with `{v} staging-patch publish \"$P\" <this PR>` so everyone's "
             "staging builds pick it up. To make it again on develop, pass `--base <the PR's merge commit>^` to refresh: "
             "without it, develop already has this PR's changes and refresh can't see them. If this PR is stacked on "
             "another PR's branch, make it with `--base <that branch>`, or the rules fire on the other PR's changes. If "
             "that PR needs a new patch too, publish it first and make this one from the newly pinned patch. Once this "
             "branch is rebased onto develop, drop `--base`. When the PR is open, the author runs "
             f"`{v} staging-patch remind \"$P\" <this PR>` once, for an Asana subtask that says when to publish."]
    if resolved:
        lines += ["", "Steps the engineer decided (refresh couldn't carry them; remaking the patch needs the same "
                  "`--resolve` file, saved beside it):"] + [f"- `{short(r)}`" for r in resolved]
    if warnings:
        lines += ["", "Check by hand:"] + [f"- {w.rule}: `{short(w.detail)}`" for w in warnings]
    lines += ["", "### Steps to test this PR", "", "_Staging build_",
              f"- [ ] `P=$({v} staging-patch)`, then `P=$({v} staging-patch refresh \"$P\")` (with `--base <the parent branch>` if this PR is "
              f"stacked): it prints "
              f"`rule fired: {findings[0].rule}` and writes `subscriptions-staging-<date>.patch`",
              f"- [ ] `{v} build --staging \"$P\"` builds, and subscriptions work on a test account", ""]
    return "\n".join(lines)


def main(args):
    usage = "usage: patch_refresh.py --repo <repo> --out <dir> <patch> [--base <ref>] [--resolve <file.json>]"
    opts, patch_path = {}, None
    it = iter(args)
    for a in it:
        if a in ("--repo", "--out", "--base", "--resolve"):
            opts[a] = next(it, None) or die(usage)
        elif a.startswith("-") or patch_path:
            die(usage)
        else:
            patch_path = a
    repo, out, base = opts.get("--repo"), opts.get("--out"), opts.get("--base")
    if not (repo and out and patch_path):
        die(usage)
    if not os.path.isfile(patch_path):
        die(f"no patch at {patch_path}")
    repo = git(repo, "rev-parse", "--show-toplevel").stdout.strip()
    patch_abs = os.path.abspath(patch_path)
    head = git(repo, "rev-parse", "HEAD").stdout.strip()
    dirty = bool(git(repo, "status", "--porcelain", "--", ".", *EXCLUDES).stdout.strip())
    base_sha = git(repo, "rev-parse", f"{base}^{{commit}}").stdout.strip() if base else \
        git(repo, "merge-base", "origin/develop", "HEAD").stdout.strip()

    try:
        patch = parse(read_text(patch_abs))
    except ValueError as e:
        die(f"can't read {patch_path}: {e}")
    if not patch:
        die(f"{patch_path} has no file changes")
    hosts = host_map(patch)
    resolve = read_resolve(opts["--resolve"]) if opts.get("--resolve") else {}
    removed, added = branch_changes(repo, base_sha)
    findings, warnings = detect(repo, patch_abs, patch, hosts, removed, added)
    for f in findings:
        print(f"staging-patch: rule fired: {f.rule}: {f.detail}", file=sys.stderr)
    for w in warnings:
        print(f"staging-patch: check by hand: {w.rule}: {w.detail}", file=sys.stderr)
    if not findings:
        print("staging-patch: the pinned patch fits this branch", file=sys.stderr)
        print(patch_path)
        return

    try:
        original, patched, carried, resolved, rewrites = make(repo, patch, hosts, added, resolve)
    except Stop as e:
        path, hunk, reason = e.args[0]
        print(f"staging-patch: can't carry {path} hunk @@ -{hunk.old_start}: {reason}", file=sys.stderr)
        for line in hunk.lines:
            if line.tag != " ":
                print(f"  {line.tag}{line.text.rstrip()}", file=sys.stderr)
        print(f"staging-patch: ask the engineer how to handle this step, then run refresh again with --resolve "
              f"(file {path}, line {hunk.old_start}): see When refresh can't carry a step in subscriptions.md",
              file=sys.stderr)
        sys.exit(1)
    for r in rewrites:
        print(f"staging-patch: rewrote {r}", file=sys.stderr)

    order = list(dict.fromkeys(fp.path for fp in patch)) + sorted(p for p in patched if p not in {fp.path for fp in patch})
    name = os.path.basename(patch_abs)
    text = render(original, patched, order, f"verify-android staging-patch refresh of {name} for {head[:10]}")
    os.makedirs(out, exist_ok=True)
    target = os.path.join(os.path.abspath(out), f"subscriptions-staging-{datetime.date.today().isoformat()}.patch")
    fd, tmp = tempfile.mkstemp(dir=os.path.dirname(target), suffix=".patch.part")
    with os.fdopen(fd, "w", encoding="utf-8", errors="surrogateescape", newline="") as f:
        f.write(text)
    check = git(repo, "apply", "--check", "--whitespace=nowarn", tmp, check=False)
    if check.returncode != 0:
        os.unlink(tmp)
        die(f"bug: the made patch doesn't apply: {check.stderr.strip()}")
    source_path = patch_abs + ".source.json"
    source = {
        "generated": True,
        "from": name,
        "from_source": json.load(open(source_path)) if os.path.isfile(source_path) else None,
        "rules": [f._asdict() for f in findings],
        "warnings": [w._asdict() for w in warnings],
        "head": head,
        "dirty": dirty,
        "base": base_sha,
        "carried": carried,
        "resolved": resolved,
        "rewrites": rewrites,
    }
    os.chmod(tmp, 0o644)
    os.replace(tmp, target)
    with open(target + ".source.json", "w") as f:
        json.dump(source, f, indent=2)
    if resolve_path := opts.get("--resolve"):
        with open(resolve_path) as src, open(target + ".resolve.json", "w") as dst:
            dst.write(src.read())
    with open(target + ".pr-note.md", "w") as f:
        f.write(pr_note(findings, warnings, resolved))
    print(f"staging-patch: for the PR description and Steps to test, paste {target}.pr-note.md", file=sys.stderr)
    print(target)


if __name__ == "__main__":
    main(sys.argv[1:])
