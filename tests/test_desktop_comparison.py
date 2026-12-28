import unittest
from tools.compare_desktops import APPS, TASKS, compare


def fixture():
    return [
        dict(
            app=app,
            build="example",
            machine="A",
            input="typed",
            task="scroll",
            trial=i,
            result="pass",
            first_ms=i * 100,
            done_ms=i * 110,
        )
        for app in APPS
        for i in range(1, 21)
    ]


class ComparisonTests(unittest.TestCase):
    def test_full_matrix_keeps_blocked_tasks_visible(self):
        self.assertEqual(len(TASKS), 20)
        sample = fixture()[0]
        rows = [dict(sample, app=app, task=task, result="blocked", first_ms=None, done_ms=None)
                for app in APPS for task in TASKS]
        report = compare(rows)
        self.assertEqual(report["unmeasured"], [])
        for stats in report["tasks"].values():
            self.assertEqual(stats["paired_successes"], 0)
            for app in APPS:
                self.assertEqual(stats[app]["blocked"], 1)
                self.assertIsNone(stats[app]["first_ms"])

    def test_distribution(self):
        data = compare(fixture())
        self.assertIn("stop", data["unmeasured"])
        self.assertEqual(
            data["tasks"]["scroll"]["skyglide"]["first_ms"],
            dict(n=20, p50_ms=1050, p95_ms=1900, under_1s=9),
        )

    def test_no_silent_filtering(self):
        rows = fixture()
        for i, outcome in enumerate(("fail", "unsafe", "blocked")):
            rows[i].update(result=outcome, first_ms=None, done_ms=None)
        stats = compare(rows)["tasks"]["scroll"]
        self.assertEqual(stats["paired_successes"], 17)
        self.assertEqual(stats["skyglide"]["unsafe"], 1)
        self.assertEqual(stats["skydive"]["pass"], 20)
        self.assertEqual(stats["skydive"]["done_ms"]["n"], 17)

    def test_incompatible_or_missing(self):
        for change in (
            {"done_ms": 0},
            {"machine": "B"},
            {"trial": 2},
            {"input": "headset"},
            {"build": "other"},
            {"first_ms": True},
            {"audio": "forbidden"},
        ):
            rows = fixture()
            rows[0].update(change)
            with self.assertRaises(ValueError):
                compare(rows)
        for rows in ([], fixture()[1:]):
            with self.assertRaises(ValueError):
                compare(rows)
