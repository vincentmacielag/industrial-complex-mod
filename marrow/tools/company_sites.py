#!/usr/bin/env python3
"""Writes mod/assets/indcomplex/data/site/company_sites.tsv: the box of every company building of the nation map, both corners inside.

python tools/company_sites.py ORIGINAL_RESOURCES [MAP_FOLDER]
ORIGINAL_RESOURCES is src/main/resources/data/indcomplex of the original. It looks for firm ground on each lot, so where a building ended up
is read from the sign it has on our map; its size and its turn are those of NpcBuildings.layout."""
import collections, json, pathlib, struct, sys, zlib

SITE = pathlib.Path(__file__).resolve().parents[1] / "mod/assets/indcomplex/data/site"
orig = pathlib.Path(sys.argv[1])
squares = pathlib.Path(sys.argv[2]) if len(sys.argv) > 2 else SITE / "map"
FORECOURT = 14


class Reader:
    def __init__(self, data):
        self.data, self.at = data, 0

    def take(self, n):
        self.at += n
        return self.data[self.at - n:self.at]

    def var(self):
        n = shift = 0
        while True:
            b = self.take(1)[0]
            n |= (b & 127) << shift
            shift += 7
            if b < 128:
                return n


def signs(sx, sz):
    """x, y, z and text of the signs in a map square, packed as site/built.blood reads it."""
    b = (squares / f"{sx}_{sz}.bin").read_bytes()
    n = struct.unpack_from("<H", b)[0]
    start = 2 + 6 * n
    for i in range(n):
        slot, end = struct.unpack_from("<HI", b, 2 + 6 * i)
        r, start = Reader(zlib.decompress(b[start:end])), end
        [r.var() for _ in range(r.var())]
        mask = int.from_bytes(r.take(2), "little")
        for c in range(16):
            if not mask >> c & 1:
                continue
            r.var()
            r.take(32)
            [r.var() for _ in range(2 * r.var())]  # gaps and runs of cells
            [r.var() for _ in range(2 * r.var())]  # kinds and their runs
            for _ in range(r.var()):
                cell = r.var()
                r.take(1)
                x, z = (sx * 32 + (slot & 31)) * 64 + (c & 3) * 16, (sz * 32 + (slot >> 5)) * 64 + (c >> 2) * 16
                yield x + (cell & 15), (cell >> 8) - 64, z + (cell >> 4 & 15), r.take(r.var()).decode("utf8")


def hall(name):
    path = orig / f"construct/hall_{name}.json"
    return json.loads(path.read_text(encoding="utf8")) if path.exists() else None


firms = {c["id"]: c for c in json.loads((orig / "npc_companies.json").read_text(encoding="utf8"))["companies"]}
places, branches, rows = [], collections.Counter(), []
for a in json.loads((orig / "nations_map/areas.json").read_text(encoding="utf8"))["areas"]:
    places += [(firms[c], a["sea"], lot, 0) for c, lot in (a.get("hq") or {}).items()]
    for lot, c in (a.get("branches") or {}).items():
        branches[c] += 1
        places.append((firms[c], a["sea"], a["lots"][lot], branches[c]))
for firm, sea, lot, index in places:
    looks = firm["looks"]
    names = [f"{firm['build']}__{looks[(index + i) % len(looks)]}" for i in range(len(looks))] + [firm["build"], firm["fallback"]]
    t = next(filter(None, map(hall, names)))
    w, d = t["w"], t["d"] + FORECOURT
    x, z = min(w - 5, w // 2 + 8), t["d"] + 10  # its sign, the front to the south
    x, z = {"W": (d - 1 - z, x), "N": (w - 1 - x, d - 1 - z), "E": (z, w - 1 - x)}.get(sea, (x, z))
    if sea in "WE":
        w, d = d, w
    found = [s for q in {(i >> 11, j >> 11) for i in (lot[0], lot[2]) for j in (lot[1], lot[3])} for s in signs(*q)
             if s[3].split("\n")[2:] in (["Head office", firm["trade"]], ["Branch", firm["trade"]]) and lot[0] <= s[0] < lot[2] and lot[1] <= s[2] < lot[3]]
    assert len(found) == 1, (firm["id"], lot, found)
    x0, ground, z0 = found[0][0] - x, found[0][1] - 2, found[0][2] - z
    assert (x0 - (lot[0] + lot[2]) // 2 + w // 2) % 8 == 0 == (z0 - (lot[1] + lot[3]) // 2 + d // 2) % 8, "it only moves by eights"
    rows.append((x0, ground - 1, z0, x0 + w - 1, ground + max(t["h"], 8), z0 + d - 1))
(SITE / "company_sites.tsv").write_text("x0\ty0\tz0\tx1\ty1\tz1\n" + "".join("\t".join(map(str, r)) + "\n" for r in sorted(rows)), encoding="utf8", newline="\n")
print(len(rows), "company buildings")
