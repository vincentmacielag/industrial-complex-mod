#!/usr/bin/env python3
"""map_port.py MAP_DIR DATA_DIR [--write]: puts up the harbour of Puerto Esmeral, the capital of Verdant.

The original builds it once a player is within 224 blocks and its map has land there (naval/CapitalPort.java: one port of
naval/PortBuilder.java, a truck gate and a container yard). The tour the map was cut from came no nearer than 360. This draws it by the
same plans on the packed map. The ground needs no server: its height is the map's own raster, the top block is at ceil(height) - 1.
The four harbours of the same plan that stand already are drawn as well and held against what the original built there; they are not
touched. DATA_DIR is the data folder of the original's world. Run it after tools/map_cut.py. A second run changes nothing.
Without --write it only says what it would do. The staff stand in data/people/towns.tsv.
"""
import collections
import math
import pathlib
import sys

import numpy as np
from PIL import Image

import map_lots
from map_cut import COLOURS
from map_fit import AIR, FLOOR, Group, Map, block, cell

SEA = 63
CLOCK = ["south", "west", "north", "east"]
STEP = {"south": (0, 1), "west": (-1, 0), "north": (0, -1), "east": (1, 0)}
BACK = {"south": "north", "north": "south", "west": "east", "east": "west"}
# the harbours the tour saw: middle and the side of the sea, as indcomplex_naval.dat has them
STAND = [(-6088, -11938, "north"), (3736, 5226, "north"), (3000, 11214, "south"), (-6666, 12360, "west")]
X, Z, SIDE = -5448, -1580, "east"
X0, X1, Z0, Z1 = -5496, -5414, -1650, -1510
BOOM, CRANES = 26, (-26, 10)
JOINED = "east=false,north=false,south=false,waterlogged=false,west=false"
PLAIN = {
    "iron_bars": JOINED, "glass_pane": JOINED, "dark_oak_fence": JOINED, "water": "level=0", "lantern": "hanging=false,waterlogged=false",
    "polished_blackstone_wall": "east=none,north=none,south=none,up=true,waterlogged=false,west=none",
    "stone_brick_wall": "east=none,north=none,south=none,up=true,waterlogged=false,west=none",
    "smooth_stone_slab": "type=bottom,waterlogged=false", "spruce_slab": "type=bottom,waterlogged=false",
    "stone_brick_slab": "type=bottom,waterlogged=false", "polished_blackstone_slab": "type=bottom,waterlogged=false",
    "dark_oak_log": "axis=y", "stripped_spruce_log": "axis=y", "redstone_lamp": "lit=false", "barrel": "facing=north,open=false",
    "chest": "facing=north,type=single,waterlogged=false", "anvil": "facing=north", "grindstone": "face=wall,facing=north",
    "lectern": "facing=north,has_book=false,powered=false", "end_rod": "facing=up", "iron_chain": "axis=y,waterlogged=false",
    "oak_wall_sign": "facing=north,waterlogged=false"}


def b(name, **props):
    """A block of the game or of ours in its first state, but for what is said."""
    if name in PLAIN:
        props = {**dict(p.split("=") for p in PLAIN[name].split(",")), **props}
    if "indcomplex:" + name in map_lots.OWN:
        return map_lots.joined(*map_lots.known("indcomplex:" + name, props))
    return map_lots.joined("minecraft:" + name, props)


class Land:
    """The ground as it is generated, by map/NationMap.java, heightAt."""
    def __init__(self):
        self.cells = np.array(Image.open(map_lots.REF / "nations_map/height.png")).astype(int) - 64

    def height(self, x, z):
        a, c = (x + 16384) / 8 - .5, (z + 16384) / 8 - .5
        i, j = math.floor(a), math.floor(c)
        t, u, h = a - i, c - j, self.cells
        return (h[j, i] * (1 - t) + h[j, i + 1] * t) * (1 - u) + (h[j + 1, i] * (1 - t) + h[j + 1, i + 1] * t) * u

    def top(self, x, z):
        return math.ceil(self.height(x, z)) - 1

    def get(self, x, y, z):
        return "minecraft:stone" if y <= self.top(x, z) else b("water") if y < SEA else AIR


