"""Conservative classification: uncertainty requests the full reminder matrix."""
import os
import re
import subprocess
from pathlib import Path, PurePosixPath

SHA = re.compile(r"[0-9a-f]{40}")
RAW = re.compile(rb":([0-7]{6}) ([0-7]{6}) ([0-9a-f]{40}) ([0-9a-f]{40}) ([AM])")
EXACT = {"README.md", "STATUS.md", "docs/prototypes/ordinary-everyday-prototype.html"}

def allowed(path):
    # Reject unfamiliar names, traversal, control characters and non-Markdown docs.
    if not re.fullmatch(r"[A-Za-z0-9_. /-]+", path):
        return False
    parts = path.split("/")
    if any(p in ("", ".", "..") or p.startswith(".") for p in parts):
        return False
    return path in EXACT or (len(parts) > 1 and parts[0] == "docs"
                             and PurePosixPath(path).suffix == ".md")

def classify_raw(raw):
    # --no-renames reports both old and new paths as deletion/addition.
    # Any deletion (including a rename source) requires full validation.
    # Reject mode changes, symlinks, submodules, malformed or empty diffs.
    if not raw or not raw.endswith(b"\0"):
        return "full"
    rows = raw[:-1].split(b"\0")
    if len(rows) % 2:
        return "full"
    for meta, name in zip(rows[::2], rows[1::2]):
        match = RAW.fullmatch(meta)
        if not match:
            return "full"
        old, new, _, _, status = match.groups()
        if (old, new) != {b"A": (b"000000", b"100644"),
                          b"M": (b"100644", b"100644")}[status]:
            return "full"
        try:
            if not allowed(name.decode("utf-8", errors="strict")):
                return "full"
        except UnicodeError:
            return "full"
    return "docs-only"

def git(*args):
    return subprocess.check_output(["git", *args], timeout=90, stderr=subprocess.DEVNULL)

def classify(event, base, head):
    if event != "pull_request" or not SHA.fullmatch(base) or not SHA.fullmatch(head):
        return "full", "non-PR or invalid revision"
    try:
        # Full checkout and exact event revisions; no paginated API or path-filter truncation.
        for revision in (base, head):
            if git("rev-parse", "--verify", revision + "^{commit}").decode().strip() != revision:
                return "full", "unverified revision"
        if git("rev-parse", "--is-shallow-repository").strip() != b"false":
            return "full", "shallow checkout"
        bases = git("merge-base", "--all", base, head).decode().split()
        if len(bases) != 1 or not SHA.fullmatch(bases[0]):
            return "full", "ambiguous merge base"
        # Compare actual merge checkout too, so changes introduced by the merge cannot be hidden.
        merge = git("rev-parse", "HEAD").decode().strip()
        if git("rev-list", "--parents", "-n", "1", merge).decode().split() != [merge, base, head]:
            return "full", "unverified PR merge checkout"
        def diff(a, b):
            return git("diff", "--raw", "-z", "--no-renames", "--no-abbrev",
                       "--no-ext-diff", "--ignore-submodules=none", a, b, "--")
        if classify_raw(diff(bases[0], head)) == classify_raw(diff(base, merge)) == "docs-only":
            return "docs-only", "complete topic and merge diffs match documentation allowlist"
        return "full", "non-docs, empty, or unverified diff"
    except (OSError, subprocess.SubprocessError, UnicodeError, ValueError):
        return "full", "diff unavailable; full validation required"

def main():
    mode, reason = classify(os.environ.get("EVENT_NAME", ""), os.environ.get("BASE_SHA", ""),
                            os.environ.get("HEAD_SHA", ""))
    line = f"Reminder gate: {mode} ({reason})"
    print(line)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as f:
        f.write(f"mode={mode}\n")
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as f:
        f.write(line + "\n")

if __name__ == "__main__":
    main()
