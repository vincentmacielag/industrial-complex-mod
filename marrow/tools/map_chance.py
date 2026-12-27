#!/usr/bin/env python3
"""map_chance.py SERVER_DIR DATA_DIR PLACES.tsv OUT [--jobs N]: what the original started by chance near the tour's players.

Gang houses, drug labs and desert camps come up at random spots around whoever is there, so they belong to nobody's map.
Every stretch of changed ground is put to a place the original has on its lists: site, road, highway, work, area, airport,
town, lot, building. OUT gets the columns of those that belong to chance, for map_cut.py --back. What is printed:
  event    blocks of a street event that stand on: OUT names these one by one, since the road below them has to stay
  chance   on the original's record as a gang site, lab or roaming camp
  unknown  nothing explains it: such a building lost its record, or a list is missing here; look at each one
"""
import collections
import csv
import json
import math
import multiprocessing
import pathlib
import pickle
import sys

import numpy as np

import map_audit
import map_cut
from map_audit import around, spot

# the original's own lists of chunks it has seen to: quays, areas, highways, airports, harbours
CHUNKS = {"indc_living_piers": lambda d: d["chunks"], "indc_areas": lambda d: d["chunks"], "indc_living_roads": lambda d: d["chunks"],
          "indc_air": lambda d: [v for b in d["built"] for v in b["c"]], "indc_harbor": lambda d: [v for b in d["chunks"].values() for v in b]}
STEP = 4  # ground is joined in squares of 4 by 4 columns


def start(root):
    global WORLD
    WORLD = map_cut.World(root)


THINGS = ("sandstone_wall", "lantern", "barrel", "chest", "hay_block", "indcomplex:street_dealer", "indcomplex:stash_crate")
SIGNS = THINGS[5:]  # a drug lab or a gang house has these, also one whose record is lost; crates stand in planned insurgent camps too
WIDEST = 33  # the longest side of a gang's building
AROUND = 12  # how far the ground round such a building is levelled


def look(chunks):
    out, names = [], (WORLD.root / "tour/states.txt").read_text().split("\n")
    kind = np.array([THINGS.index(n) + 1 if (n := s.split("|")[0].removeprefix("minecraft:")) in THINGS else 0 for s in names], np.uint8)
    for x, z in chunks:
        got = map_cut.changes(WORLD, x, z)
        if got is None:
            continue
        old, new, _, built = got
        cols = (built & ~(WORLD.grown[old] | WORLD.grown[new])).reshape(384, 256).any(0)
        if cols.any():
            out.append((x, z, np.packbits(built.reshape(384, 256).any(0)).tobytes(), cols.reshape(4, STEP, 4, STEP).sum((1, 3)).tolist(),
                        [(x * 16 + (c & 15), (c >> 8) - 64, z * 16 + (c >> 4 & 15), THINGS[kind[new[c]] - 1]) for c in np.nonzero(built & (kind[new] > 0))[0].tolist()]))
    return out


def line(pts, step=8):
    for (x0, z0), (x1, z1) in zip(pts, pts[1:]):
        n = max(1, int(math.hypot(x1 - x0, z1 - z0) / step))
        for i in range(n + 1):
            yield round(x0 + (x1 - x0) * i / n), round(z0 + (z1 - z0) * i / n)


