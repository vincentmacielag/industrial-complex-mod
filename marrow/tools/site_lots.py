#!/usr/bin/env python3
"""Writes data/property/lots.tsv, everything that is for sale from the start, and data/property/kept.tsv: the home park, the ten huge
lands with their blocks, and the ground the map keeps back, where nobody may build.

python tools/site_lots.py [DATA_DIR [BOARDS]]
Without DATA_DIR only the huge lands and the ground kept back are written, from the original's own tables.
DATA_DIR is the original server's data folder of its world, BOARDS the blocks "x y z" where a sale board really stands. Left out, and
counted in what is printed: lots of airports that are still closed, and claims whose board is not up yet (their ground was never
visited), but for the finished houses in RAISED. The factories, warehouses and workshops of the capitals that were still going up are for
sale as tools/map_lots.py puts them into the map; run that one first. Run it again after every tour, then tools/assets/gen_site_tables.py and tools/map_fit.py, which puts the boards of RAISED into the map."""
import collections, gzip, json, pathlib, sys

import map_lots
from map_fit import Map
from rail_lines import Nbt

IC = pathlib.Path(__file__).resolve().parents[1]
BIG = IC.parent / "ref/ic-src/src/main/resources/data/indcomplex/nations_map/bigland.json"
KEPT = IC / "data/property/kept.tsv"
# The original puts a lot's board up when a player comes near, and the tour passed these two too far off: where it would stand
# (property/PropertyExt.java, signAt).
RAISED = {"lot_red_mesa_0": (-799, 68, 3803), "lot_saltmarsh_7": (-3227, 68, 8600)}


def keep(codes, new):
    """Puts these rows in the place of all rows with these codes."""
    head, *old = KEPT.read_text(encoding="utf8").splitlines()
    rows = [l for l in old if l.split("\t")[0] not in codes] + ["\t".join(map(str, r)) for r in new]
    KEPT.write_text("\n".join([head] + sorted(rows, key=lambda l: l.split("\t")[0] != "homepark")) + "\n", encoding="utf8", newline="\n")


DATA = BIG.parents[1]
PLANNED, ASIDE = "Something of the world map is going to be built", "A site is already set aside for a building"


def read(name):
    return json.loads((DATA / f"{name}.json").read_text(encoding="utf8"))


def span(p, q):
    return min(p[0], q[0]), min(p[1], q[1]), max(p[0], q[0]), max(p[1], q[1])


def thin(way):
    """The same line with fewer points, nowhere a whole block off."""
    if len(way) < 3:
        return way
    (x0, z0), (x1, z1) = way[0], way[-1]
    long = max(1.0, ((x1 - x0) ** 2 + (z1 - z0) ** 2) ** 0.5)
    off, i = max((abs((x1 - x0) * (z - z0) - (z1 - z0) * (x - x0)) / long, i) for i, (x, z) in enumerate(way[1:-1], 1))
    return way[: 1] + way[-1:] if off < 1 else thin(way[: i + 1])[:-1] + thin(way[i:])


