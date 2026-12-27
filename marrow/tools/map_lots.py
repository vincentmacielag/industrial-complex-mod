#!/usr/bin/env python3
"""map_lots.py MAP_DIR DATA_DIR [--write]: puts up the finished factories, warehouses and workshops of the capitals' districts.

The original builds one on each picked lot once a player comes near (property/NationFactory.java, by the plan of FinishedPlan.java and the
templates of data/indcomplex/finished_lots.json) and sells it from then on. The tour the map was cut from met 14 of the 45. This does the
others by the same rules, on the packed map: the same choice of lots, the same place, look and check that the lot is bare.
DATA_DIR is the data folder of the original's world. The lots that stand already are drawn as well and held against what the original
built there; they are not touched. Run it after tools/map_cut.py and tools/map_letters.py, then tools/site_lots.py, which asks `settled`
here for what is for sale. Without --write it only says what it would do. A second run changes nothing.
"""
import collections
import csv
import gzip
import json
import math
import pathlib
import sys

from map_cut import Nbt as Raw
from map_cut import RENAMED
from map_fit import AIR, FLOOR, Map, block
from rail_lines import Nbt

IC = pathlib.Path(__file__).resolve().parents[1]
REF = IC.parent / "ref/ic-src/src/main/resources/data/indcomplex"
LETTERS = IC / "mod/assets/indcomplex/data/site/letters.tsv"
SIDES = ["south", "west", "north", "east"]  # clockwise, each with its step
STEP = {"south": (0, 1), "west": (-1, 0), "north": (0, -1), "east": (1, 0)}
TURN = {"south": 0, "east": 1, "north": 2, "west": 3}  # as letters.tsv counts them
HIGH = 40
BARS = ("_fence", "_wall", "_pane", "iron_bars")
# what the original takes for ground of the district at its own height
SOIL = {f"minecraft:{b}" for b in ("dirt grass_block podzol coarse_dirt mycelium rooted_dirt moss_block mud muddy_mangrove_roots sand red_sand suspicious_sand "
        "stone granite diorite andesite tuff deepslate polished_andesite gravel sandstone snow_block terracotta").split()}
