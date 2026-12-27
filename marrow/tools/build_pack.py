"""Packs the builder firms' price list and plans into mod/assets/indcomplex/data/build/plans.bin.

Reads data/building/catalogue.tsv and plans.tsv, which the original writes:  tools/oracle.ps1 build BuildOracle -Get
The file has the format of the captured structures (tools/pack/pack.py, site/pack.blood), so the same reader opens it.
"""
import base64
import os
import struct
import sys
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "pack"))
import pack  # noqa: E402

DATA = os.path.join(HERE, "..", "data", "building")
OUT = os.path.join(HERE, "..", "mod", "assets", "indcomplex", "data", "build", "plans.bin")
NONE = 0xFFFF


def rows(name):
    with open(os.path.join(DATA, name), encoding="utf-8") as f:
        lines = f.read().split("\n")
    head = lines[0].split("\t")
    return [dict(zip(head, line.split("\t"))) for line in lines[1:] if line]


def main():
    entries, palette, plans = [], set(), []
    notes = ["key\tw\td\th\tgate\tmarks\ttw\ttd\tx0\tz0"]
    for r in rows("plans.tsv"):
        w, h, d, y0 = (int(r[k]) for k in ("w", "h", "d", "y0"))
        states = [s.replace("minecraft:chain[", "minecraft:iron_chain[") for s in r["palette"].split("|")]  # renamed since 1.21.1
        raw = zlib.decompress(base64.b64decode(r["cells"]))
        cells = struct.unpack(">%dH" % (len(raw) // 2), raw)
        assert len(cells) == w * h * d, r["id"]
        blocks = [(i, c) for i, c in enumerate(cells) if c != NONE]
        key = "%s/%s/%s/%s" % (r["kind"], r["id"], r["tier"], r["style"])
        palette.update(states)
        plans.append((key, w, h, d, -y0, states, blocks))
        # a hall's footprint is its whole template, empty edge rows included
        wide, deep = max(w, int(r["tw"])), max(d, int(r["td"]))
        notes.append("\t".join(map(str, (key, wide, deep, max(3, y0 + h - 1), r["gate"], r["marks"], r["tw"], r["td"], r["x0"], r["z0"]))))
    states = sorted(palette)
    numbers = {s: i for i, s in enumerate(states)}
    for key, w, h, d, ground, pal, blocks in plans:
        entries.append((0, key, pack.encode_structure(w, h, d, ground, pal, blocks, [], [], numbers)))
    with open(os.path.join(DATA, "catalogue.tsv"), encoding="utf-8") as f:
        entries.append((3, "catalogue", f.read().encode()))
    entries.append((3, "notes", ("\n".join(notes) + "\n").encode()))
    entries.sort(key=lambda e: (e[0], e[1]))

    head = pack.W()
    head.b += b"ICSP1\n"
    head.u32(len(states))
    for s in states:
        head.s(s)
    head.u32(len(entries))
    packed = [(kind, key, zlib.compress(raw, 9), len(raw)) for kind, key, raw in entries]
    at = len(head.b) + sum(1 + 2 + len(key.encode()) + 12 for _, key, _, _ in packed)
    for kind, key, body, size in packed:
        head.u8(kind)
        head.s(key)
        head.u32(at)
        head.u32(len(body))
        head.u32(size)
        at += len(body)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "wb") as f:
        f.write(head.b + b"".join(body for _, _, body, _ in packed))
    print("%d plans, %d block states, %d bytes" % (len(plans), len(states), at))


if __name__ == "__main__":
    main()
