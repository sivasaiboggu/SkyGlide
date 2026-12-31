import contextlib
import io
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from tools import acceptance as checks


class AcceptanceTest(unittest.TestCase):
    def test_every_case_needs_five_and_late_failures_reset_only_their_streak(self):
        rows = [dict(scenario=key, result="pass", ms=200) for key in checks.SCENARIOS for _ in range(5)]
        self.assertEqual(len(rows), 100)
        self.assertFalse(checks.report(rows[:-1])[1])
        self.assertTrue(checks.report(rows)[1])
        for result in ("fail", "blocked"):
            with self.subTest(result=result):
                more = rows + [dict(scenario="draft", result=result)]
                self.assertFalse(checks.report(more)[1])
                self.assertFalse(checks.report(more + rows[10:14])[1])
                table, complete = checks.report(more + rows[10:15])
                self.assertTrue(complete)
                self.assertIn("10 / 11", table)

    def test_stop_boundary_and_impossible_durations(self):
        def outcome(ms):
            row = dict(scenario="stop", installer_sha256="abc", result="pass", ms=ms)
            return checks.validate(row, "abc")["result"]
        self.assertEqual(outcome(200), "pass")
        self.assertEqual(outcome(201), "fail")
        for invalid in (-1, None, True, 10.5, "1"):
            with self.assertRaises(ValueError):
                outcome(invalid)

    def test_physical_scroll_requires_subsecond_and_preserves_blockers(self):
        for ms, result, expected in ((999, "pass", "pass"), (1000, "pass", "fail"), (2000, "blocked", "blocked")):
            row = dict(scenario="speech-scroll", installer_sha256="abc", result=result, ms=ms)
            self.assertEqual(checks.validate(row, "abc")["result"], expected)

    def test_cli_refuses_mixed_builds_preserving_history(self):
        with TemporaryDirectory() as tmp, contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            exe, log = Path(tmp)/"test.exe", Path(tmp)/"test.jsonl"
            exe.write_bytes(b"MZone")
            args = [str(exe), str(log), "stop", "pass", "--ms", "501", "--check"]
            self.assertEqual(1, checks.main(args))
            original = log.read_text()
            self.assertIn('"result": "fail"', original)
            exe.write_bytes(b"MZtwo")
            with self.assertRaises(SystemExit):
                checks.main(args)
            self.assertEqual(log.read_text(), original)