def known(a, places):
    """Boxes of all the original has on its lists."""
    nat, out = a.file("nations_map/map"), []
    for s in nat["sites"]:
        h = max(s["w"] or 40, s["d"] or 40, 40) // 2
        out.append(around(s["x"], s["z"], h))
    for r in nat["roads"] + nat["rails"] + a.file("nations_map/highways")["roads"]:
        out += [around(x, z, 6) for x, z in line(r["pts"])]
    out += [tuple(p["pad"]) for p in a.file("nations_map/areas")["areas"] + a.file("nations_map/bigland")["lands"]]
    out += [tuple(p["fp"]) for p in a.file("airports")]
    for p in a.file("nations_map/living")["places"]:
        out += [around(t["x"], t["z"], 60) for t in p["towns"]] + [tuple(l["box"]) for l in p["lots"]]
    out += [tuple(p["quay"]) for p in a.file("nations_map/living")["places"] if len(p.get("quay") or ()) == 4]
    out += [around(m["x"], m["z"], 40) for m in a.file("mine_sites")["sites"]]
    out += [around(d.get("new_x", d["x"]), d.get("new_z", d["z"]), 60) for d in a.file("drydocks")["docks"]]
    out += [around(h["cx"], h["cz"], 40) for h in a.file("pharma_hqs")]
    out += [tuple(d["area"]) for d in a.file("plot_districts")]
    for r in csv.DictReader(open(places, encoding="utf8"), delimiter="\t"):
        v = list(map(int, list(r.values())[3:9]))
        out.append((v[2], v[3], v[4], v[5]))
    for name in ("indc_oil", "indc_heists"):
        out += [(b[0], b[2], b[3], b[5]) for b in (s["box"] for s in a.saved(name)["sites"])]
    out += [(b[0], b[2], b[3], b[5]) for b in (p["b"] for p in a.saved("indc_pharma")["placed"] if p["k"] != "lab")]
    out += [tuple(b["r"]) for b in a.saved("indc_townlife")["boxes"]]
    out += [(c["x0"], c["z0"], c["x1"], c["z1"]) for c in a.saved("indcomplex_property")["exts"]]
    out += [around(spot(s["c"])[0], spot(s["c"])[2], 40) for s in a.saved("indcomplex_military")["sites"]]
    out += [around(spot(p["p"])[0], spot(p["p"])[2], 8) for p in a.saved("indc_townlife_ledger")["locs"]]
    out += [around(spot(s["pos"])[0], spot(s["pos"])[2], 40) for s in a.saved("indc_desert")["sites"]]
    out += [around(e["x"], e["z"], 40) for e in a.saved("indcomplex_world")["structures"]]
    for name, chunks in CHUNKS.items():
        for v in chunks(a.saved(name)):
            x, z = ((v & 0xFFFFFFFF) ^ 1 << 31) - (1 << 31), v >> 32
            out.append((x * 16, z * 16, x * 16 + 15, z * 16 + 15))
    return [(min(b[0], b[2]), min(b[1], b[3]), max(b[0], b[2]), max(b[1], b[3])) for b in out]


def firm(a, places):
    """Boxes of single houses, of desert places and of roads: where one reaches into the area of a building that stands by chance, it stays."""
    nat = a.file("nations_map/map")
    out = [around(x, z, 4) for r in nat["roads"] + nat["rails"] + a.file("nations_map/highways")["roads"] for x, z in line(r["pts"], 4)]
    out += [tuple(b["r"]) for b in a.saved("indc_townlife")["boxes"]]
    out += [tuple(int(r[k]) for k in ("x0", "z0", "x1", "z1")) for r in csv.DictReader(open(places, encoding="utf8"), delimiter="\t") if r["kind"].startswith("insurgent_")]
    out += [(b[0], b[2], b[3], b[5]) for b in (s["box"] for s in a.saved("indc_heists")["sites"])]
    out += [(b[0], b[2], b[3], b[5]) for b in (p["b"] for p in a.saved("indc_pharma")["placed"] if p["k"] != "lab")]
    return [(min(b[0], b[2]), min(b[1], b[3]), max(b[0], b[2]), max(b[1], b[3])) for b in out]


