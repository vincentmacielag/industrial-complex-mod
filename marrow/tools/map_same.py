#!/usr/bin/env python3
"""map_same.py MAP_DIR TOUR_DIR: how much of the works strewn by the seed is the same building again.

Each place of tour/scatter.txt is turned and moved to the most common layout of its kind; a cell is equal when both have the
same block state. The layout may be written over the whole place, so of a place only what then is wrong is left to store. Costs are bytes of the cells packed alone (gaps and states, zlib), all three ways alike, so only their
relation to each other counts. Measures, changes nothing.
"""
import collections
import multiprocessing
import pathlib
import sys
import zlib

import numpy as np

import map_cut

SIDES = ["north", "east", "south", "west"]


def turned(state, k):
    """The state after k quarter turns, north to east."""
    if k == 0 or "[" not in state or "street_light" in state:
        return state
    name, props = state[:-1].split("[")
    p = dict(q.split("=") for q in props.split(","))
    if p.get("facing") in SIDES:
        p["facing"] = SIDES[(SIDES.index(p["facing"]) + k) % 4]
    if k % 2 and p.get("axis") in ("x", "z"):
        p["axis"] = "z" if p["axis"] == "x" else "x"
    if "rotation" in p:
        p["rotation"] = str((int(p["rotation"]) + 4 * k) % 16)
    if set(SIDES) <= set(p):
        old = [p[s] for s in SIDES]
        for i, s in enumerate(SIDES):
            p[s] = old[(i - k) % 4]
    s = p.get("shape", "")
    if s in ("north_south", "east_west") and k % 2:
        p["shape"] = "east_west" if s == "north_south" else "north_south"
    elif s.startswith("ascending_"):
        p["shape"] = "ascending_" + SIDES[(SIDES.index(s[10:]) + k) % 4]
    return name + "[" + ",".join(f"{a}={b}" for a, b in sorted(p.items())) + "]"


def start(root):
    """Every state of the world as one number after 0 to 3 turns, and which are of a building and not earth or plants."""
    global W, TURNS, MADE
    W = map_cut.World(root)
    ids = {}
    names = [map_cut.written(W.names[i]) for i in W.same]
    names = ["minecraft:air" if n in ("minecraft:cave_air", "minecraft:void_air") else turned(turned(n, 1), 3) for n in names]
    TURNS = np.array([[ids.setdefault(turned(n, k), len(ids) + 1) for n in names] for k in range(4)])
    assert len(ids) < 65535
    TURNS = TURNS.astype(np.uint16)
    earth = ("dirt", "grass", "stone", "sand", "sandstone", "gravel", "coarse_dirt", "podzol", "snow", "snow_block", "mud", "packed_mud", "clay", "andesite",
             "diorite", "granite", "red_sand", "red_sandstone", "terracotta", "deepslate", "moss_block", "grass_block", "ice", "packed_ice", "calcite")
    MADE = ~W.air & ~W.fluid & ~W.grown & np.array([n.split("[")[0].split(":")[1] not in earth for n in names])


def spin(a, k):
    for _ in range(k):
        a = a.transpose(1, 0, 2)[::-1]
    return a


def load(box):
    """The finished blocks in the box, which of them the cut keeps, both by x, z and height."""
    x0, z0, x1, z1 = box
    all_, kept = np.zeros((x1 - x0 + 1, z1 - z0 + 1, 384), np.uint16), np.zeros((x1 - x0 + 1, z1 - z0 + 1, 384), bool)
    for cx in range(x0 >> 4, (x1 >> 4) + 1):
        for cz in range(z0 >> 4, (z1 >> 4) + 1):
            got = map_cut.changes(W, cx, cz)
            if got is None:
                continue
            a, b = max(cx * 16, x0), min(cx * 16 + 15, x1) + 1
            c, d = max(cz * 16, z0), min(cz * 16 + 15, z1) + 1
            cut = lambda v: v.reshape(384, 16, 16).transpose(2, 1, 0)[a - cx * 16:b - cx * 16, c - cz * 16:d - cz * 16]
            all_[a - x0:b - x0, c - z0:d - z0], kept[a - x0:b - x0, c - z0:d - z0] = cut(got[1]), cut(got[3])
    ys = np.flatnonzero(kept.any((0, 1)))
    return all_[:, :, ys[0]:ys[-1] + 1].copy(), kept[:, :, ys[0]:ys[-1] + 1].copy()


def shifted(a, dy, tall):
    out = np.zeros(a.shape[:2] + (tall,), a.dtype)
    lo, hi = max(dy, 0), min(dy + a.shape[2], tall)
    if lo < hi:
        out[:, :, lo:hi] = a[:, :, lo - dy:hi - dy]
    return out


