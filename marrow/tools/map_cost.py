#!/usr/bin/env python3
"""map_cost.py MAP_DIR TOUR_DIR: what each kind of place costs in a cut of tools/map_cut.py, in packed bytes.

tour/whose.txt has KIND X Z for each chunk a builder of the original works on, tour/scatter.txt the works strewn by the
seed. A chunk counts for the first kind that has it. Its share of a packed group is its share of the group unpacked.
"""
import collections
import pathlib
import struct
import sys
import zlib


def var(b, at):
    n = shift = 0
    while True:
        n |= (b[at] & 127) << shift
        shift += 7
        at += 1
        if b[at - 1] < 128:
            return n, at


def shares(raw):
    """(chunk, bytes) of one group."""
    n, at = var(raw, 0)
    for _ in range(n):
        _, at = var(raw, at)
    mask = raw[at] | raw[at + 1] << 8
    at += 2
    for i in range(16):
        if mask >> i & 1:
            n, at = var(raw, at)
            yield i, n
            at += n


def main():
    folder, tour = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]) / "tour"
    kinds = {}
    if (tour / "whose.txt").exists():
        for l in open(tour / "whose.txt"):
            k, x, z = l.rstrip("\n").split("\t")
            kinds.setdefault((int(x), int(z)), k)
    for l in open(tour / "scatter.txt"):
        f = l.split()
        x0, z0, x1, z1 = (int(v) >> 4 for v in f[3:7])
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                kinds.setdefault((x, z), "strewn " + f[1].split(":")[1])
    size, chunks, files = collections.Counter(), collections.Counter(), 0
    for p in folder.glob("*.bin"):
        sx, sz = map(int, p.stem.split("_"))
        b = p.read_bytes()
        files += len(b)
        n = struct.unpack_from("<H", b)[0]
        start = 2 + 6 * n
        for i in range(n):
            slot, end = struct.unpack_from("<HI", b, 2 + 6 * i)
            part = list(shares(zlib.decompress(b[start:end])))
            whole = sum(m for _, m in part)
            for c, m in part:
                at = sx * 128 + (slot & 31) * 4 + (c & 3), sz * 128 + (slot >> 5) * 4 + (c >> 2)
                k = kinds.get(at, "other: old roads, outposts")
                size[k] += m * (end - start) / whole
                chunks[k] += 1
            start = end
    print(f"{files} bytes, {files / 2**20:.2f} MiB")
    for k, v in size.most_common():
        print(f"{k}\t{v / 1024:.0f} KiB\t{chunks[k]} chunks\t{v / chunks[k]:.0f} bytes a chunk")


if __name__ == "__main__":
    main()
