"""Only direct user goals enter this grammar. Strings from a scene remain labels."""

import math
import random
import re
from typing import Protocol

from .curves import paths
from .models import Edge, Mode, Node, SketchProgram


def classify(goal: str) -> Mode:
    if not 1 <= len(goal.strip()) <= 500 or not goal.isprintable():
        raise ValueError("Provide a printable goal up to 500 characters")
    q = goal.lower()
    if re.search(r"\b(3d|blender|bpy|camera blocking)\b", q):
        return "bpy_3d"
    if re.search(
        r"\b(architecture|diagram|flow ?chart|workflow|wireframe|ui|whiteboard|pipeline)\b|->|→",
        q,
    ):
        return "diagram"
    if re.search(r"\b(svg|vector|layout|rectangle|circle|ellipse|diamond|grid)\b", q):
        return "vector_scene"
    return "raster_sketch"


class LineArt(Protocol):
    def draw(self, goal: str, seed: int) -> list[Node]: ...


def line_art(goal: str, seed: int) -> list[Node]:
    """Hand-drawn polylines in 960 x 540 design coordinates."""
    rng = random.Random(seed)
    strokes = []

    def stroke(*xy):
        points = [[x + rng.randint(-1, 1), y + rng.randint(-1, 1)] for x, y in xy]
        strokes.append(
            Node(
                id=f"s{len(strokes)}",
                kind="path",
                x=0,
                y=0,
                width=960,
                height=540,
                points=points,
            )
        )

    def arc(x, y, a, b, start=0, end=360):
        t = [math.radians(start + (end - start) * n / 48) for n in range(49)]
        stroke(*[(round(x + a * math.cos(i)), round(y + b * math.sin(i))) for i in t])

    q = goal.lower()
    curve = re.search(r"\b(?:path|curve)\s+(m\s*\d.*)$", q)
    if curve:
        return [
            Node(id=f"curve{i}", kind="path", x=0, y=0, width=960, height=540, points=p)
            for i, p in enumerate(paths(curve[1]))
        ]
    if re.search(r"\b(?:butterfly|butterflies)\b", q):
        for sign in (-1, 1):
            for path in paths(
                "M490 250 C810 0 900 260 562 280 C799 268 627 522 488 310 Z M485 231 Q520 141 554 166"
            ):
                stroke(*[(480 + sign * (x - 480), y) for x, y in path])
            for x, y, a, b in (
                (170, 205, 45, 28),
                (100, 325, 24, 26),
                (75, 230, 13, 12),
            ):
                arc(480 + sign * x, y, a, b)
        arc(480, 278, 13, 74)
        arc(480, 200, 15, 14)
        return strokes
    if re.search(r"\bheart\b", q):
        for path in paths("M480 458 C30 177 360 9 480 176 C600 9 930 177 480 458 Z"):
            stroke(*path)
        return strokes
    motif = re.search(r"\b(star|spiral|flower|sunflower|rose)\b", q)
    if motif:
        shape = motif[1]
        steps = 10 if shape == "star" else 288
        pts = []
        for i in range(steps + 1):
            t = math.tau * i / steps
            r = 165 - 95 * (i % 2)
            if shape == "spiral":
                r = 8 + 190 * i / steps
                t *= 5
            elif shape != "star":
                r = 104 + 54 * math.cos((12 if shape == "sunflower" else 7) * t)
            pts.append((round(480 + r * math.sin(t)), round(240 - r * math.cos(t))))
        stroke(*pts)
        if shape not in ("star", "spiral"):
            arc(480, 240, 49, 49)
            stroke((480, 397), (480, 491))
            stroke((480, 460), (511, 429), (557, 418), (522, 456), (480, 460))
        return strokes
    match = re.search(r"\b(?:path|stroke|polyline)\s+(.+)$", q)
    if match:
        coord = r"\(?(-?\d{1,5})\s*,\s*(-?\d{1,5})\)?"
        if not re.fullmatch(coord + r"(?:\s+" + coord + r")+", match[1]):
            raise ValueError("Use stroke x,y x,y …")
        return [
            Node(
                id="stroke",
                kind="path",
                x=0,
                y=0,
                width=960,
                height=540,
                points=[[int(x), int(y)] for x, y in re.findall(coord, match[1])],
            )
        ]
    if re.search(r"\b(mountains?|landscape|sunset|sunrise|lake|forest|trees?)\b", q):
        arc(615, 203, 90, 90, 198, 350)
        for x, y in [(109, 263), (227, 231), (328, 270), (448, 216), (745, 238)]:
            stroke((x - 26, y), (x - 8, y - 2), (x, y - 7), (x + 18, y - 7))
        stroke(
            (52, 342),
            (236, 129),
            (327, 222),
            (407, 99),
            (544, 275),
            (700, 172),
            (904, 343),
        )
        stroke((187, 187), (233, 169), (246, 198), (259, 173), (285, 190))
        stroke((356, 177), (400, 147), (429, 180), (440, 151))
        for x, y in [(147, 352), (214, 391), (723, 371), (797, 336)]:
            stroke((x, y), (x, y - 81))
            for i in range(4):
                d = 9 + i * 6
                stroke(
                    (x - d, y - 54 + 14 * i),
                    (x, y - 84 + 14 * i),
                    (x + d, y - 54 + 14 * i),
                )
        for i in range(14):
            x = rng.randint(256, 649)
            stroke(
                (x, 339 + i * 9),
                (x + 34, 340 + i * 9),
                (x + rng.randint(55, 165), 339 + i * 9),
            )
    if re.search(r"\b(house|home|cabin|cottage)\b", q):
        stroke((343, 299), (480, 174), (618, 299), (343, 299))
        stroke((365, 300), (365, 422), (596, 422), (596, 300))
        stroke((450, 422), (450, 332), (507, 332), (507, 422))
        for x in (386, 531):
            stroke((x, 333), (x + 38, 333), (x + 38, 377), (x, 377), (x, 333))
            stroke((x + 19, 333), (x + 19, 377))
        arc(496, 382, 3, 3)
    if re.search(r"\b(cat|kitten)\b", q):
        stroke(
            (343, 242),
            (325, 100),
            (416, 163),
            (478, 152),
            (545, 163),
            (634, 100),
            (616, 242),
        )
        arc(480, 272, 139, 120, -14, 194)
        for x in [416, 544]:
            arc(x, 254, 17, 24)
            arc(x, 256, 5, 14)
        stroke((467, 299), (493, 299), (480, 311), (467, 299))
        for sign in (-1, 1):
            arc(480 + sign * 18, 311, 18, 17, 0, 180)
            for j in (-1, 0, 1):
                stroke(
                    (480 + sign * 62, 307 + j * 10), (480 + sign * 212, 307 + j * 36)
                )
    if re.search(r"\b(rocket|spaceship)\b", q):
        for sign in (-1, 1):
            stroke(
                (480, 62),
                (480 + sign * 56, 142),
                (480 + sign * 74, 230),
                (480 + sign * 55, 361),
                (480, 361),
            )
            stroke(
                (480 + sign * 65, 292),
                (480 + sign * 124, 359),
                (480 + sign * 120, 409),
                (480 + sign * 55, 354),
            )
        arc(480, 203, 34, 34)
        stroke(
            (450, 368),
            (439, 407),
            (459, 397),
            (479, 481),
            (513, 380),
            (525, 406),
            (515, 368),
        )
    return strokes


