"""Shared primitives for native PNG, escaped SVG and editable Excalidraw."""

import json
import math
import subprocess
from pathlib import Path
from xml.sax.saxutils import escape

from PIL import Image, ImageDraw

from .linter import font, label_size


def primitives(scene):
    nodes = {n.id: n for n in scene.nodes}
    for i, edge in enumerate(scene.edges):
        a, b = nodes[edge.source], nodes[edge.target]

        def port(n, other):
            cx, cy = n.x + n.width / 2, n.y + n.height / 2
            dx, dy = other.x + other.width / 2 - cx, other.y + other.height / 2 - cy
            k = max(abs(dx) / max(n.width, 1), abs(dy) / max(n.height, 1))
            return (
                (round(cx + dx / (2 * k)), round(cy + dy / (2 * k)))
                if k
                else (int(cx), int(cy))
            )

        yield (
            f"edge:{i}",
            "arrow",
            [port(a, b), port(b, a)],
            "#445777",
            "transparent",
            "",
        )
    for n in scene.nodes:
        x, y, w, h = n.x, n.y, n.width, n.height
        if min(w, h) <= 0:
            continue
        xy = [(x, y), (x + w - 1, y + h - 1)]
        if n.kind == "path":
            xy = [(x + u, y + v) for u, v in n.points]
        if n.kind != "text":
            yield n.id, n.kind, xy, n.stroke, n.fill, ""
        if n.label:
            tw, _th = label_size(n.label)
            left, top = x + (w - tw + 24) // 2, y + (h - 22) // 2
            yield (
                "label:" + n.id,
                "text",
                [(left, top), (left + tw - 24, top + 22)],
                n.stroke,
                "transparent",
                n.label,
            )


def render(scene, folder):
    image = Image.new("RGB", (scene.width, scene.height), "#ffffff")
    pen = ImageDraw.Draw(image)
    svg = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{scene.width}" height="{scene.height}" viewBox="0 0 {scene.width} {scene.height}">',
        '<rect width="100%" height="100%" fill="white"/>',
    ]
    for _, kind, xy, color, fill, text in primitives(scene):
        (x, y), (u, v) = xy[0], xy[-1]
        w, h = u - x + 1, v - y + 1
        style = f'stroke="{color}" stroke-width="2" fill="{fill}"'
        if kind == "rectangle":
            r = min(14, min(w, h) // 2)
            pen.rounded_rectangle(xy, r, fill, color, 2)
            svg.append(
                f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" {style}/>'
            )
        elif kind == "ellipse":
            pen.ellipse(xy, fill, color, 2)
            svg.append(
                f'<ellipse cx="{x + w / 2}" cy="{y + h / 2}" rx="{w / 2}" ry="{h / 2}" {style}/>'
            )
        elif kind == "text":
            pen.text((x, y + 11), text, color, font=font(), anchor="lm")
            svg.append(
                f'<text x="{x}" y="{y + 11}" dominant-baseline="central" font-family="sans-serif" '
                f'font-size="18" fill="{color}" textLength="{max(1, u - x)}" lengthAdjust="spacingAndGlyphs">{escape(text)}</text>'
            )
        else:
            if kind == "diamond":
                xy = [
                    (x + w // 2, y),
                    (u, y + h // 2),
                    (x + w // 2, v),
                    (x, y + h // 2),
                ]
                pen.polygon(xy, fill, color, 2)
                svg.append(
                    '<polygon points="'
                    + " ".join(f"{a},{b}" for a, b in xy)
                    + f'" {style}/>'
                )
                continue
            lines = [xy]
            if kind == "arrow":
                angle = math.atan2(v - y, u - x)
                lines += [
                    [
                        (u, v),
                        (
                            round(u - 10 * math.cos(angle + d)),
                            round(v - 10 * math.sin(angle + d)),
                        ),
                    ]
                    for d in (-0.5, 0.5)
                ]
            for line in lines:
                pen.line(line, fill=color, width=3, joint="curve")
                svg.append(
                    '<polyline points="'
                    + " ".join(f"{a},{b}" for a, b in line)
                    + f'" fill="none" stroke="{color}" stroke-width="3" stroke-linecap="round"/>'
                )
    image.save(folder / "scene.png")
    (folder / "scene.svg").write_text("\n".join(svg + ["</svg>"]), encoding="utf-8")


def excalidraw(scene):
    elements = []
    for i, (name, kind, xy, color, fill, text) in enumerate(primitives(scene)):
        x, y = xy[0]
        u, v = xy[-1]
        linear = kind in ("arrow", "path")
        item = {
            "id": name,
            "type": "line" if kind == "path" else kind,
            "x": x,
            "y": y,
            "width": abs(u - x) + int(not linear),
            "height": abs(v - y) + int(not linear),
            "strokeColor": color,
            "backgroundColor": "transparent" if linear else fill,
            "strokeWidth": 2,
            "strokeStyle": "solid",
            "fillStyle": "solid",
            "roughness": 1,
            "opacity": 100,
            "angle": 0,
            "groupIds": [],
            "frameId": None,
            "roundness": None,
            "boundElements": None,
            "seed": scene.seed + i + 1,
            "version": 1,
            "versionNonce": i + 1,
            "isDeleted": False,
            "updated": 1,
            "link": None,
            "locked": False,
        }
        if kind == "text":
            item.update(
                text=text,
                originalText=text,
                fontSize=18,
                fontFamily=2,
                textAlign="left",
                verticalAlign="top",
                containerId=None,
                lineHeight=1.25,
                autoResize=True,
            )
        if linear:
            item.update(
                points=[[a - x, b - y] for a, b in xy],
                startBinding=None,
                endBinding=None,
                startArrowhead=None,
                endArrowhead="arrow" if kind == "arrow" else None,
            )
        elements.append(item)
    return {
        "type": "excalidraw",
        "version": 2,
        "source": "SkyGlide",
        "elements": elements,
        "appState": {"viewBackgroundColor": "#ffffff"},
        "files": {},
    }


def mcp_arguments(scene):
    """Data for the official create_view tool. Transport is caller-owned."""
    camera = {
        "type": "cameraUpdate",
        "x": 0,
        "y": 0,
        "width": scene.width,
        "height": scene.height,
    }
    return {"elements": json.dumps([camera, *excalidraw(scene)["elements"]])}


def cli_render(executable: Path, folder: Path):
    """Optional trusted local executable. Neither PATH search nor npm downloads."""
    if not executable.is_absolute() or not executable.is_file():
        raise ValueError("Use an installed Excalidraw executable's absolute path")
    subprocess.run(
        [str(executable), "render", "scene.excalidraw", "--out", "excalidraw.png"],
        cwd=folder,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        timeout=25,
        check=True,
    )
