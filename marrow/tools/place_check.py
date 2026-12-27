#!/usr/bin/env python3
"""place_check.py [MAP_DIR]: does what the game's tables point at stand on the nations map?

For each place: is there the block the game looks for (BLOCKS), is anything built where somebody works, and has whoever stands there
ground under the feet and room for the body. Buildings and sites are held against the others of their kind. Places on closed airports are
asked with the airport's own files over the map. What is odd in the original's finished world too is in KNOWN, with its number; anything
else is printed, and it ends with 1.
"""
import collections
import csv
import pathlib
import re
import sys

import map_lots
from map_check import packed
from map_fit import AIR, FLOOR, Map, block
from map_port import Land

IC = pathlib.Path(__file__).resolve().parents[1]
SITE = "mod/assets/indcomplex/data/site/"
NEAR = 5  # so far from somebody their building has to begin
# where the game itself asks for a block: table, kind, block within so many blocks of the place
BLOCKS = {
    ("data/property/lots.tsv", ""): ("indcomplex:for_sale_sign", 0),
    ("data/world/stations.tsv", "door"): ("indcomplex:cell_door", 0),
    ("data/world/stations.tsv", "intercom"): ("indcomplex:cell_intercom", 0),
    ("data/energy/map_subs.tsv", ""): ("indcomplex:substation_panel", 0),
    ("data/law/ledger_places.tsv", "front"): ("indcomplex:transfer_pad", 0),
    ("data/law/ledger_places.tsv", "hideout"): ("indcomplex:transfer_pad", 0),
    ("harbours", ""): ("indcomplex:harbor_master", 24),
}
# table, kind and what is odd: how often, in the original's own world, from which these tables and the map both come
KNOWN = {
    # guards of towers whose ground another building got afterwards
    ("data/people/towns.tsv", "fdpa soldier", "nothing under the feet"): 7,
    ("data/people/towns.tsv", "fdpa soldier", "nothing built there"): 5,
    # fighters in high rooms, four or five blocks over the floor
    ("data/realm/desert_spots.tsv", "fighter", "nothing under the feet"): 12,
    # the plan of the building has them in the coal, the derrick, the furnace or a wall, the same in each copy
    ("data/people/towns.tsv", "keystone_steel worker", "no room for a body"): 41,
    ("data/people/towns.tsv", "pioneer_petroleum worker", "no room for a body"): 73,
    ("data/people/towns.tsv", "frostpine_mining merchant", "no room for a body"): 31,
    ("data/people/towns.tsv", "apex_superalloys worker", "no room for a body"): 13,
    ("data/people/towns.tsv", "northfield_titanium worker", "no room for a body"): 12,
    # another building stands over theirs
    ("data/people/towns.tsv", " resident", "no room for a body"): 2,
    ("data/people/towns.tsv", "fdpa soldier", "no room for a body"): 1,
    ("data/people/towns.tsv", "lumber_store merchant", "no room for a body"): 1,
    ("data/people/towns.tsv", "frostpine_furs merchant", "no room for a body"): 1,
    ("data/people/towns.tsv", "frostpine_furs merchant", "nothing built there"): 1,
    ("data/people/towns.tsv", "frostpine_mining merchant", "nothing built there"): 1,
    ("data/people/towns.tsv", "crossroads_parts merchant", "nothing built there"): 1,
    ("data/people/towns.tsv", "trailhead_outfitters salesperson", "no room for a body"): 1,
    ("data/people/towns.tsv", "bedrock_builders salesperson", "no room for a body"): 1,
    # street lamps on the very spot
    ("data/people/towns.tsv", " guard", "no room for a body"): 4,
    ("ferry stops", "", "no room for a body"): 6,
}


