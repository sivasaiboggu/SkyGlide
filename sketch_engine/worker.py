"""Stdio adapter for the packaged Windows worker. Never accept tools, URLs or filenames."""

import base64
import json
import tempfile
from pathlib import Path

from . import run
from .models import Node, SketchProgram
from .router import classify


def overlay(raw: bytes) -> dict:
    if len(raw) > 4000:
        raise ValueError("Oversize request")
    data = json.loads(raw)
    if not isinstance(data, dict) or data.keys() not in ({"goal"}, {"goal", "strokes"}):
        raise ValueError("Unexpected request")
    goal = data["goal"]
    if not isinstance(goal, str):
        raise TypeError("Expected a goal")
    classify(goal)
    program = None
    if "strokes" in data:
        # Model output is untrusted. Only arrays of integer coordinate pairs
        # are accepted. Even node names and styles are owned by the host.
        strokes = data["strokes"]
        if not isinstance(strokes, list) or not 1 <= len(strokes) <= 48:
            raise ValueError("Expected strokes")
        program = SketchProgram(
            mode="raster_sketch",
            nodes=[
                Node(
                    id=f"s{i}",
                    kind="path",
                    x=0,
                    y=0,
                    width=960,
                    height=540,
                    points=points,
                )
                for i, points in enumerate(strokes)
            ],
        )
    with tempfile.TemporaryDirectory() as d:
        out = Path(d) / "preview"
        result = run(goal, out, program=program)
        if not result["verified"]:
            return {"gap": result["gaps"][0]["code"]}
        png = (out / "scene.png").read_bytes()
        if len(png) > 200000:
            return {"gap": "image_too_large"}
        return {"ink": base64.b64encode(png).decode("ascii")}
