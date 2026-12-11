import subprocess
import unittest
from unittest.mock import patch
from reminder_gate import classify, classify_raw

BASE = "a" * 40
HEAD = "b" * 40
MERGE = "c" * 40
COMMON = "d" * 40

def row(path, status="M", old="100644", new="100644"):
    return f":{old} {new} {'1'*40} {'2'*40} {status}\0{path}\0".encode()

class RawTests(unittest.TestCase):
    def test_documentation(self):
        self.assertEqual(classify_raw(row("STATUS.md") + row("docs/new.md", "A", "000000")), "docs-only")
        self.assertEqual(classify_raw(row("docs/old.md", "D", new="000000") +
                                      row("docs/new.md", "A", "000000")), "full")
        self.assertEqual(classify_raw(row("docs/old.md", "D", new="000000")), "full")
    def test_code_mixed_unknown(self):
        for path in ("app/src/main/AndroidManifest.xml", "tests/a.md", ".github/workflows/x.yml",
                     "codec/src/X.java", "codec/src/main/java/org/relay/backup/MergePlanner.java",
                     "tests/ci/reminder_gate.py", "tests/ci/test_reminder_gate.py",
                     "tests/ci/reminder_summary.py", "tests/ci/test_reminder_summary.py",
                     "docs/executable.js", "docs/unknown.html", "UNKNOWN.md",
                     "docs/../README.md", "docs/.hidden.md", "docs/new\nline.md"):
            with self.subTest(path=path):
                self.assertEqual(classify_raw(row(path)), "full")
                self.assertEqual(classify_raw(row("docs/ok.md") + row(path)), "full")
    def test_rename_from_code_to_docs(self):
        self.assertEqual(classify_raw(row("app/src/X.java", "D", new="000000") +
                                      row("docs/X.md", "A", "000000")), "full")
    def test_malformed_and_modes(self):
        for raw in (b"", b"bad\0", row("docs/x.md")[:-1], row("docs/x.md", "R"),
                    row("docs/x.md", new="120000"), row("docs/x.md", new="100755"),
                    row("docs/x.md", new="160000"), row("docs/x.md")+b"partial"):
            self.assertEqual(classify_raw(raw), "full")
    def test_large_diff_last_path_not_lost(self):
        raw = b"".join(row(f"docs/{i}.md") for i in range(3500))
        self.assertEqual(classify_raw(raw), "docs-only")
        self.assertEqual(classify_raw(raw + row("app/src/X.java")), "full")

class EventTests(unittest.TestCase):
    def git(self, *args):
        if args[:2] == ("rev-parse", "--verify"):
            return (args[2].split("^")[0] + "\n").encode()
        if args == ("rev-parse", "--is-shallow-repository"):
            return b"false\n"
        if args[:2] == ("merge-base", "--all"):
            return (COMMON+"\n").encode()
        if args == ("rev-parse", "HEAD"):
            return (MERGE+"\n").encode()
        if args[:3] == ("rev-list", "--parents", "-n"):
            return (f"{MERGE} {BASE} {HEAD}\n").encode()
        if args[0] == "diff":
            return row("docs/ok.md")
        raise AssertionError(args)
    def test_complete_verified_pr(self):
        with patch("reminder_gate.git", side_effect=self.git):
            self.assertEqual(classify("pull_request", BASE, HEAD)[0], "docs-only")
    def test_non_pr_or_bad_sha(self):
        for event, base in (("push", BASE), ("workflow_dispatch", BASE), ("pull_request", "bad")):
            self.assertEqual(classify(event, base, HEAD)[0], "full")
    def test_unavailable_diff(self):
        with patch("reminder_gate.git", side_effect=subprocess.CalledProcessError(1, "git")):
            self.assertEqual(classify("pull_request", BASE, HEAD)[0], "full")
    def test_ambiguous_or_shallow_or_wrong_merge(self):
        for prefix, result in ((("merge-base", "--all"), (COMMON+"\n"+BASE+"\n").encode()),
                               (("rev-parse", "--is-shallow-repository"), b"true\n"),
                               (("rev-list", "--parents"), (MERGE+" "+HEAD+"\n").encode())):
            def git(*args):
                return result if args[:len(prefix)] == prefix else self.git(*args)
            with patch("reminder_gate.git", side_effect=git):
                self.assertEqual(classify("pull_request", BASE, HEAD)[0], "full")
    def test_merge_diff_non_docs(self):
        def git(*args):
            return row("app/src/X.java") if args[0] == "diff" and args[-2] == MERGE else self.git(*args)
        with patch("reminder_gate.git", side_effect=git):
            self.assertEqual(classify("pull_request", BASE, HEAD)[0], "full")
