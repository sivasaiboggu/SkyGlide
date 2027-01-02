"""Controlled checks of the live runner's user-authority boundary. No network."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0,str(Path(__file__).resolve().parent))
from public_planner import authorize


class PublicPlannerTest(unittest.TestCase):
    def test_ordinary_goal_wait_and_two_named_drafts(self):
        turn = dict(command="Open Library then fill the Section ABCDE field with Quiet Lake then put Golden Valley into the Section EDCBA field",
                    task=True, execute=True)
        def advance(kind, text):
            proposal = dict(status="continue", needs_confirmation=False,
                            action=dict(type=kind,text=text,x=1,y=1))
            return authorize(turn,proposal,[["Library",320,540],["Details",130,100]])
        turn = advance("wait","")["turn"]
        with self.assertRaises(RuntimeError):
            advance("click","Details")
        selected = advance("click","Library")
        self.assertEqual(selected["label"],"Library")
        turn = selected["turn"]
        with self.assertRaises(RuntimeError):
            advance("type","Golden Valley")
        plain = advance("type","Quiet Lake")
        self.assertEqual(plain["label"],"Section ABCDE")
        turn = plain["turn"]
        turn["written"] += 1
        with self.assertRaises(RuntimeError):
            advance("click","Library")
        self.assertEqual(advance("type","Golden Valley")["label"],"Section EDCBA")

    def test_cross_app_privacy_and_first_action(self):
        from public_planner import split_goal
        goal,note=split_goal("Open Library until Trail index is visible then open Notepad then type North Trail")
        self.assertEqual(note,"North Trail")
        self.assertEqual(goal,"Open Library until Trail index is visible")
        p=dict(status="continue",needs_confirmation=False,action=dict(type="click",text="Library",x=3,y=5))
        result=authorize(dict(command=goal,task=True,execute=True),p,[["Library",453,200]])
        self.assertEqual(result["label"],"Library")
