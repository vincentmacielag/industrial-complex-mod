#!/usr/bin/env python3
"""map_letters.py TOUR_DIR FILE OUT: the lettering on the buildings and signposts of the finished nations world, as a table.

The original hangs it up as text displays. FILE is what tools/map_chance.py writes: what hangs on ground that stays as it was
generated is left out, and so are the boards of lots, which the mod letters itself. One line each: x, y and z of the lower
middle, the quarter turns from south to east, the size, the color, 1 for a dark board behind, and the text with | between lines.
"""
import collections, gzip, json, pathlib, sys, zlib
import numpy as np
from rail_lines import Nbt

SIDE = {0: 0, 90: 3, 180: 2, 270: 1}


def displays(folder):
    for f in sorted(folder.glob("*.mca")):
        b = f.read_bytes()
        for i in range(len(b) and 1024):
            at = int.from_bytes(b[i * 4:i * 4 + 3], "big") * 4096
            if at:
                raw = b[at + 5:at + 4 + int.from_bytes(b[at:at + 4], "big")]
                yield from (e for e in Nbt(zlib.decompress(raw)).value(10)["Entities"] if e["id"] == "minecraft:text_display")


tour, back, out = map(pathlib.Path, sys.argv[1:4])
gone = {}
for l in back.read_text().split("\n")[:-1]:
    if not l.startswith("cell"):
        x, z, bits = l.split("\t")
        gone[int(x), int(z)] = np.unpackbits(np.frombuffer(bytes.fromhex(bits), np.uint8))
rows, left = set(), collections.Counter()
for e in displays(tour / "nations/entities"):
    if e.get("Tags"):
        left["board of a lot"] += 1
        continue
    x, y, z = e["Pos"]
    cx, cz = int(x // 16), int(z // 16)
    if (cx, cz) in gone and gone[cx, cz][int(z // 1 % 16) << 4 | int(x // 1 % 16)]:
        left["stands by chance"] += 1
        continue
    t = json.loads(e["text"])
    text = "|".join(l.rstrip() for l in t["text"].split("\n"))
    assert t["bold"] and e["billboard"] == "fixed" and e["alignment"] == "center" and "\t" not in text and "|" not in t["text"], t
    rows.add((round(x, 2), round(y, 2), round(z, 2), SIDE[round(e["Rotation"][0]) % 360], round(e["transformation"]["scale"][0], 2), int(t["color"][1:], 16), int(e["background"] != 0), text))
head = "x y z turn size color board text".split()
out.write_text("".join("\t".join(map(str, r)) + "\n" for r in [head] + sorted(rows)), encoding="utf8", newline="\n")
print(len(rows), "letterings; left out:", dict(left))
