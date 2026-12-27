"""Local sketch runner. Its only writable capability is a new caller-chosen directory."""

import hashlib
import json
import tempfile
from dataclasses import asdict
from pathlib import Path
from types import MappingProxyType
from xml.etree import ElementTree

from PIL import Image, ImageChops

from .critic import critic
from .linter import LintReport, Violation, lint
from .models import SketchProgram, apply_patches
from .render import cli_render, excalidraw, mcp_arguments, render
from .router import classify, route

MAX_ITERS = 2
TOOLS = MappingProxyType(
    {"lint": lint, "render": render, "critic": critic, "patch": apply_patches}
)


def verify_png(path, size=None):
    with Image.open(path, formats=["PNG"]) as im:
        if (size and im.size != size) or im.width * im.height > 16_777_216:
            return False
        rgb = im.convert("RGB")
        return (
            ImageChops.difference(
                rgb, Image.new("RGB", im.size, rgb.getpixel((0, 0)))
            ).getbbox()
            is not None
        )


def run(goal, out, *, program=None, max_iters=2, seed=1, adapter=None, executable=None):
    if type(max_iters) is not int or not 0 <= max_iters <= MAX_ITERS:
        raise ValueError("Revision budget must be 0, 1 or 2")
    if program is not None:
        classify(goal)
    s = (
        SketchProgram.model_validate(program)
        if program is not None
        else route(goal, seed, adapter)
    )
    s = apply_patches(s, s.patches)
    out = Path(out)
    out.mkdir(parents=True, exist_ok=False)
    history = []
    accepted = False
    # The registry contains pure, local tools. Only the host can publish files.
    with tempfile.TemporaryDirectory(dir=out) as temp:
        folder = Path(temp)
        for iteration in range(max_iters + 1):
            report = TOOLS["lint"](s)
            errors = list(report.violations)
            if s.mode == "bpy_3d":
                errors = [Violation("bpy_export_only", "canvas")]
                blocking = {
                    "scene": s.model_dump(),
                    "camera": {
                        "position": [0, -8, 4],
                        "target": [0, 0, 0],
                        "lens_mm": 50,
                    },
                    "beats": [
                        {"frame": 1 + 24 * i, "description": beat.strip()}
                        for i, beat in enumerate(goal.split(" then "))
                    ],
                }
                (out / "blocking.json").write_text(
                    json.dumps(blocking), encoding="utf-8"
                )
            elif not s.nodes:
                errors = [
                    Violation(
                        "unsupported_concept" if program is None else "empty_scene",
                        "canvas",
                    )
                ]
            else:
                TOOLS["render"](s, folder)
                if not verify_png(folder / "scene.png", (s.width, s.height)):
                    errors.append(Violation("blank_render", "canvas"))
                if (
                    ElementTree.parse(folder / "scene.svg").getroot().tag
                    != "{http://www.w3.org/2000/svg}svg"
                ):
                    errors.append(Violation("invalid_svg", "canvas"))
            report = LintReport(s, tuple(errors))
            history.append(
                {
                    "iteration": iteration,
                    "score": report.score,
                    "violations": [asdict(e) for e in errors],
                }
            )
            if report.score == 1:
                accepted = True
                break
            if iteration == max_iters or not s.nodes or s.mode == "bpy_3d":
                break
            ops = TOOLS["critic"](goal, report, folder / "scene.png")
            s = TOOLS["patch"](s, ops)
            history[-1]["patches"] = [op.model_dump(exclude_none=True) for op in ops]
        assets = {}
        if accepted:
            if s.mode == "diagram":
                data = excalidraw(s)
                (folder / "scene.excalidraw").write_text(
                    json.dumps(data), encoding="utf-8"
                )
                # A reviewable request envelope, never dispatched implicitly.
                request = {"name": "create_view", "arguments": mcp_arguments(s)}
                (folder / "scene.mcp.json").write_text(
                    json.dumps(request), encoding="utf-8"
                )
                if executable:
                    cli_render(Path(executable), folder)
                    if not verify_png(folder / "excalidraw.png"):
                        raise ValueError("Excalidraw rendered an empty image")
            (folder / "program.json").write_text(s.model_dump_json(), encoding="utf-8")
            for name in (
                "scene.png",
                "scene.svg",
                "program.json",
                "scene.excalidraw",
                "scene.mcp.json",
                "excalidraw.png",
            ):
                path = folder / name
                if path.is_file():
                    content = path.read_bytes()
                    assets[name] = hashlib.sha256(content).hexdigest()
                    with (out / name).open("xb") as stream:
                        stream.write(content)
    result = {
        "verified": accepted,
        "mode": s.mode,
        "iterations": iteration,
        "history": history,
        "gaps": history[-1]["violations"],
        "sha256": assets,
    }
    with (out / "report.json").open("x", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
    return result
