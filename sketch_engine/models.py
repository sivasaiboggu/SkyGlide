"""Bounded data-only scene language. No HTML, code, URLs or file references."""

from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

Mode = Literal["diagram", "vector_scene", "raster_sketch", "bpy_3d"]
Id = Annotated[str, Field(pattern=r"^[a-zA-Z][a-zA-Z0-9_-]{0,39}$")]
Color = Annotated[str, Field(pattern=r"^#[0-9a-fA-F]{6}$")]
Coord = Annotated[int, Field(ge=-16384, le=16384)]
Point = Annotated[list[Coord], Field(min_length=2, max_length=2)]
PathData = Annotated[list[Point], Field(min_length=2, max_length=512)]


class Strict(BaseModel):
    model_config = ConfigDict(
        extra="forbid", strict=True, allow_inf_nan=False, revalidate_instances="always"
    )


class Node(Strict):
    id: Id
    kind: Literal["rectangle", "ellipse", "diamond", "text", "path"] = "rectangle"
    x: Coord
    y: Coord
    width: Coord
    height: Coord
    label: str | None = Field(None, max_length=160)
    stroke: Color = "#24334f"
    fill: Color = "#eef5ff"
    points: PathData | None = None

    @field_validator("label")
    @classmethod
    def plain_text(cls, label):
        if label is not None and not label.isprintable() and label:
            raise ValueError("Only single-line printable labels are supported")
        return label

    @model_validator(mode="after")
    def path_only(self):
        if (self.points is not None) != (self.kind == "path"):
            raise ValueError("Only paths require local points")
        return self


class Edge(Strict):
    source: Id
    target: Id


class PatchOp(Strict):
    op: Literal["upsert", "delete", "move", "style", "inpaint"]
    target: Id
    node: Node | None = None
    x: Coord | None = None
    y: Coord | None = None
    stroke: Color | None = None
    fill: Color | None = None
    points: PathData | None = None

    @model_validator(mode="after")
    def operands(self):
        fields = set(self.model_dump(exclude_none=True)) - {"op", "target"}
        required = {
            "upsert": {"node"},
            "move": {"x", "y"},
            "delete": set(),
            "inpaint": {"points"},
        }
        if self.op == "style":
            if not fields or fields - {"stroke", "fill"}:
                raise ValueError("Specify fill and/or stroke")
        elif fields != required[self.op]:
            raise ValueError("Wrong patch operands")
        if self.node and self.node.id != self.target:
            raise ValueError("Mismatched upsert identity")
        return self


class SketchProgram(Strict):
    mode: Mode
    width: int = Field(960, ge=32, le=4096)
    height: int = Field(540, ge=32, le=4096)
    seed: int = Field(1, ge=0, lt=2**30)
    aspect_ratio: float | None = Field(None, gt=0, le=128)
    nodes: list[Node] = Field(default_factory=list, max_length=96)
    edges: list[Edge] = Field(default_factory=list, max_length=128)
    patches: list[PatchOp] = Field(default_factory=list, max_length=128)

    @model_validator(mode="after")
    def identities(self):
        ids = {n.id for n in self.nodes}
        if len(ids) != len(self.nodes):
            raise ValueError("Duplicate node id")
        if any(
            e.source not in ids or e.target not in ids or e.source == e.target
            for e in self.edges
        ):
            raise ValueError("Invalid edge")
        if self.width * self.height > 8_388_608:
            raise ValueError("Pixel budget exceeded")
        return self


def apply_patches(scene: SketchProgram, ops: list[PatchOp]) -> SketchProgram:
    """Validate and apply atomically, leaving the original untouched."""
    if len(ops) > 128:
        raise ValueError("Patch budget exceeded")
    nodes = {n.id: n for n in scene.nodes}
    edges = list(scene.edges)
    for raw in ops:
        p = PatchOp.model_validate(raw)
        if p.op == "upsert":
            nodes[p.target] = p.node
            continue
        if p.target not in nodes:
            raise ValueError("Unknown patch target")
        n = nodes[p.target]
        if p.op == "delete":
            del nodes[p.target]
            edges = [e for e in edges if p.target not in (e.source, e.target)]
            continue
        if p.op == "inpaint" and (scene.mode != "raster_sketch" or n.kind != "path"):
            raise ValueError("Inpainting replaces one local raster stroke")
        fields = p.model_dump(exclude_none=True, exclude={"op", "target"})
        nodes[n.id] = Node.model_validate(n.model_dump() | fields)
    return SketchProgram.model_validate(
        scene.model_dump()
        | {"nodes": list(nodes.values()), "edges": edges, "patches": []}
    )
