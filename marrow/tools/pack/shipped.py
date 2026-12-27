#!/usr/bin/env python3
"""shipped.py: the captured buildings that go out with the mod, taken from site/pack.bin.

The game puts up only the houses of data/law/hideouts.tsv by itself (mod/hideouts.blood, house_name); everything else of the pack stands
on the map already and is there for the tests. Same form as the pack; block names nobody of these uses are left empty, so numbers stay.
Run it after pack.py or a change of that table.
"""
import csv
import pathlib
import struct
import zlib

IC = pathlib.Path(__file__).resolve().parents[2]
OUT = IC / "mod/assets/indcomplex/data/site/pack.bin"


class Reader:
    def __init__(self, data):
        self.d, self.i = data, 0

    def u(self, n):
        self.i += n
        return int.from_bytes(self.d[self.i - n:self.i], "big")

    def s(self):
        n = self.u(2)
        self.i += n
        return self.d[self.i - n:self.i].decode()


def text(s):
    return struct.pack(">H", len(s.encode())) + s.encode()


def main():
    data = (IC / "site/pack.bin").read_bytes()
    r = Reader(data)
    r.i = 6
    names = [r.s() for _ in range(r.u(4))]
    entries = {}
    for _ in range(r.u(4)):
        kind, name = r.u(1), r.s()
        entries[name] = kind, r.u(4), r.u(4), r.u(4)
    with open(IC / "data/law/hideouts.tsv", encoding="utf8", newline="") as f:
        rows = list(csv.reader(f, delimiter="\t"))[1:]
    want = ["insurgent_camp" if t == "0" and g not in entries else g if t == "0" or g.startswith("lab_") else f"stash_{g}_t{t}" for g, t, *_ in rows]
    used, out = set(), {}
    while want:
        name = want.pop()
        if name in out:
            continue
        kind, off, packed, size = entries[name]
        out[name] = kind, data[off:off + packed], size
        e = Reader(zlib.decompress(out[name][1]))
        if e.u(1) == 1:  # told by what is different from another
            want.append(e.s())
        e.i += 10
        used |= {e.u(2) for _ in range(e.u(2))}
    head = data[:6] + struct.pack(">I", len(names)) + b"".join(text(n if i in used else "") for i, n in enumerate(names)) + struct.pack(">I", len(out))
    at = len(head) + sum(1 + len(text(n)) + 12 for n in out)
    index, body = b"", b""
    for name, (kind, packed, size) in sorted(out.items()):
        index += bytes([kind]) + text(name) + struct.pack(">III", at + len(body), len(packed), size)
        body += packed
    OUT.write_bytes(head + index + body)
    print(len(out), "buildings,", OUT.stat().st_size, "bytes of", len(data), "-", *sorted(out))


if __name__ == "__main__":
    main()
