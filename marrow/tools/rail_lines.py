#!/usr/bin/env python3
"""rail_lines.py INDCOMPLEX_RAIL_DAT OUT_FILES: the railway the original built in the nations world, as `ic_rail` saves one.

The first file is nations/data/indcomplex_rail.dat of the server folder of tools/dump/SiteTour.java, the others
mod/assets/indcomplex/data/rail/nations.bin, and data/rail/nations.bin for the tests of ic_rail. The ballast, the stations and the crossings themselves come with the map
(tools/map_cut.py); this says where the rails lie on them. Trains start in their first station.
"""
import gzip
import pathlib
import struct
import sys

SAVE_VERSION = 1  # ic_rail.SAVE_VERSION


class Nbt:
    def __init__(self, data):
        self.b, self.p = data, 3

    def take(self, form):
        out = struct.unpack_from(form, self.b, self.p)
        self.p += struct.calcsize(form)
        return out

    def text(self):
        n, = self.take(">H")
        self.p += n
        return self.b[self.p - n:self.p].decode()

    def value(self, kind):
        if kind == 8:
            return self.text()
        if kind == 9:
            k, n = self.take(">Bi")
            return [self.value(k) for _ in range(n)]
        if kind == 10:
            out = {}
            while (k := self.take(">B")[0]) != 0:
                name = self.text()
                out[name] = self.value(k)
            return out
        if kind == 7:
            n, = self.take(">i")
            self.p += n
            return self.b[self.p - n:self.p]
        if kind in (11, 12):
            n, = self.take(">i")
            return list(self.take(f">{n}{'i' if kind == 11 else 'q'}"))
        return self.take({1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}[kind])[0]


def count(n):
    """A number that is never below 0, as bind.Pack writes one: seven bits to a byte, the lowest first."""
    out = bytearray()
    while n > 127:
        out.append(n & 127 | 128)
        n >>= 7
    return bytes(out) + bytes([n])


def signed(*numbers):
    return b"".join(count(n * 2 if n >= 0 else -n * 2 - 1) for n in numbers)


def text(s):
    raw = s.encode()
    return count(len(raw)) + raw


def station(s):
    return count(s["id"]) + text(s["name"]) + text(s["nation"]) + signed(*s["p"], s["side"])


def line(l, stations):
    """The fields of ic_rail.Line in their order, and of all that is in it."""
    raw = l["track"]
    n = len(raw) // 13
    a, b = stations[l["stA"]], stations[l["stB"]]
    out = count(l["id"]) + text(l["name"]) + count(n) + struct.pack("<??", False, False)
    for i in range(n):
        out += struct.pack("<fffB", *struct.unpack_from(">fffb", raw, i * 13))
    out += struct.pack("<d", l["vmax"]) + count(l["stA"]) + count(l["stB"]) + struct.pack("<dd", a["s"], b["s"])
    out += count(len(l["cross"])) + b"".join(count(at) + signed(x, y, z) for at, x, y, z in l["cross"])
    out += signed(*l["tt"])  # as ic_rail.Timetable: run, cycle, trips, first, freight
    cars = bytes([0, 1, 2, 2, 3, 4, 2, 6])  # ic_rail.CONSIST
    out += count(len(cars)) + cars
    # as ic_rail.Engine and ic_rail.Train begin
    out += signed(1) + struct.pack("<B3d??d", 0, a["s"], 0.0, 1.0e7, False, False, 160.0) + count(0)
    out += signed(-1) + struct.pack("<?dd", False, 0.0, 0.0) + signed(-1) + count(0) + struct.pack("<?d", False, 0.0)
    return out + struct.pack("<?", False) + count(n)  # nobody's, and all of it is laid


def net(stations, lines, next_id):
    """The fields of ic_rail.Net: no reminders, no names of locomotives, no day."""
    out = struct.pack("<H", SAVE_VERSION) + count(len(stations)) + b"".join(map(station, stations.values()))
    return out + count(len(lines)) + b"".join(line(l, stations) for l in lines) + count(0) + count(0) + count(next_id) + b"\0"


def main():
    tag = Nbt(gzip.open(sys.argv[1]).read())
    data = tag.value(10)["data"]
    lines = [l for l in data["lines"] if l["built"]]
    used = {s for l in lines for s in (l["stA"], l["stB"])}
    stations = {s["id"]: s for s in data["stations"] if s["id"] in used}
    out = net(stations, lines, 1 + max([*stations, *(l["id"] for l in lines), *(t["id"] for t in data["trains"])]))
    for to in map(pathlib.Path, sys.argv[2:]):
        to.parent.mkdir(parents=True, exist_ok=True)
        to.write_bytes(out)
    print(len(stations), "stations,", ", ".join(f"{l['name']}: {len(l['track']) // 13} m, {len(l['cross'])} crossings, table {l['tt']}" for l in lines), len(out), "bytes")


if __name__ == "__main__":
    main()
