#!/usr/bin/env python3
"""army_places.py DATA_DIR: what stands in the desert places, air bases and military outposts of the nation map.

DATA_DIR has indc_desert.dat and indcomplex_military.dat from nations/data of the world tools/dump/SiteTour.java left
behind, and heights.tsv, which tools/map_audit.py writes there: how high the ground of each camp is built. Writes into data/realm: desert_places.tsv and army_camps.tsv with a row for a place; desert_spots.tsv and
army_spots.tsv with a row for whoever or whatever has a spot there, `place` being the row of the place; and posts.tsv, the
nations' soldiers outside of the camps, from data/people_count/soldiers.tsv.
"""
import csv
import gzip
import io
import pathlib
import struct
import sys
import zlib

IC = pathlib.Path(__file__).resolve().parents[2]
sys.path.insert(0, str(IC / "tools"))
from rail_lines import Nbt  # noqa: E402

ROLES = {"sergeant": "patrol", "marine": "marine"}  # as Factions names the ranks; whoever else is a trooper


def at(packed):
    x, z, y = packed >> 38, packed << 26 >> 38, packed << 52 >> 52
    wrap = lambda v, bits: (v + (1 << bits - 1)) % (1 << bits) - (1 << bits - 1)
    return wrap(x, 26), wrap(y, 12), wrap(packed >> 12, 26)


def sites(folder, name):
    return Nbt(gzip.open(folder / name).read()).value(10)["data"]["sites"]


def write(name, head, rows):
    with open(IC / "data/realm" / name, "w", encoding="utf-8", newline="\n") as f:
        for r in [head, *rows]:
            f.write("\t".join(map(str, r)) + "\n")
    print(name, len(rows))


def fighters(spots, most):
    """The ones that are there from the start come first: an even sample, as Ents.spawnAll takes it."""
    n = len(spots)
    first = [s for i, s in enumerate(spots) if n <= most or (i + 1) * most // n != i * most // n]
    return first + [s for s in spots if s not in first]


def desert(folder):
    places, spots = [], []
    for s in sites(folder, "indc_desert.dat"):
        city = s["kind"] == "insurgent_city"
        places.append((s["kind"], s["name"], *at(s["pos"]), "yes" if s["mk"] else "no"))
        there = {k: [q for q in s["spots"] if q["k"] == k] for k in ("fighter", "animal", "vehicle")}
        for q in fighters(there["fighter"], 24 if city else 6) + there["animal"] + there["vehicle"]:
            spots.append((len(places) - 1, "fighter" if q["k"] == "fighter" else q["w"], *at(q["p"]), int(q["y"])))
    write("desert_places.tsv", ("kind", "name", "x", "y", "z", "market"), places)
    write("desert_spots.tsv", ("place", "kind", "x", "y", "z", "yaw"), spots)


def army(folder):
    camps, spots, posts = [], [], set()
    tall = {tuple(map(int, r[:2])): r[2:] for r in csv.reader(open(folder / "heights.tsv", encoding="utf-8"), delimiter="\t")}
    for s in sites(folder, "indcomplex_military.dat"):
        if not s["slots"]:
            continue  # was never finished
        n = len(camps)
        middle = at(s["c"])
        ground = at(s["gs"]) if "gs" in s else (middle[0], middle[1] + 1, middle[2])
        camps.append((s["n"], s["k"], *middle, *ground, *(at(s["as"]) if "as" in s else (middle[0], middle[1] + 6, middle[2])),
                      s["tier"], s["w"], s["d"], *tall[middle[0], middle[2]]))
        for q in s["slots"]:
            if q["k"] == "soldier":
                posts.add(at(q["p"]))
            # quartermasters are townsfolk here, see data/people/towns.tsv
            if q["a"] != "officer":
                what = ROLES.get(q["a"], "trooper") if q["k"] == "soldier" else q["a"]
                spots.append((n, q["k"], what, *at(q["p"]), int(q["y"]), "yes" if q["pt"] else "no"))
        for key, what in (("al", "alarm"), ("fl", "flood"), ("gc", "shut"), ("go", "open")):
            spots += [(n, what, "", *at(p), 0, "") for p in s[key]]
    write("army_camps.tsv", ("nation", "kind", "x", "y", "z", "ground_x", "ground_y", "ground_z", "air_x", "air_y", "air_z", "tier", "wide", "deep", "low", "high"), camps)
    write("army_spots.tsv", ("camp", "kind", "what", "x", "y", "z", "yaw", "patrols"), spots)
    return posts


def table(text):
    return csv.DictReader(io.StringIO(text), delimiter="\t", quoting=csv.QUOTE_NONE)


def town_posts(camp_posts):
    data = (IC / "mod/assets/indcomplex/data/site/natmap.bin").read_bytes()
    natmap = zlib.decompress(data[4:4 + struct.unpack(">I", data[:4])[0]]).decode()
    capitals = [(int(s["x"]), int(s["z"])) for s in table(natmap) if s["row"] == "site" and s["kind"] == "capital"]
    rows, camp = [], 0
    for s in table((IC / "data/people_count/soldiers.tsv").read_text(encoding="utf-8")):
        x, y, z = (int(s["home_" + k]) for k in "xyz")
        if (x, y, z) in camp_posts:
            camp += 1
        elif s["role"] == "trooper":
            print("a trooper outside of every camp:", s["nation"], x, y, z)
        else:
            rows.append((s["nation"], s["role"], x, y, z, "yes" if any(max(abs(x - cx), abs(z - cz)) <= 104 for cx, cz in capitals) else "no"))
    print(camp, "of", len(camp_posts), "soldiers of the camps were seen on the tour")
    write("posts.tsv", ("nation", "role", "x", "y", "z", "capital"), rows)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    folder = pathlib.Path(sys.argv[1])
    desert(folder)
    town_posts(army(folder))


main()
