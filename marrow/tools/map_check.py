#!/usr/bin/env python3
"""map_check.py TOUR_DIR MAP_DIR --data ORIG_DATA [--back FILE] [--chunks N] [--seed N] [--only X_Z ...] [--air]: compares the packed town map with the world it was cut from, cell by cell.

Takes N chunks by chance (2000), lays what MAP_DIR says over the ground as it was generated and compares all 98,304 cells of each
with the finished world. The files are unpacked here anew, not with the code of map_cut.py. A difference is
  kept   the game's own: snow on grass, distance of leaves, level of water
  water  springs that ran out, froze or washed plants away: flowing, or stone with water or lava beside it and nothing built on it
  trees  plants that were felled: mod/map_build.blood clears them where it builds
  WRONG  anything else, or a sign whose text differs; one of these and the exit code is 1
--only takes chunks of these squares alone. --air takes every chunk of the airports an operator opened, over the world before that.
--back is the file the cut was made with. Nothing of a building that stands by chance may be left in the whole map: no street
dealer, and a stash crate only in the planned insurgent camps, where the original puts them too.
"""
import collections
import pathlib
import random
import struct
import subprocess
import sys
import zlib

import numpy as np

import map_cut
import map_audit
from map_chance import SIGNS, by_chance, planned_camps


class Bytes:
    def __init__(self, data):
        self.b, self.p = data, 0

    def var(self):
        n = shift = 0
        while True:
            c = self.b[self.p]
            self.p += 1
            n |= (c & 127) << shift
            shift += 7
            if c < 128:
                return n

    def take(self, n):
        self.p += n
        return self.b[self.p - n:self.p]


def packed(folder, x, z):
    """{cell: line of states.txt} and {cell: (colour, text)} of a chunk."""
    path = folder / f"{x >> 7}_{z >> 7}.bin"
    if not path.exists():
        return {}, {}
    data = path.read_bytes()
    want = (x & 127) >> 2 | ((z & 127) >> 2) << 5
    count = struct.unpack_from("<H", data)[0]
    start = 2 + 6 * count
    for i in range(count):
        slot, end = struct.unpack_from("<HI", data, 2 + 6 * i)
        if slot == want:
            break
        start = end
    else:
        return {}, {}
    r = Bytes(zlib.decompress(data[start:end]))
    palette = [r.var() for _ in range(r.var())]
    mask = int.from_bytes(r.take(2), "little")
    mine = (x & 3) + (z & 3) * 4
    if not mask >> mine & 1:
        return {}, {}
    for i in range(mine):
        if mask >> i & 1:
            r.take(r.var())
    length = r.var()
    stop = r.p + length
    r.take(32)
    n = r.var()
    gaps = [r.var() for _ in range(n)]
    cells, at = [], 0
    for gap in gaps:
        long = r.var() + 1
        cells += range(at + gap, at + gap + long)
        at += gap + long
    kinds = [palette[r.var()] for _ in range(r.var())]
    states = [s for s in kinds for _ in range(r.var() + 1)]
    assert len(states) == len(cells), f"chunk {x} {z}: {len(cells)} cells but {len(states)} states"
    signs = {}
    for _ in range(r.var()):
        cell, colour = r.var(), r.take(1)[0]
        signs[cell] = colour, r.take(r.var())
    assert r.p == stop, f"chunk {x} {z}: {stop - r.p} bytes left over"
    return dict(zip(cells, states)), signs


def by_water(w, old, new, cells, cell):
    """Whether water or lava did this by itself."""
    a, b = old[cell], new[cell]
    if w.fluid[b]:
        return not w.source[b] or w.fluid[a]
    if w.air[b]:
        return w.fluid[a] and not w.source[a]
    if not w.spring[b] or not (w.spring[a] or w.grown[a]):
        return False
    if cell + 256 in cells:
        return False
    y, z, x = cell >> 8, cell >> 4 & 15, cell & 15
    box = np.s_[max(y - 1, 0):y + 2, max(z - 1, 0):z + 2, max(x - 1, 0):x + 2]
    return bool(w.fluid[old.reshape(384, 16, 16)[box]].any() or w.fluid[new.reshape(384, 16, 16)[box]].any())