def streets(a, crates):
    """A street of a town's houses with a gang's building on it, laid again as it goes on beside it: road and kerbs at one height and
    a lamp of four blocks at every 14th step of one side. Yields places and states."""
    w = a.world
    name = [n.split("|")[0].split(":")[1] for n in w.names]
    grown = w.grown | w.air
    clear = grown | np.array([n == "light" for n in name])
    dirt, soil = name.index("dirt"), ("dirt", "stone", "sand", "sandstone", "gravel", "coarse_dirt", "andesite", "diorite", "granite")
    for b in sorted({tuple(b["r"]) for b in a.saved("indc_townlife")["boxes"]}):
        if sorted((b[2] - b[0], b[3] - b[1])) != [6, 96] or not any(b[0] - 20 <= x <= b[2] + 20 and b[1] - 20 <= z <= b[3] + 20 for x, z in crates):
            continue
        lies, cols = b[2] - b[0] == 96, {}
        at = lambda u, v: (b[0] + u, b[1] + v) if lies else (b[0] + v, b[1] + u)
        for u in range(97):
            for v in range(7):
                x, z = at(u, v)
                cols[u, v] = w.after(x >> 4, z >> 4)[0].reshape(384, 256)[:, (z & 15) << 4 | x & 15]
        top = collections.Counter(int(np.flatnonzero(~grown[cols[u, 3]])[-1]) for u in range(97)).most_common(1)[0][0]
        # the newer lamps hang one block above the kerb: so the original leaves them
        kinds = lambda u, v: [name[c] for c in cols[u, v][top + 1:] if not clear[c]]
        post = lambda u, v: u % 14 == 6 and v in (0, 6) and len(k := kinds(u, v)) == 4 and len(set(k[:3])) == 1 and k[3] in ("lantern", "street_lamp")
        beside = [x - b[0] if lies else z - b[1] for x, z in crates if b[0] - 20 <= x <= b[2] + 20 and b[1] - 20 <= z <= b[3] + 20]
        roof = [u for u in range(97) for v in range(7) if any(abs(u - q) <= WIDEST for q in beside) and not clear[cols[u, v][top + 3:]].all() and not post(u, v)]
        if len(roof) < 20:
            continue
        near = range(max(min(roof) - 4, 0), min(max(roof) + 4, 96) + 1)
        ways = [collections.Counter(int(cols[u, v][top]) for u in range(97) if u not in near).most_common(1)[0][0] for v in range(7)]
        lamps = [(u, v) for u in range(97) for v in (0, 6) if u not in near and post(u, v)]
        n = m = 0
        for u in near:
            for v in range(7):
                x, z = at(u, v)
                now, want = cols[u, v], cols[u, v].copy()
                like = min((q for q in lamps if u % 14 == 6 and q[1] == v), key=lambda q: abs(q[0] - u), default=None)
                if now[top] == ways[v] and (clear[now[top + 1:]].all() if like is None else post(u, v)):
                    continue
                want[top], want[top + 1:] = ways[v], 0
                if like:
                    want[top + 1:] = np.where(w.grown[cols[like][top + 1:]], 0, cols[like][top + 1:])
                    m += 1
                under = want[top - 6:top]
                under[[name[s] not in soil for s in under]] = dirt
                n += 1
                yield from ((x, int(y) - 64, z, int(want[y])) for y in np.flatnonzero(want != now))
        print("street  ", b, f"laid again from step {near[0]} to {near[-1]}: {n} columns, {m} lamps of {[name[c] for c in {int(cols[q][top + 4]) for q in lamps}]}, way {[name[c] for c in ways]}")


def village_wall(a):
    """A warehouse broke the east wall of the village Sunder Well. Salt Ruin is the same village on other ground: its wall closes the gap."""
    w = a.world
    name = [n.split("|")[0] for n in w.names]
    sand, soil = name.index("minecraft:sand"), ("minecraft:sand", "minecraft:sandstone", "minecraft:stone", "minecraft:gravel")
    col = lambda x, z: w.after(x >> 4, z >> 4)[0].reshape(384, 256)[:, (z & 15) << 4 | x & 15]
    top, twin = 72 + 64, 70 + 64
    for z in range(-19, 18):
        for x in range(24, 32):
            now = col(1331 + x, 803 + z)
            want = now.copy()
            want[top], want[top + 1:] = sand, 0
            under = want[top - 8:top]
            under[[name[s] not in soil for s in under]] = sand
            if x == 25:
                want[top + 1:top + 11] = col(1205 + x, 1014 + z)[twin + 1:twin + 11]
            yield from ((1331 + x, int(y) - 64, 803 + z, int(want[y])) for y in np.flatnonzero(want != now))


