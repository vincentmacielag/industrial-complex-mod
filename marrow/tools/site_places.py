#!/usr/bin/env python3
"""Writes mod/assets/indcomplex/data/site/places.tsv: every place a player can find in the nations world, one row each.

python tools/site_places.py DATA_DIR ORIGINAL_RESOURCES
DATA_DIR holds the original server's indc_oil.dat, indc_car_dealers.dat, indc_desert.dat, indc_air.dat (its world's data folder), the tour's
scatter.txt, and natsites.json. ORIGINAL_RESOURCES is src/main/resources/data/indcomplex of the original.
The hidden fence hideouts are left out: the original never shows them on a map either. Their number is printed."""
import collections, gzip, json, pathlib, struct, sys, zlib

IC = pathlib.Path(__file__).resolve().parents[1]
data, orig = map(pathlib.Path, sys.argv[1:3])


def nbt(path):
    b, p = gzip.open(path).read(), [0]

    def u(f):
        v = struct.unpack_from(">" + f, b, p[0])[0]
        p[0] += struct.calcsize(">" + f)
        return v

    def s():
        n = u("H")
        v = b[p[0]:p[0] + n].decode("utf8", "replace")
        p[0] += n
        return v

    def val(k):
        if k == 10:
            o = {}
            while (t := u("b")) != 0:
                n = s()
                o[n] = val(t)
            return o
        if k == 8:
            return s()
        if k == 9:
            t, n = u("b"), u("i")
            return [val(t) for _ in range(n)]
        if k in (7, 11, 12):
            return [u({7: "b", 11: "i", 12: "q"}[k]) for _ in range(u("i"))]
        return u({1: "b", 2: "h", 3: "i", 4: "q", 5: "f", 6: "d"}[k])

    u("b"), s()
    return val(10)["data"]


def spot(v):
    x, z = v >> 38, v >> 12 & 0x3ffffff
    return x - (1 << 26) if x >= 1 << 25 else x, z - (1 << 26) if z >= 1 << 25 else z


pack = (IC / "mod/assets/indcomplex/data/site/natmap.bin").read_bytes()
size = struct.unpack_from(">I", pack)[0]
nations = [r.split("\t")[1] for r in zlib.decompress(pack[4:4 + size]).decode().split("\n") if r.startswith("nation\t")]
ends = struct.unpack_from(">4096I", pack, 4 + size)
tiles = {}


def nation(x, z):
    i, j = (min(max(v + 16384 >> 3, 0), 4095) for v in (x, z))
    t = j // 64 * 64 + i // 64
    if t not in tiles:
        first, cells = 4 + size + 4096 * 4, None
        cells = bytearray(zlib.decompress(pack[first + (ends[t - 1] if t else 0):first + ends[t]]))
        for a in range(1, 4096):  # only the heights are stored as differences
            cells[a] = cells[a] + cells[a - 1] & 255
        tiles[t] = cells
    n = tiles[t][4096 + j % 64 * 64 + i % 64]
    return nations[n - 1] if n else ""


rows = []


def add(kind, name, owner, box, note="", at=None, ident=""):
    x0, z0, x1, z1 = box
    x, z = at or ((x0 + x1) // 2, (z0 + z1) // 2)
    rows.append((kind, name, nation(x, z) if owner is None else owner, x, z, min(x0, x1), min(z0, z1), max(x0, x1), max(z0, z1), note, ident))


for s in json.loads((data / "natsites.json").read_text(encoding="utf8"))["sites"]:
    w, d = s["w"], s["d"]  # as they lie in the world, whatever the turn
    add("area" if s["kind"] == "area_pad" else s["kind"], s["name"], s["nation"], (s["x"] - w // 2, s["z"] - d // 2, s["x"] - w // 2 + w - 1, s["z"] - d // 2 + d - 1), s["variant"], (s["x"], s["z"]))
NAMES = {"defense_hq": "Defense Contractor HQ"}
hidden = 0
for line in (data / "scatter.txt").read_text().splitlines():
    f = line.split()
    if len(f) < 7 or f[0] != "s":
        continue
    kind = f[1].split(":")[1]
    if kind == "fence_hideout":
        hidden += 1
        continue
    add(kind, NAMES.get(kind, kind.replace("_", " ").title()), None, tuple(map(int, f[3:7])))
for s in nbt(data / "indc_oil.dat")["sites"]:
    b = s["box"]
    add(s["kind"], s["name"].rsplit(" (", 1)[0], s["nation"], (b[0], b[2], b[3], b[5]))
dealers = nbt(data / "indc_car_dealers.dat")
for v, face in zip(dealers["delivery"], dealers["facing"]):
    x, z = spot(v)  # the bay in front of the door; the lot of 33 x 25 lies behind it, whichever way it faces
    back = {0: (0, -1), 1: (1, 0), 2: (0, 1), 3: (-1, 0)}[face]
    cx, cz = x + back[0] * 12, z + back[1] * 12
    w, d = (25, 33) if back[0] else (33, 25)
    add("car_dealer", "Car Dealer", None, (cx - w // 2, cz - d // 2, cx + w // 2, cz + d // 2), "box about right")
for s in nbt(data / "indc_desert.dat")["sites"]:
    x, z = spot(s["pos"])
    r = 88 if s["kind"] == "insurgent_city" else 32
    add(s["kind"], s["name"], s["en"], (x - r, z - r, x + r - 1, z + r - 1))
for k, v in nbt(data / "indc_air.dat")["pin"].items():
    a = json.loads(v)
    add("airport", a["name"], a["nation"], a["fp"], a["type"] + ("" if k.endswith("_air") else " closed"), ident=k)
areas = json.loads((orig / "nations_map/areas.json").read_text(encoding="utf8"))["areas"]
for s in json.loads((orig / "mine_sites.json").read_text(encoding="utf8"))["sites"]:
    # its ground as the original's MineSites.bounds has it, u running east, south, west or north
    back, front, side = (s["a"] + 12, s["a"] + 52, max(s["a"], s["b"]) + 12) if s["kind"] == "quarry" else (50, 100, 50)
    ux, uz = ((1, 0), (0, 1), (-1, 0), (0, -1))[s["rot"]]
    corners = [(s["x"] + ux * u + uz * v, s["z"] + uz * u + ux * v) for u, v in ((-back, -side), (front, side))]
    add(s["kind"], s["name"], s["nation"], (min(c[0] for c in corners), min(c[1] for c in corners), max(c[0] for c in corners), max(c[1] for c in corners)), at=(s["x"], s["z"]))
firms = {c["id"]: c for c in json.loads((orig / "npc_companies.json").read_text(encoding="utf8"))["companies"]}
for a in areas:
    for c, r in (a.get("hq") or {}).items():
        add("company", firms[c]["name"] + " headquarters", a["nation"], r, firms[c]["trade"])
    for lot, c in (a.get("branches") or {}).items():
        add("company", firms[c]["name"], a["nation"], a["lots"][lot], firms[c]["trade"])

rows.sort(key=lambda r: (r[0], r[3], r[4]))
assert len({(r[0], r[3], r[4]) for r in rows}) == len(rows), "a place is listed twice"
out = IC / "mod/assets/indcomplex/data/site/places.tsv"
out.write_text("kind\tname\tnation\tx\tz\tx0\tz0\tx1\tz1\tnote\tid\n" + "".join("\t".join(map(str, r)) + "\n" for r in rows), encoding="utf8", newline="\n")
print(len(rows), "places,", hidden, "hidden hideouts left out,", out.stat().st_size, "bytes")
print(dict(collections.Counter(r[0] for r in rows).most_common()))
