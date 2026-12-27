#!/usr/bin/env python3
"""map_fit.py MAP_DIR PLACES.tsv [--write]: gives the companies' works of the packed nations map their real equipment.

The original takes the dummies out of a launch site, a steel mill or an aluminum smelter and puts machines there once a player comes
within 300 blocks (npclaunch/Equip.java). The tour the map was cut from came near few of them. This does it for the others: a dummy goes
only when it is the block most sites of the kind have at that spot (for the heaps: the one the original looks for), and equipment comes only where there is room for it, as in the original.
The sale boards of finished houses the tour did not come near (RAISED in tools/site_lots.py) go up here as well.
Run it after tools/map_cut.py and after tools/map_check.py, which wants the map as the tour left it. A second run changes nothing.
Without --write it only says what it would do. The groups of a square it does not touch keep their bytes; states.txt only gets longer.
"""
import collections
import math
import pathlib
import struct
import sys
import zlib

from map_check import Bytes
from map_cut import FLOOR, GROUP, SQUARE, runs, varints

import numpy as np

SIDES = ["north", "east", "south", "west"]
STEP = [(0, -1), (1, 0), (0, 1), (-1, 0)]
AIR = "minecraft:air"
LOTS = pathlib.Path(__file__).resolve().parents[1] / "data/property/lots.tsv"
SIZE = {"electric_arc_furnace": (3, 3, 4), "forging_press": (3, 3, 4), "heat_treat_oven": (2, 2, 2), "band_saw": (2, 1, 1)}
POTS = [(x, z) for z in (30, 41) for x in (12, 28, 44, 60, 76)]
# size, signs that tell how a site lies, boxes to clear, pieces with the room round them, machines by their lowest corner
PLANS = {
    "launch_facility": ((108, 96), [(31, 28, 17, "ORBITAL"), (54, 5, 93, "ORBITAL LAUNCH")],
                        [(9, 1, 56, 23, 30, 70), (64, 1, 65, 78, 6, 80), (88, 8, 32, 101, 18, 49), (86, 1, 34, 87, 2, 46)],
                        [("launch_mount", 54, 1, 40, 2, 4, 6), ("landing_pad", 16, 1, 63, 2, 4, 2), ("propellant_tank", 67, 1, 68, 3, 1, 5),
                         ("propellant_tank", 73, 1, 68, 3, 1, 5), ("propellant_tank", 67, 1, 75, 3, 1, 5), ("propellant_tank", 73, 1, 75, 3, 1, 5),
                         ("tracking_dish", 94, 8, 40, 3, 2, 6), ("flight_console", 86, 1, 34, 1, 0, 1), ("flight_console", 86, 1, 42, 1, 0, 1)], []),
    "steel_mill": ((104, 84), [(52, 5, 81, "KEYSTONE")], [(20, 1, 42, 74, 6, 53)], [],
                   [("electric_arc_furnace", 71, 44, 2), ("electric_arc_furnace", 24, 44, 2), ("forging_press", 32, 44, 2), ("heat_treat_oven", 40, 45, 2),
                    ("band_saw", 46, 46, 2), ("forging_press", 56, 44, 2), ("electric_arc_furnace", 65, 44, 2)]),
    "aluminum_smelter": ((100, 76), [(48, 5, 73, "BAUXITE BAY")], [(x - 1, 1, z - 1, x + 3, 5, z + 4) for x, z in POTS], [],
                         [("electric_arc_furnace", x, z, 2 if z == 30 else 0) for x, z in POTS]),
}


# lamps in those boxes that are not the builder's: they stay, also in the air
LAMP, LAMPS = "indcomplex:light_panel", {"launch_facility": {(18, 6, 66), (18, 7, 66)}}
# middle, radius, height, number and blocks of the steel mill's heaps that reach into its box
HEAPS = [(24, 54, 8, 8, 2, ("coal_block", "coal_block", "blackstone")), (26, 38, 6, 5, 4, ("polished_diorite", "smooth_stone", "quartz_block"))]


def chance(x, y, z):
    """world/Canvas.java, hash, for the seed 0 the original draws a site with once more to know its dummies."""
    h = (x * 0x632BE59BD9B4E019 + y * 0x85157AF5 + z * 0xC2B2AE3D27D4EB4F) & (1 << 64) - 1
    h = (h ^ h >> 29) * 0xBF58476D1CE4E5B9 & (1 << 64) - 1
    return (h ^ h >> 32) & 0x7FFFFFFF