class Port:
    """naval/PortBuilder.java. u runs to the sea, v along the shore, h up from the deck."""
    def __init__(self, land, x, z, side, kept=()):
        self.land, self.cells, self.kept, self.side = land, {}, set(kept), side
        (fx, fz), (lx, lz) = STEP[side], STEP[CLOCK[(CLOCK.index(side) + 1) % 4]]
        self.at = lambda u, v, h: (x + fx * u + lx * v, SEA + h, z + fz * u + lz * v)

    def now(self, p):
        return self.cells.get(p) or self.land.get(*p)

    def put(self, p, state):
        if p not in self.kept:
            self.cells[p] = state

    def set(self, u, v, h, name, **props):
        self.put(self.at(u, v, h), b(name, **props))

    def box(self, u0, u1, v0, v1, h0, h1, name):
        for u in range(u0, u1 + 1):
            for v in range(v0, v1 + 1):
                for h in range(h0, h1 + 1):
                    self.set(u, v, h, name)

    def support(self, p, name="stone_bricks", first=1):
        for h in range(first, 29):
            q = p[0], p[1] - h, p[2]
            if self.now(q) != AIR and block(self.now(q)) != "minecraft:water":
                return
            self.put(q, b(name))

    def clear(self, u0, u1, v0, v1, high):
        for u in range(u0, u1 + 1):
            for v in range(v0, v1 + 1):
                for h in range(1, high + 1):
                    if self.now(self.at(u, v, h)) != AIR:
                        self.set(u, v, h, "air")

    def draw(self):
        self.apron()
        self.quay()
        for v in CRANES:
            self.crane(v)
        self.office()
        self.warehouse()
        self.boxes()
        self.shed()
        for h in range(1, 15):
            self.set(-1, 16, h, "iron_bars")
        for h in range(11, 14):
            self.box(-4, -2, 16, 16, h, h, "white_wool" if h == 12 else "blue_wool")
        back = BACK[self.side]
        for v in (-22, 22):
            self.set(2, v, 1, "fuel_pump", facing=back)
        self.set(5, 6, 1, "export_dock", facing=back)
        for u, v, h in ((-20, 13, 1), (-20, 10, 1), (-20, 7, 1), (-19, 13, 1), (-19, 10, 1), (-18, 13, 2)):
            self.set(u, v, h, "secured_crate", facing=back)

    def apron(self):
        self.clear(-22, 6, -16, 16, 14)
        for u in range(-22, 7):
            for v in range(-16, 17):
                edge, line = u in (6, -22) or abs(v) == 16, (u + 22) % 7 == 0 or v % 8 == 0
                self.set(u, v, 0, "stone_bricks" if edge else "light_gray_concrete" if line else "gray_concrete")
                self.support(self.at(u, v, 0))
        for v in range(-14, 15, 7):
            self.set(6, v, 1, "polished_blackstone_wall")
        self.box(5, 5, -15, 15, 0, 0, "yellow_concrete")

    def quay(self):
        self.clear(-2, 30, -62, 62, 30)
        for u in range(-2, 7):
            for v in range(-62, 63):
                self.set(u, v, 0, "stone_bricks" if u == 6 or abs(v) == 62 else "light_gray_concrete" if v % 12 == 0 else "gray_concrete")
                self.support(self.at(u, v, 0))
        self.box(5, 5, -62, 62, 0, 0, "yellow_concrete")
        for v in range(-58, 59, 10):
            self.box(6, 6, v, v + 1, 1, 1, "polished_blackstone_wall")
        for v in range(-60, 61, 8):
            self.box(7, 7, v, v, -3, -1, "dark_oak_log")
            self.set(7, v, 0, "dark_oak_fence")
        for v in range(-54, 55, 20):
            self.box(3, 3, v, v, 1, 3, "dark_oak_fence")
            self.set(3, v, 4, "lantern")
        for u in range(7, 29):
            for v in range(-66, 67):
                if self.now(self.at(u, v, 0)) == "minecraft:stone":
                    self.set(u, v, 0, "air")
                for h in range(-8, 0):
                    if block(self.now(self.at(u, v, h))) != "minecraft:water":
                        self.set(u, v, h, "water")
        for v, levels in ((CRANES[0] - 16, 2), (CRANES[0] + 10, 3), (CRANES[1] + 10, 2)):
            for k in range(levels):
                paint = ("red", "blue", "green", "orange", "cyan", "yellow")[(1 + v + k * 3 & 7) % 6]
                self.box(1, 3, v, v + 11, 1 + k * 3, 3 + k * 3, paint + "_concrete")
                for a in range(v + 2, v + 11, 4):
                    self.box(3, 3, a, a, 1 + k * 3, 3 + k * 3, "gray_concrete")

    def crane(self, v):
        yellow, gray, bars, top = "yellow_concrete", "gray_concrete", "iron_bars", BOOM - 1
        for u in (-3, 5):
            for w in (v - 4, v + 4):
                self.set(u, w, 0, "polished_blackstone")
                self.box(u, u, w, w, 1, 2, gray)
                self.box(u, u, w, w, 3, top, yellow)
        for h in (8, 16, top):
            for w in (v - 4, v + 4):
                self.box(-3, 5, w, w, h, h, yellow)
            for u in (-3, 5):
                self.box(u, u, v - 4, v + 4, h, h, yellow)
        for i in range(1, 8):
            for w in (v - 4, v + 4):
                self.box(-3 + i, -3 + i, w, w, 7 + i, 8 + i, bars)
                self.box(5 - i, 5 - i, w, w, 15 + i, 16 + i, bars)
        for u in range(-8, 29):
            self.set(u, v, BOOM, yellow)
            for w in (v - 1, v + 1):
                self.set(u, w, BOOM, gray)
                if u % 3 == 0:
                    self.set(u, w, BOOM + 1, bars)
            self.set(u, v, BOOM + 1, yellow)
        self.set(29, v, BOOM, gray)
        self.box(1, 2, v, v, BOOM + 1, BOOM + 9, yellow)
        for n, side in ((17, 1), (8, -1)):
            for i in range(1, n + 1):
                for k in (i - 1, i):
                    self.set(2 + i if side > 0 else 1 - i, v, BOOM + 9 - math.floor(k * 9 / n + .5), bars)
        self.box(-6, -3, v - 1, v + 1, BOOM + 1, BOOM + 3, gray)
        self.box(-8, -7, v - 1, v + 1, BOOM - 3, BOOM - 1, "red_concrete")
        self.set(1, v, BOOM + 10, "redstone_lamp")
        self.box(7, 9, v - 1, v + 1, BOOM - 4, BOOM - 1, gray)
        self.box(9, 9, v, v, BOOM - 3, BOOM - 2, "glass")
        for u in (-3, 5):
            self.box(u, u, v - 6, v + 6, 0, 0, "polished_blackstone")

    def office(self):
        for u in range(-21, -12):
            for v in range(-14, -5):
                rim = (u in (-21, -13)) + (v in (-14, -6))
                for h in range(1, 5):
                    self.set(u, v, h, "air" if not rim else "blue_concrete" if h == 4 and rim < 2 else "white_concrete" if h in (1, 4) or rim == 2 else "glass_pane")
                self.set(u, v, 5, "blue_concrete" if rim else "white_concrete")
                self.set(u, v, 0, "polished_andesite")
        for u in (-22, -12):
            self.box(u, u, -15, -5, 5, 5, "blue_concrete")
        for v in (-15, -5):
            self.box(-22, -12, v, v, 5, 5, "blue_concrete")
        self.box(-13, -13, -11, -10, 1, 3, "air")
        self.box(-17, -17, -10, -10, 6, 8, "iron_bars")
        self.set(-17, -10, 9, "sea_lantern")
        self.set(-15, -10, 1, "harbor_master", facing=self.side)
        for v in (-13, -12, -8, -7):
            self.set(-19, v, 1, "bookshelf")
        self.set(-17, -10, 4, "lantern", hanging="true")
        self.set(-17, -10, 5, "white_concrete")

    def warehouse(self):
        self.box(-22, -9, 5, 15, 1, 6, "gray_concrete")
        self.box(-21, -10, 6, 14, 1, 5, "air")
        self.box(-23, -8, 4, 16, 7, 7, "smooth_stone_slab")
        self.box(-9, -9, 8, 12, 1, 4, "air")
        self.box(-9, -9, 8, 12, 5, 5, "iron_bars")
        for v in (7, 13):
            self.box(-9, -9, v, v, 1, 5, "yellow_concrete")
        for v in range(7, 14, 2):
            self.box(-22, -22, v, v, 4, 5, "glass_pane")
        for u in range(-20, -11, 2):
            for v in (5, 15):
                self.set(u, v, 5, "glass_pane")
        for v in (7, 10, 13):
            self.box(-20, -20, v, v, 1, 2, "barrel")
            self.set(-19, v, 1, "chest")
            self.set(-17, v, 6, "lantern")
        self.set(-12, 6, 1, "crafting_table")
        self.set(-12, 14, 1, "anvil")

    def boxes(self):
        paint = ("red", "blue", "green", "orange", "cyan", "yellow")
        for k, (u, levels) in enumerate(((-9, 3), (-5, 2))):
            for n in range(levels):
                self.box(u, u + 2, -5, 0, 1 + n * 2, 2 + n * 2, paint[(k * 2 + n) % 6] + "_concrete")
                self.box(u + 1, u + 1, -5, -5, 1 + n * 2, 2 + n * 2, "gray_concrete")

    def shed(self):
        self.box(-11, -3, -17, -10, 1, 5, "spruce_planks")
        self.box(-10, -3, -16, -11, 1, 4, "air")
        self.box(-12, -2, -18, -9, 6, 6, "spruce_slab")
        self.box(-11, -3, -17, -10, 5, 5, "spruce_planks")
        for u in (-11, -7, -3):
            for v in (-17, -10):
                self.box(u, u, v, v, 1, 5, "stripped_spruce_log")
        for v in (-16, -15, -11):
            for h in (1, 2, 3):
                self.set(-3, v, h, "glass_pane" if h == 2 else "spruce_planks")
        for u, v, name in ((-9, -16, "anvil"), (-7, -16, "grindstone"), (-5, -16, "barrel"), (-9, -11, "chest"), (-9, -12, "barrel")):
            self.set(u, v, 1, name)
        self.set(-6, -13, 4, "lantern", hanging="true")
        for u in (-9, -7, -5):
            for v in (-17, -10):
                self.set(u, v, 3, "glass_pane")