def planned_camps(a):
    return [(s["x"], s["z"]) for s in a.file("nations_map/map")["sites"] if s["kind"] == "insurgent_camp"]


def by_chance(camps, what, x, z):
    """Whether this block shows that a building stands by chance."""
    return what in SIGNS and not (what == "indcomplex:stash_crate" and any(abs(x - cx) <= 40 and abs(z - cz) <= 40 for cx, cz in camps))


def chance(a):
    out = {}
    for s in a.saved("indc_underworld")["sites"]:
        if s["k"] != "camp":
            x, y, z = spot(s["c"])
            out[f"{s['k']} {x} {z}"] = around(x, z, s["r"])
    marked = planned_camps(a)
    for c in a.saved("indc_crime")["camps"]:
        x, y, z = spot(c["c"])
        if all(math.hypot(x - mx, z - mz) > 60 for mx, mz in marked):
            out[f"camp {x} {z}"] = around(x, z, 34)
    return out


def events(things):
    """What crime/Events.java puts down for a while and only takes away again when nobody stops the server before."""
    at = lambda x, y, z: things.get((x, y, z))
    for (x, y, z), what in sorted(things.items()):
        if what == "barrel" and at(x + 1, y, z) == "chest" and at(x - 1, y, z) == "hay_block" and at(x, y, z + 1) == "lantern":
            yield "drop", [(x, y, z), (x + 1, y, z), (x - 1, y, z), (x, y, z + 1)]
        if what == "lantern" and at(x, y - 1, z) == at(x + 1, y - 1, z) == at(x + 2, y - 1, z) == "sandstone_wall" and at(x + 8, y, z) == "lantern":
            yield "checkpoint", [(x + i, y - 1, z + j) for i in range(9) for j in range(2)]
        if what == "chest" and not any(at(x + i, y + j, z + k) for i in range(-3, 4) for j in range(-2, 3) for k in range(-3, 4) if i or j or k):
            yield "chest alone", [(x, y, z)]


def pieces(regions, jobs, root, kept):
    """What `look` finds in the whole world; kept in a file, since reading takes half an hour. Take the file away when the world has changed."""
    if kept.exists():
        return pickle.loads(kept.read_bytes())
    with multiprocessing.Pool(jobs, start, (root,)) as pool:
        parts = list(pool.imap_unordered(look, regions.values()))
    kept.write_bytes(pickle.dumps(parts))
    return parts


