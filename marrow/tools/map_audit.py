#!/usr/bin/env python3
"""map_audit.py SERVER_DIR DATA_DIR LAW_DIR: whether everything the original builds by itself on the nations map really stands.

SERVER_DIR is the server folder of tools/dump/SiteTour.java, DATA_DIR the original's resources (data/indcomplex) and
LAW_DIR our data/law; all are only read. What is wanted comes from the original's lists of places, not from the tour's own list. For every builder it
prints how many places are wanted, how many the original has down as done, and at how many the ground differs from the
untouched world, then the ones that fail. Exit code 1 when any does.
"""
import collections
import csv
import gzip
import json
import math
import pathlib
import sys

import numpy as np

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import map_cut


def spot(packed):
    def part(low, bits):
        n = packed >> low & (1 << bits) - 1
        return n - (1 << bits) if n >> bits - 1 else n
    return part(38, 26), part(0, 12), part(12, 26)


def plain(kind, v):
    if kind == 10:
        return {k.decode(): plain(*t) for k, t in v.items()}
    if kind == 9:
        return [plain(v[0], t) for t in v[1]]
    return v.decode() if kind == 8 else v.tolist() if kind in (7, 11, 12) else v


class Audit:
    def __init__(self, server, data):
        self.world, self.saves, self.data = map_cut.World(server), pathlib.Path(server) / "nations/data", pathlib.Path(data)
        self.chunks, self.rows, self.failed = {}, [], []

    def saved(self, name):
        path = self.saves / f"{name}.dat"
        if not path.exists():
            return {}
        d = plain(10, map_cut.Nbt(gzip.open(path).read()).value(10))
        return d.get("data", d)

    def file(self, name):
        return json.loads((self.data / f"{name}.json").read_text(encoding="utf8"))

    def changed(self, cx, cz):
        """Which of the 256 columns of a chunk differ from the untouched world, from y 40 up."""
        if (cx, cz) not in self.chunks:
            w = self.world
            a = w.after(cx, cz) if (cx, cz) in w.base else None
            if a is None:
                self.chunks[cx, cz] = np.zeros((16, 16), bool)
            else:
                a, b = np.asarray(a[0]).reshape(-1, 16, 16), np.asarray(w.before(cx, cz)).reshape(-1, 16, 16)
                self.chunks[cx, cz] = (a[104:] != b[104:]).any(axis=0)
        return self.chunks[cx, cz]

    def block(self, x, y, z):
        a = self.world.after(x >> 4, z >> 4)
        return "" if a is None else self.world.names[a[0][(y + 64) * 256 + (z & 15) * 16 + (x & 15)]].split("|")[0]

    def height(self, box):
        """The lowest and the highest block that was set in a box on the ground; what was only taken away does not count."""
        x0, z0, x1, z1 = box
        low, high, w = 320, -64, self.world
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                now, was = np.asarray(w.after(cx, cz)[0]).reshape(-1, 16, 16), np.asarray(w.before(cx, cz)).reshape(-1, 16, 16)
                part = np.s_[104:, max(z0 - cz * 16, 0):z1 - cz * 16 + 1, max(x0 - cx * 16, 0):x1 - cx * 16 + 1]
                air = np.array([n.split("|")[0] in ("minecraft:air", "minecraft:cave_air", "minecraft:light") for n in w.names])
                ys = np.nonzero(((now[part] != was[part]) & ~air[now[part]]).any(axis=(1, 2)))[0]
                if len(ys):
                    low, high = min(low, int(ys[0]) + 40), max(high, int(ys[-1]) + 40)
        return low, high

    def share(self, box):
        """How much of a box on the ground, x0 z0 x1 z1, has changed."""
        x0, z0, x1, z1 = box
        n = 0
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                n += int(self.changed(cx, cz)[max(0, z0 - cz * 16):z1 - cz * 16 + 1, max(0, x0 - cx * 16):x1 - cx * 16 + 1].sum())
        return n / ((x1 - x0 + 1) * (z1 - z0 + 1))

    def row(self, what, wanted, least=0.3, done=None):
        """wanted: name to box or None where only the record can tell; done: names on record, None where nothing is kept."""
        low = {n: self.share(b) for n, b in wanted.items() if b}
        low = {n: s for n, s in low.items() if s < least}
        open_ = [] if done is None else sorted(set(wanted) - set(done))
        stand = sum(1 for b in wanted.values() if b) - len(low)
        self.rows.append((what, len(wanted), "-" if done is None else len(wanted) - len(open_), stand if any(wanted.values()) else "-"))
        for n in sorted(set(open_) | set(low)):
            b = wanted[n]
            self.failed.append((what, n, "not on record" if n in open_ else "on record", f"{low.get(n, self.share(b) if b else 0):.0%} changed" if b else "",
                                f"{(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}" if b else ""))


