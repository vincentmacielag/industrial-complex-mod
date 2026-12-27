#!/usr/bin/env python3
"""airport_clerks.py: the ticket clerks and aircraft salespeople of all 46 airports, for the people of the map.

Takes those of data/site/airports.tsv (what stands at an airport once it is open) and writes data/people/airport_clerks.tsv in the
columns of towns.tsv, with the airport behind; for clerks of the three lots an aircraft park takes over from its airport that is the folder
of the airport without a park (ID_alone), so they are there only when those buildings are. Whoever the tour of the original met there keeps the name it had.
"""
import csv
import math
import pathlib
import zlib

ROOT = pathlib.Path(__file__).resolve().parent.parent


def rows(path):
    return list(csv.DictReader(open(ROOT / path, encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))


first, last = ([r["name"] for r in rows(f"data/people/name_{k}.tsv")] for k in ("first", "last"))
met = {(int(r["x"]), int(r["y"]), int(r["z"]), r["company"]): r["name"] for r in rows("data/people/towns.tsv")}
lots = {}
for r in rows("data/property/air_lots.tsv"):
    lots.setdefault(r["folder"], []).append([int(r[k]) for k in ("x0", "z0", "x1", "z1")])
count = known = 0
with open(ROOT / "data/people/airport_clerks.tsv", "w", encoding="utf-8", newline="\n") as f:
    f.write("x\ty\tz\tyaw\tentity\trole\tcompany\tname\tskin\tgroup\tnation\thome_x\thome_y\thome_z\tgoods\tairport\n")
    for r in rows("mod/assets/indcomplex/data/site/airports.tsv"):
        if r["kind"] != "npc":
            continue
        x, y, z = (math.floor(float(r[k])) for k in "xyz")
        inside = lambda folder: any(a <= x <= c and b <= z <= d for a, b, c, d in lots.get(folder, ()))
        home = r["airport"] + "_alone" if inside(r["airport"] + "_alone") and not inside(r["airport"]) else r["airport"]
        n = zlib.crc32(f"{x} {z}".encode())
        name = met.get((x, y, z, r["type"]))
        known += name is not None
        name = name or f"{first[n % len(first)]} {last[n // len(first) % len(last)]}"
        f.write(f"{x}\t{y}\t{z}\t{float(r['yaw'])}\tindustrial_npc\t{r['role']}\t{r['type']}\t{name}\t\t\t\t{x}\t{y}\t{z}\t\t{home}\n")
        count += 1
print(f"{count} at airports, {known} of them met by the tour")