def main():
    if len(sys.argv) < 5:
        sys.exit(__doc__)
    jobs = int(sys.argv[sys.argv.index("--jobs") + 1]) if "--jobs" in sys.argv else 4
    a = map_audit.Audit(*sys.argv[1:3])
    regions = collections.defaultdict(list)
    for x, z in a.world.base:
        regions[x >> 5, z >> 5].append((x, z))
    cols, cells, things = {}, set(), {}
    for part in pieces(regions, jobs, sys.argv[1], pathlib.Path(sys.argv[4]).with_suffix(".seen")):
        for x, z, bits, counts, found in part:
            things.update({c[:3]: c[3] for c in found})
            cols[x, z] = bits
            cells.update((x * 4 + i, z * 4 + j) for j in range(4) for i in range(4) if counts[j][i] >= 3)
    print(len(cols), "changed chunks")
    # stretches of ground: squares that touch, or have one free square between them
    group, groups, near = {}, [], [(i, j) for i in range(-2, 3) for j in range(-2, 3) if i or j]
    for c in cells:
        if c in group:
            continue
        group[c], todo, mine = len(groups), [c], [c]
        while todo:
            x, z = todo.pop()
            for i, j in near:
                n = x + i, z + j
                if n in cells and n not in group:
                    group[n] = len(groups)
                    todo.append(n)
                    mine.append(n)
        groups.append(mine)
    told, held = set(), set()
    for x0, z0, x1, z1 in known(a, sys.argv[3]):
        for x in range(x0 // STEP, x1 // STEP + 1):
            for z in range(z0 // STEP, z1 // STEP + 1):
                if (x, z) in group:
                    told.add(group[x, z])
                    held.add((x, z))
    back, seen, wide = set(), set(), set()
    boxes, camps, lost = chance(a), planned_camps(a), set()
    for (x, y, z), what in sorted(things.items()):
        if by_chance(camps, what, x, z) and not any(b[0] <= x <= b[2] and b[1] <= z <= b[3] for b in boxes.values()):
            boxes[f"no record: {what} {x} {y} {z}"] = around(x, z, 11)
            mine = {group[c] for c in [(x // STEP + i, z // STEP + j) for i in (-1, 0, 1) for j in (-1, 0, 1)] if c in group}
            n = WIDEST // STEP
            lost |= {c for g in mine for c in groups[g] if abs(c[0] - x // STEP) <= n and abs(c[1] - z // STEP) <= n and c not in held}
    for name, (x0, z0, x1, z1) in sorted(boxes.items()):
        box = {(x, z) for x in range(x0 // STEP, x1 // STEP + 1) for z in range(z0 // STEP, z1 // STEP + 1)}
        here = {group[c] for c in box if c in group}
        size = sum(c in group for c in box) * STEP * STEP
        print("chance ", name, f"{size} columns", "beside a known place" if here & told else "")
        seen |= here
        back |= here - told
        wide |= box
        n = AROUND // STEP
        wide |= {(x + i, z + j) for x, z in box for i in (-n, 0, n) for j in (-n, 0, n) if (x + i, z + j) not in held}
    out = []
    for name, spots in events(things):
        x, y, z = spots[0]
        # one chest is less than a square of changed ground: with a square around it, it belongs to a building
        if name != "chest alone" or not any((x // STEP + i, z // STEP + j) in cells for i in (-1, 0, 1) for j in (-1, 0, 1)):
            print("event  ", name, x, y, z)
            out += ["cell\t%d\t%d\t%d\t0\n" % c for c in spots if c in things]
    out += ["cell\t%d\t%d\t%d\t%d\n" % c for c in [*village_wall(a), *streets(a, [(x, z) for (x, _, z), what in things.items() if by_chance(camps, what, x, z)])]]
    unknown = [g for g in range(len(groups)) if g not in told and g not in seen and len(groups[g]) >= 4]
    for g in sorted(unknown, key=lambda g: -len(groups[g])):
        xs, zs = [c[0] for c in groups[g]], [c[1] for c in groups[g]]
        print("unknown", f"{len(groups[g]) * STEP * STEP} columns, {min(xs) * STEP} {min(zs) * STEP} to {max(xs) * STEP + 3} {max(zs) * STEP + 3}")
    print(len(groups), "stretches,", len(told), "explained,", len(back), "by chance,", len(unknown), "unknown")
    wide |= {(x + i, z + j) for g in back for x, z in groups[g] for i in range(-2, 3) for j in range(-2, 3)}
    wide |= lost
    masks = {}
    for x, z in wide:
        if (x >> 2, z >> 2) in a.world.base:  # also where only the end of a beam reaches in: a log counts as grown above
            m = masks.setdefault((x >> 2, z >> 2), np.zeros((16, 16), bool))
            m[(z & 3) * 4:(z & 3) * 4 + 4, (x & 3) * 4:(x & 3) * 4 + 4] = True
    for x0, z0, x1, z1 in firm(a, sys.argv[3]):
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                if (cx, cz) in masks:
                    masks[cx, cz][max(z0 - cz * 16, 0):z1 - cz * 16 + 1, max(x0 - cx * 16, 0):x1 - cx * 16 + 1] = False
    pathlib.Path(sys.argv[4]).write_text("".join(out) + "".join(f"{x}\t{z}\t{np.packbits(m).tobytes().hex()}\n" for (x, z), m in sorted(masks.items())))


if __name__ == "__main__":
    main()
