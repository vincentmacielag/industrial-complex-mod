#!/usr/bin/env python3
"""map_diff.py TOUR_DIR MAP_DIR STOPS_FILE: what was built in the tour's world since the cut MAP_DIR, by the guests' stops.

STOPS_FILE has the stops made since then as SiteTour writes them, PASS:X,Z. A chunk goes to the nearest stop within 320 blocks.
Only what a cut made now would keep is counted. Stone and fluids are left out: older cuts dropped some of them.
"""
import collections
import multiprocessing
import os
import pathlib
import sys

import numpy as np

import map_check
import map_cut


def start(root, folder):
    global W, F, LINES, SKIP
    W, F = map_cut.World(root), pathlib.Path(folder)
    LINES = (F / "states.txt").read_text().split("\n")
    first = {}
    for i, n in enumerate(W.names):
        first.setdefault(map_cut.written(n), i)
    LINES = [first[t] for t in LINES]
    SKIP = W.fluid | np.array([n in ("minecraft:stone", "minecraft:cobblestone", "minecraft:obsidian") for n in W.names])


def look(chunks):
    out = []
    for x, z in chunks:
        got = map_cut.changes(W, x, z)
        if got is None:
            continue
        old, new, _, built = got
        cells, _ = map_check.packed(F, x, z)
        had = old.copy()
        if cells:
            had[np.fromiter(cells, np.int64)] = [LINES[s] for s in cells.values()]
        fresh = (W.same[had] != W.same[new]) & ~SKIP[new] & ~(W.grown[had] & W.air[new])
        keep = fresh & (built | (had != old))
        lost = fresh & ~keep
        if fresh.any():
            kinds = collections.Counter(W.names[a].split("|")[0] + " > " + W.names[b].split("|")[0] for a, b in zip(had[keep], new[keep]))
            out.append((x, z, int(keep.sum()), int(lost.sum()), kinds))
    return out


def main():
    root, folder = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    since = (folder / "states.txt").stat().st_mtime - 900
    stops = [(int(l[0]), *map(int, l.strip()[2:].split(","))) for l in open(sys.argv[3]) if l[1:2] == ":"]
    regions = collections.defaultdict(list)
    for x, z in map_cut.World(root).base:
        regions[x >> 5, z >> 5].append((x, z))
    todo = [c for (x, z), c in regions.items() if (p := root / f"nations/region/r.{x}.{z}.mca").exists() and p.stat().st_mtime > since]
    print(len(stops), "stops", len(todo), "of", len(regions), "regions saved since")
    at = np.array([s[1:] for s in stops])
    by, kinds, far, lost = collections.Counter(), {0: collections.Counter(), 1: collections.Counter(), "far": collections.Counter()}, 0, 0
    places = collections.Counter()
    with multiprocessing.Pool(8, start, (root, folder)) as pool:
        for part in pool.imap_unordered(look, todo):
            for x, z, n, m, k in part:
                lost += m
                d = np.hypot(at[:, 0] - x * 16 - 8, at[:, 1] - z * 16 - 8)
                i = int(d.argmin())
                if d[i] > 320:
                    far += n
                    kinds["far"].update(k)
                    places[x >> 4, z >> 4] += n
                else:
                    by[stops[i]] += n
                    kinds[stops[i][0]].update(k)
    for p in (0, 1):
        mine = [by[s] for s in stops if s[0] == p]
        if mine:
            mine.sort(reverse=True)
            print(f"pass {p}: {len(mine)} stops, {sum(mine)} blocks kept, {sum(v > 0 for v in mine)} with any, {sum(v >= 100 for v in mine)} with 100 or more, middle {mine[len(mine) // 2]}, most {mine[:8]}")
            print("  ", kinds[p].most_common(22))
    print("away from all stops", far, "blocks", kinds["far"].most_common(8), "around", [(a * 256, b * 256, n) for (a, b), n in places.most_common(12)])
    print("not kept by a cut", lost)
    for s, n in by.most_common(45):
        print("  stop", *s, n)


if __name__ == "__main__":
    main()