"""Small absolute-coordinate path language. No XML, expressions or external references."""

import re


def paths(data: str) -> list[list[list[int]]]:
    tokens = re.findall(r"[a-z]|[0-9]+|[^\s,]", data.lower())
    strokes = []
    points = []
    i = 0
    while i < len(tokens):
        op = tokens[i]
        i += 1
        arity = {"m": 1, "l": 1, "q": 2, "c": 3, "z": 0}.get(op)
        if arity is None or (op != "m" and not points):
            raise ValueError("Expected absolute M, L, Q, C or Z")
        coords = tokens[i : i + 2 * arity]
        if len(coords) != 2 * arity or not all(x.isdecimal() for x in coords):
            raise ValueError("Missing coordinates")
        i += len(coords)
        control = [[int(x), int(y)] for x, y in zip(coords[::2], coords[1::2])]
        if any(x > 960 or y > 540 for x, y in control):
            raise ValueError("Control point outside canvas")
        if op == "m":
            points = control
            strokes.append(points)
        elif op == "l":
            points.extend(control)
        elif op == "z":
            points.append(points[0])
            points = []
        else:
            # De Casteljau subdivision keeps the curve in the control hull.
            polygon = [points[-1], *control]
            for n in range(1, 25):
                row = polygon
                while len(row) > 1:
                    row = [
                        [((24 - n) * a + n * b) / 24 for a, b in zip(p, q)]
                        for p, q in zip(row, row[1:])
                    ]
                points.append(list(map(round, row[0])))
    if (
        not strokes
        or len(strokes) > 48
        or any(len(p) > 512 or len(set(map(tuple, p))) < 2 for p in strokes)
    ):
        raise ValueError("Empty or oversized stroke")
    return strokes