def reserved():
    """What the original's desk keeps back whether or not it stands yet (factions/PlannedReserve.boxes, aviation/Airports.plannedFootprints).
    The sites of the map are not here: mod/ground.blood knows them. In the original they come behind the planned_first. Codes that end in _solid are the ground that roads keep off as well.
    The estate grounds are left out on purpose: they are for sale."""
    out = []

    def box(code, r, m=0):
        r = r[0] - m, r[1] - m, r[2] + m, r[3] + m
        out.append((code, PLANNED if code.startswith("planned") else ASIDE, *r, r[0], r[1]))

    for a in read("nations_map/areas")["areas"] + read("nations_map/bigland")["lands"]:
        box("planned_first", a["pad"], 8)
    for c in read("nations_map/causeways"):
        box("planned_first", c)
    for d in read("plot_districts"):
        box("planned", d["area"], 8)
        for c in d.get("conns") or ([d["conn"]] if "conn" in d else []):
            box("planned", c, 4)
    for h in read("pharma_hqs"):
        w, d = h["w"] // 2, h["d"] // 2
        box("planned", (h["cx"] - w, h["cz"] - d, h["cx"] + w, h["cz"] + d), 8)
    for s in read("mine_sites")["sites"]:
        turn = lambda u, v: [(s["x"] + u, s["z"] + v), (s["x"] - v, s["z"] + u), (s["x"] - u, s["z"] - v), (s["x"] + v, s["z"] - u)][s["rot"] & 3]
        u0, u1, v = (-s["a"] - 12, s["a"] + 52, max(s["a"], s["b"]) + 12) if s["kind"] == "quarry" else (-50, 100, 50)
        box("planned_solid", span(turn(u0, -v), turn(u1, v)), 8)
    for d in read("drydocks")["docks"]:
        basin, half, hall = {"small": (100, 11, 34), "medium": (124, 14, 40), "large": (156, 17, 46)}[d["size"]]
        dx, dz = {"N": (0, -1), "E": (1, 0), "S": (0, 1), "W": (-1, 0)}[d["dir"]]
        vx, vz = (dz, -dx) if d.get("new_mirror", d["mirror"]) else (-dz, dx)
        x, z = d.get("new_x", d["x"]), d.get("new_z", d["z"])
        at = lambda u, v: (x + dx * u + vx * v, z + dz * u + vz * v)
        box("planned_solid", span(at(-(basin + 22), -(half + 14)), at(46, half + hall + 14)), 8)
    for a in read("airports") + read("airparks"):
        box("aside", a["fp"], 56 if a["type"] == "strip" else 20)
        box("aside_solid", a["fp"])
        # the access road is a line, kept back 13 to each side
        way = thin([p[:2] for p in a.get("link") or []])
        out += [("aside_line", ASIDE, *p, *q, *p) for p, q in zip(way, way[1:])]
    return out


big = []
for l in read("nations_map/bigland")["lands"]:
    # the original leaves the far edge out of lands and blocks
    for code, (x0, z0, x1, z1) in [("land", l["bounds"])] + [("block", b) for b in l["blocks"]]:
        big.append((code, l["name"], x0, z0, x1 - 1, z1 - 1, x0, z0))
shut = sorted(reserved(), key=lambda r: r[1] == ASIDE)
keep({"land", "block"} | {r[0] for r in shut}, big + shut)
print(dict(collections.Counter(r[0] for r in big + shut)))
# the 23 airports that stay closed until an operator opens them; `link` is the line of the access road, its first point at the airport
fields = ["id name town nation type y x0 z0 x1 z1 link".replace(" ", "\t")]
for a in read("airports") + read("airparks"):
    if not a["id"].endswith("_air"):  # those of the new areas open by themselves
        way = " ".join(f"{x},{z}" for x, z in thin([p[:2] for p in a.get("link") or []]))
        fields.append("\t".join(map(str, (a["id"], a["name"], a["town"], a["nation"], a["type"], a["y"], *a["fp"], way))))
(IC / "data/world/airfields.tsv").write_text("\n".join(fields) + "\n", encoding="utf8", newline="\n")
print(len(fields) - 1, "airfields")
# the plots of the industrial parks; the far edge is not theirs
plots = ["key name nation kind x0 z0 x1 z1 y price bare tier w d sx sy sz".replace(" ", "\t")]
for a in json.loads(BIG.with_name("areas.json").read_text(encoding="utf8"))["areas"]:
    for i, p in enumerate(a.get("plots") or []):
        x0, z0, x1, z1 = p["rect"]
        assert (x1 - x0, z1 - z0) == (192, 192), p
        plots.append("\t".join(map(str, (p["id"], f"{a['name']} plot {i + 1}", a["nation"], "park_plot", x0, z0, x1 - 1, z1 - 1, a["y"] - 1, 0, 1, -1, 0, 0, 0, 0, 0))))
(IC / "data/property/park_plots.tsv").write_text("\n".join(plots) + "\n", encoding="utf8", newline="\n")
print(len(plots) - 1, "park plots")
if len(sys.argv) == 1:
    sys.exit()
data = pathlib.Path(sys.argv[1])


def load(name):
    return Nbt(gzip.open(data / name).read()).value(10)["data"]


def spot(v):
    x, y, z = v >> 38, v & 0xfff, v >> 12 & 0x3ffffff
    return x - (1 << 26) if x >= 1 << 25 else x, y - 4096 if y >= 2048 else y, z - (1 << 26) if z >= 1 << 25 else z


