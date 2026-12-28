import json
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

from PIL import Image

from sketch_engine import TOOLS, run
from sketch_engine.critic import critic
from sketch_engine.linter import lint
from sketch_engine.models import Edge, Node, PatchOp, SketchProgram, apply_patches
from sketch_engine.render import mcp_arguments
from sketch_engine.router import route


class SketchTests(unittest.TestCase):
    def setUp(self):
        d = tempfile.TemporaryDirectory()
        self.addCleanup(d.cleanup)
        self.out = Path(d.name) / "out"

    def test_bezier_and_composed_art(self):
        from sketch_engine.worker import overlay

        for subject in (
            "butterfly next to a flower",
            "spiral",
            "heart beside a star",
            "sunflower",
            "rose",
        ):
            with self.subTest(subject=subject):
                self.assertNotIn(
                    "gap", overlay(json.dumps({"goal": "draw a " + subject}).encode())
                )
        goal = "draw path M 23,45 Q 150,50 300,300 C 350 320 404 104 490 40 Z M 100 100 L 110 40"
        strokes = route(goal).nodes
        self.assertEqual(len(strokes), 2)
        self.assertEqual(strokes[0].points[24], [300, 300])
        self.assertEqual(strokes[0].points[-1], [23, 45])
        self.assertTrue(run(goal, self.out)["verified"])
        for invalid in ("M0 0 C1 2", "M0 0 L 1000 2", "M5 5 Z", "M1 2 L3 4 <script>"):
            with self.assertRaises(ValueError):
                route("draw path " + invalid)

    def test_architecture(self):
        prompt = "System architecture: Browser -> API -> Queue -> Worker"
        result = run(prompt, self.out)
        self.assertTrue(result["verified"])
        self.assertLessEqual(result["iterations"], 2)
        self.assertEqual(result["gaps"], [])
        actual = json.loads((self.out / "scene.excalidraw").read_text())
        self.assertEqual(actual["type"], "excalidraw")
        self.assertEqual(
            [x["text"] for x in actual["elements"] if x["type"] == "text"],
            ["Browser", "API", "Queue", "Worker"],
        )
        self.assertEqual(sum(x["type"] == "arrow" for x in actual["elements"]), 3)
        self.assertEqual(ET.parse(self.out / "scene.svg").getroot().get("width"), "960")
        with Image.open(self.out / "scene.png") as im:
            self.assertEqual(im.size, (960, 540))
            im.verify()
        self.assertEqual(
            result["sha256"], run(prompt, self.out.parent / "repeat")["sha256"]
        )
        self.assertEqual(
            json.loads(mcp_arguments(route(prompt))["elements"])[0]["type"],
            "cameraUpdate",
        )

    def test_preflight_and_repair(self):
        n = Node(id="a", x=-20, y=600, width=0, height=0, label="Public API")
        s = SketchProgram(mode="diagram", nodes=[n])
        self.assertEqual(
            {v.code for v in lint(s).violations},
            {"degenerate", "out_of_bounds", "clipped_label"},
        )
        result = run("repair", self.out, program=s)
        self.assertTrue(result["verified"])
        self.assertEqual(result["iterations"], 1)
        self.assertTrue(
            all(
                isinstance(p, PatchOp)
                for p in critic("repair", lint(s), self.out / "scene.png")
            )
        )
        r = run("reject", self.out.parent / "no-repair", program=s, max_iters=0)
        self.assertFalse(r["verified"])

    def test_line_art(self):
        for subject in (
            "cat",
            "rocket",
            "mountain sunset",
            "house",
            "stroke 2,2 100,40 25,100",
        ):
            r = run("freehand sketch of a " + subject, self.out / subject)
            self.assertEqual(r["mode"], "raster_sketch")
            self.assertTrue(r["verified"])
        self.assertEqual(route("UI wireframe").mode, "diagram")
        self.assertEqual(route("vector layout").mode, "vector_scene")
        self.assertFalse(run("3D camera blocking", self.out / "camera")["verified"])
        self.assertEqual(
            run("freehand unicorn", self.out / "unknown")["gaps"][0]["code"],
            "unsupported_concept",
        )

    def test_relative_placement(self):
        scene = route("sketch a cat to the right of a rocket")
        self.assertTrue(run("compose", self.out, program=scene)["verified"])
        self.assertEqual({n.x for n in scene.nodes}, {0, 480})
        self.assertNotEqual(
            len([n for n in scene.nodes if n.x == 0]),
            len([n for n in scene.nodes if n.x == 480]),
        )
        self.assertFalse(route("a cat beside an unknown creature").nodes)

    def test_cli_and_tool_envelope(self):
        import subprocess
        import sys

        result = subprocess.run(
            [
                sys.executable,
                "-m",
                "sketch_engine",
                "Sketch a flow chart of Login then Check then Show",
                "--out",
                str(self.out),
            ],
            capture_output=True,
            check=True,
        )
        self.assertTrue(json.loads(result.stdout)["verified"])
        tool = json.loads((self.out / "scene.mcp.json").read_text())
        self.assertEqual(tool["name"], "create_view")
        elements = json.loads(tool["arguments"]["elements"])
        self.assertEqual(
            [e["text"] for e in elements if "text" in e], ["Login", "Check", "Show"]
        )
        self.assertEqual(elements[0]["width"], 960)

    def test_repair_overlap_and_reject_missing_labels(self):
        nodes = [Node(id=k, x=10, y=10, width=80, height=80, label=k) for k in "ab"]
        scene = SketchProgram(mode="vector_scene", nodes=nodes)
        report = run("repair", self.out, program=scene)
        self.assertEqual(report["history"][0]["violations"][0]["code"], "overlap")
        self.assertTrue(report["verified"])
        scene.nodes[1].label = " "
        error = run("missing", self.out.parent / "missing", program=scene)
        self.assertFalse(error["verified"])
        self.assertIn("empty_label", [g["code"] for g in error["gaps"]])

    def test_unsatisfiable_aspect_ratio(self):
        scene = route("diagram")
        scene.aspect_ratio = 1.0
        result = run("square on a locked rectangle", self.out, program=scene)
        self.assertFalse(result["verified"])
        self.assertEqual(result["iterations"], 2)
        self.assertEqual(result["gaps"][0]["code"], "aspect_ratio")
        self.assertEqual(list(self.out.iterdir()), [self.out / "report.json"])
        with self.assertRaises(ValueError):
            run("budget", self.out, program=scene, max_iters=3)

    def test_identity_style_delete_and_stroke_patch(self):
        s = route("diagram: a -> b")
        ops = [
            PatchOp(op="move", target="n0", x=0, y=0),
            PatchOp(op="style", target="n0", stroke="#111111"),
            PatchOp(op="delete", target="n1"),
        ]
        t = apply_patches(s, ops)
        self.assertEqual((t.nodes[0].x, t.nodes[0].stroke, t.edges), (0, "#111111", []))
        self.assertEqual(len(s.edges), 1)
        with self.assertRaises(ValueError):
            apply_patches(s, [PatchOp(op="move", target="missing", x=0, y=0)])
        stroke = route("cat")
        new = [[10, 10], [25, 11]]
        self.assertEqual(
            apply_patches(stroke, [PatchOp(op="inpaint", target="s0", points=new)])
            .nodes[0]
            .points,
            new,
        )

    def test_geometry_and_untrusted_labels(self):
        n = Node(id="x", x=0, y=0, width=200, height=90, label="")
        s = SketchProgram(mode="diagram", nodes=[n, n.model_copy(update={"id": "y"})])
        self.assertEqual(
            {e.code for e in lint(s).violations}, {"overlap", "empty_label"}
        )
        with self.assertRaises(ValueError):
            SketchProgram(mode="diagram", nodes=[n, n])
        with self.assertRaises(ValueError):
            SketchProgram(
                mode="diagram", nodes=[n], edges=[Edge(source="x", target="y")]
            )
        with self.assertRaises(ValueError):
            PatchOp.model_validate({"op": "done", "target": "x", "verified": True})
        with self.assertRaises(TypeError):
            TOOLS["run_shell"] = print
        self.assertTrue(run("diagram: <script> -> A & B", self.out)["verified"])
        self.assertNotIn("<script>", (self.out / "scene.svg").read_text())
        with self.assertRaises(FileExistsError):
            run("cat", self.out)

    def test_raster_plugin_and_forged_success(self):
        class Artist:
            def draw(self, goal, seed):
                return [
                    Node(
                        id="ink",
                        kind="path",
                        x=0,
                        y=0,
                        width=100,
                        height=100,
                        points=[[10, 20], [60, 80]],
                        stroke="#ffffff",
                    )
                ]

        s = route("custom concept", adapter=Artist())
        result = run("custom concept", self.out, program=s)
        self.assertEqual(result["history"][0]["violations"][0]["code"], "blank_render")
        self.assertTrue(result["verified"])
        with self.assertRaises(ValueError):
            SketchProgram.model_validate({"mode": "diagram", "verified": True})


class PreviewTests(unittest.TestCase):
    def test_worker(self):
        import base64
        import io
        import subprocess
        import sys

        result = subprocess.run(
            [sys.executable, "-m", "desktop_agent.notes", "--sketch"],
            input=b'{"goal":"sketch a cat"}\n',
            capture_output=True,
            check=True,
        )
        with Image.open(
            io.BytesIO(base64.b64decode(json.loads(result.stdout)["ink"]))
        ) as im:
            self.assertEqual(im.size, (960, 540))
            im.verify()

    def test_untrusted(self):
        from sketch_engine.worker import overlay

        for field in [
            '"tool":"send"',
            '"strokes":[{"command":"send"}]',
            '"strokes":[[[1,2],[true,4]]]',
        ]:
            with self.assertRaises(ValueError):
                overlay(('{"goal":"sketch a frog",' + field + "}").encode())
        self.assertIn(
            "gap", overlay(b'{"goal":"sketch a frog","strokes":[[[1,2],[9999,1]]]}')
        )
        self.assertIn(
            "ink",
            overlay(
                b'{"goal":"sketch a triangle","strokes":[[[20,20],[90,20],[90,90],[20,20]]]}'
            ),
        )


if __name__ == "__main__":
    unittest.main()
