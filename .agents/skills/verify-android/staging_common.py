"""What staging_patch.py and patch_refresh.py share."""
import re, sys

# Agent tooling isn't app source: changing it never needs a new staging patch.
EXCLUDES = [":(exclude).claude", ":(exclude).agents", ":(exclude).codex"]


def die(msg):
    print(f"staging-patch: {msg}", file=sys.stderr)
    sys.exit(1)


def short(detail):
    """A finding's detail with its leading path cut to the file name."""
    return re.sub(r"^\S*/", "", detail)
