#!/usr/bin/env python3
"""firm_clerks.py MAP_DIR ORIGINAL_JSON: where a clerk stands at the counter of each company building of the nations map.

MAP_DIR is what map_cut.py packed, ORIGINAL_JSON the original's npc_companies.json. The original (npcco/NpcBuildings.java) puts three
desks in a row under a canopy on each forecourt, the clerk behind the middle one, on the side away from the front. The
desks are looked for in the blocks themselves, since a building may stand beside its lot. Writes data/people/firm_clerks.tsv
in the columns of towns.tsv; a building without exactly one such counter stops it.
"""
import csv
import json
import pathlib
import sys
import zlib

import map_check

ROOT = pathlib.Path(__file__).resolve().parent.parent
FRONT = {"south": (0, 1, 0.0), "west": (-1, 0, 90.0), "north": (0, -1, 180.0), "east": (1, 0, 270.0)}
FLOOR = -64


def rows(path):
    return list(csv.DictReader(open(path, encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))


def main():
    folder, original = pathlib.Path(sys.argv[1]), json.load(open(sys.argv[2], encoding="utf-8"))
    ids = {c["name"]: c["id"] for c in original["companies"]}
    names = [line for line in (folder / "states.txt").read_text(encoding="utf-8").split("\n")]
    desk = {i: n.split("facing=")[1].rstrip("]") for i, n in enumerate(names) if n.startswith("indcomplex:hq_desk[")}
    out, bad = [], 0
    for p in rows(ROOT / "mod/assets/indcomplex/data/site/places.tsv"):
        if p["kind"] != "company":
            continue
        x0, z0, x1, z1 = (int(p[k]) for k in ("x0", "z0", "x1", "z1"))
        world = {}
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                for cell, state in map_check.packed(folder, cx, cz)[0].items():
                    world[cx * 16 + (cell & 15), (cell >> 8) + FLOOR, cz * 16 + (cell >> 4 & 15)] = state
        found = []
        for (x, y, z), state in world.items():
            if state not in desk:
                continue
            fx, fz, yaw = FRONT[desk[state]]
            row = all(world.get((x + fz * k, y, z + fx * k)) == state for k in (-1, 1))
            here = x - fx, y, z - fz
            roof = "minecraft:smooth_stone_slab" in names[world.get((here[0], y + 3, here[2]), 0)]
            floor = "_concrete" in names[world.get((here[0], y - 1, here[2]), 0)]
            if row and roof and floor:
                found.append((here, yaw))
        if len(found) != 1:
            print(f"{p['name']} at {p['x']} {p['z']}: {len(found)} counters, {sum(s in desk for s in world.values())} desks")
            bad += 1
            continue
        (x, y, z), yaw = found[0]
        out.append((x, y, z, yaw, ids[p["name"].removesuffix(" headquarters")]))
    if bad:
        sys.exit(1)
    first, last = ([r["name"] for r in rows(ROOT / f"data/people/name_{k}.tsv")] for k in ("first", "last"))
    out.sort()
    with open(ROOT / "data/people/firm_clerks.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("x\ty\tz\tyaw\tentity\trole\tcompany\tname\tskin\tgroup\tnation\thome_x\thome_y\thome_z\tgoods\n")
        for x, y, z, yaw, company in out:
            # the original draws a name when it puts somebody there; here it is always the same one
            n = zlib.crc32(f"{x} {z}".encode())
            who = f"{first[n % len(first)]} {last[n // len(first) % len(last)]}"
            f.write(f"{x}\t{y}\t{z}\t{yaw}\tindustrial_npc\tclerk\t{company}\t{who}\t\t\t\t{x}\t{y}\t{z}\t\n")
    print(f"{len(out)} clerks")


if __name__ == "__main__":
    main()
