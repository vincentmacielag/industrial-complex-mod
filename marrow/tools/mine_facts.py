#!/usr/bin/env python3
"""python -I tools/mine_facts.py REF: writes the tables of mines and quarries from the original's mine_sites.json.

data/energy/mine_sites.tsv   the 20 sites: middle, land, warehouse, prices' kind
data/energy/mine_pads.tsv    their claims, each 16 x 16
data/energy/mine_ores.tsv    what a shovel of each nation's ground holds
data/energy/mine_tools.tsv   how much faster a tool in the rack makes the crew
"""
import json
import pathlib
import sys

IC = pathlib.Path(__file__).resolve().parents[1]
o = json.loads((pathlib.Path(sys.argv[1]) / "src/main/resources/data/indcomplex/mine_sites.json").read_text(encoding="utf-8"))


def table(name, head, rows):
    text = "\t".join(head.split()) + "\n" + "".join("\t".join(str(c) for c in r) + "\n" for r in rows)
    (IC / "data/energy" / name).write_text(text, encoding="utf-8", newline="\n")
    print(f"{name}: {len(rows)} rows")


def world(s, u, v):
    """A place counted along the site's own axes, in the world."""
    x, z = s["x"], s["z"]
    return [(x + u, z + v), (x - v, z + u), (x - u, z - v), (x + v, z - u)][s["rot"] & 3]


def box(s, u0, v0, u1, v1):
    (ax, az), (bx, bz) = world(s, u0, v0), world(s, u1, v1)
    return min(ax, bx), min(az, bz), max(ax, bx), max(az, bz)


sites, pads = [], []
for s in o["sites"]:
    quarry = s["kind"] == "quarry"
    if quarry:
        a, wide = s["a"], max(s["a"], s["b"]) + 12
        land = box(s, -a - 12, -wide, a + 52, wide)
        store = world(s, a + 66, 0)
        plots = [(p["u"], p["v"], p["y"]) for p in s["pads"]]
    else:
        land = box(s, -50, -50, 100, 50)
        store = world(s, -66, 0)
        plots = [(-34, -22, s["y"]), (-34, 7, s["y"]), (-17, -22, s["y"])]
    sites.append((s["id"], s["kind"], s["nation"], s["name"], s["x"], s["z"], s["rot"], s["rim"] if quarry else s["y"], *land, *store, s["profile"], s.get("rare", ""), s.get("rock", "")))
    for n, (u, v, y) in enumerate(plots):
        pads.append((f"{s['id']}_p{n + 1}", s["id"], *box(s, u, v, u + 15, v + 15), y))

table("mine_sites.tsv", "id kind nation name x z rot y x0 z0 x1 z1 store_x store_z profile rare rock", sites)
table("mine_pads.tsv", "id site x0 z0 x1 z1 y", pads)
table("mine_ores.tsv", "profile ore weight raw", [(p, ore, w, o["raw"][ore]) for p, l in o["profiles"].items() for ore, w in l]
      + [("*", ore, 0, raw) for ore, raw in o["raw"].items()])
uses = {"minecraft:iron_pickaxe": 250, "minecraft:diamond_pickaxe": 1561, "minecraft:netherite_pickaxe": 2031}
for line in (IC / "data/registry/items.tsv").read_text(encoding="utf-8").splitlines():
    c = line.split("\t")
    if c[4].isdigit():
        uses["indcomplex:" + c[0]] = int(c[4])
table("mine_tools.tsv", "item factor uses", [(i, f, uses.get(i, 0)) for i, f in o.get("tools", {}).items()])
