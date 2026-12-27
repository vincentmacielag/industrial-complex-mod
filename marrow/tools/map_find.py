#!/usr/bin/env python3
"""map_find.py MAP_DIR WORD...: where the packed nations map has blocks whose state contains one of the words.

One line each: x, y, z and the state, tab separated. Reads what tools/map_cut.py wrote.
"""
import pathlib
import struct
import sys
import zlib

FLOOR, SQUARE, GROUP = -64, 128, 4


class Reader:
    def __init__(self, data):
        self.b, self.p = data, 0

    def var(self):
        n = shift = 0
        while True:
            c = self.b[self.p]
            self.p += 1
            n |= (c & 127) << shift
            if c < 128:
                return n
            shift += 7


def found(raw, wanted):
    """(chunk in the group, cell, state) of every wanted block of a group."""
    r = Reader(raw)
    palette = [r.var() for _ in range(r.var())]
    if not wanted.intersection(palette):
        return
    mask = struct.unpack_from("<H", raw, r.p)[0]
    r.p += 2
    for chunk in range(GROUP * GROUP):
        if not mask >> chunk & 1:
            continue
        end = r.var() + r.p
        r.p += 32
        gaps = [r.var() for _ in range(r.var())]
        cells, at = [], 0
        for gap in gaps:
            at += gap
            long = r.var() + 1
            cells.append((at, long))
            at += long
        ids = [r.var() for _ in range(r.var())]
        flat = (c for a, n in cells for c in range(a, a + n))
        for i in ids:
            here = [next(flat) for _ in range(r.var() + 1)]
            if palette[i] in wanted:
                for cell in here:
                    yield chunk, cell, palette[i]
        r.p = end


def main():
    folder = pathlib.Path(sys.argv[1])
    states = (folder / "states.txt").read_text().split("\n")
    wanted = {i for i, s in enumerate(states) if any(w in s for w in sys.argv[2:])}
    for path in sorted(folder.glob("*.bin")):
        sx, sz = map(int, path.stem.split("_"))
        data = path.read_bytes()
        n = struct.unpack_from("<H", data, 0)[0]
        start = 2 + 6 * n
        for k in range(n):
            slot, end = struct.unpack_from("<HI", data, 2 + 6 * k)
            for chunk, cell, state in found(zlib.decompress(data[start:end]), wanted):
                cx = sx * SQUARE + slot % 32 * GROUP + chunk % GROUP
                cz = sz * SQUARE + slot // 32 * GROUP + chunk // GROUP
                print(cx * 16 + (cell & 15), (cell >> 8) + FLOOR, cz * 16 + (cell >> 4 & 15), states[state], sep="\t")
            start = end


if __name__ == "__main__":
    main()
