"""No account access. Responses are local fixtures."""

import json
import unittest
from pathlib import Path
from unittest.mock import patch
from subprocess import CompletedProcess
from tools.live_checks import subscription


class AccessTests(unittest.TestCase):
    def run_probe(self, access=True, authorize=False, reply="SG_OK", model="test"):
        self.calls = []

        def respond(cmd, input, **kwargs):
            req = json.loads(input)
            self.calls.append(req["Action"])
            self.assertFalse({"Desktop", "Image", "History"} & req.keys())
            return CompletedProcess(
                cmd,
                0,
                json.dumps(
                    {"Sharing": access, "Models": [{"Slug": "test"}], "Answer": reply}
                ),
            )

        with patch("tools.live_checks.subprocess.run", side_effect=respond):
            subscription(Path(__file__), model, authorize)

    def test_status(self):
        self.run_probe()
        self.assertEqual(self.calls, ["status", "models"])

    def test_denied(self):
        with self.assertRaises(ValueError):
            self.run_probe(access=False, authorize=True)
        self.assertEqual(self.calls, ["status"])
        with self.assertRaises(ValueError):
            self.run_probe(model="stale", authorize=True)
        self.assertEqual(self.calls, ["status", "models"])

    def test_authorized(self):
        self.run_probe(authorize=True)
        self.assertEqual(self.calls, ["status", "models", "ask"])
        with self.assertRaises(ValueError):
            self.run_probe(authorize=True, reply="Something else")
