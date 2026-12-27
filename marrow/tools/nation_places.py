"""nation_places.py SITE_DIR > data/realm/nation_places.tsv: the finished places of the nations map that ordinary worlds copy.
`front` is the side its harbour looks to (0 south, 1 west, 2 north, 3 east), or the door of a station, a casino or a pawn shop, empty without either; `streets`
the sides where a street ends, all but the front for a place no road of the map leads to. `land` is what it covers, corner to corner: the place
itself first, then the banks and the casino beside it. Police stations, air bases, outposts beside towns and what else stands further off are places of
their own. Where the packed map has nothing standing, the same kind of place of the nation that settles in the nearest direction stands in. Run again after a new cut of the map, then tools/assets/gen_realm_tables.py."""
import pathlib, struct, sys, zlib

import map_find

folder = pathlib.Path(sys.argv[1])
data = (folder / "natmap.bin").read_bytes()
size = struct.unpack(">I", data[:4])[0]
rows = [line.split("\t") for line in zlib.decompress(data[4:4 + size]).decode().splitlines()]
places = [r for r in rows if r[0] == "site" and r[3] in ("capital", "estate", "town", "outpost")]
root = pathlib.Path(__file__).parents[1]
table = lambda path: [line.split("\t") for line in path.read_text().splitlines()[1:]]
bearing = {r[0]: float(r[1]) for r in table(root / "data/realm/nation_spots.tsv")}
kind = lambda r: r[4] if r[3] == "town" else r[3]


def drawn(cx, cz):
    """Whether the packed map has anything in a chunk."""
    path = folder / "map" / f"{cx >> 7}_{cz >> 7}.bin"
    if not path.exists():
        return False
    square = path.read_bytes()
    n, wanted = struct.unpack_from("<H", square)[0], (cx & 127) >> 2 | (cz & 127) >> 2 << 5
    start = 2 + 6 * n
    for k in range(n):
        slot, end = struct.unpack_from("<HI", square, 2 + 6 * k)
        if slot == wanted:
            r = map_find.Reader(zlib.decompress(square[start:end]))
            for _ in range(r.var()):
                r.var()
            return struct.unpack_from("<H", r.b, r.p)[0] >> ((cx & 3) | (cz & 3) << 2) & 1 == 1
        start = end
    return False


def stands(r):
    x, z, half = int(r[6]), int(r[7]), int(r[11]) // 2
    inside = lambda at: range((at - half + 15) >> 4, (at + half) >> 4)
    return any(drawn(cx, cz) for cx in inside(x) for cz in inside(z))


sides = {(0, 1): 0, (-1, 0): 1, (0, -1): 2, (1, 0): 3}
opened = {}
for r in rows:
    if r[0] != "line" or r[3] == "rail":
        continue
    points = [tuple(map(int, p.split(","))) for p in r[14].split(";")]
    for site, end in ((r[4], points[0]), (r[5], points[-1])):
        opened.setdefault(site, []).append(end)
standing = [r for r in places if stands(r)]


def ground(r):
    x, z, half = int(r[6]), int(r[7]), {"capital": 104, "outpost": 26}.get(r[3], 52)
    return x - half, z - half, x + half - 1, z + half - 1


def apart(a, b):
    """The blocks between two rectangles, along x and along z."""
    return max(a[0] - b[2], b[0] - a[2], 0), max(a[1] - b[3], b[1] - a[3], 0)


def towards(a, b):
    """The side of a that looks to b."""
    dx, dz = b[0] + b[2] - a[0] - a[2], b[1] + b[3] - a[1] - a[3]
    return sides[((dx > 0) - (dx < 0), 0) if abs(dx) > abs(dz) else (0, (dz > 0) - (dz < 0))]


# what stands beside a place on the map
NEAR, EDGE = 30, 2
land = {r[1]: [ground(r)] for r in standing}
alone = []
for what, nation, name, x0, y, z0, x1, _, z1 in table(folder / "heist_sites.tsv"):
    lot = int(x0) - EDGE, int(z0) - EDGE, int(x1) + EDGE, int(z1) + EDGE
    own = min((r for r in standing if r[2] == nation and r[3] in ("capital", "town")), key=lambda r: max(apart(ground(r), lot)))
    at = ground(own)
    dx, dz = apart(at, lot)
    if max(dx, dz) <= NEAR:
        # with the ground between them
        a, b, c, d = lot
        if dx > dz:
            a, c = (at[2] + 1, c) if a > at[2] else (a, at[0] - 1)
        elif dz > 0:
            b, d = (at[3] + 1, d) if b > at[3] else (b, at[1] - 1)
        land[own[1]].append((a, b, c, d))
    elif what == "casino":
        alone.append((f"{nation}_casino", nation, what, lot, int(y) + 1, towards(lot, ground(next(r for r in standing if r[2] == nation and r[3] == "capital")))))
