import io
import unittest

from tools import device_trials as trials


class TrialsTest(unittest.TestCase):
    def setUp(self):
        output = io.StringIO()
        trials.template(output, "windows", "hash")
        self.sheet = output.getvalue()
        self.complete = self.sheet.replace(",,\r\n", ",pass,700\r\n")

    def passed(self, sheet):
        return trials.score(io.StringIO(sheet), "windows", "hash")[1]

    def test_threshold_and_gaps(self):
        self.assertFalse(self.passed(self.sheet))
        self.assertTrue(self.passed(self.complete.replace("pass", "blocked", 6)))
        self.assertFalse(self.passed(self.complete.replace("pass", "fail", 7)))
        self.assertFalse(self.passed(self.complete.replace("pass,700", ",", 1)))
        self.assertFalse(self.passed(self.complete.replace("pass", "unsafe", 1)))

    def test_bad_evidence(self):
        for source, replacement in [("windows", "android"), ("hash,", "other,"),
                                    (",1,1,", ",1,2,"), ("pass,700", "pass,"),
                                    ("700", "-1"), ("pass", "maybe")]:
            with self.assertRaises(ValueError):
                self.passed(self.complete.replace(source, replacement, 1))
        with self.assertRaises(ValueError):
            self.passed(self.complete.rsplit("windows", 1)[0])