def fit(ref, place):
    """The turn and height at which the building has most in common with ref: (equal blocks, turn, dy)."""
    best = (-1, 0, 0)
    a, kept = place
    made = np.where(kept & MADE[a], a, 0)
    for k in range(4):
        b = spin(np.where(made > 0, TURNS[k][made], 0), k)
        if b.shape[:2] != ref.shape[:2]:
            continue
        p, q = (ref > 0).sum((0, 1)).astype(float), (b > 0).sum((0, 1)).astype(float)
        for i in np.argsort(-np.correlate(p, q, "full"))[:6]:
            dy = int(i) - (len(q) - 1)
            lo, hi = max(dy, 0), min(dy + b.shape[2], ref.shape[2])
            u = b[:, :, lo - dy:hi - dy]
            best = max(best, (int(((ref[:, :, lo:hi] == u) & (u > 0)).sum()), k, dy))
    return best


def cost(a, some):
    """Packed bytes of these cells, layer by layer as the map has them."""
    f, at = a.transpose(2, 1, 0).ravel(), np.flatnonzero(some.transpose(2, 1, 0).ravel())
    if not len(at):
        return 0
    return len(zlib.compress(np.diff(at, prepend=0).clip(0, 65535).astype("<u2").tobytes() + f[at].astype("<u2").tobytes(), 9))


def kind(job):
    name, boxes = job
    places = [load(b) for b in boxes]
    left, layouts, rows = list(range(len(places))), 0, np.zeros(5)
    size = [int((k & MADE[a]).sum()) for a, k in places]
    while left:
        first = sorted(left, key=lambda i: size[i])[len(left) // 2]
        a, k = places[first]
        ref = np.where(k & MADE[a], TURNS[0][a], 0)
        fits = {i: fit(ref, places[i]) for i in left}
        mine = [i for i in left if fits[i][0] >= 0.4 * min(size[i], size[first])] or [first]
        layouts += 1
        low = min(fits[i][2] for i in mine)
        tall = max(fits[i][2] + places[i][0].shape[2] for i in mine) - low
        def put(i):
            (a, k), (_, t, dy) = places[i], fits[i]
            return shifted(spin(TURNS[t][a], t), dy - low, tall), shifted(spin(k, t), dy - low, tall)
        some = [put(i) for i in mine[::max(1, len(mine) // 25)]]
        states = np.stack([s for s, _ in some])
        # the middle one is the most common one whenever more than half agree
        vote = np.sort(states, 0)[len(some) // 2]
        same = states == vote
        keep = np.stack([k for _, k in some])
        # a cell belongs to the layout when that saves more than it costs
        has = ((keep & same).sum(0) > (~keep & ~same).sum(0)) & (vote > 0) & (len(mine) > 1)
        del some, states, same, keep
        rows[4] += cost(vote, has)
        for i in mine:
            here, k = put(i)
            rest = (has & (here != vote) & (here > 0)) | (k & ~has)
            rows += [k.sum(), (k & has & (here == vote)).sum(), rest.sum(), cost(here, k), cost(here, rest)]
        left = [i for i in left if i not in set(mine)]
    return name, len(boxes), layouts, rows


def main():
    folder, tour = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    by = collections.defaultdict(list)
    for l in open(tour / "tour/scatter.txt"):
        f = l.split()
        by[f[1].split(":")[1]].append(tuple(map(int, f[3:7])))
    only = sys.argv[3:]
    jobs = sorted(((k, v) for k, v in by.items() if not only or k in only), key=lambda j: -len(j[1]))
    total = np.zeros(5)
    with multiprocessing.Pool(4, start, (tour,)) as pool:
        for name, n, layouts, r in pool.imap_unordered(kind, jobs, 1):
            total += r
            print(f"{name}\t{n} places\t{layouts} layouts\t{r[1] / r[0]:.1%} of the cells equal\t{r[2] / r[0]:.1%} still to store\tpacked {r[3] / 1024:.0f} KiB, as layout and rest {r[4] / 1024:.0f} KiB = {r[4] / r[3]:.0%}", flush=True)
    print(f"all\t{total[1] / total[0]:.1%} equal\t{total[2] / total[0]:.1%} still to store\tpacked {total[3] / 1024:.0f} KiB, as layout and rest {total[4] / 1024:.0f} KiB = {total[4] / total[3]:.0%}")
    raw = [len(zlib.decompress(b[s:e])) for p in folder.glob("*.bin") for b in [p.read_bytes()] for s, e in map_check_groups(b)]
    print(f"the map: {sum(p.stat().st_size for p in folder.glob('*.bin')) / 2**20:.2f} MiB, its {len(raw)} groups unpacked {sum(raw) / 2**20:.1f} MiB, the largest {max(raw)} bytes")


def map_check_groups(b):
    n = int.from_bytes(b[:2], "little")
    start = 2 + 6 * n
    for i in range(n):
        end = int.from_bytes(b[4 + 6 * i:8 + 6 * i], "little")
        yield start, end
        start = end


if __name__ == "__main__":
    main()