def rows(path):
    with open(IC / path, encoding="utf8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


class World:
    def __init__(self, folder):
        self.map, self.land, self.over = Map(folder), Land(), {}

    def get(self, x, y, z, folder=""):
        if folder:
            key = folder, x >> 4, z >> 4
            if key not in self.over:
                self.over[key] = packed(self.map.folder / "air" / folder, x >> 4, z >> 4)[0]
            line = self.over[key].get((y - FLOOR) << 8 | (z & 15) << 4 | x & 15)
            if line is not None:
                return self.map.names[line]
        return self.map.get(x, y, z)

    def solid(self, x, y, z, folder=""):
        s = self.get(x, y, z, folder)
        return y <= self.land.top(x, z) if s is None else not map_lots.passable(s) and block(s) != "minecraft:water"

    def built(self, x, y, z, folder=""):
        """How many blocks round a place are more than ground, up to five."""
        n = 0
        for a in range(-NEAR, NEAR + 1):
            for c in range(-NEAR, NEAR + 1):
                for h in range(-3, 6):
                    s = self.get(x + a, y + h, z + c, folder)
                    if s and block(s) not in map_lots.QUIET and block(s) not in map_lots.LOOSE:
                        n += 1
                        if n == 5:
                            return n
        return n

    def round(self, x, y, z, far, folder=""):
        """The blocks near a place, by name."""
        out = set()
        for a in range(-far, far + 1):
            for c in range(-far, far + 1):
                for h in range(-2, 5) if far else (0,):
                    s = self.get(x + a, y + h, z + c, folder)
                    if s and block(s) != AIR:
                        out.add(block(s))
        return out


def places():
    """(table, kind, name, x, y, z, whether somebody stands there, the closed airport it belongs to)."""
    for path, kind, name, at, stands in (
            ("data/property/lots.tsv", None, "key", ("sx", "sy", "sz"), False), ("data/property/air_lots.tsv", None, "key", ("sx", "sy", "sz"), False),
            ("data/world/stations.tsv", "what", "station", ("x", "y", "z"), False), ("data/energy/map_plants.tsv", None, "key", ("desk_x", "desk_y", "desk_z"), True),
            ("data/energy/map_subs.tsv", None, "nation", ("x", "y", "z"), False), ("data/law/crime_shops.tsv", "type", "nation", ("x", "y", "z"), True),
            ("data/law/ledger_places.tsv", "kind", "name", ("x", "y", "z"), False), ("data/realm/posts.tsv", "role", "nation", ("x", "y", "z"), True),
            ("data/realm/desert_spots.tsv", "kind", "place", ("x", "y", "z"), True), ("data/people/towns.tsv", None, "name", ("x", "y", "z"), True),
            ("data/people/firm_clerks.tsv", None, "company", ("x", "y", "z"), True), ("data/people/airport_clerks.tsv", None, "airport", ("x", "y", "z"), True),
            ("data/move/parked.tsv", None, "kind", ("x", "y", "z"), True)):
        for r in rows(path):
            what = f"{r['company']} {r['role']}" if "company" in r and "firm" not in path else r[kind] if kind else ""
            folder = r.get("folder") or r.get("airport") or ""
            yield path, what, r[name], *(int(float(r[k]) // 1) for k in at), stands, folder
    for name, x, y, z in re.findall(r'^    \("([^"]+)", "[^"]*", (-?\d+), (-?\d+), (-?\d+)\),', (IC / "sea/ferry.blood").read_text(encoding="utf8"), re.M):
        yield "ferry stops", "", name, int(x), int(y), int(z), True, ""
    for x, z in ((-6088, -11938), (3736, 5226), (3000, 11214), (-6666, 12360), (-5448, -1580)):
        yield "harbours", "", f"port {x} {z}", x, 64, z, False, ""


def boxes():
    """(table, kind, name, x0, z0, x1, z1): buildings and sites that have to be there as a whole."""
    for path, kind in ((SITE + "heist_sites.tsv", "kind"), (SITE + "company_sites.tsv", None)):
        for r in rows(path):
            x0, x1 = (("x", "x1") if "x" in r else ("x0", "x1"))
            z0 = "z" if "z" in r else "z0"
            yield path, r[kind] if kind else "", r.get("name") or f"{r[x0]} {r[z0]}", int(r[x0]), int(r[z0]), int(r[x1]), int(r["z1"])
    for r in rows(SITE + "places.tsv"):
        if r["kind"] == "area":  # open country
            continue
        yield SITE + "places.tsv", r["kind"], f"{r['name']} {r['x']} {r['z']}", *(int(r[k]) for k in ("x0", "z0", "x1", "z1"))


def main():
    w = World(pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else IC / SITE / "map")
    wrong, known = 0, []

    def say(table, kind, why, found, of):
        nonlocal wrong
        if KNOWN.get((table, kind, why)) == len(found):
            known.append(len(found))
            return
        wrong += len(found)
        print(f"{table} {kind}: {why}, {len(found)} of {of}: " + "; ".join(found[:6]))

    kinds = collections.defaultdict(list)
    for table, kind, name, x, y, z, stands, folder in places():
        if folder and not (w.map.folder / "air" / folder).is_dir():
            folder = ""  # open from the start, or on the map itself
        kinds[table, kind].append((f"{name} at {x} {y} {z}", x, y, z, stands, folder))
    for (table, kind), all_ in kinds.items():
        want = BLOCKS.get((table, kind))
        if want:
            gone = [n for n, x, y, z, _, f in all_ if want[0] not in w.round(x, y, z, want[1], f)]
            if gone:
                say(table, kind, f"no {want[0]}", gone, len(all_))
        air = [n for n, x, y, z, stands, f in all_ if stands and not any(w.solid(x, y - h, z, f) for h in (0, 1, 2, 3))]
        full = [n for n, x, y, z, stands, f in all_ if stands and all(map_lots.dark(w.get(x, y + h, z, f) or AIR) for h in (0, 1))]
        if air:
            say(table, kind, "nothing under the feet", air, len(all_))
        if full:
            say(table, kind, "no room for a body", full, len(all_))
        bare = [n for n, x, y, z, stands, f in all_ if stands and w.built(x, y, z, f) < 5]
        if bare and "parked" not in table and table != "ferry stops":
            say(table, kind, "nothing built there", bare, len(all_))
    sizes = collections.defaultdict(list)
    for table, kind, name, x0, z0, x1, z1 in boxes():
        chunks = [(cx, cz) for cx in range(x0 >> 4, (x1 >> 4) + 1) for cz in range(z0 >> 4, (z1 >> 4) + 1)]
        built = sum(len((w.map.chunk(*c) or (0, ()))[1]) for c in chunks)
        if "airport" in kind.lower():  # one that is closed has files of its own
            built += max((sum(len(packed(f, *c)[0]) for c in chunks) for f in (w.map.folder / "air").iterdir()), default=0)
        sizes[table, kind].append((built / len(chunks), name))
    for (table, kind), all_ in sizes.items():
        middle = sorted(all_)[len(all_) // 2][0]
        bare = [f"{n} ({int(v)} blocks a chunk, others {int(middle)})" for v, n in sorted(all_) if v < middle / 10 or v < 8]
        if bare:
            say(table, kind, "next to nothing built", bare, len(all_))
    print(sum(map(len, kinds.values())), "places and", sum(map(len, sizes.values())), "sites looked at,", wrong, "to look into,", sum(known), "as odd as in the original")
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
