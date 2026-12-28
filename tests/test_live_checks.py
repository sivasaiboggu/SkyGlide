"""Verify the Windows helper and UI cannot initiate the retired account flow."""
import io
from pathlib import Path
import subprocess
import unittest
from unittest.mock import patch

from tools.live_checks import main

ROOT = Path(__file__).resolve().parents[1]


class AccessTests(unittest.TestCase):
    def probe(self, mode, *options):
        with patch("sys.argv", ["probe", mode, "--helper", __file__, *options]):
            main()

    @patch("tools.live_checks.subprocess.run")
    def test_disabled(self, run):
        with patch("sys.stderr", io.StringIO()):
            with self.assertRaises(SystemExit):
                self.probe("subscription", "--authorize-one-request")
            with self.assertRaises(SystemExit):
                self.probe("api")
        run.assert_not_called()

    @patch("tools.live_checks.subprocess.run")
    def test_authorized(self, run):
        self.probe("api", "--authorize-one-request")
        run.assert_called_once_with([str(Path(__file__).resolve()), "--authorized-api-charge"],
                                    check=True, timeout=90, capture_output=True)

    @patch("tools.live_checks.subprocess.run", side_effect=subprocess.TimeoutExpired("probe", 90))
    def test_timeout(self, run):
        with patch("sys.stderr", io.StringIO()), self.assertRaises(SystemExit) as failure:
            self.probe("api", "--authorize-one-request")
        self.assertEqual(failure.exception.code, 1)
        run.assert_called_once()

    def test_no_windows_login_surfaces(self):
        paths = [ROOT / p for p in ("ui/app.js", "ui/index.html", "ui/glide.js",
                 "ui/glide.html", "windows/host.cpp", "windows/bundled_plan.h")]
        paths.extend(p for p in (ROOT / "windows/account").glob("*.go")
                     if not p.name.endswith("_test.go"))
        for path in paths:
            text = path.read_text(encoding="utf-8")
            for marker in ("auth.openai.com", "account.bin", "code_verifier", "planUsage",
                           "chatgpt.com/settings", "connectPlan", "Connect ChatGPT",
                           "BundledPlan::account", "call('account'", 'op=="account"'):
                with self.subTest(path=path.name, marker=marker):
                    self.assertFalse(marker in text)