def heap(mx, mz, r, tall, salt, mix):
    """world/Kit.java, pile: a site's own heap has another seed, so only what is the same by chance goes."""
    out = {}
    for x in range(mx - r, mx + r + 1):
        for z in range(mz - r, mz + r + 1):
            away = math.hypot(x - mx, z - mz) / r
            if away >= 1:
                continue
            (ix, tx), (iz, tz) = ((v // 4, v % 4 / 4) for v in (x, z))
            tx, tz = tx * tx * (3 - 2 * tx), tz * tz * (3 - 2 * tz)
            a, b, c, d = (chance(ix + i, salt, iz + k) % 100000 / 100000 for k in (0, 1) for i in (0, 1))
            noise = (a + (b - a) * tx) * (1 - tz) + (c + (d - c) * tx) * tz
            for y in range(1, int(tall * (1 - away) ** 1.15 * (0.7 + 0.6 * noise)) + 1):
                out[x, y, z] = "minecraft:" + mix[chance(x, y, z) % len(mix)]
    return out


class Group:
    def __init__(self, raw):
        r = Bytes(raw)
        self.palette = [r.var() for _ in range(r.var())]
        self.mask = int.from_bytes(r.take(2), "little")
        self.bodies = {i: r.take(r.var()) for i in range(GROUP * GROUP) if self.mask >> i & 1}

    def raw(self):
        bodies = b"".join(varints([len(b)]) + b for _, b in sorted(self.bodies.items()))
        return varints([len(self.palette)]) + varints(self.palette) + struct.pack("<H", self.mask) + bodies

    def chunk(self, i):
        r = Bytes(self.bodies[i])
        stands = r.take(32)
        gaps = [r.var() for _ in range(r.var())]
        cells, at = [], 0
        for gap in gaps:
            long = r.var() + 1
            cells.extend(range(at + gap, at + gap + long))
            at += gap + long
        kinds = [self.palette[r.var()] for _ in range(r.var())]
        states = [s for s in kinds for _ in range(r.var() + 1)]
        signs = {}
        for _ in range(r.var()):
            cell, colour = r.var(), r.take(1)
            signs[cell] = colour, r.take(r.var())
        return stands, dict(zip(cells, states)), signs

    def put(self, i, stands, cells, signs):
        at = np.array(sorted(cells))
        for s in cells.values():
            if s not in self.palette:
                self.palette.append(s)
        number = {s: n for n, s in enumerate(self.palette)}
        ids = np.array([number[cells[c]] for c in at.tolist()])
        a, b = runs(np.diff(at) != 1)
        first, last = at[a], at[b - 1] + 1
        c, d = runs(np.diff(ids) != 0)
        said = [varints([cell]) + colour + varints([len(text)]) + text for cell, (colour, text) in sorted(signs.items())]
        self.mask |= 1 << i
        self.bodies[i] = (stands + varints([len(a)]) + varints(first - np.r_[0, last[:-1]]) + varints(b - a - 1)
                          + varints([len(c)]) + varints(ids[c]) + varints(d - c - 1) + varints([len(said)]) + b"".join(said))


class Map:
    def __init__(self, folder):
        self.folder = folder
        self.names = (folder / "states.txt").read_text().split("\n")
        self.lines = {n: i for i, n in enumerate(self.names)}
        self.squares, self.groups, self.chunks, self.dirty = {}, {}, {}, set()

    def square(self, key):
        if key not in self.squares:
            path, parts = self.folder / f"{key[0]}_{key[1]}.bin", {}
            if path.exists():
                data = path.read_bytes()
                start = 2 + 6 * struct.unpack_from("<H", data)[0]
                for at in range(2, start, 6):
                    slot, end = struct.unpack_from("<HI", data, at)
                    parts[slot] = data[start:end]
                    start = end
            self.squares[key] = parts
        return self.squares[key]

    def group(self, cx, cz):
        key = (cx // SQUARE, cz // SQUARE), cx % SQUARE // GROUP + cz % SQUARE // GROUP * (SQUARE // GROUP)
        if key not in self.groups:
            packed = self.square(key[0]).get(key[1])
            self.groups[key] = packed and Group(zlib.decompress(packed))
        return key, self.groups[key]

    def chunk(self, cx, cz):
        if (cx, cz) not in self.chunks:
            group, i = self.group(cx, cz)[1], cx % GROUP + cz % GROUP * GROUP
            self.chunks[cx, cz] = group.chunk(i) if group and i in group.bodies else None
        return self.chunks[cx, cz]

    def get(self, x, y, z):
        """The state there, none where the map leaves the land as it was."""
        got = self.chunk(x >> 4, z >> 4)
        line = got and got[1].get(cell(x, y, z))
        return None if line is None else self.names[line]

    def sign(self, x, y, z):
        got = self.chunk(x >> 4, z >> 4)
        said = got and got[2].get(cell(x, y, z))
        return said and said[1].decode().split("\n")[0]

    def set(self, x, y, z, state):
        if state not in self.lines:
            self.lines[state] = len(self.names)
            self.names.append(state)
        _, cells, signs = self.chunk(x >> 4, z >> 4)
        cells[cell(x, y, z)] = self.lines[state]
        signs.pop(cell(x, y, z), None)
        self.dirty.add((x >> 4, z >> 4))

    def save(self):
        changed = collections.defaultdict(set)
        for cx, cz in sorted(self.dirty):
            (square, slot), group = self.group(cx, cz)
            group.put(cx % GROUP + cz % GROUP * GROUP, *self.chunk(cx, cz))
            changed[square].add(slot)
        for square, slots in changed.items():
            parts = self.square(square)
            for slot in slots:
                parts[slot] = zlib.compress(self.groups[square, slot].raw(), 9)
            head, end = struct.pack("<H", len(parts)), 2 + 6 * len(parts)
            for slot, data in sorted(parts.items()):
                end += len(data)
                head += struct.pack("<HI", slot, end)
            (self.folder / f"{square[0]}_{square[1]}.bin").write_bytes(head + b"".join(d for _, d in sorted(parts.items())))
        (self.folder / "states.txt").write_text("\n".join(self.names), newline="\n")
        return len(changed), sum(map(len, changed.values()))


def cell(x, y, z):
    return (y - FLOOR) << 8 | (z & 15) << 4 | x & 15


def block(state):
    return AIR if state is None or state == "minecraft:cave_air" else state.split("[")[0]


class Site:
    """How one lies: `turn` quarters clockwise, its lowest corner and its ground."""

    def __init__(self, size, x0, y, z0, turn):
        self.size, self.x0, self.y, self.z0, self.turn = size, x0, y, z0, turn

    def at(self, x, y, z):
        w, d = self.size
        x, z = [(x, z), (d - 1 - z, x), (w - 1 - x, d - 1 - z), (z, w - 1 - x)][self.turn]
        return self.x0 + x, self.y + y, self.z0 + z


def lies(world, plan, x, z):
    """The site recorded at x and z, by its sign, looked for where the original looks for it."""
    size, marks = plan[:2]
    for mx, my, mz, text in marks:
        for turn in range(4):
            w, d = size[::-1] if turn & 1 else size
            for x0 in {x - (w - 1) // 2, x - w // 2}:
                for z0 in {z - (d - 1) // 2, z - d // 2}:
                    sx, _, sz = Site(size, x0, 0, z0, turn).at(mx, my, mz)
                    got = world.chunk(sx >> 4, sz >> 4)
                    for c in got[2] if got else ():
                        if c & 255 == cell(sx, FLOOR, sz) and world.sign(sx, (c >> 8) + FLOOR, sz) == text:
                            return Site(size, x0, (c >> 8) + FLOOR - my, z0, turn)
    return None


def boxed(x1, y1, z1, x2, y2, z2):
    return [(x, y, z) for y in range(y1, y2 + 1) for z in range(z1, z2 + 1) for x in range(x1, x2 + 1)]


def room(piece):
    _, x, y, z, _, r, h = piece
    return boxed(x - r, y, z - r, x + r, y + h, z + r)


def machine_cells(kind, corner, face):
    """The first block of a machine and all of them, `corner` being the lowest of its ground."""
    w, h, d = SIZE[kind][0], SIZE[kind][2], SIZE[kind][1]
    right, back = STEP[(face - 1) % 4], STEP[(face + 2) % 4]
    rel = [(right[0] * i + back[0] * k, j, right[1] * i + back[1] * k) for j in range(h) for k in range(d) for i in range(w)]
    ox, oz = corner[0] - min(r[0] for r in rel), corner[2] - min(r[2] for r in rel)
    return [(ox + r[0], corner[1] + r[1], oz + r[2]) for r in rel]


def machines(plan, site):
    """(kind, face, cells) of each, in the world."""
    for kind, x, z, face in plan[4]:
        w, d = SIZE[kind][:2]
        a, b = site.at(x, 1, z), site.at(x + w - 1, 1, z + d - 1)
        turned = (face + site.turn) % 4
        yield kind, turned, machine_cells(kind, (min(a[0], b[0]), a[1], min(a[2], b[2])), turned)


def fitted(world, plan, site):
    spots = [site.at(*p[1:4]) for p in plan[3]] + [m[2][0] for m in machines(plan, site)]
    return any("company=true" in (world.get(*s) or "") for s in spots)


def fit(world, plan, site, usual):
    """What changes at one site, {place: state}, and what found no room."""
    out, skipped = {}, []
    now = lambda p: block(out.get(p) or world.get(*p))
    own = lambda s, p: usual[s] != AIR and now(p) == usual[s]
    for box in plan[2]:
        for s in boxed(*box):
            p = site.at(*s)
            if own(s, p):
                out[p] = AIR
    for piece in plan[3]:
        name, x, y, z, face = piece[:5]
        at = site.at(x, y, z)
        if now(at) == AIR and all(now(p) == AIR or own(s, p) for s in room(piece) for p in [site.at(*s)]):
            out[at] = f"indcomplex:{name}[company=true,facing={SIDES[(face + site.turn) % 4]}]"
        else:
            skipped.append(name)
    for kind, face, cells in machines(plan, site):
        if any(now(p) != AIR for p in cells):
            skipped.append(kind)
            continue
        out.update(dict.fromkeys(cells, "indcomplex:machine_part"))
        out[cells[0]] = f"indcomplex:{kind}[company=true,facing={SIDES[face]}]"
    return out, skipped


def main():
    world = Map(pathlib.Path(sys.argv[1]))
    places = [line.split("\t") for line in pathlib.Path(sys.argv[2]).read_text(encoding="utf-8").split("\n")]
    for kind, plan in PLANS.items():
        sites, lost = [], []
        for p in places:
            if p[0] == kind:
                site = lies(world, plan, int(p[3]), int(p[4]))
                sites.append((p, site)) if site else lost.append((p[3], p[4]))
        spots = {s for box in plan[2] for s in boxed(*box)} | {s for p in plan[3] for s in room(p)}
        seen = {s: collections.Counter() for s in spots}
        bare = [(p, s) for p, s in sites if not fitted(world, plan, s)]
        for _, site in bare:
            for s in spots:
                seen[s][block(world.get(*site.at(*s)))] += 1
        usual = {s: c.most_common(1)[0][0] if c else AIR for s, c in seen.items()}
        usual.update({s: AIR for s, b in usual.items() if b == LAMP or s in LAMPS.get(kind, ())})
        if kind == "steel_mill":
            loose = {f"minecraft:{b}" for h in HEAPS for b in h[5]}
            drawn = {s: b for h in HEAPS for s, b in heap(*h).items()}
            usual.update({s: drawn.get(s, AIR) for s, b in usual.items() if b in loose or b == AIR and s in drawn})
        print(f"{kind}: {len(sites) + len(lost)} on the map, {len(sites) - len(bare)} have it already, the sign is gone at {lost}")
        for p, site in sites:
            if (p, site) in bare:
                continue
            # the original's own work, as far as nothing was in its way: ours has to come out the same
            wanted = {s: AIR for box in plan[2] for s in boxed(*box) if usual[s] != AIR}
            left = [(s, world.get(*site.at(*s))) for s in wanted if block(world.get(*site.at(*s))) == usual[s]]
            wrong = [(m[0], c) for m in machines(plan, site) for i, c in enumerate(m[2])
                     if world.get(*c) != (f"indcomplex:{m[0]}[company=true,facing={SIDES[m[1]]}]" if i == 0 else "indcomplex:machine_part")]
            off = [q[0] for q in plan[3] if world.get(*site.at(*q[1:4])) != f"indcomplex:{q[0]}[company=true,facing={SIDES[(q[4] + site.turn) % 4]}]"]
            print(f"  by the original at {p[3]} {p[4]}: dummies left {left[:4]}, machine blocks elsewhere {wrong[:4]}, pieces missing {off}")
        done = collections.Counter()
        for p, site in bare:
            change, skipped = fit(world, plan, site, usual)
            for at, state in change.items():
                world.set(*at, state)
                if "company=true" in state:
                    done[state.split("[")[0]] += 1
            if skipped:
                print(f"  no room at {p[3]} {p[4]}: {', '.join(skipped)}")
        print("  put in:", dict(done))
    lots = [line.split("\t") for line in LOTS.read_text(encoding="utf-8").split("\n")[1:-1]]
    for key, *_, x, y, z in lots:
        if key.startswith("lot_") and block(world.get(int(x), int(y), int(z))) != "indcomplex:for_sale_sign":
            world.set(int(x), int(y), int(z), "indcomplex:for_sale_sign[facing=north,sold=false]")
            print("board put up:", key)
    if "--write" in sys.argv:
        print("squares and groups written:", *world.save())


if __name__ == "__main__":
    main()
