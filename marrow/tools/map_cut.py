#!/usr/bin/env python3
"""map_cut.py TOUR_DIR OUT_DIR [--back FILE] [--report] [--jobs N] [--only X_Z ...] [--air] [--near X,Z ...]: what the original built on the nations map, packed.

TOUR_DIR is the server folder of tools/dump/SiteTour.java: tour/base.dat has every chunk as it was generated,
nations/region the finished world. FILE has columns that stay as they were generated, as tools/map_chance.py writes them:
what grew there by chance while the tour's players were near. Every other difference goes into OUT_DIR, which is mod/assets/indcomplex/data/site/map:

states.txt  a block state in each line, as the game writes them
X_Z.bin     the 128 by 128 chunks from there: how many groups there are, then for each its number in the square and
            where it ends, then the groups, each packed by itself: 4 by 4 chunks with the states they use. site/built.blood reads it.

--only cuts just these squares anew. --air cuts just the airports that stay closed until an operator opens them, as SiteTour's open.do
left them in tour/open: air/ID/X_Z.bin has what opening one changes in the finished world, in the same form. Both leave the other
files alone and go on with the numbers of the states.txt that is there.

The ground under what was built and the trees above it are not in there: they differ from world to world.
"""
import collections
import json
import multiprocessing
import pathlib
import struct
import sys
import zlib

import numpy as np

FLOOR = -64
SQUARE, GROUP = 128, 4
RENAMED = {"minecraft:chain": "minecraft:iron_chain"}  # since 1.21.1
COLOURS = ("white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black").split()
LOOSE = {"snowy", "distance", "level", "age", "moisture"}
FLUID = {"minecraft:water", "minecraft:lava", "minecraft:bubble_column"}
SPRING = {"minecraft:stone", "minecraft:cobblestone", "minecraft:obsidian", "minecraft:air", "minecraft:cave_air"}
PLANT = ("_leaves", "_log", "_sapling", "_mushroom_block", "mushroom_stem", "vine", "bee_nest")
SMALL = {"short_grass", "tall_grass", "fern", "large_fern", "dead_bush", "snow", "cocoa", "sugar_cane", "bamboo", "cactus",
         "sweet_berry_bush", "pumpkin", "melon", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "sea_pickle", "lily_pad",
         "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
         "oxeye_daisy", "cornflower", "lily_of_the_valley", "sunflower", "lilac", "rose_bush", "peony", "brown_mushroom",
         "red_mushroom", "pink_petals", "moss_carpet", "glow_lichen", "mangrove_roots", "muddy_mangrove_roots", "hanging_roots"}


class Nbt:
    """Just enough NBT to read a chunk; arrays stay arrays, strings stay bytes."""

    def __init__(self, data):
        self.b, self.p = data, 3

    def text(self):
        n = self.b[self.p] << 8 | self.b[self.p + 1]
        self.p += n + 2
        return self.b[self.p - n:self.p]

    def value(self, kind):
        b, p = self.b, self.p
        if kind == 10:
            out = {}
            while True:
                k = b[self.p]
                self.p += 1
                if k == 0:
                    return out
                name = self.text()
                out[name] = (k, self.value(k))
        if kind == 8:
            return self.text()
        if kind == 9:
            k, n = struct.unpack_from(">Bi", b, p)
            self.p += 5
            return k, [self.value(k) for _ in range(n)]
        if kind in (7, 11, 12):
            n = struct.unpack_from(">i", b, p)[0]
            size = {7: 1, 11: 4, 12: 8}[kind]
            self.p += 4 + n * size
            return np.frombuffer(b, {7: ">i1", 11: ">i4", 12: ">u8"}[kind], n, p + 4)
        form = {1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}[kind]
        self.p += struct.calcsize(form)
        return struct.unpack_from(form, b, p)[0]


