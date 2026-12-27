"""A critic can propose geometry only. Rendering and acceptance live outside it."""

from pathlib import Path

from PIL import Image, ImageChops

from .linter import LintReport, intersects, label_size
from .models import PatchOp


def critic(
    goal: str, lint_report: LintReport, rendered_png_path: Path
) -> list[PatchOp]:
    with Image.open(rendered_png_path) as image:
        if image.size != (lint_report.program.width, lint_report.program.height):
            return []
        blank = (
            ImageChops.difference(
                image, Image.new("RGB", image.size, "white")
            ).getbbox()
            is None
        )
    scene = lint_report.program
    broken = {v.target for v in lint_report.violations}
    placed, patches = [], []
    for n in scene.nodes:
        if n.id not in broken and not blank:
            placed.append(n)
            continue
        if n.kind == "path":
            if blank:
                patches.append(PatchOp(op="style", target=n.id, stroke="#24334f"))
            placed.append(n)
            continue
        # Don't invent missing labels or silently shrink a requested canvas.
        w, h = label_size(n.label or "")
        k = {"diamond": 2, "ellipse": 1.5}.get(n.kind, 1)
        w, h = max(n.width, int(w * k)), max(n.height, int(h * k))
        candidate = n.model_copy(update={"width": w, "height": h})
        slots = [(n.x, n.y)] + [
            (x, y)
            for y in [10] + [o.y + o.height + 12 for o in placed]
            for x in [10] + [o.x + o.width + 12 for o in placed]
        ]
        for x, y in slots:
            if x < 0 or y < 0 or x + w > scene.width or y + h > scene.height:
                continue
            trial = candidate.model_copy(update={"x": x, "y": y})
            if not any(intersects(trial, other) for other in placed):
                candidate = trial
                break
        if blank:
            candidate = candidate.model_copy(update={"stroke": "#24334f"})
        if candidate != n:
            patches.append(PatchOp(op="upsert", target=n.id, node=candidate))
        placed.append(candidate)
    return patches