def table(name):
    lines = (IC / "data/property" / name).read_text(encoding="utf8").splitlines()
    return [dict(zip(lines[0].split("\t"), l.split("\t"))) for l in lines[1:]]


book = load("indcomplex_property.dat")
going_up = set(load("indc_nation_factories.dat")["picked"])
finished, refused = map_lots.settled(Map(IC / "mod/assets/indcomplex/data/site/map"), map_lots.load(data))
boards = {tuple(map(int, l.split())) for l in open(sys.argv[2])} if len(sys.argv) > 2 else None
tiers = table("tiers.tsv")
rows, left = [], collections.Counter()

# the home park: ParkLayout's lots, moved to where the world has it
ox, oz, ground = book["ox"], book["oz"], book["groundY"]
north = {(int(t["plot_w"]), int(t["plot_d"])): i for i, t in enumerate(tiers)}
for c in book["lots"]:
    tier = north[c["x1"] - c["x0"] + 1, c["z1"] - c["z0"] + 1]
    t = tiers[tier]
    south = c["z1"] - oz < 0  # the row north of the main road looks south onto it, the others look north
    here = [b for b in boards or [] if c["x0"] <= b[0] <= c["x1"] and c["z0"] <= b[2] <= c["z1"]]
    board = (c["x0"] + 4, ground + 1, c["z1"] - 1 if south else c["z0"] + 1)
    assert boards is None or here == [board], (c["id"], here, board)
    rows.append((f"park{c['id']}", f"{t['label']} #{c['id']}", "", t["id"], c["x0"], c["z0"], c["x1"], c["z1"], ground, t["base_price"], 0, tier, t["w"], t["d"], *board))

for c in book["exts"]:
    kind = c["lotKind"]
    if "_intl_" in c["key"]:
        left["at closed airports"] += 1
        continue
    if c["key"] in finished and not finished[c["key"]].stood:
        (c["x0"], c["z0"], c["x1"], c["z1"]), c["price"], (c["bw"], c["bd"]) = map_lots.for_sale(finished[c["key"]])
        c["land"] = 0
    elif c["key"] in refused and c["key"] in going_up:  # sold as the land it was
        x0, z0, x1, z1 = refused[c["key"]].lot
        c.update(x0=x0, z0=z0, x1=x1, z1=z1, land=1, price=map_lots.price(c["region"], kind, (x1 - x0 + 1) * (z1 - z0 + 1), True))
    raised = None if c["signPlaced"] else RAISED.get(c["key"])
    if not c["signPlaced"] and not raised:
        left["no board yet"] += 1
        continue
    board = raised or spot(c["signPos"])
    assert boards is None or raised or board in boards, c["key"]
    while (board[0], board[1] - 1, board[2]) in (boards or ()):  # a second board on top of a forgotten one: the lower is right
        board = board[0], board[1] - 1, board[2]
    # how far below its ground each builder of the original lets a lot begin
    y = c["y0"] + (6 if kind.endswith("_claim") else 12 if kind == "drydock" else 4 if c["y1"] - c["y0"] == 44 else 0)
    rows.append((c["key"], "", c["region"], kind, c["x0"], c["z0"], c["x1"], c["z1"], y, c["price"], c["land"], -1, c["bw"], c["bd"], *board))

assert len({r[0] for r in rows}) == len(rows)
for i, a in enumerate(rows):
    for b in rows[:i]:
        assert a[4] > b[6] or b[4] > a[6] or a[5] > b[7] or b[5] > a[7], ("two lots on the same ground", a[0], b[0])
kinds = {k["kind"] for k in table("claim_kinds.tsv")}
assert all(r[3] in kinds for r in rows)
names = "key name nation kind x0 z0 x1 z1 y price bare tier w d sx sy sz".split()
text = "".join("\t".join(map(str, r)) + "\n" for r in [names] + rows)
(IC / "data/property/lots.tsv").write_text(text, encoding="utf8", newline="\n")
park = ("homepark", "", ox - 30, oz - 34, ox + 292, oz + 112, 0, 0)
keep({"homepark"}, [park])
print(len(rows), "lots,", len(text), "bytes; left out:", dict(left))
print(dict(collections.Counter(r[3] for r in rows)))
off = [(r[0], r[8], r[15]) for r in rows if r[15] != r[8] + 1]
print(len(off), "boards not on the ground of their lot", off[:8])