def around(x, z, r):
    return x - r, z - r, x + r, z + r


def quay(port):
    """The apron of a quay without its last blocks, and its pier: AreaLayout.quayBox and Piers.columns."""
    (ax, az), (bx, bz) = port["quay"]
    side = 0 if port["dir"] % 2 == 0 else 1  # which way the quay runs: along x or along z
    out = -1 if port["dir"] in (0, 3) else 1
    edge = az if side == 0 else ax
    lo, hi = sorted((ax, bx) if side == 0 else (az, bz))
    at = max(lo + 2, min(hi - 2, port["harbour"][side] + 40))
    near = port["harbour"][1 - side]

    def box(u0, u1, v0, v1):
        v0, v1 = sorted((v0, v1))
        return (u0, v0, u1, v1) if side == 0 else (v0, u0, v1, u1)
    return box(lo + 2, hi - 3, edge - out * 4, edge - out * 20), box(at - 2, at + 2, near + out, near + out * 32)


def main():
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    a = Audit(*sys.argv[1:3])
    nat = a.file("nations_map/map")
    sites, built = nat["sites"], set(a.saved("indcomplex_nations_map")["built"])

    kinds = collections.defaultdict(dict)
    for s in sites:
        if not s["kind"].startswith("area_"):
            kinds[s["kind"]][s["id"]] = around(s["x"], s["z"], max(6, min(s["w"] or 40, s["d"] or 40) * 2 // 5))
    for k, w in sorted(kinds.items()):
        a.row("map: " + k, w, 0.15 if k in ("dock", "insurgent_camp", "insurgent_village") else 0.3, built)

    roads = a.file("nations_map/highways")
    gone, held = set(roads["replaces"]), set(a.file("nations_map/held_roads")["held"])
    closed = {b.split("|")[-1] for b in built if b.startswith("rd|close|")}
    old = {r["id"]: None for r in nat["roads"] if r["id"] not in gone and r["id"] not in held}
    # one that is closed was stopped on the way, or never begun: it is not built, whatever of it stands
    a.row("map roads", old, done=built - closed)
    print("map roads the original stopped and closed:", len(closed & set(old)), *sorted(closed & set(old), key=lambda r: int(r[5:])))

    def line(pts, step=24):
        for (x0, z0), (x1, z1) in zip(pts, pts[1:]):
            n = max(1, int(math.hypot(x1 - x0, z1 - z0) / step))
            for i in range(n):
                yield round(x0 + (x1 - x0) * i / n), round(z0 + (z1 - z0) * i / n)
    pieces = {f"{r['id']} {i // 8}": around(x, z, 3) for r in roads["roads"] for i, (x, z) in enumerate(line(r["pts"])) if i % 8 == 4}
    a.row("highways, a look every 192 blocks", pieces, 0.3)

    areas = a.file("nations_map/areas")["areas"]
    lands = a.file("nations_map/bigland")["lands"]
    # the yards round them are level ground that nobody builds on
    a.row("industrial parks", {p["id"]: tuple(p["park"]) for p in areas if p.get("park")}, 0.5)
    a.row("launch grounds", {f"{p['id']} {i}": tuple(b) for p in areas for i, b in enumerate(p.get("launch") or [])}, 0.15)
    ported = [p for p in areas + lands if p.get("port")]
    a.row("quays", {p["id"]: quay(p["port"])[0] for p in ported}, 0.5)
    ports = {p["id"]: p for p in a.file("airports")}
    air = {b["id"] for b in a.saved("indc_air").get("built", [])}
    a.row("airports that open themselves", {i: (p["fp"][0] + 8, p["fp"][1] + 8, p["fp"][2] - 8, p["fp"][3] - 8) for i, p in ports.items() if i.endswith("_air")}, 0.6, air)
    a.row("piers", {p["id"]: quay(p["port"])[1] for p in ported}, 0.5)

    stops = a.saved("indc_shipping")["stops"]
    a.row("ticket booths of harbours", {s["n"]: around(spot(s["p"])[0], spot(s["p"])[2], 6) for s in stops if s["k"] == "harbour"}, 0.05,
          {s["n"] for s in stops if s.get("c", -1 << 63) != -1 << 63})

    docks = {d["id"]: d for d in a.saved("indcomplex_drydocks")["docks"]}
    a.row("drydocks", {d["id"]: around(d.get("new_x", d["x"]), d.get("new_z", d["z"]), 14) for d in a.file("drydocks")["docks"]}, 0.3, {i for i, d in docks.items() if d["built"]})
    a.row("mines and quarries", {m["id"]: around(m["x"], m["z"], 16) for m in a.file("mine_sites")["sites"]}, 0.3, a.saved("indcomplex_mine_build").get("complete", []))
    works = a.file("plot_districts")
    a.row("industrial districts", {d["id"]: (min(d["area"][0], d["area"][2]), min(d["area"][1], d["area"][3]), max(d["area"][0], d["area"][2]), max(d["area"][1], d["area"][3])) for d in works}, 0.6,
          a.saved("indc_plot_districts").get("complete", []))
    lots = a.file("finished_lots")
    n = sum(lots["kinds"][s["kind"]]["count"] for s in lots["sites"])
    up = a.saved("indc_nation_factories")
    a.row("finished lots", {f"place {i}": None for i in range(n)}, done={f"place {i}" for i in range(len(up.get("built", [])))})

    firms = a.saved("indcomplex_npcco")["built"]
    place = {}
    for p in areas:
        place.update({f"{p['id']}/hq/{who}": tuple(box) for who, box in p.get("hq", {}).items()})
        place.update({f"{p['id']}/{lot}/{who}": tuple(p["lots"][lot]) for lot, who in p.get("branches", {}).items()})
    # each stands somewhere on its lot, and the record says how far from the middle
    off = {b["key"]: (b["dx"], b["dz"]) for b in firms}
    place = {k: around((b[0] + b[2]) // 2 + off[k][0], (b[1] + b[3]) // 2 + off[k][1], 6) if k in off else b for k, b in place.items()}
    a.row("company buildings", place, 0.5, {b["key"] for b in firms if b["done"]})

    ph = a.saved("indc_pharma")
    a.row("pharma headquarters", {h["company"]: around(h["cx"], h["cz"], 18) for h in a.file("pharma_hqs")}, 0.3, ph["hqb"])
    a.row("pharmacies", {"ph:" + s["id"]: None for s in sites if s["kind"] in ("capital", "town")}, done=ph["done"])
    a.row("pharmacies on record", {f"{i}": (p["b"][0], p["b"][2], p["b"][3], p["b"][5]) for i, p in enumerate(ph["placed"])}, 0.5)

    towns = [s for s in sites if s["kind"] in ("capital", "town", "colony", "hamlet")]
    law = set(a.saved("indc_law")["flags"])
    oil, safe = a.saved("indc_oil"), a.saved("indc_heists")
    for d in (oil, safe):
        d["keys"] = {k["k"] if isinstance(k, dict) else k for k in d["keys"]}
    a.row("gas stations", {s["id"]: None for s in towns}, done={s["id"] for s in towns if f"station:{s['x']},{s['z']}" in oil["keys"]})
    for k in sorted({s["kind"] for s in oil["sites"]}):
        a.row(k + " on record", {f"{s['name']} {s['box'][0]} {s['box'][2]}": (s["box"][0], s["box"][2], s["box"][3], s["box"][5]) for s in oil["sites"] if s["kind"] == k}, 0.3)
    keys = {k.split(":")[-1] for k in safe["keys"] if k.startswith(("branch:", "bank:"))}
    a.row("banks", {s["id"]: None for s in towns if s["kind"] in ("capital", "colony") or s["kind"] == "town" and s["variant"] != "farming"},
          done={s["id"] for s in towns if f"{s['x']},{s['z']}" in keys})
    a.row("casinos", {n: None for n in ("valemont", "red_mesa")}, done={k.split(":")[1] for k in safe["keys"] if k.startswith("casino:")})
    a.row("banks and casinos on record", {f"{s['name']} {s['box'][0]} {s['box'][2]}": (s["box"][0], s["box"][2], s["box"][3], s["box"][5]) for s in safe["sites"]}, 0.3)
    a.row("police stations", {s["id"]: None for s in towns if s["kind"] == "capital"}, done={s["id"] for s in towns if f"st{s['x']}_{s['z']}" in law})
    a.row("wanted boards", {s["id"]: None for s in towns}, done={s["id"] for s in towns if f"bd{s['x']}_{s['z']}" in law})
    post = a.saved("indcomplex_military")["sites"]
    a.row("bases and posts on record", {f"{s['k']} {s['n']} {spot(s['c'])[0]} {spot(s['c'])[2]}": around(spot(s["c"])[0], spot(s["c"])[2], 10) for s in post}, 0.3)
    # the table of the game, both ways: whoever it names has a building, and no outpost stands without a row
    middle = {spot(s["c"])[::2] for s in post}
    camps = {(int(r["x"]), int(r["z"])): r for r in csv.DictReader(open(pathlib.Path(sys.argv[3]) / "army_camps.tsv", encoding="utf8"), delimiter="\t")}
    a.row("army_camps.tsv, its building", {f"{r['nation']} {r['kind']} {x} {z}": around(x, z, 10) for (x, z), r in camps.items()}, 0.3, {f"{r['nation']} {r['kind']} {x} {z}" for (x, z), r in camps.items() if (x, z) in middle})
    asked = [l.split("\t") for l in (pathlib.Path(sys.argv[3]) / "outposts-asked.tsv").read_text().split("\n")]
    grid = [(int(l[1]), int(l[2])) for l in asked if l[0] == "free"] + [tuple(map(int, l[8].split(":")[::2])) for l in asked if l[:2] == ["site", "strewn"]]
    a.row("outposts of the grid, their row in army_camps.tsv", {f"{x} {z}": around(x, z, 10) for x, z in grid}, 0.3, {f"{x} {z}" for x, z in camps})
    with open(pathlib.Path(sys.argv[3]) / "heights.tsv", "w", encoding="utf8", newline="\n") as f:
        for s in post:
            x, _, z = spot(s["c"])
            low, high = a.height((x - s["w"] // 2, z - s["d"] // 2, x - s["w"] // 2 + s["w"] - 1, z - s["d"] // 2 + s["d"] - 1))
            f.write(f"{x}\t{z}\t{low}\t{high}\n")
    a.row("houses of the districts", {str(b["r"]): (b["r"][0] + 2, b["r"][1] + 2, b["r"][2] - 2, b["r"][3] - 2) for b in a.saved("indc_townlife")["boxes"]}, 0.2)
    a.row("the Ledger's places", {p["n"]: around(spot(p["p"])[0], spot(p["p"])[2], 3) for p in a.saved("indc_townlife_ledger")["locs"]}, 0.5)
    crime = a.saved("indc_crime")["shops"]
    a.row("electronics, jewelry, pawn shops and syndicate houses", {f"{s['t']} {s['n']} {i}": around(spot(s["f"])[0], spot(s["f"])[2], 3) for i, s in enumerate(crime)}, 0.5)
    for name, first, right in (("ledger_places", "name", lambda x, y, z: a.block(x, y, z) == "indcomplex:transfer_pad"),
                               ("crime_shops", "type", lambda x, y, z: a.block(x, y, z) == "minecraft:air" and a.block(x, y - 1, z) in ("minecraft:stone_bricks", "minecraft:polished_blackstone"))):
        rows = list(csv.DictReader(open(pathlib.Path(sys.argv[3]) / f"{name}.tsv", encoding="utf8"), delimiter="\t"))
        named = {f"{r[first]} {r['x']} {r['y']} {r['z']}": tuple(int(r[k]) for k in "xyz") for r in rows}
        a.row(f"{name}.tsv, the block it names", {n: None for n in named}, done={n for n, at in named.items() if right(*at)})
    store = collections.Counter(s["kind"] for s in a.saved("indc_stores")["stores"])
    for k, n in (("shop_bakery", 76), ("shop_grocery", 76), ("shop_guns", 37)):
        a.row(k, {f"{i}": None for i in range(n)}, done={f"{i}" for i in range(store[k])})
    for what, name, field, n in (("substations", "indcomplex_towngrid", "subs", 76), ("car dealers", "indc_car_dealers", "delivery", 10), ("rail stations", "indcomplex_rail", "stations", 6)):
        have = len(a.saved(name)[field])
        a.row(what, {f"{i}": None for i in range(n)}, done={f"{i}" for i in range(have)})
    a.row("rail lines", {r["id"]: None for r in nat["rails"]}, done={k.split("|")[-1] for k in a.saved("indcomplex_rail")["linked"]})

    live, homes, bare, streets = a.saved("indc_living_towns").get("d", {}), {}, {}, {}
    for p in a.file("nations_map/living")["places"]:
        for t in p["towns"]:
            streets[t["id"]] = around(t["x"], t["z"], 20)
        for l in p["lots"]:
            (homes if l["kind"] == "house" else bare)[l["id"]] = tuple(l["box"])
    a.row("small towns", streets, 0.5)
    a.row("houses of small towns", homes, 0.3)
    a.row("bare lots of small towns", bare, 0.02)
    drawn = a.saved("indc_blend")["roads"]
    estates = [s for s in sites if s["kind"] == "estate"]
    a.row("streets from the estates", {f"{s['id']} {i}": None for s in estates for i in (0, 1)},
          done={f"{s['id']} {i}" for s in estates for i in (0, 1) if any(k.startswith("road:estate_" + s["nation"]) and k.endswith(f"_{i}") for k in drawn)})
    world = a.saved("indcomplex_world")
    a.row("spawn town, mill, scrapyard, roads, north district, casino, park", {n: None for n in ("town", "roads", "north", "casino", "park")},
          done={n for n, ok in (("town", world.get("townBuilt")), ("roads", world.get("roads")), ("north", world.get("north")), ("casino", a.saved("indc_casino").get("built")),
                                ("park", a.saved("indcomplex_property").get("parkState") == 3)) if ok})

    print(f"{'builder':58}{'wanted':>8}{'on record':>11}{'stand':>8}")
    for r in a.rows:
        print(f"{r[0]:58}{r[1]:>8}{r[2]:>11}{r[3]:>8}")
    print()
    for k, n in collections.Counter(f[0] for f in a.failed).items():
        some = [f for f in a.failed if f[0] == k]
        print(f"{k}: {n} open")
        for f in some[:14]:
            print("   ", *f[1:])
    sys.exit(bool(a.failed))


if __name__ == "__main__":
    main()
