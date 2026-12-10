"""Trusted-base summary: never treat an unclassified or unexpected skip as success."""
import os
from pathlib import Path

def decide(classification, mode, matrix):
    if classification != "success":
        return False, "Classifier did not succeed; validation required."
    if (mode, matrix) == ("docs-only", "skipped"):
        return True, "Intentional documentation-only skip; no emulator validation claimed."
    if (mode, matrix) == ("full", "success"):
        return True, "Reminder runtime matrix: success"
    return False, "Unexpected classifier or matrix outcome."

def main():
    classification = os.environ.get("CLASSIFY_RESULT", "")
    mode = os.environ.get("MODE", "")
    matrix = os.environ.get("MATRIX_RESULT", "")
    accepted, reason = decide(classification, mode, matrix)
    line = f"Classification: {mode} ({classification}); reminder runtime matrix: {matrix}"
    print(line)
    print(reason)
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as out:
        out.write(line + "\n" + reason + "\n")
    return 0 if accepted else 1

if __name__ == "__main__":
    raise SystemExit(main())
