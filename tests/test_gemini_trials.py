import unittest
from tools.gemini_trials import CASES, summary

class TrialReport(unittest.TestCase):
    def test_denominator(self):
        for cases in CASES.values():
            self.assertEqual(20,len(set(cases)))
        self.assertIn("unmeasured",summary([]))
        report=summary([dict(day="1",ms=900,result="pass"),dict(day="2",ms=800,result="fail"),
                        dict(day="2",ms=None,result="blocked")])
        self.assertIn("2/20 attempted over 2 day",report)
        self.assertIn("50.0%",report)
        self.assertIn("p95 900 ms",report)
