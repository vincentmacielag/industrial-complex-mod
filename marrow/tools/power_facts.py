#!/usr/bin/env python3
"""power_facts.py WORLD OUT: what the original keeps about power on its nations map, out of WORLD/data/*.dat.

WORLD is the finished world tools/dump/SiteTour.java leaves behind; it is only read. Written into OUT, a checkout of this repo:

data/energy/map_plants.tsv           every power plant: where it is, its trade desk, its slots for delivered parts, rotors and chimneys
data/energy/mine_lots.tsv            the claims of mines and quarries as lots, laid out like data/property/lots.tsv
data/energy/map_subs.tsv             every substation's panel and the nation it feeds
data/oracle/energy_orders.tsv        the part orders the original had made up by then, a row for each line of one
mod/assets/indcomplex/data/energy/lamps.bin   the towns' own lamps, see energy/lamps.blood
"""
import collections
import gzip
import math
import pathlib
import struct
import sys
import zlib

FLOOR = -64


class Nbt:
    def __init__(self, data):
        self.b, self.p = data, 3

    def text(self):
        n = struct.unpack_from(">H", self.b, self.p)[0]
        self.p += n + 2
        return self.b[self.p - n:self.p].decode()

    def value(self, kind):
        if kind == 10:
            out = {}
            while True:
                k = self.b[self.p]
                self.p += 1
                if k == 0:
                    return out
                name = self.text()
                out[name] = self.value(k)
        if kind == 8:
            return self.text()
        if kind == 9:
            k, n = struct.unpack_from(">Bi", self.b, self.p)
            self.p += 5
            return [self.value(k) for _ in range(n)]
        if kind in (7, 11, 12):
            n = struct.unpack_from(">i", self.b, self.p)[0]
            form = f">{n}{ {7: 'b', 11: 'i', 12: 'q'}[kind]}"
            self.p += 4 + struct.calcsize(form)
            return struct.unpack_from(form, self.b, self.p - struct.calcsize(form))
        form = {1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}[kind]
        self.p += struct.calcsize(form)
        return struct.unpack_from(form, self.b, self.p - struct.calcsize(form))[0]


def saved(world, name):
    return Nbt(gzip.decompress((world / f"data/{name}.dat").read_bytes())).value(10)["data"]


def signed(v, bits):
    v &= (1 << bits) - 1
    return v - (1 << bits) if v >> (bits - 1) else v


def place(packed):
    """A block's place out of the one number the game keeps for it."""
    return signed(packed >> 38, 26), signed(packed, 12), signed(packed >> 12, 26)


def table(path, head, rows):
    path.parent.mkdir(parents=True, exist_ok=True)
    text = "\n".join("\t".join(map(str, r)) for r in [head.split(), *rows]) + "\n"
    path.write_text(text, encoding="utf-8", newline="\n")
    print(f"{path.name}: {len(rows)} rows")


def parts(rows):
    return "|".join(",".join(map(str, r)) for r in rows)


def plants(world, out):
    rows = []
    for p in saved(world, "indc_plants")["plants"]:
        slots = [(*place(s["pos"]), s["dir"], s["kind"]) for s in p["slots"]]
        rotors = [(*place(r[0]), r[1], r[2]) for r in p["rotors"]]
        steam = [(*place(s[0]), s[1]) for s in p["steam"]]
        rows.append((p["key"], p["nation"], p["type"], p["name"], *place(p["center"]), p["half"], *place(p["desk"]), parts(slots), parts(rotors), parts(steam)))
    table(out / "data/energy/map_plants.tsv", "key nation type name x y z half desk_x desk_y desk_z slots rotors steam", sorted(rows))


def claims(world, out):
    rows = []
    for c in saved(world, "indcomplex_property")["exts"]:
        if c["lotKind"] not in ("mine_claim", "quarry_claim"):
            continue
        board = place(c["signPos"]) if c["signPlaced"] or c["presetSign"] else (0, 0, 0)
        rows.append((c["key"], "", c["region"], c["lotKind"], c["x0"], c["z0"], c["x1"], c["z1"], c["y0"] + 6, c["price"], 1, -1, 0, 0, *board))
    table(out / "data/energy/mine_lots.tsv", "key name nation kind x0 z0 x1 z1 y price bare tier w d sx sy sz", sorted(rows))


def substations(world, out):
    rows = sorted((s["n"], *place(s["p"])) for s in saved(world, "indcomplex_towngrid")["subs"])
    table(out / "data/energy/map_subs.tsv", "nation x y z", rows)


def orders(world, out):
    rows = []
    for o in sorted(saved(world, "indc_plant_market")["orders"], key=lambda o: o["id"]):
        for line in o["lines"]:
            rows.append((o["id"], o["plant"], o["scale"], o.get("x", 0), o["cr"], o["ex"], line["i"], line["q"], line["u"]))
    table(out / "data/oracle/energy_orders.tsv", "id plant scale extra created expires item qty unit", rows)


def number(out, v):
    while v >= 128:
        out.append(v & 127 | 128)
        v >>= 7
    out.append(v)


def lamps(world, out):
    """How many chunks have lamps, then for each: x and z as i16, how many lamps, and each lamp's cell counted on from the last."""
    chunks = collections.defaultdict(list)
    for packed in set(saved(world, "indcomplex_lights")["c"]):
        x, y, z = place(packed)
        chunks[x >> 4, z >> 4].append((y - FLOOR) << 8 | (z & 15) << 4 | x & 15)
    raw = bytearray(struct.pack("<I", len(chunks)))
    for (cx, cz), cells in sorted(chunks.items()):
        raw += struct.pack("<hh", cx, cz)
        number(raw, len(cells))
        last = 0
        for c in sorted(cells):
            number(raw, c - last)
            last = c
    path = out / "mod/assets/indcomplex/data/energy/lamps.bin"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(zlib.compress(bytes(raw), 9))
    print(f"lamps.bin: {sum(map(len, chunks.values()))} lamps in {len(chunks)} chunks, {len(raw)} bytes, packed {path.stat().st_size}; most in one chunk {max(map(len, chunks.values()))}")


def main():
    world, out = map(pathlib.Path, sys.argv[1:3])
    for job in (plants, claims, substations, orders, lamps):
        job(world, out)


main()
