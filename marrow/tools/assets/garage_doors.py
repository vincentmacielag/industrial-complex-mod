"""Garage doors in our own way: fifteen states of `lift` instead of a model baked while the game runs.

lift 0 shut; 1 to 3 the curtain's edge is in this cell, that many quarters up; 4 to 11 open, 4 plus 1 with the left
track, plus 2 with the right one, plus 4 with the roll; 12 to 14 covered while the curtain is one to three quarters up,
so its lines run along. build/doors.blood names the same numbers.
"""
STYLES = ("steel", "white", "red", "wood", "glass")
LIFTS = 15
SIDES = {"north": 0, "east": 90, "south": 180, "west": 270}
TRACK_L, TRACK_R, ROLL = (14.5, 0, 0, 16, 16, 4), (0, 0, 0, 1.5, 16, 4), (0, 8, 0, 16, 16, 7)


def is_panel(bid):
    return bid.startswith("garage_door_") and bid[12:] in STYLES


def turned(b, facing):
    x0, y0, z0, x1, y1, z1 = b
    return {"north": b, "south": (16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0),
            "east": (16 - z1, y0, x0, 16 - z0, y1, x1), "west": (z0, y0, 16 - x1, z1, y1, 16 - x0)}[facing]


def words(boxes, facing):
    return "|".join(",".join("%g" % v for v in turned(b, facing)) for b in boxes) or "none"


def shape(facing, lift):
    """(outline, collision) of one state."""
    if 4 <= lift <= 11:
        n = lift - 4
        parts = [b for bit, b in ((1, TRACK_L), (2, TRACK_R), (4, ROLL)) if n & bit]
        return words(parts, facing), "none"
    up = lift * 4 if lift < 4 else 0
    w = words([(0, up, 0, 16, 16, 3)], facing)
    return w, w


def element(lo, hi, tex, uv=None):
    faces = {}
    for side in ("north", "south", "east", "west", "up", "down"):
        f = {"texture": "#" + (tex if isinstance(tex, str) else tex.get(side, "track"))}
        if uv and side in uv:
            f["uv"] = uv[side]
        faces[side] = f
    return {"from": list(lo), "to": list(hi), "faces": faces}


def curtain(y0, y1, v0, v1):
    face = {"north": "front", "south": "back"}
    return element((0, y0, 1), (16, y1, 3), face, {"north": [0, v0, 16, v1], "south": [0, v0, 16, v1]})


def looks(blockstates, models):
    """Puts our blockstates and models over the original's."""
    for style in STYLES:
        bid = "garage_door_" + style
        base = models["block/" + bid]
        parts = {"": base["elements"]}
        for q in (1, 2, 3):
            parts["_covered%d" % q] = [curtain(4 * q, 16, 4 * q, 16), curtain(0, 4 * q, 0, 4 * q)]
            parts["_edge%d" % q] = [curtain(4 * q, 16, 4 * q, 16), element((0, 4 * q, 0.4), (16, 4 * q + 1.6, 3.6), "seal")]
        parts["_left"] = [element(TRACK_L[:3], TRACK_L[3:], "track")]
        parts["_right"] = [element(TRACK_R[:3], TRACK_R[3:], "track")]
        parts["_roll"] = [element((0, 8, 0.1), (16, 16, 7), "roll")]
        head = {k: v for k, v in base.items() if k != "elements"}
        for name, elements in parts.items():
            models["block/" + bid + name] = dict(head, elements=elements)
        shown = [("", (0,))]
        for q in (1, 2, 3):
            shown += [("_edge%d" % q, (q,)), ("_covered%d" % q, (11 + q,))]
        for bit, name in ((1, "_left"), (2, "_right"), (4, "_roll")):
            shown.append((name, [4 + n for n in range(8) if n & bit]))
        states = []
        for name, lifts in shown:
            for facing, y in SIDES.items():
                states.append({"when": {"facing": facing, "lift": "|".join(map(str, lifts))},
                               "apply": {"model": "indcomplex:block/" + bid + name, "y": y}})
        blockstates[bid] = {"multipart": states}