def compose(goal: str, seed: int) -> list[Node]:
    """Choose subject templates independently and fit them without stretching."""
    parts = re.split(
        r"\s+(?:next to|beside|to the left of|to the right of)\s+",
        goal,
        flags=re.IGNORECASE,
    )
    if len(parts) == 1:
        return line_art(goal, seed)
    if len(parts) > 4:
        raise ValueError("Use up to four subjects")
    if re.search(r"\bto the right of\b", goal, re.IGNORECASE):
        if len(parts) > 2:
            raise ValueError("Ambiguous direction")
        parts.reverse()
    width = 960 // len(parts)
    result = []
    for index, part in enumerate(parts):
        strokes = line_art(part, seed + index)
        if not strokes:
            return []
        xs, ys = zip(*(point for n in strokes for point in n.points), strict=True)
        cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
        scale = min(
            (width - 48) / max(max(xs) - min(xs), 1),
            420 / max(max(ys) - min(ys), 1),
            1.25,
        )
        for n in strokes:
            points = [
                [round(width / 2 + (x - cx) * scale), round(270 + (y - cy) * scale)]
                for x, y in n.points
            ]
            result.append(
                Node(
                    id=f"obj{index}_{n.id}",
                    kind="path",
                    x=index * width,
                    y=0,
                    width=width,
                    height=540,
                    points=points,
                )
            )
    if len(result) > 96:
        raise ValueError("Too many strokes")
    return result


