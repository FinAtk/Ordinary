import unittest
from reminder_summary import decide

class SummaryTests(unittest.TestCase):
    def test_exact_success_combinations(self):
        for classify in ("success", "failure", "cancelled", "skipped", ""):
            for mode in ("full", "docs-only", "", "unknown"):
                for matrix in ("success", "failure", "cancelled", "skipped", ""):
                    with self.subTest(classify=classify, mode=mode, matrix=matrix):
                        expected = (classify == "success" and
                                    (mode, matrix) in {("full", "success"), ("docs-only", "skipped")})
                        self.assertEqual(decide(classify, mode, matrix)[0], expected)
