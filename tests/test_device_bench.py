import unittest
from unittest.mock import patch
from tools import device_bench as bench


class DeviceBenchTest(unittest.TestCase):
    def test_manifest(self):
        prompts = bench.tasks()
        self.assertEqual(40, len(prompts))
        self.assertEqual(len(prompts), len(set(prompts)))
        self.assertIn(bench.MAIL, prompts)
        self.assertIn(bench.FEED, prompts)

    def test_feed_change_alone_cannot_pass(self):
        before = dict(a=10, b=110, c=210, d=310)
        self.assertFalse(bench.feed_moved(before, {}))
        self.assertFalse(bench.feed_moved(before, before))
        self.assertFalse(bench.feed_moved(before, dict(x=10, y=110, z=210)))
        self.assertFalse(bench.feed_moved(before, dict(b=10, c=210, d=310)))
        self.assertFalse(bench.feed_moved(before, dict(b=210, c=310, d=410)))
        self.assertTrue(bench.feed_moved(before, dict(b=10, c=110, d=210)))

    @patch("tools.device_bench.subprocess.check_output")
    def test_physical_phone_rejected_before_adb(self, command):
        with self.assertRaises(SystemExit):
            bench.android("phone-usb-001", feed=True)
        command.assert_not_called()

    @patch("tools.device_bench.time.monotonic", side_effect=[0, 20])
    def test_agent_response_is_never_an_oracle(self, _):
        with self.assertRaises(AssertionError):
            bench.measure("Open Settings", lambda _: "Done", lambda: False)