class Yard:
    """The truck gate and the yard behind it, in CapitalPort.java. Places of the world, h above the deck."""
    X0, X1, Z0, Z1 = -5496, -5452, -1620, -1540
    PAINT = [("red_concrete", "red_terracotta"), ("blue_concrete", "blue_wool"), ("orange_concrete", "terracotta"),
             ("cyan_concrete", "cyan_wool"), ("green_concrete", "green_wool"), ("light_gray_concrete", "stone")]

    def __init__(self, port):
        self.port, self.signs = port, {}

    def set(self, x, h, z, name, **props):
        self.port.put((x, SEA + h, z), b(name, **props))

    def box(self, x0, x1, h0, h1, z0, z1, name):
        for x in range(x0, x1 + 1):
            for h in range(h0, h1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, h, z, name)

    def ground_goes(self, x, z):
        """What is drawn already is none of the ground's; where the land reaches over the deck it is cut."""
        for y in range(SEA + 1, self.port.land.top(x, z) + 1):
            if (x, y, z) not in self.port.cells:
                self.port.put((x, y, z), AIR)

    def draw(self):
        for x in range(self.X0, self.X1 + 1):
            for z in range(self.Z0, self.Z1 + 1):
                if x >= X - 22 and abs(z - Z) <= 16:
                    continue
                self.ground_goes(x, z)
                self.set(x, 0, z, "stone_bricks" if x == self.X0 or z in (self.Z0, self.Z1) else "gray_concrete")
                self.port.support((x, SEA, z))
        for z in range(self.Z0, self.Z1 + 1):
            if abs(z - Z) > 16:
                self.ground_goes(X - 3, z)
                if self.port.now((X - 3, SEA, z)) in ("minecraft:stone", b("water")):
                    self.set(X - 3, 0, z, "gray_concrete")
        # the road from the gate to the quay
        self.box(X - 9, X - 3, 1, 6, Z - 5, Z + 4, "air")
        for x in range(self.X0, self.X1 + 1):
            self.box(x, x, 0, 0, Z - 4, Z + 4, "gray_concrete")
            self.set(x, 0, Z - 5, "yellow_concrete")
            self.set(x, 0, Z + 4, "yellow_concrete")
            if x % 5 < 2:
                self.set(x, 0, Z, "white_concrete")
        for x in range(self.X0, self.X1 + 1):
            for z in (self.Z0, self.Z1):
                self.fence(x, z, (x - self.X0) % 6 == 0 or x == self.X1)
        for z in range(self.Z0, self.Z1 + 1):
            if abs(z - Z) > 7:
                self.fence(self.X0, z, (z - self.Z0) % 6 == 0 or abs(z - Z) == 8)
        self.gate()
        self.gatehouse()
        for z0, colour, stacks in ((-1616, lambda r, k: r * 2 + k, ((3, 2, 1), (2, 3, 2), (1, 2, 3))),
                                   (-1559, lambda r, k: r + k * 2 + 1, ((2, 1, 3), (3, 2, 2), (1, 3, 1)))):
            for r, row in enumerate(stacks):
                for k, levels in enumerate(row):
                    self.container(-5488 + k * 10, z0 + r * 5, levels, colour(r, k))
        self.crane(-5466)
        for x in (-5493, -5454):
            for z in (-1618, -1542):
                self.set(x, 1, z, "polished_blackstone")
                self.box(x, x, 2, 10, z, z, "iron_bars")
                self.set(x, 11, z, "sea_lantern")
                self.set(x, 12, z, "smooth_stone_slab")
        for x in range(-5490, -5473, 4):
            self.box(x, x, 0, 0, -1597, -1590, "white_concrete")
        for x, z, h in ((-5484, -1593, 1), (-5483, -1593, 1), (-5484, -1592, 1), (-5484, -1593, 2)):
            self.set(x, h, z, "barrel")

    def fence(self, x, z, post):
        self.box(x, x, 1, 2, z, z, "stone_brick_wall" if post else "iron_bars")
        if post:
            self.set(x, 3, z, "stone_brick_slab")

    def gate(self):
        x = self.X0 + 2
        for side in (-1, 1):
            low, high = sorted((Z + side * 7, Z + side * 8))
            self.box(x, x + 1, 1, 6, low, high, "stone_bricks")
            self.box(x, x + 1, 1, 1, low, high, "polished_blackstone")
            self.box(x, x + 1, 8, 8, low, high, "smooth_stone_slab")
            self.set(x - 1, 4, Z + side * 7, "redstone_lamp")
        self.box(x, x + 1, 6, 7, Z - 8, Z + 8, "blue_concrete")
        self.box(x, x, 7, 7, Z - 6, Z + 6, "white_concrete")
        for z in (Z - 4, Z, Z + 4):
            self.set(x, 5, z, "lantern", hanging="true")
        self.sign(x - 1, "west", "PUERTO ESMERAL", "HARBOR", "Cargo gate")
        self.sign(x + 2, "east", "PUERTO ESMERAL", "Drive safely", "")
        self.set(x + 3, 1, Z - 6, "red_concrete")
        self.box(x + 3, x + 3, 2, 4, Z - 6, Z - 6, "end_rod")

    def sign(self, x, face, *lines):
        self.set(x, 6, Z, "oak_wall_sign", facing=face)
        self.signs[x, SEA + 6, Z] = bytes([COLOURS.index("black")]), "\n".join((*lines, "")).encode()

    def gatehouse(self):
        x0, x1, z0, z1 = -5491, -5486, Z - 13, Z - 8
        self.box(x0, x1, 1, 3, z0, z1, "white_concrete")
        self.box(x0 + 1, x1 - 1, 1, 3, z0 + 1, z1 - 1, "air")
        self.box(x0 + 1, x1 - 1, 2, 2, z0, z0, "glass_pane")
        self.box(x0 + 1, x0 + 2, 2, 2, z1, z1, "glass_pane")
        for x in (x0, x1):
            self.box(x, x, 2, 2, z0 + 1, z1 - 1, "glass_pane")
        self.box(x1 - 2, x1 - 1, 1, 2, z1, z1, "air")
        self.box(x0 - 1, x1 + 1, 4, 4, z0 - 1, z1 + 1, "blue_concrete")
        self.box(x0, x1, 4, 4, z0, z1, "smooth_stone")
        self.set(x0 + 1, 1, z0 + 1, "barrel")
        self.set(x0 + 2, 1, z0 + 1, "lectern")
        self.set(x0 + 2, 3, z0 + 2, "lantern", hanging="true")

    def container(self, x0, z0, levels, colour):
        for k in range(levels):
            plain, rib = self.PAINT[(colour + k * 2) % 6]
            h = 1 + k * 3
            for x in range(x0, x0 + 9):
                self.box(x, x, h, h + 2, z0, z0 + 2, rib if (x - x0) % 2 == 0 and x not in (x0, x0 + 8) else plain)
            for x in (x0, x0 + 8):
                for z in (z0, z0 + 2):
                    self.box(x, x, h, h + 2, z, z, "polished_blackstone")
            self.box(x0 - 1, x0 - 1, h, h + 2, z0 + 1, z0 + 1, "iron_bars")

    def crane(self, x):
        za, zb, top, z = -1563, -1545, 13, -1553
        for a in (x - 3, x + 3):
            for c in (za, zb):
                self.set(a, 1, c, "polished_blackstone")
                self.box(a, a, 2, top, c, c, "yellow_concrete")
        for c in (za, zb):
            self.box(x - 3, x + 3, top, top, c, c, "yellow_concrete")
            self.box(x - 2, x + 2, 1, 1, c, c, "polished_blackstone_slab")
        for a in (x - 1, x + 1):
            self.box(a, a, top, top, za, zb, "yellow_concrete")
        self.box(x - 1, x + 1, top + 1, top + 1, z - 1, z + 1, "gray_concrete")
        self.box(x, x, 12, top, z, z, "iron_chain")
        self.box(x - 1, x + 1, 11, 11, z, z, "polished_blackstone")
        self.set(x + 3, top + 1, za, "redstone_lamp")