def route(goal: str, seed=1, adapter: LineArt | None = None) -> SketchProgram:
    mode = classify(goal)
    if mode == "raster_sketch":
        nodes = adapter.draw(goal, seed) if adapter else compose(goal, seed)
        return SketchProgram(mode=mode, seed=seed, nodes=nodes)
    if mode == "bpy_3d":
        return SketchProgram(mode=mode, seed=seed)
    spec = re.split(
        r":|\b(?:with|showing|including)\b", goal, maxsplit=1, flags=re.IGNORECASE
    )
    body = spec[-1].strip(" .")
    if len(spec) == 1:
        body = re.sub(
            r"^(?:(?:draw|sketch|show|create|make)\s+)?(?:an?\s+)?(?:(?:system architecture|diagram|flow ?chart|architecture|pipeline|wireframe|workflow)\s+(?:of\s+)?)?",
            "",
            body,
            flags=re.IGNORECASE,
        )
    labels = [
        t.strip()
        for t in re.split(
            r"\s*(?:->|→|,|\band then\b|\bthen\b|\band\b)\s*", body, flags=re.IGNORECASE
        )
        if t.strip()
    ]
    if len(labels) < 2 and len(spec) == 1 and mode == "diagram":
        labels = (
            ["Header", "Content", "Actions"]
            if re.search(r"\b(ui|wireframe)\b", goal, re.IGNORECASE)
            else ["Client", "API", "Service", "Database"]
        )
    if not 1 <= len(labels) <= 24:
        raise ValueError("Expected 1 to 24 components")
    cols = min(len(labels), 4)
    rows = math.ceil(len(labels) / cols)
    nodes, edges = [], []
    for i, label in enumerate(labels):
        row, col = divmod(i, cols)
        if row % 2:
            col = cols - 1 - col
        width = 960 // cols
        kind = "rectangle"
        if mode == "vector_scene":
            match = re.search(
                r"\b(circle|ellipse|diamond|rectangle)\b", label, re.IGNORECASE
            )
            if match:
                kind = match[1].lower()
                kind = "ellipse" if kind == "circle" else kind
                label = label[match.end() :].strip() or None
        w = 128 if kind == "ellipse" else min(width - 50, 220)
        nodes.append(
            Node(
                id=f"n{i}",
                x=col * width + (width - w) // 2,
                y=206 + row * 180,
                width=w,
                height=128,
                kind=kind,
                label=label,
                fill=("#dceeff", "#ddf5ec", "#fff0cf", "#ece5ff")[i % 4],
            )
        )
        if i and mode == "diagram":
            edges.append(Edge(source=f"n{i - 1}", target=f"n{i}"))
    return SketchProgram(
        mode=mode, seed=seed, nodes=nodes, edges=edges, height=540 + 180 * (rows - 1)
    )