class World:
    def __init__(self, root):
        self.root = pathlib.Path(root)
        self.names = (self.root / "tour/states.txt").read_text().split("\n")[:-1]
        self.number = {n: i for i, n in enumerate(self.names)}
        block = [n.split("|")[0] for n in self.names]
        self.air = np.array([b in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air") for b in block])
        self.fluid = np.array([b in FLUID for b in block])
        self.spring = np.array([b in FLUID or b in SPRING for b in block])
        short = [b.split(":")[1] for b in block]
        self.source = self.fluid & np.array(["level=0" in n.split("|") for n in self.names])
        self.grown = np.array([b.startswith("minecraft:") and (s.endswith(PLANT) or s in SMALL) for b, s in zip(block, short)])
        # states that only differ in what the game itself keeps changing count as one
        loose = {}
        self.same = np.array([loose.setdefault("|".join(p for p in n.split("|") if p.split("=")[0] not in LOOSE), i) for i, n in enumerate(self.names)])
        self.base = {}
        with open(self.root / "tour/base.dat", "rb") as f:
            at = 0
            while len(head := f.read(12)) == 12:
                x, z, n = struct.unpack(">iii", head)
                self.base[x, z] = (at + 12, n)
                at += 12 + n
                f.seek(at)
        self.file = None
        self.finished = self.root / "nations/region"
        self.regions = {}
        self.back = {}
        self.put_at = {}

    def take_back(self, path):
        """Lines of chunk x, chunk z and 64 hex digits, one bit for each of its columns, or of "cell", a place and the number of its state."""
        for line in pathlib.Path(path).read_text().split("\n")[:-1]:
            if line.startswith("cell"):
                x, y, z, state = map(int, line.split("\t")[1:])
                self.put_at.setdefault((x >> 4, z >> 4), {})[(y + 64) << 8 | (z & 15) << 4 | x & 15] = state
                continue
            x, z, bits = line.split("\t")
            self.back[int(x), int(z)] = np.unpackbits(np.frombuffer(bytes.fromhex(bits), np.uint8)).astype(bool)

    def without_chance(self, x, z, old, new, things):
        """A finished chunk with the ground back where something stood by chance."""
        if (x, z) in self.back:
            gone = np.tile(self.back[x, z], 384)
            new = np.where(gone, old, new)
            things = {c: t for c, t in things.items() if not gone[c]}
        if (x, z) in self.put_at:
            put = self.put_at[x, z]
            new = new.copy()
            new[list(put)] = list(put.values())
            things = {c: t for c, t in things.items() if c not in put}
        return new, things

    def before(self, x, z):
        self.file = self.file or open(self.root / "tour/base.dat", "rb")
        at, n = self.base[x, z]
        self.file.seek(at)
        raw = zlib.decompress(self.file.read(n))
        out = np.zeros((24, 4096), np.uint16)
        for i in range(0, len(raw), 8193):
            out[raw[i]] = np.frombuffer(raw, ">u2", 4096, i + 1)
        return out

    def after(self, x, z):
        """The finished chunk and its block entities, None when it was never saved."""
        key = x >> 5, z >> 5
        if key not in self.regions:
            path = self.finished / f"r.{key[0]}.{key[1]}.mca"
            self.regions = {key: path.read_bytes() if path.exists() else b""}
        data = self.regions[key]
        slot = 4 * ((x & 31) + (z & 31) * 32)
        if len(data) < 8192 or not (where := struct.unpack_from(">I", data, slot)[0]):
            return None
        at = (where >> 8) * 4096
        size, kind = struct.unpack_from(">iB", data, at)
        tag = Nbt(zlib.decompress(data[at + 5:at + 4 + size]) if kind == 2 else data[at + 5:at + 4 + size]).value(10)
        if tag[b"Status"][1] != b"minecraft:full":
            return None
        out = np.zeros((24, 4096), np.uint16)
        for s in tag[b"sections"][1][1]:
            i = s[b"Y"][1] + 4
            if not 0 <= i < 24 or b"block_states" not in s:
                continue
            states = s[b"block_states"][1]
            names = []
            for p in states[b"palette"][1][1]:
                name = p[b"Name"][1].decode()
                if b"Properties" in p:
                    name += "".join("|" + v for v in sorted(f"{k.decode()}={v[1].decode()}" for k, v in p[b"Properties"][1].items()))
                names.append(self.number[name])
            names = np.array(names, np.uint16)
            if b"data" not in states:
                out[i] = names[0]
                continue
            longs = states[b"data"][1].astype(np.uint64)
            bits = max(4, int(len(names) - 1).bit_length())
            each = 64 // bits
            cells = (longs[:, None] >> np.arange(0, each * bits, bits, dtype=np.uint64)) & np.uint64((1 << bits) - 1)
            out[i] = names[cells.reshape(-1)[:4096].astype(np.int64)]
        things = {}
        for t in tag[b"block_entities"][1][1]:
            things[(t[b"y"][1] - FLOOR) << 8 | (t[b"z"][1] & 15) << 4 | t[b"x"][1] & 15] = t
        return out.reshape(-1), things


class Opened(World):
    """An airport before and after an operator opened it."""

    def __init__(self, root):
        super().__init__(root)
        self.closed = World.__new__(World)
        self.closed.__dict__.update(self.__dict__)

    def turn(self, name):
        if self.finished != (to := self.root / f"tour/open/{name}/after/region"):
            self.finished, self.regions = to, {}
            self.closed.finished, self.closed.regions = to.parent.parent / "before/region", {}

    def before(self, x, z):
        return self.closed.after(x, z)[0]


def changes(w, x, z):
    """(states before, states after, block entities, cells that somebody built) of a chunk, or None."""
    done = w.after(x, z)
    if done is None:
        return None
    old = w.before(x, z).reshape(-1)
    new, things = w.without_chance(x, z, old, *done)
    moved = w.same[old] != w.same[new]
    # springs that ran out and froze, and what the water washed away
    natural = w.spring[new] & (w.spring[old] | w.grown[old]) & (w.fluid[old] | w.fluid[new] | (new != 0) & ~w.air[new])
    natural |= w.fluid[new] & w.air[old]
    # a spring only flows: whoever sees a source come or go sees a pool or a drained dock
    natural &= ~(w.source[new] & ~w.fluid[old]) & ~(w.source[old] & w.air[new])
    # lava makes stone where it meets water; stone away from both, or with something built on it, is a footing
    stone = (natural & ~w.fluid[new] & ~w.air[new]).reshape(384, 16, 16)
    if stone.any():
        built = (moved & ~natural).reshape(384, 16, 16)
        wet = np.pad((w.fluid[old] | w.fluid[new]).reshape(384, 16, 16), 1)
        near = np.zeros_like(stone)
        for y in range(3):
            for z in range(3):
                for x in range(3):
                    near |= wet[y:y + 384, z:z + 16, x:x + 16]
        footing = stone & ~near
        under = np.zeros((16, 16), bool)
        for y in range(382, -1, -1):
            under = stone[y] & (built[y + 1] | footing[y + 1] | under)
            footing[y] |= under
        natural &= ~footing.reshape(-1)
    return old, new, things, moved & ~natural


def varints(values):
    out = bytearray()
    for n in values:
        n = int(n)
        while n > 127:
            out.append(n & 127 | 128)
            n >>= 7
        out.append(n)
    return bytes(out)


def runs(flags):
    """Where stretches start and end; a flag says that a new one begins after this place."""
    cuts = np.flatnonzero(flags) + 1
    return np.r_[0, cuts], np.r_[cuts, len(flags) + 1]


def signs(things, kept):
    """What the signs among these cells say: cell, colour, lines."""
    out = []
    for cell in sorted(things):
        t = things[cell]
        if not kept[cell] or b"front_text" not in t:
            continue
        front = t[b"front_text"][1]
        lines = []
        for m in front[b"messages"][1][1]:
            m = json.loads(m)
            lines.append((m if isinstance(m, str) else m.get("text", "")).replace("\n", " "))
        if any(lines):
            text = "\n".join(lines).encode()
            colour = COLOURS.index(front[b"color"][1].decode()) | front.get(b"has_glowing_text", (1, 0))[1] << 7
            out.append(varints([cell]) + bytes([colour]) + varints([len(text)]) + text)
    return out


def tile(w, x, z, palette):
    """One chunk, b"" when nothing was built there, None when it was never saved."""
    got = changes(w, x, z)
    if got is None:
        return None
    old, new, things, built = got
    keep = built & ~(w.grown[old] & w.air[new])
    cells = np.flatnonzero(keep)
    if not len(cells):
        return b""
    # columns whose lowest block was put on firm ground, so that it gets some where a world has a cave there
    solid = (keep & ~w.air[new] & ~w.fluid[new]).reshape(384, 256)
    firm = (~built & ~w.air[new] & ~w.fluid[new] & ~w.grown[new]).reshape(384, 256)
    low = np.argmax(solid, 0)
    stands = solid.any(0) & (low > 0) & firm[low - 1, np.arange(256)]
    a, b = runs(np.diff(cells) != 1)
    first, last = cells[a], cells[b - 1] + 1
    ids = np.array([palette.setdefault(int(s), len(palette)) for s in new[cells]])
    c, d = runs(np.diff(ids) != 0)
    said = signs(things, keep)
    body = (np.packbits(stands, bitorder="little").tobytes()
            + varints([len(a)]) + varints(first - np.r_[0, last[:-1]]) + varints(b - a - 1)
            + varints([len(c)]) + varints(ids[c]) + varints(d - c - 1) + varints([len(said)]) + b"".join(said))
    return varints([len(body)]) + body


def work(job):
    (gx, gz), chunks = job[:2]
    if len(job) > 2:
        WORLD.turn(job[2])
    palette, mask, bodies, never = {}, 0, [], 0
    for x, z in sorted(chunks, key=lambda c: (c[1], c[0])):
        body = tile(WORLD, x, z, palette)
        never += body is None
        if body:
            mask |= 1 << (x - gx * GROUP + (z - gz * GROUP) * GROUP)
            bodies.append(body)
    return gx, gz, list(palette), mask, b"".join(bodies), never


def report(job):
    seen = collections.Counter()
    for x, z in job[1]:
        got = changes(WORLD, x, z)
        if got is None:
            continue
        old, new, _, built = got
        seen["chunks", "all"] += 1
        seen["chunks", "built on"] += bool(built.any())
        block = lambda s: WORLD.names[s].split("|")[0]
        for a, b in zip(old[built], new[built]):
            seen[block(a), block(b)] += 1
    return seen


def written(name):
    """A state as the game writes it."""
    block, *props = name.split("|")
    return RENAMED.get(block, block) + (f"[{','.join(props)}]" if props else "")


def start(root, back=None, kind=World):
    global WORLD
    WORLD = kind(root)
    if back:
        WORLD.take_back(back)


def in_groups(chunks):
    groups = collections.defaultdict(list)
    for x, z in chunks:
        groups[x // GROUP, z // GROUP].append((x, z))
    # neighbours lie in the same region file
    return sorted(groups.items(), key=lambda g: (g[0][0] >> 3, g[0][1] >> 3))


def numbers(world, done, out, more):
    """The line of each state in states.txt, which this writes; with more it only gets longer."""
    used = collections.Counter(s for g in done for s in g[2])
    states = sorted(used, key=lambda s: (-used[s], world.names[s]))
    path = out / "states.txt"
    lines = path.read_text().split("\n") if more else []
    at = {n: i for i, n in enumerate(lines)}
    for s in states:
        if written(world.names[s]) not in at:
            at[written(world.names[s])] = len(lines)
            lines.append(written(world.names[s]))
    path.write_text("\n".join(lines), newline="\n")
    return {s: at[written(world.names[s])] for s in states}


def save(done, number, out):
    """The files of these groups: how many, and their bytes."""
    squares = collections.defaultdict(list)
    side = SQUARE // GROUP
    for gx, gz, palette, mask, bodies, _ in done:
        if mask:
            raw = varints([len(palette)]) + varints(number[s] for s in palette) + struct.pack("<H", mask) + bodies
            squares[gx // side, gz // side].append((gx % side + gz % side * side, zlib.compress(raw, 9)))
    size = 0
    out.mkdir(parents=True, exist_ok=True)
    for (x, z), parts in sorted(squares.items()):
        parts.sort()
        head, end = struct.pack("<H", len(parts)), 2 + 6 * len(parts)
        for slot, data in parts:
            end += len(data)
            head += struct.pack("<HI", slot, end)
        (out / f"{x}_{z}.bin").write_bytes(head + b"".join(d for _, d in parts))
        size += end
    return len(squares), size


def air(tour, out, jobs):
    fields = {}
    for line in (tour / "tour/opened.tsv").read_text().split("\n")[:-1]:
        name, what, chunks = line.split("\t")
        print(name, what)
        if what == "built":
            fields[name] = [tuple(map(int, c.split(","))) for c in chunks.split()]
    with multiprocessing.Pool(jobs, start, (tour, None, Opened)) as pool:
        done = {n: list(pool.imap_unordered(work, [(*g, n) for g in in_groups(c)], 4)) for n, c in fields.items()}
    number = numbers(World(tour), [g for d in done.values() for g in d], out, True)
    for name, d in done.items():
        n, size = save(d, number, out / "air" / name)
        print(name, "chunks", len(fields[name]), "changed", sum(bin(g[3]).count("1") for g in d), "never saved", sum(g[5] for g in d), "files", n, "bytes", size)


def main():
    tour, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    jobs = int(sys.argv[sys.argv.index("--jobs") + 1]) if "--jobs" in sys.argv else 4
    if "--air" in sys.argv:
        air(tour, out, jobs)
        return
    back = sys.argv[sys.argv.index("--back") + 1] if "--back" in sys.argv else None
    world = World(tour)
    todo = list(world.base)
    only = set()
    if "--only" in sys.argv:
        for a in sys.argv[sys.argv.index("--only") + 1:]:
            if a.startswith("--"):
                break
            only.add(tuple(map(int, a.split("_"))))
        todo = [t for t in todo if (t[0] // SQUARE, t[1] // SQUARE) in only]
    if "--near" in sys.argv:
        # X,Z in blocks: only the 16 by 16 chunks from there, for a trial
        spots = [tuple(int(v) // 16 for v in a.split(",")) for a in sys.argv[sys.argv.index("--near") + 1:]]
        todo = [t for t in todo if any(0 <= t[0] - x < 16 and 0 <= t[1] - z < 16 for x, z in spots)]
    order = in_groups(todo)
    with multiprocessing.Pool(jobs, start, (tour, back)) as pool:
        if "--report" in sys.argv:
            total = collections.Counter()
            for c in pool.imap_unordered(report, order, 8):
                total.update(c)
            for (a, b), n in total.most_common(150):
                print(n, a, b)
            return
        done = list(pool.imap_unordered(work, order, 8))
    out.mkdir(parents=True, exist_ok=True)
    number = numbers(world, done, out, bool(only))
    for old in out.glob("*.bin"):
        if not only or tuple(map(int, old.stem.split("_"))) in only:
            old.unlink()
    n, size = save(done, number, out)
    print("chunks", len(todo), "built on", sum(bin(g[3]).count("1") for g in done), "never saved", sum(g[5] for g in done),
          "states", len(number), "squares", n, "bytes", size)


if __name__ == "__main__":
    main()