SOIL |= {f"minecraft:{c}_terracotta" for c in "white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split()}
# things of the ground that are never held against a lot
QUIET = {f"minecraft:{b}" for b in "dirt grass_block podzol coarse_dirt mycelium rooted_dirt moss_block mud muddy_mangrove_roots stone granite diorite andesite tuff deepslate".split()}
LOOSE = {f"minecraft:{b}" for b in "short_grass tall_grass fern large_fern dead_bush snow water lava vine seagrass tall_seagrass air cave_air".split()}


def read(name):
    return json.loads((REF / f"{name}.json").read_text(encoding="utf8"))


def table(path):
    with open(path, encoding="utf8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def full(name):
    return name if ":" in name else "minecraft:" + name


def parts(state):
    name, _, props = state.partition("[")
    return name, dict(p.split("=") for p in props[:-1].split(",")) if props else {}


def joined(name, props):
    return name + (f"[{','.join(f'{k}={v}' for k, v in sorted(props.items()))}]" if props else "")


OWN = {}
for r in table(IC / "data/registry/blocks.tsv"):
    OWN["indcomplex:" + r["id"]] = r


# what the templates leave out of a block of the game
PLAIN = {"minecraft:grass_block": {"snowy": "false"}, "minecraft:light": {"waterlogged": "false"}, "minecraft:ladder": {"waterlogged": "false"},
         "minecraft:hopper": {"enabled": "true"}, "minecraft:cactus": {"age": "0"}, "minecraft:decorated_pot": {"cracked": "false", "facing": "north", "waterlogged": "false"}}


def known(name, props):
    """A state of the game: a block of ours without properties it does not have, and with its own where none is given or a wrong one."""
    if name in OWN:
        base = dict(p.split("=") for p in OWN[name]["default"].split(",") if "=" in p)
        can = {k: v.split(",") for k, v in (p.split("=") for p in OWN[name]["properties"].split("|") if p)}
        return name, {**base, **{k: v for k, v in props.items() if v in can.get(k, ())}}
    return RENAMED.get(name, name), {**PLAIN.get(name, {}), **props}


def meets(a, b):
    return a[0] <= b[2] and a[2] >= b[0] and a[1] <= b[3] and a[3] >= b[1]


def inside(r, x, z):
    return r[0] <= x <= r[2] and r[1] <= z <= r[3]


def turned(tw, td, front, x0, z0, x1, z1):
    """World cells of template cells when the template's box has its lowest corner at 0, 0 and its front looks `front`."""
    return {"north": (tw - 1 - x1, td - 1 - z1, tw - 1 - x0, td - 1 - z0), "west": (td - 1 - z1, x0, td - 1 - z0, x1),
            "east": (z0, tw - 1 - x1, z1, tw - 1 - x0), "south": (x0, z0, x1, z1)}[front]


def fit(lot, front, tw, td, keep, claims, never):
    """The first place that leaves the neighbours and the street alone, or None."""
    for put in fits(lot, front, tw, td, keep):
        claim = put[2]
        wide = claim[0] - 1, claim[1] - 1, claim[2] + 1, claim[3] + 1
        if claim == lot or not any(meets(wide, c) for c in claims) and not any(meets(claim, n) for n in never):
            return put
    return None


def fits(lot, front, tw, td, keep):
    """(place of the template's box, window that is drawn, lot grown to hold it), the middle of the lot first."""
    local = turned(tw, td, front, -keep[0], -keep[1], tw - 1 + keep[0], td - 1 + keep[2])
    ew = front in ("west", "east")
    w, deep = local[2] - local[0] + 1, local[3] - local[1] + 1
    if ew:
        w, deep = deep, w
    along = lot[3] - lot[1] + 1 if ew else lot[2] - lot[0] + 1
    extra = w - along
    before = [-int(-extra / 2)] if extra <= 0 else sorted(range(extra + 1), key=lambda a: abs(2 * a - extra))
    for shift in before:
        a = lot[1 if ew else 0] - shift
        win = {"west": (lot[0], a, lot[0] + deep - 1, a + w - 1), "east": (lot[2] - deep + 1, a, lot[2], a + w - 1),
               "north": (a, lot[1], a + w - 1, lot[1] + deep - 1), "south": (a, lot[3] - deep + 1, a + w - 1, lot[3])}[front]
        claim = min(lot[0], win[0]), min(lot[1], win[1]), max(lot[2], win[2]), max(lot[3], win[3])
        yield (win[0] - local[0], win[1] - local[1]), win, claim


class Template:
    def __init__(self, folder, art):
        self.entry = next(t for t in read(f"arch/{folder}") if t["name"] == art and t["use"] == "landmark")
        t = Raw(gzip.open(REF / "structure/arch" / self.entry["file"]).read()).value(10)
        self.pal = []
        for p in t[b"palette"][1][1]:
            props = {k.decode(): v[1].decode() for k, v in p.get(b"Properties", (0, {}))[1].items()}
            self.pal.append((full(p[b"Name"][1].decode()), props))
        o = self.entry["origin"]
        self.cells = [(tuple(int(v) + o[i] for i, v in enumerate(b[b"pos"][1][1])), b[b"state"][1]) for b in t[b"blocks"][1][1]]
        self.w, self.d = self.entry["w"], self.entry["d"]


def flipped(name, props):
    """Its mirror image, left for right."""
    swap = {"east": "west", "west": "east"}
    out = {swap.get(k, k): v for k, v in props.items()}
    if name != "minecraft:anvil" and "facing" in out:
        out["facing"] = swap.get(out["facing"], out["facing"])
    if "hinge" in out:
        out["hinge"] = "left" if out["hinge"] == "right" else "right"
    if "shape" in out and out["shape"].startswith("outer") and props["facing"] in swap:
        out["shape"] = "outer_left" if out["shape"] == "outer_right" else "outer_right"
    if name in WIDE:
        k, w = int(out["part"]), WIDE[name]
        out["part"] = str(k // w * w + w - 1 - k % w)
    return out


# pieces of furniture that stand in rows: how many beside each other
WIDE = {"indcomplex:pallet_rack": 3, "indcomplex:steel_shelving": 2, "indcomplex:storage_workbench": 2, "indcomplex:bar_stock_rack": 3}


def turn(props, n):
    round_ = {s: SIDES[(i + n) % 4] for i, s in enumerate(SIDES)}
    out = {round_.get(k, k): v for k, v in props.items()}
    if "facing" in out:
        out["facing"] = round_.get(out["facing"], out["facing"])
    if n % 2 and out.get("axis") in ("x", "z"):
        out["axis"] = "x" if out["axis"] == "z" else "z"
    return out


LAMPS = {"ceiling": "light_panel", "highbay": "light_highbay", "wall": "light_wall", "flood": "light_flood"}


def look(site, n):
    """How the n-th building of a city differs from the template."""
    copies = site.get("copies", [])
    if n < len(copies):
        return copies[n]
    if n == 0:
        return {}
    return site["template"].entry.get("second", {"mirror": True})


def drawn(site, put, front, way, y):
    """{place: state} of a building."""
    t, (ox, oz), n = site["template"], put[0], SIDES.index(front)
    mirror, swap = way.get("mirror", False), {full(a): full(b) for a, b in way.get("swap", {}).items()}
    states = []
    for name, props in t.pal:
        if name.startswith("lamp:"):
            side = props.get("facing", "south")
            if name.endswith((":ceiling", ":highbay")):
                side = "down"
            elif mirror:
                side = {"east": "west", "west": "east"}.get(side, side)
            side = SIDES[(SIDES.index(side) + n) % 4] if side in SIDES else side
            name, props = "indcomplex:" + LAMPS[name.split(":")[-1]], {"facing": side, "alt": "false", "lit": "true", "off": "false"}
        else:
            name, props = known(name, props)
            props = turn(flipped(name, props) if mirror else props, n)
        states.append(known(swap.get(name, name), props))
    out = {}
    for (x, h, z), s in t.cells:
        if not 0 <= h <= HIGH:
            continue
        x = t.w - 1 - x if mirror else x
        cx, cz = turned(t.w, t.d, front, x, z, x, z)[:2]
        cx, cz = cx + ox, cz + oz
        if not inside(put[1], cx, cz):
            continue
        name, props = states[s]
        if name.endswith(BARS):
            props = dict(props)
            for side, (dx, dz) in STEP.items():
                if side in props and not inside(put[1], cx + dx, cz + dz):
                    props[side] = "none" if is_wall(name) else "false"
                    if is_wall(name):
                        props["up"] = "true"
        out[cx, y + h, cz] = joined(name, props)
    return out


def hashed(x, y, z):
    """routines/Glow.java"""
    def low(v):
        return (v + (1 << 31)) % (1 << 32) - (1 << 31)

    h = low(low(x * 73856093) ^ low(y * 19349663) ^ low(z * 83492791))
    h ^= (h % (1 << 32)) >> 13
    h = low(h * 0x5BD1E995)
    return (h ^ (h % (1 << 32)) >> 15) & 0x7FFFFFFF


# ---- what blocks are to their neighbours ----

EMPTY = LOOSE | {f"minecraft:{b}" for b in """light allium azure_bluet blue_orchid cornflower oxeye_daisy pink_tulip red_tulip orange_tulip white_tulip poppy dandelion
        cyan_wall_banner orange_wall_banner red_wall_banner""".split()} | {"indcomplex:garage_door_button"}
SHINE = {"minecraft:lantern": 15, "minecraft:campfire": 15, "minecraft:end_rod": 14, "minecraft:magma_block": 3}
STORES = ("minecraft:barrel", "minecraft:hopper", "minecraft:campfire", "minecraft:bell", "minecraft:decorated_pot")
SMALL = {f"minecraft:{b}" for b in """anvil lantern iron_chain hopper grindstone stonecutter campfire bell decorated_pot end_rod lightning_rod composter water_cauldron
        cactus azalea flowering_azalea ladder light""".split()} | {"indcomplex:street_lamp", "indcomplex:steel_beam", "indcomplex:machine_plinth", "indcomplex:for_sale_sign"}
SHELVES = {"indcomplex:pallet_rack", "indcomplex:steel_shelving", "indcomplex:storage_workbench", "indcomplex:bar_stock_rack", "indcomplex:tool_cabinet", "indcomplex:wall_shelf"}
BACK = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "down", "down": "up"}


def is_wall(name):
    return name.endswith("_wall") and not is_lamp(name)


def is_lamp(name):
    return name.startswith("indcomplex:light_")


def passable(state):
    name = block(state)
    return name == AIR or name in EMPTY or is_lamp(name)


def shines(state):
    name, props = parts(state)
    if name == "minecraft:light":
        return int(props["level"])
    if is_lamp(name):
        return 15 if props["lit"] == "true" else 0
    if name == "minecraft:lantern" or name == "minecraft:campfire" and props["lit"] == "true":
        return 15
    return SHINE.get(name, 0) if name != "minecraft:campfire" else 0


def cube(state):
    """Fills its whole cell, glass and leaves too."""
    name, props = parts(state)
    if passable(state) or name in SMALL or name in SHELVES or "potted_" in name or "garage_door" in name:
        return False
    if name.endswith("_slab"):
        return props["type"] == "double"
    return not name.endswith(("_stairs", "_door", "_trapdoor", "_carpet") + BARS)


def dark(state):
    """Lets no light through."""
    return cube(state) and not block(state).endswith(("glass", "lit_window", "_leaves"))


def corner(cells, p, props):
    """The shape of a stair from those round it."""
    x, y, z = p
    clock = ["north", "east", "south", "west"]
    face = props["facing"]
    left = clock[(clock.index(face) - 1) % 4]

    def stair(side):
        dx, dz = STEP[side]
        name, q = parts(cells(x + dx, y, z + dz))
        return q if name.endswith("_stairs") and q["half"] == props["half"] else None

    def may(side):
        q = stair(side)
        return not (q and q["facing"] == face)

    q = stair(face)
    if q and q["facing"] in (left, BACK[left]) and may(BACK[q["facing"]]):
        return "outer_left" if q["facing"] == left else "outer_right"
    q = stair(BACK[face])
    if q and q["facing"] in (left, BACK[left]) and may(q["facing"]):
        return "inner_left" if q["facing"] == left else "inner_right"
    return "straight"


def firm(state, side):
    """Has a whole face on this side, for things to hang on or join."""
    name, props = parts(state)
    if name.endswith("_leaves"):
        return False
    if cube(state) or name == "indcomplex:storage_workbench" or name == "minecraft:composter" and side != "up":
        return True
    if name.endswith("_slab"):
        return side == {"top": "up", "bottom": "down"}[props["type"]]
    if name.endswith("_stairs"):
        if side in ("up", "down"):
            return side == ("up" if props["half"] == "top" else "down")
        clock = ["north", "east", "south", "west"]
        left = clock[(clock.index(props["facing"]) - 1) % 4]
        return {"straight": side == props["facing"], "inner_left": side in (props["facing"], left), "inner_right": side in (props["facing"], BACK[left])}.get(props["shape"], False)
    if name.endswith("_trapdoor"):
        return side == BACK[props["facing"]] if props["open"] == "true" else side == ("up" if props["half"] == "top" else "down")
    if name.endswith("_door"):
        clock = ["north", "east", "south", "west"]
        at = clock.index(props["facing"])
        return side == (BACK[props["facing"]] if props["open"] == "false" else clock[(at + (1 if props["hinge"] == "left" else -1) + 2) % 4])
    if name in SHELVES or "garage_door" in name and "button" not in name:
        return side == BACK[props["facing"]]
    return False


def joins(name, other, side):
    """Whether a fence, wall or pane reaches out to this neighbour."""
    b, props = parts(other)
    pane = b.endswith("_pane") or b == "minecraft:iron_bars"
    if name.endswith("_fence"):
        return b.endswith("_fence") or firm(other, BACK[side])
    if is_wall(b) or pane:
        return True
    return firm(other, BACK[side])


def joined_up(cells, p, state):
    """A fence, pane, wall or stair as its neighbours make it."""
    (x, y, z), (name, props) = p, parts(state)
    props = dict(props)
    if name.endswith("_stairs"):
        props["shape"] = corner(cells, p, props)
        return joined(name, props)
    on = {side: joins(name, cells(x + dx, y, z + dz), side) for side, (dx, dz) in STEP.items()}
    if not is_wall(name):
        props.update({side: "true" if v else "false" for side, v in on.items()})
        return joined(name, props)
    over = cells(x, y + 1, z)
    n, q = parts(over)
    full = firm(over, "down")
    arm = {side: full or is_wall(n) and q[side] != "none" for side in on}
    props.update({side: "none" if not v else "tall" if arm[side] else "low" for side, v in on.items()})
    tall = lambda a, b: props[a] == props[b] == "tall"
    if is_wall(n) and q["up"] == "true" or not any(on.values()) or on["north"] != on["south"] or on["east"] != on["west"]:
        up = True
    elif tall("north", "south") or tall("east", "west"):
        up = False
    else:
        up = full or n.endswith(("_fence", "_pane", "lantern", "iron_bars", "_wall"))
    props["up"] = "true" if up else "false"
    return joined(name, props)


# ---- what the original does once a building is drawn ----

NEAR = [(2, 1), (1, 2), (-2, 1), (-1, 2), (1, 1), (-1, 1), (2, 0), (0, 2), (-2, 0), (1, 0), (0, 1), (-1, 0), (0, 0)]


def light_up(cells, under, claim, y0):
    """No dark rooms (world/AutoLight.java): hangs a lamp wherever a roofed floor stays below 8, but only from whole blocks: about the
    others the original asks the world, where nothing stands yet."""
    w, d = claim[2] - claim[0] + 1, claim[3] - claim[1] + 1
    h = min(60, max(p[1] for p, s in cells.items() if block(s) != AIR or under(*p)) - y0 + 1)
    at = lambda x, y, z: (claim[0] + x, y0 + y, claim[1] + z)
    grid = {(x, y, z): cells.get(at(x, y, z)) or under(*at(x, y, z)) or AIR for y in range(h) for z in range(d) for x in range(w)}
    opened = {p for p, s in grid.items() if passable(s) and "water" not in s.split("[")[0]}
    roofed, light = set(), {}
    for z in range(d):
        for x in range(w):
            over = False
            for y in range(h - 1, -1, -1):
                p = x, y, z
                if over:
                    roofed.add(p)
                over = over or p not in opened and not block(grid[p]).endswith("_leaves")
    queue = collections.deque()

    def spread():
        while queue:
            x, y, z = queue.popleft()
            l = light[x, y, z]
            for q in ((x - 1, y, z), (x + 1, y, z), (x, y, z - 1), (x, y, z + 1), (x, y - 1, z), (x, y + 1, z)):
                if q in grid and l - (15 if dark(grid[q]) else 1) > light.get(q, 0):
                    light[q] = l - (15 if dark(grid[q]) else 1)
                    queue.append(q)

    for p, s in grid.items():
        if shines(s):
            light[p] = shines(s)
            queue.append(p)
    spread()

    def floor(x, y, z):
        return 0 <= x < w and 0 <= z < d and 1 <= y < h - 1 and (x, y, z) in roofed and (x, y, z) in opened and (x, y + 1, z) in opened \
            and (x, y - 1, z) not in opened and not block(grid[x, y - 1, z]).endswith("_leaves")

    def hang(x, y, z):
        c = y + 2
        while c < h and block(grid[x, c, z]) == AIR:
            c += 1
        if c >= h or not 3 <= c - y <= 8 or not cube(grid[x, c, z]) or block(grid[x, c, z]) in STORES:
            return False
        lamp = f"indcomplex:light_{'highbay' if c - y >= 6 else 'panel'}[alt=false,facing=down,lit=true,off=false]"
        p = x, c - 1, z
        cells[at(*p)] = grid[p] = lamp
        opened.add(p)
        if light.get(p, 0) < 15:
            light[p] = 15
            queue.append(p)
            spread()
        return True

    for y in range(1, h - 1):
        for z in range(d):
            for x in range(w):
                if not floor(x, y, z) or light.get((x, y, z), 0) >= 8:
                    continue
                for dx, dz in NEAR:
                    if floor(x + dx, y, z + dz) and all((a, y + 1, b) in opened for a in range(min(x, x + dx), max(x, x + dx) + 1)
                                                        for b in range(min(z, z + dz), max(z, z + dz) + 1)) and hang(x + dx, y, z + dz):
                        break


def finish(cells, under, zones, passed, claim, y0):
    """Everything after the drawing: lamps for dark rooms, joints, lamps that fall, windows that light up, street lamps."""
    light_up(cells, under, claim, y0)
    now = lambda x, y, z: cells.get((x, y, z)) or under(x, y, z) or AIR
    moved = set()
    for _ in range(3):  # walls ask the one above, stairs the next stair
        for p, s in list(cells.items()):
            if block(s).endswith(BARS + ("_stairs",)) and not is_lamp(s):
                to = joined_up(now, p, s)
                if to != s:
                    cells[p] = to
                    moved.add(p)
    for p, s in windows(cells, zones, now).items():
        cells[p] = s
        moved.add(p)
    # a lamp falls when what it hangs on is no firm block and changes after it was hung
    for p, s in list(cells.items()):
        name, props = parts(s)
        if is_lamp(name):
            side = BACK[props["facing"]]
            q = (p[0], p[1] + (side == "up") - (side == "down"), p[2]) if side in ("up", "down") else (p[0] + STEP[side][0], p[1], p[2] + STEP[side][1])
            hook = now(*q)
            if not firm(hook, props["facing"]) and "chain" not in hook and (q in moved or q[1] > p[1] and (shines(hook) or block(hook) in STORES)):
                cells[p] = AIR
    for p, s in list(cells.items()):
        # where the town's own round for lamps and windows is over, only the windows get another
        if s.startswith("minecraft:lantern[hanging=false") and (p[0] >> 4, p[2] >> 4) not in passed:
            post_lamp(cells, now, zones, *p)


def zoned(zones, x, z):
    cx, cz = (x >> 4 << 4) + 8, (z >> 4 << 4) + 8
    return any((cx - a) ** 2 + (cz - b) ** 2 <= r * r for a, b, r in zones)


def post_lamp(cells, now, zones, x, y, z):
    """A lantern on two to four posts becomes a street lamp, which loses its foot: the original grows it twice (Lamps.place)."""
    n = 0
    while n < 5 and block(now(x, y - 1 - n, z)).endswith(("_fence", "_wall")):
        n += 1
    foot = y - n
    if not 2 <= n <= 4 or not zoned(zones, x, z) and not any("spruce_fence" in now(x, h, z) for h in range(foot, y)):
        return
    if not firm(now(x, foot - 1, z), "up") or any(block(now(x, h, z)) != AIR for h in range(y + 1, foot + 5)):
        return
    for h in range(foot, y + 1):
        cells[x, h, z] = AIR
    side = SIDES[hashed(x, 3, z) & 3]
    for h in range(1, 5):
        cells[x, foot + h, z] = f"indcomplex:street_lamp[facing={side},lit=false,part={'head' if h == 4 else 'pole'}]"


def windows(cells, zones, now):
    """Some of the glass lights up at night (routines/Switcher.java)."""
    out = {}
    for (x, y, z), s in cells.items():
        name, props = parts(s)
        if name not in ("minecraft:glass", "minecraft:glass_pane") or hashed((x >> 1) + 11, (y >> 1) + 5, (z >> 1) + 3) % 100 >= 55 or not zoned(zones, x, z):
            continue
        if all(now(x, y + k, z) == "minecraft:glass" for k in (1, -1, 2)):
            continue
        if any(block(now(x + dx, y, z + dz)) != AIR for dx, dz in STEP.values()) or dark(now(x, y - 1, z)) or dark(now(x, y + 1, z)):
            out[x, y, z] = joined("indcomplex:lit_window" + name[len("minecraft:glass"):], {**props, "lit": "false"})
    return out


def found(world, cells, claim, lot, y):
    """What keeps a lot from being bare: things in its box that are neither ground, nor plants, nor what is to stand there. The map only
    knows what somebody built; where the original left out a tree or a rock when it levelled the district, the kerb has a gap."""
    posts = {(x, y + k, z) for x in (lot[0], lot[2]) for z in (lot[1], lot[3]) for k in (1, 2)}
    plain = lambda s: block(s).replace("indcomplex:lit_window", "minecraft:glass")
    out = []
    for x in range(claim[0], claim[2] + 1):
        for z in range(claim[1], claim[3] + 1):
            if world.get(x, y, z) is None and inside(lot, x, z) and (x in (lot[0], lot[2]) or z in (lot[1], lot[3])):
                out.append(((x, y, z), "a gap in the kerb"))
            for h in range(y, y + HIGH + 1):
                now = world.get(x, h, z)
                name = plain(now)
                if now is None or name in LOOSE or name in QUIET or h == y and name in SOIL or is_lamp(name):
                    continue
                if (x, h, z) in posts and name == "minecraft:polished_blackstone_wall" or (x, h, z) in cells and name == plain(cells[x, h, z]):
                    continue
                out.append(((x, h, z), name))
    return out


def sites(data):
    """[(site, district, its lots)] of the plan, with what the original's book says about them."""
    book = json.loads((REF / "finished_lots.json").read_text(encoding="utf8"))
    places = {d["id"]: d for d in read("plot_districts")}
    out = []
    for s in book["sites"]:
        kind = book["kinds"][s["kind"]]
        s = {**kind, **s}
        s["template"] = Template(s["folder"], s["art"])
        assert not data["indc_plot_districts"]["moved"], "a moved lot has another place"
        out.append((s, places[s["district"]]))
    return out


def load(folder):
    names = ("indcomplex_property", "indc_nation_factories", "indc_plot_districts", "indc_routines", "indc_swaps")
    return {n: Nbt(gzip.open(pathlib.Path(folder) / f"{n}.dat").read()).value(10)["data"] for n in names}


def front_of(plot):
    (x0, z0, x1, _), (sx, sz) = plot["r"], plot["sign"]
    return "west" if sx < x0 else "east" if sx > x1 else "north" if sz < z0 else "south"


Lot = collections.namedtuple("Lot", "site district plot front put look cells stood")
Refused = collections.namedtuple("Refused", "lot way")


def settled(world, data):
    """({key: Lot} of every lot with a finished building, {key: Refused} of those the original leaves alone)."""
    book, tour = data["indcomplex_property"], data["indc_nation_factories"]
    built, copies = set(tour["built"]), dict(tour["copy"])
    rects = {c["key"] or id(c): (c["x0"], c["z0"], c["x1"], c["z1"]) for c in book["exts"] + book["lots"] + book["deeds"]}
    zones = list(zip(*[iter(int(v) for v in data["indc_routines"]["zones"])] * 3))
    passed = {tuple((v & 0xFFFFFFFF ^ 1 << 31) - (1 << 31) for v in (int(c), int(c) >> 32)) for c in data["indc_routines"]["done"]}
    out, refused = {}, {}
    for s, d in sites(data):
        t, y = s["template"], d["y"]
        never = [d["road"], d["walk"], d["entry"]]
        need = s["count"] - sum(f"{s['district']}_p{i}" in built for i in s["lots"])
        looks = {copies.get(f"{s['district']}_p{i}", 0) for i in s["lots"] if f"{s['district']}_p{i}" in built}
        for i in s["lots"]:
            key, plot = f"{s['district']}_p{i}", d["plots"][i]
            lot, front, stood = tuple(plot["r"]), front_of(plot), key in built
            if stood:
                # its neighbours' lots had other sizes then: the book knows where it came to stand
                put, n = next(p for p in fits(lot, front, t.w, t.d, s["keep"]) if p[2] == rects[key]), copies.get(key, 0)
            elif need > 0 and key in rects:
                put, n = fit(lot, front, t.w, t.d, s["keep"], [r for k, r in rects.items() if k != key], never), next(k for k in range(9) if k not in looks)
            else:
                continue
            if put is None:
                continue
            box = put[2]
            cells = drawn(s, put, front, look(s, n), y)
            finish(cells, lambda x, h, z: None if inside(box, x, z) and h >= y else world.get(x, h, z), zones, passed, box, y)
            if not stood:
                way = found(world, cells, box, lot, y)
                assert way or f"factory032:{key}" not in data["indc_swaps"], (key, "the original found something here that this does not see")
                if way:
                    refused[key] = Refused(lot, way)
                    rects[key] = lot
                    continue
                need -= 1
                looks.add(n)
                rects[key] = box
            out[key] = Lot(s, d, plot, front, put, n, cells, stood)
    return out, refused


RATES = {r["kind"]: float(r["rate"]) for r in table(IC / "data/property/lot_price_kinds.tsv")}
PLACES = {r["nation"]: float(r["multiplier"]) for r in table(IC / "data/property/nation_price_mult.tsv")}


def price(nation, kind, area, land):
    """property/LotPrice.java"""
    return max(500 if land else 1000, math.floor(area * RATES[kind] * (0.3 if land else 1.0) * PLACES.get(nation, PLACES["default"]) / 100 + 0.5) * 100)


def for_sale(l):
    """What the lot list says of one: its ground, the price, and the size of its building in the world."""
    w, d = l.site["w"], l.site["d"]
    return l.put[2], price(l.site["nation"], l.site["kind"], w * d, False), (d, w) if l.front in ("west", "east") else (w, d)


def width(text):
    """world/arch/Tpl.java, px"""
    return max(1, sum(3 if c in "i.,:;!|'" else 4 if c == "l" else 5 if c in "It []" else 6 if c in 'fk<>"()*' else 7 for c in text))


def on_board(t, label, text):
    """The main name as large as its board takes it: (y, size, needs a board of its own)."""
    size, z, col = label["scale"], math.floor(label["z"] - 0.03), math.floor(label["x"])
    row = math.floor(label["y"] + 0.14 * size)
    wall, front = {}, set()
    for (x, y, at), s in t.cells:
        if y != row or not z <= at <= z + 2 or t.pal[s][0] == AIR:
            continue
        if at > z:
            front.add(x)
        elif not t.pal[s][0].startswith("lamp:"):
            wall[x] = t.pal[s][0]
    if col not in wall:
        return label["y"], size, 0

    def scale(free):
        if not free(col):
            return 0
        a, b = col, col + 1
        while free(a - 1):
            a -= 1
        while free(b):
            b += 1
        for o in t.entry["labels"]:
            if o is not label and o["facing"] == label["facing"] and abs(o["z"] - label["z"]) < 0.6 and abs(o["y"] - label["y"]) < 0.9 and o["x"] != label["x"]:
                mid = (o["x"] + label["x"]) / 2
                a, b = (max(a, mid), b) if o["x"] < label["x"] else (a, min(b, mid))
        return min(5.1, (min(2 * min(label["x"] - a, b - label["x"]), t.w - 2) - 0.25) / (width(text) * 0.025))

    got, own = scale(lambda x: wall.get(x) == wall[col] and x not in front), 0
    if got < 3.4:
        got, own = scale(lambda x: x in wall and x not in front), 1
    return (label["y"], size, 0) if got <= size * 1.15 else (row + 0.5 - 0.14 * got, got, own)


def lettering(s, front, put, way, y):
    """The names on a hall, as rows of letters.tsv. A workshop has a board of its lot instead, which the mod letters itself."""
    if s["kind"] == "workshop":
        return []
    t, rows = s["template"], []
    labels = t.entry["labels"]
    for i, l in enumerate(labels):
        text = l["text"]
        if i == 0 and way.get("sign") and not any("$NAME" in o["text"] for o in labels):
            text = "$NAME"
        text = text.replace("$NAME", way.get("sign") or t.entry["sample"])
        h, size, own = on_board(t, l, text) if i == 0 and l["facing"] == "south" else (l["y"], l["scale"], 0)
        x, z = t.w - l["x"] if way.get("mirror") else l["x"], l["z"]
        x, z = {"south": (x, z), "north": (t.w - x, t.d - z), "west": (t.d - z, x), "east": (z, t.w - x)}[front]
        side = SIDES[(SIDES.index(l["facing"]) + SIDES.index(front)) % 4]
        rows.append((put[0][0] + x, y + h, put[0][1] + z, TURN[side], size, int(l["color"][1:], 16), own, text))
    return rows


def raise_up(world, l):
    """Puts a building into the map. What is empty anyway stays unsaid, as in the cut."""
    y, (x0, z0, x1, z1) = l.district["y"], l.plot["r"]
    cells = {(x, y + k, z): AIR for x in (x0, x1) for z in (z0, z1) for k in (1, 2)}
    cells.update(l.cells)
    firm_at = {}
    for (x, h, z), s in cells.items():
        now = world.get(x, h, z)
        if s != now and not block(s) == AIR == block(now):
            world.set(x, h, z, s)
        if h == y and block(s) != AIR and now is None:
            firm_at.setdefault((x >> 4, z >> 4), []).append((z & 15) << 4 | x & 15)
    # what is now the lowest block of its column stands on the ground of the land
    for (cx, cz), columns in firm_at.items():
        stands, said, signs = world.chunk(cx, cz)
        stands = bytearray(stands)
        for c in columns:
            if not any(((h - FLOOR) << 8 | c) in said for h in range(FLOOR, y)):
                stands[c >> 3] |= 1 << (c & 7)
        world.chunks[cx, cz] = bytes(stands), said, signs


def compare(world, key, l):
    """Where the original's own building is not what this draws."""
    odd, where, y, claim = collections.Counter(), {}, l.district["y"], l.put[2]
    for x in range(claim[0], claim[2] + 1):
        for z in range(claim[1], claim[3] + 1):
            for h in range(y, y + HIGH + 1):
                p = x, h, z
                ours, now = l.cells.get(p), world.get(*p)
                if ours == now or block(ours) == AIR == block(now) or ours is None and h == y:
                    continue
                kind = "ground the land has already" if h == y and now is None else (ours, now)
                odd[kind] += 1
                where.setdefault(kind, p)
    print(f"  {key}: {len(l.cells)} cells, {sum(odd.values())} differ")
    for kind, n in odd.most_common():
        print(f"    {n:4} {kind if isinstance(kind, str) else f'drawn {kind[0]}, stands {kind[1]}'}, first at {where[kind]}")


def main():
    folder, data = pathlib.Path(sys.argv[1]), load(sys.argv[2])
    world = Map(folder)
    before = len(world.names)
    lots, refused = settled(world, data)
    book = {c["key"]: c for c in data["indcomplex_property"]["exts"]}
    head, *rows = LETTERS.read_text(encoding="utf8").splitlines()
    print("built on the tour, held against what stands:")
    for key, l in sorted(lots.items()):
        said = lettering(l.site, l.front, l.put, look(l.site, l.look), l.district["y"])
        said = ["\t".join(map(str, (*(round(v, 2) for v in r[:3]), r[3], round(r[4], 2), *r[5:]))) for r in said]
        if l.stood:
            compare(world, key, l)
            c = book[key]
            assert for_sale(l) == ((c["x0"], c["z0"], c["x1"], c["z1"]), c["price"], (c["bw"], c["bd"])), (key, for_sale(l), c)
            assert all(r in rows for r in said), (key, said)
        else:
            raise_up(world, l)
            rows += [r for r in said if r not in rows]
    print("the original leaves alone:")
    for key, (_, way) in sorted(refused.items()):
        print(f"  {key}: {len(way)} blocks, {way[:3]}")
    new = sorted(k for k, l in lots.items() if not l.stood)
    print(len(new), "put up:", *new)
    print(len(world.dirty), "chunks change,", len(world.names) - before, "states are new")
    if "--write" in sys.argv:
        print("squares and groups written:", *world.save())
        rows.sort(key=lambda r: tuple(float(v) for v in r.split("\t")[:3]))
        LETTERS.write_text("\n".join([head, *rows]) + "\n", encoding="utf8", newline="\n")


if __name__ == "__main__":
    main()
