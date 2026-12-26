import json
import os
import tempfile
import unittest
from dataclasses import replace
from pathlib import Path
from desktop_agent.notes import Action, execute, parse


class Workspace(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name) / "SkyGlide Notes"
        self.note = Action("create", "draft.txt", "", "Hello नमस्ते", "")

    def approve(self, action):
        review = execute(action, self.root)
        return replace(action, stamp=review["stamp"])

    def test_review_and_exclusive_write(self):
        active = self.approve(self.note)
        self.assertFalse(self.root.exists())
        with self.assertRaises(ValueError):
            execute(replace(active, text="different"), self.root)
        self.assertTrue(execute(active, self.root)["verified"])
        self.assertEqual((self.root / active.name).read_text(encoding="utf8"), active.text)
        with self.assertRaises(FileExistsError):
            execute(active, self.root)

    def test_target_changed(self):
        execute(self.approve(self.note), self.root)
        active = self.approve(Action("archive", self.note.name, "", "", ""))
        (self.root / active.name).write_text("edited")
        with self.assertRaises(ValueError):
            execute(active, self.root)

    def test_reject_links(self):
        execute(self.approve(self.note), self.root)
        os.link(self.root / self.note.name, self.root / "second.txt")
        with self.assertRaises(ValueError):
            self.approve(Action("archive", self.note.name, "", "", ""))

    def test_invalid_frames(self):
        raw = json.dumps(vars(self.note)).encode()
        self.assertEqual(parse([raw[:12], raw[12:], b"\n"]), self.note)
        for frame in (raw, raw+b"\n"+raw+b"\n", raw+b" "*4000+b"\n", b'{}\n'):
            with self.assertRaises((TypeError, ValueError)):
                parse([frame])
        for k,v in (("name","../x.txt"), ("name","COM1.txt"), ("name","x.txt:stream"),
                    ("name","x.exe"), ("verb","delete"), ("autoApprove",True)):
            with self.assertRaises((TypeError, ValueError)):
                parse([json.dumps({**vars(self.note), k:v}).encode()+b"\n"])

    @unittest.skipUnless(os.name == "nt", "Windows no-replace move")
    def test_five_round_trips(self):
        for step in range(5):
            name = f"draft{step}.txt"
            target = f"reviewed{step}.txt"
            for a in [replace(self.note,name=name), Action("rename",name,target,"",""),
                      Action("archive",target,"","",""), Action("restore",target,"","","")]:
                self.assertTrue(execute(self.approve(a), self.root)["verified"])
            self.assertEqual((self.root / target).read_text(encoding="utf8"),self.note.text)
