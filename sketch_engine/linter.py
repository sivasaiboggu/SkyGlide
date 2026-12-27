"""Geometry checks shared by every output path, before any raster allocation."""

from dataclasses import dataclass
from functools import lru_cache

from PIL import ImageFont

from .models import SketchProgram


@dataclass(frozen=True)
class Violation:
    code: str
    target: str
    other: str = ""


@dataclass(frozen=True)
class LintReport:
    program: SketchProgram
    violations: tuple[Violation, ...]

    @property
    def score(self):
        return 1 / (1 + len(self.violations))


@lru_cache(maxsize=1)
def font():
    return ImageFont.load_default(size=18)


def label_size(label):
    left, top, right, bottom = font().getbbox(label)
    return right - left + 24, max(40, bottom - top + 16)


def intersects(a, b):
    return (
        a.x < b.x + b.width
        and a.x + a.width > b.x
        and a.y < b.y + b.height
        and a.y + a.height > b.y
    )


def lint(scene: SketchProgram) -> LintReport:
    errors = []
    if not scene.nodes:
        errors.append(Violation("empty_scene", "canvas"))
    if (
        scene.aspect_ratio
        and abs(scene.width / scene.height / scene.aspect_ratio - 1) > 0.01
    ):
        errors.append(Violation("aspect_ratio", "canvas"))
    for i, node in enumerate(scene.nodes):
        w, h = node.width, node.height
        if min(w, h) <= 0:
            errors.append(Violation("degenerate", node.id))
        if (
            min(node.x, node.y) < 0
            or node.x + w > scene.width
            or node.y + h > scene.height
        ):
            errors.append(Violation("out_of_bounds", node.id))
        if node.points:
            if any(not (0 <= x <= w and 0 <= y <= h) for x, y in node.points):
                errors.append(Violation("outside_path", node.id))
            if len({tuple(p) for p in node.points}) < 2:
                errors.append(Violation("degenerate_path", node.id))
        if node.label is not None or node.kind == "text":
            if not (node.label or "").strip():
                errors.append(Violation("empty_label", node.id))
            else:
                lw, lh = label_size(node.label)
                k = {"ellipse": 0.70, "diamond": 0.50}.get(node.kind, 1)
                if lw > w * k or lh > h * k:
                    errors.append(Violation("clipped_label", node.id))
        for earlier in scene.nodes[:i]:
            # Freehand strokes intentionally cross one another.
            if scene.mode == "raster_sketch" and node.kind == earlier.kind == "path":
                continue
            if intersects(node, earlier):
                errors.append(Violation("overlap", node.id, earlier.id))
    return LintReport(scene, tuple(errors))
