#!/usr/bin/env python3
"""road_map.py INDCOMPLEX_ROADNET_DAT OUT_FILES: the roads the original built in the nations world, as `ic_rail` saves them.

The first file is nations/data/indcomplex_roadnet.dat of the server folder of tools/dump/SiteTour.java, the others
mod/assets/indcomplex/data/rail/roads.bin, and data/rail/roads.bin for the tests of ic_rail. The roads themselves come with the
map (tools/map_cut.py); this says where cars drive on them.
"""
import gzip
import pathlib
import struct
import sys

from rail_lines import Nbt, count, signed, text

SAVE_VERSION = 1  # ic_rail.SAVE_VERSION


def road(r):
    """An ic_rail.Road: its first point in half and quarter blocks, and from there each step."""
    p, n = r["p"], len(r["p"]) // 4
    out = struct.pack("<B", r["k"]) + text(r["n"]) + text(r["l"]) + struct.pack("<d", r["w"]) + count(n)
    last = (0, 0, 0)
    for i in range(0, n * 4, 4):
        at = p[i:i + 3]
        out += signed(*(a - b for a, b in zip(at, last))) + struct.pack("<B", p[i + 3])
        last = at
    return out


def main():
    roads = Nbt(gzip.open(sys.argv[1]).read()).value(10)["data"]["roads"]
    out = struct.pack("<H", SAVE_VERSION) + count(len(roads)) + b"".join(map(road, roads))
    for to in map(pathlib.Path, sys.argv[2:]):
        to.parent.mkdir(parents=True, exist_ok=True)
        to.write_bytes(out)
    print(len(roads), "roads,", sum(len(r["p"]) // 4 for r in roads), "points,", len(out), "bytes")


if __name__ == "__main__":
    main()
