#!/usr/bin/env python3
"""map_drawn.py MAP_DIR IDS.txt OUT.tsv: every block of the packed town map whose own model is empty, with state and place.

IDS.txt has one block id a line. The game draws these as moving models, so somebody has to be told where they stand.
Prints how many there are of each.
"""
import collections
import pathlib
import struct
import sys
import zlib

import map_check


def main():
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    folder, ids = pathlib.Path(sys.argv[1]), set(pathlib.Path(sys.argv[2]).read_text().split())
    states = (folder / "states.txt").read_text().split("\n")
    want = {i for i, s in enumerate(states) if s.split("[")[0].split("|")[0] in ids}
    rows, count = [], collections.Counter()
    for path in sorted(folder.glob("*_*.bin")):
        sx, sz = map(int, path.stem.split("_"))
        data = path.read_bytes()
        n = struct.unpack_from("<H", data)[0]
        start = 2 + 6 * n
        for i in range(n):
            slot, end = struct.unpack_from("<HI", data, 2 + 6 * i)
            r = map_check.Bytes(zlib.decompress(data[start:end]))
            start = end
            if want.isdisjoint([r.var() for _ in range(r.var())]):
                continue
            for k in range(16):
                x, z = sx * 128 + (slot & 31) * 4 + (k & 3), sz * 128 + (slot >> 5) * 4 + (k >> 2)
                for cell, s in map_check.packed(folder, x, z)[0].items():
                    if s in want:
                        rows.append((x * 16 + (cell & 15), (cell >> 8) - 64, z * 16 + (cell >> 4 & 15), states[s]))
                        count[states[s].split("[")[0].split("|")[0]] += 1
    rows.sort()
    pathlib.Path(sys.argv[3]).write_text("x\ty\tz\tstate\n" + "".join("%d\t%d\t%d\t%s\n" % r for r in rows))
    for k, v in count.most_common():
        print(f"{v:7} {k}")
    print(len(rows), "blocks")


main()