def join_up(port):
    """CapitalPort.join: panes, bars, fences and walls over the deck reach out to each other; walls ask the one above, so more than once."""
    now = lambda x, y, z: port.now((x, y, z))
    for _ in range(3):
        for p, s in list(port.cells.items()):
            if p[1] > SEA and block(s).endswith(map_lots.BARS):
                port.cells[p] = map_lots.joined_up(now, p, s)


def lit(port, data):
    """The town's round for windows and street lamps, where it comes by."""
    zones = list(zip(*[iter(int(v) for v in data["indc_routines"]["zones"])] * 3))
    now = lambda x, y, z: port.now((x, y, z))
    port.cells.update(map_lots.windows(port.cells, zones, now))
    for p, s in list(port.cells.items()):
        if s.startswith("minecraft:lantern[hanging=false"):
            map_lots.post_lamp(port.cells, now, zones, *p)


def compare(world, land, place, data):
    """Where a harbour of the original is not what this draws."""
    port = Port(land, *place)
    port.draw()
    lit(port, data)
    odd, where = collections.Counter(), {}
    for p, s in port.cells.items():
        there = world.get(*p)
        # the same as the ground was, or air where nothing had been
        if s == there or block(s) == AIR == block(there):
            continue
        kind = map_lots.block(s), there and block(there)
        odd[kind] += 1
        where.setdefault(kind, (p, s, there, round(float(land.height(p[0], p[2])), 2)))
    print(f"  {place}: {len(port.cells)} cells, {sum(odd.values())} differ")
    for kind, n in odd.most_common(12):
        print(f"    {n:4} {kind}, first {where[kind]}")