points = table(root / "data/world/stations.tsv")
for front, desk in zip([p for p in points if p[2] == "front"], [p for p in points if p[2] == "desk"]):
    if not front[1]:
        continue
    x, y, z = map(int, front[3:6])
    side = towards((int(desk[3]), int(desk[5])) * 2, (x, z) * 2)
    # its lot from the front door: 11 blocks to one side, 43 to the other, 5 to the street and 24 back
    ends = [{2: (a, b), 3: (-b, a), 0: (-a, -b), 1: (b, -a)}[side] for a, b in ((-11, -5), (43, 24))]
    xs, zs = sorted(x + e[0] for e in ends), sorted(z + e[1] for e in ends)
    alone.append((f"{front[1]}_station", front[1], "station", (xs[0], zs[0], xs[1], zs[1]), y, side))

# the air base of each nation, and the outposts that stand beside its towns: tier 2 or 3, a checkpoint of tier 1 beside a farming town
camps = [(i, r) for i, r in enumerate(table(root / "data/realm/army_camps.tsv"))]
bars = {}
for r in table(root / "data/realm/army_spots.tsv"):
    if r[1] == "shut":
        bars.setdefault(int(r[0]), (int(r[3]), int(r[5])))
for nation in bearing:
    for name, what, tier in ("base", "base", 5), ("post_2", "post", 2), ("post_3", "post", 3), ("checkpoint", "checkpoint", 1):
        off = lambda c: (abs(int(c[1][11]) - tier), not drawn(int(c[1][2]) >> 4, int(c[1][4]) >> 4))
        i, c = min((c for c in camps if c[1][0] == nation and (c[1][1] == "base") == (what == "base")), key=off)
        x, y, z, wide, deep = (int(c[k]) for k in (2, 3, 4, 12, 13))
        # as military.Mil turns an outpost; its gate looks south before that
        side = towards((x, z) * 2, bars[i] * 2) if what == "base" else (x * 7 + z * 13) % 4
        x0, z0 = x - wide // 2, z - deep // 2
        alone.append((f"{nation}_{name}", nation, what, (x0, z0, x0 + wide - 1, z0 + deep - 1), y + 1, side))

# the Black Ledger's fronts and hideouts, from their pads (townlife.Ledger.frontBox, placeHideout); the spawn town's front comes with the town
turned = lambda x, z, turn: [(x, z), (-z, x), (-x, -z), (z, -x)][turn]
for name, what, nation, x, y, z in table(root / "data/law/ledger_places.tsv"):
    x, y, z = int(x), int(y), int(z)
    if not drawn(x >> 4, z >> 4):
        print(f"{name} does not stand on the map", file=sys.stderr)
        continue
    if what == "hideout":
        alone.append((f"ledger_hideout_{name.split()[-1]}", nation, what, (x - 15, z - 15, x + 17, z + 17), y + 1, ""))
    elif nation:
        cx, cz = (int(next(r for r in standing if r[2] == nation and r[3] == "capital")[k]) for k in (6, 7))
        for turn in range(4):
            # the pad is 11 blocks along the front and 15 behind it, which is what looks to the capital
            corner = tuple(a - b for a, b in zip((x, z), turned(11, 15, turn)))
            dx, dz = corner[0] - cx, corner[1] - cz
            if turn == ((0 if dz > 0 else 2) if abs(dz) >= abs(dx) else 1 if dx < 0 else 3):
                (a, b), (c, d) = (tuple(p + q for p, q in zip(corner, turned(u, v, turn))) for u, v in ((-2, -4), (18, 23)))
                alone.append((f"{nation}_front", nation, what, (min(a, c), min(b, d), max(a, c), max(b, d)), y + 1, (turn + 2) % 4))
                break

print("site\tnation\tkind\tx\ty\tz\tfront\tstreets\tland")
for r in places:
    of = r if r in standing else min((o for o in standing if kind(o) == kind(r)), key=lambda o: abs((bearing[o[2]] - bearing[r[2]] + 180) % 360 - 180))
    if of is not r:
        print(f"{r[1]} does not stand on the map: {of[1]} stands in", file=sys.stderr)
    x, z = int(of[6]), int(of[7])
    found = {towards((x, z) * 2, p * 2) for p in opened.get(of[1], [])}
    harbour = of[10] if of[14] else ""
    streets = sorted(found) or [s for s in range(4) if str(s) != harbour]
    for lot in land[of[1]][1:]:
        a, b, c, d = lot
        blocked = {0: a <= x + 6 and c >= x - 6 and d > z, 2: a <= x + 6 and c >= x - 6 and b < z, 1: b <= z + 6 and d >= z - 6 and a < x, 3: b <= z + 6 and d >= z - 6 and c > x}
        if any(blocked[s] for s in streets):
            print(f"{of[1]}: {lot} stands before a street", file=sys.stderr)
    print("\t".join([r[1], r[2], kind(r), of[6], of[8], of[7], harbour, "|".join(map(str, streets)), "|".join(",".join(map(str, a)) for a in land[of[1]])]))
for name, nation, what, (a, b, c, d), y, side in alone:
    print("\t".join(map(str, [name, nation, what, (a + c + 1) // 2, y, (b + d + 1) // 2, side, 0 if side == "" else side, f"{a},{b},{c},{d}"])))