def main():
    arg = lambda name, other: int(sys.argv[sys.argv.index(name) + 1]) if name in sys.argv else other
    folder = pathlib.Path(sys.argv[2])
    opened = "--air" in sys.argv
    w = map_cut.Opened(sys.argv[1]) if opened else map_cut.World(sys.argv[1])
    if "--back" in sys.argv:
        w.take_back(sys.argv[sys.argv.index("--back") + 1])
    lines = (folder / "states.txt").read_text().split("\n")
    # two old names may be written alike; all that matters is what the game reads
    text = [map_cut.written(n) for n in w.names]
    first = {}
    alike = np.array([first.setdefault(t, i) for i, t in enumerate(text)])
    number = [first[line] for line in lines]
    pool = sorted(w.base)
    if "--only" in sys.argv:
        only = {tuple(map(int, a.split("_"))) for a in sys.argv[sys.argv.index("--only") + 1:] if not a.startswith("--") and a.count("_") == 1}
        pool = [c for c in pool if (c[0] >> 7, c[1] >> 7) in only]
    chunks = sorted(random.Random(arg("--seed", 1)).sample(pool, min(arg("--chunks", 2000), len(pool))), key=lambda c: (c[0] >> 5, c[1] >> 5, c))
    chunks = [(*c, "") for c in chunks]
    if opened:
        fields = [line.split("\t") for line in (w.root / "tour/opened.tsv").read_text().split("\n")[:-1]]
        chunks = [(*map(int, c.split(",")), f[0]) for f in fields if f[1] == "built" for c in f[2].split()]
    seen, wrong, where = collections.Counter(), collections.Counter(), {}
    for x, z, name in chunks:
        if name:
            w.turn(name)
        done = w.after(x, z)
        if done is None:
            seen["chunks never saved"] += 1
            continue
        old = w.before(x, z).reshape(-1)
        new, things = w.without_chance(x, z, old, *done)
        got = old.copy()
        cells, signs = packed(folder / "air" / name if name else folder, x, z)
        if cells:
            got[np.fromiter(cells, np.int64)] = [number[s] for s in cells.values()]
        seen["chunks compared"] += 1
        seen["chunks built on"] += bool(cells)
        seen["cells"] += len(new)
        seen["cells from the map"] += len(cells)
        off = np.flatnonzero(alike[got] != alike[new])
        for cell in off:
            a, b = got[cell], new[cell]
            if w.same[a] == w.same[b]:
                kind = "kept"
            elif int(cell) not in cells and w.grown[a] and w.air[b]:
                kind = "trees"
            elif int(cell) not in cells and by_water(w, old, new, cells, int(cell)):
                kind = "water"
            else:
                kind = "WRONG"
            seen[kind] += 1
            if kind in ("water", "WRONG"):
                pair = kind, text[a].split("[")[0], text[b].split("[")[0]
                wrong[pair] += 1
                where.setdefault(pair, (x * 16 + int(cell & 15), int(cell >> 8) - 64, z * 16 + int(cell >> 4 & 15)))
        everywhere = np.ones(len(new), bool)
        said = {}
        # a sign that hung there before is in the main map
        for s in map_cut.signs(things, old != new if name else everywhere):
            r = Bytes(s)
            cell, colour = r.var(), r.take(1)[0]
            said[cell] = colour, r.take(r.var())
        seen["signs"] += len(said)
        for cell in said.keys() | signs.keys():
            if said.get(cell) != signs.get(cell):
                seen["WRONG"] += 1
                wrong["WRONG", "sign", str(signs.get(cell))] += 1
                where.setdefault(("WRONG", "sign", str(signs.get(cell))), (x * 16 + (cell & 15), (cell >> 8) - 64, z * 16 + (cell >> 4 & 15)))
    if opened:
        found = ""
    else:
        found = subprocess.run([sys.executable, pathlib.Path(__file__).with_name("map_find.py"), folder, *SIGNS], capture_output=True, text=True, check=True).stdout
    found = [(int(x), int(y), int(z), s.split("[")[0]) for x, y, z, s in (line.split("\t") for line in found.splitlines())]
    camps = [] if opened else planned_camps(map_audit.Audit(sys.argv[1], sys.argv[sys.argv.index("--data") + 1]))
    left = [f"{s} {x} {y} {z}" for x, y, z, s in found if by_chance(camps, s, x, z)]
    print(len(found) - len(left), "stash crates in planned camps")
    seen["WRONG"] += len(left)
    print("of buildings that stand by chance:", *left or ["nothing"])
    for name, n in sorted(seen.items()):
        print(n, name)
    for pair, n in sorted(wrong.items(), key=lambda p: (p[0][0] != "WRONG", -p[1]))[:40]:
        print(n, *pair, "first at", *where[pair])
    sys.exit(seen["WRONG"] > 0 or seen["chunks built on"] == 0)


if __name__ == "__main__":
    main()