def esmeral(world, land):
    """The harbour, or what keeps the original from building it."""
    assert land.height(X - 22, Z) >= SEA - .5, "no land there"
    kept, way = set(), []
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            for y in range(SEA - 8, SEA + 43):
                name = block(world.get(x, y, z))
                if name in (AIR, "minecraft:water") or name in map_lots.SOIL or name in map_lots.LOOSE:
                    continue
                if x <= X0 + 10 and abs(z - Z) <= 8:
                    kept.add((x, y, z))
                else:
                    way.append(((x, y, z), name))
    port = Port(land, X, Z, SIDE, kept)
    port.now = lambda p: port.cells.get(p) or world.get(*p) or land.get(*p) if p not in kept else world.get(*p)
    return port, way, kept


def raise_up(world, land, port, signs):
    for (x, y, z), s in sorted(port.cells.items()):
        chunk = x >> 4, z >> 4
        if world.chunk(*chunk) is None:
            world.chunks[chunk] = bytes(32), {}, {}
        now = world.get(x, y, z)
        # what is as the land has it already stays unsaid, as in the cut
        if s == now or now is None and block(s) == block(land.get(x, y, z)) and block(s) in (AIR, "minecraft:water"):
            continue
        world.set(x, y, z, s)
    for (x, y, z), said in signs.items():
        there = world.chunk(x >> 4, z >> 4)[2]
        if there.get(cell(x, y, z)) != said:
            there[cell(x, y, z)] = said
            world.dirty.add((x >> 4, z >> 4))
    # columns whose lowest block stands on the ground of the land
    for cx, cz in sorted({(x >> 4, z >> 4) for x, _, z in port.cells}):
        stands, said, texts = world.chunk(cx, cz)
        low = {}
        for c, line in said.items():
            if block(world.names[line]) not in (AIR, "minecraft:water"):
                low[c & 255] = min(low.get(c & 255, 1 << 30), (c >> 8) + FLOOR)
        bits = bytearray(stands)
        for c, y in low.items():
            x, z = cx * 16 + (c & 15), cz * 16 + (c >> 4)
            if (x, y, z) in port.cells and y - 1 <= land.top(x, z) and (y - 1 - FLOOR << 8 | c) not in said:
                bits[c >> 3] |= 1 << (c & 7)
        if bytes(bits) != stands:
            world.chunks[cx, cz] = bytes(bits), said, texts
            world.dirty.add((cx, cz))


def main():
    folder, data = pathlib.Path(sys.argv[1]), map_lots.load(sys.argv[2])
    world, land = Map(folder), Land()
    before = len(world.names)
    print("harbours the original built, held against what this draws:")
    for place in STAND:
        compare(world, land, place, data)
    if block(world.get(*Port(land, X, Z, SIDE).at(-15, -10, 1))) == "indcomplex:harbor_master":
        print("Puerto Esmeral stands already")
        return
    port, way, kept = esmeral(world, land)
    print("in the way at Puerto Esmeral:", way[:4], "- blocks of the road's end that stay:", len(kept))
    if way:
        return
    port.draw()
    yard = Yard(port)
    yard.draw()
    join_up(port)
    lit(port, data)
    raise_up(world, land, port, yard.signs)
    print(len(port.cells), "cells drawn,", len(world.dirty), "chunks change,", len(world.names) - before, "states are new:", world.names[before:])
    if "--write" in sys.argv:
        for cx, cz in world.dirty:
            key, group = world.group(cx, cz)
            if group is None:
                world.groups[key] = Group(bytes(3))
        print("squares and groups written:", *world.save())


if __name__ == "__main__":
    main()
