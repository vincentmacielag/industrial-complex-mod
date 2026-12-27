#!/usr/bin/env python3
"""air_lots.py FIRST SECOND: writes data/property/air_lots.tsv, the lots of the airports that stay closed until an operator opens them.
Columns as in lots.tsv, and `folder`, the airport's folder in mod/assets/indcomplex/data/site/map/air. FIRST and SECOND are the data files
of the original's world with the airports opened without and with the two parks. A board is where the map with the airport on it has it.
Then run tools/assets/gen_site_tables.py."""
import gzip
import pathlib
import sys

from map_check import packed
from rail_lines import Nbt

IC = pathlib.Path(__file__).resolve().parents[1]
MAP = IC / "mod/assets/indcomplex/data/site/map"
BOARDS = {i for i, l in enumerate((MAP / "states.txt").read_text(encoding="utf8").split("\n")) if l.startswith("indcomplex:for_sale_sign")}
HALF = "hangar1", "aero1", "test1"


def spot(v):
    x, y, z = v >> 38, v & 0xfff, v >> 12 & 0x3ffffff
    return x - (1 << 26) if x >= 1 << 25 else x, y - 4096 if y >= 2048 else y, z - (1 << 26) if z >= 1 << 25 else z


def board(folder, c):
    """The board beside the lot's first corners, the lowest where two hang over each other."""
    found = []
    for cx in range((c["x0"] - 4) >> 4, ((c["x1"] + 4) >> 4) + 1):
        for cz in range((c["z0"] - 4) >> 4, ((c["z1"] + 4) >> 4) + 1):
            # the airport's files hold only what differs from the map
            for cell, state in (packed(MAP, cx, cz)[0] | packed(MAP / "air" / folder, cx, cz)[0]).items():
                x, y, z = cx * 16 + (cell & 15), (cell >> 8) - 64, cz * 16 + (cell >> 4 & 15)
                gap = max(c["x0"] - x, x - c["x1"], c["z0"] - z, z - c["z1"])
                if state in BOARDS and 1 <= gap <= 3:
                    found.append((y, x, z))
    if not found:
        # the airport was cut against a world where it hung already, and the map before that: mod/airfields.blood hangs it
        print("no board in the files:", folder, c["key"], spot(c["signPos"]))
        return spot(c["signPos"])
    y, x, z = min(found)
    if len(found) > 1:
        print(folder, c["key"], "boards", found)
    return x, y, z


rows = ["key name nation kind x0 z0 x1 z1 y price bare tier w d sx sy sz folder".split()]
for path, second in ((sys.argv[1], False), (sys.argv[2], True)):
    book = Nbt(gzip.open(pathlib.Path(path) / "indcomplex_property.dat").read()).value(10)["data"]
    for c in book["exts"]:
        home, _, lot = c["key"].rpartition("_")
        if not home.endswith("_intl"):
            continue
        parks = home.split("_")[0] in ("ironhaven", "valemont")
        if parks:
            folder = home + "_alone" if not second else home.replace("_intl", "_park") if lot in HALF else home
        elif second:
            folder = home
        else:
            continue
        rows.append([c["key"], "", c["region"], c["lotKind"], c["x0"], c["z0"], c["x1"], c["z1"], c["y0"] + 4, c["price"], c["land"], -1, c["bw"], c["bd"], *board(folder, c), folder])
        if rows[-1][15] != c["y0"] + 5:
            print("not on the ground of its lot:", rows[-1])
rows[1:] = sorted(rows[1:], key=lambda r: (r[-1], r[0]))
(IC / "data/property/air_lots.tsv").write_text("".join("\t".join(map(str, r)) + "\n" for r in rows), encoding="utf8", newline="\n")
print(len(rows) - 1, "lots")
