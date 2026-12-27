"""worldcut.py: reads a saved flat world (tools/capture.sh).

Usage:
  worldcut.py WORLD X0 Z0 X1 Z1
      report changed blocks, block entities and entities in a box.
  worldcut.py --cut WORLD MANIFEST.tsv OUTDIR SPAWNS.tsv META.tsv
      cut every manifest row (id group nation variant source cx cz hx hz ground_y)
      into OUTDIR/GROUP/ID.nbt and append spawns/meta rows.

Blocks equal to the flat ground are skipped. Air is kept only where it was dug
out of the ground, or where it is enclosed inside the structure (flood fill
from the box boundary through air).
"""
import collections, gzip, io, json, pathlib, struct, sys, zlib

BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARR, STRING, LIST, COMPOUND, INT_ARR, LONG_ARR = range(1, 13)
FMTS = {BYTE: ">b", SHORT: ">h", INT: ">i", LONG: ">q", FLOAT: ">f", DOUBLE: ">d"}


class Tag:
    __slots__ = ("t", "v")

    def __init__(self, t, v):
        self.t, self.v = t, v


def read_nbt(data):
    if data[:2] == b"\x1f\x8b":
        data = gzip.decompress(data)
    pos = 0

    def take(fmt):
        nonlocal pos
        v = struct.unpack_from(fmt, data, pos)[0]
        pos += struct.calcsize(fmt)
        return v

    def text():
        nonlocal pos
        n = take(">H")
        s = data[pos:pos + n].decode("utf-8", "replace")
        pos += n
        return s

    def payload(t):
        nonlocal pos
        if t in FMTS:
            return Tag(t, take(FMTS[t]))
        if t == STRING:
            return Tag(t, text())
        if t == LIST:
            k = take(">b")
            n = take(">i")
            return Tag(t, [payload(k).v for _ in range(n)]) if k in FMTS or k == STRING else Tag(
                t, [payload(k) for _ in range(n)])
        if t == COMPOUND:
            out = {}
            while True:
                k = take(">b")
                if not k:
                    break
                name = text()
                out[name] = payload(k)
            return Tag(t, out)
        n = take(">i")
        if t == BYTE_ARR:
            v = data[pos:pos + n]
            pos += n
            return Tag(t, v)
        if t == INT_ARR:
            v = list(struct.unpack_from(">%di" % n, data, pos))
            pos += 4 * n
            return Tag(t, v)
        if t == LONG_ARR:
            v = list(struct.unpack_from(">%dq" % n, data, pos))
            pos += 8 * n
            return Tag(t, v)
        raise ValueError("bad tag %s" % t)

    t = take(">b")
    if not t:
        t = take(">b")
    if t:
        text()
    return payload(t)


def write_nbt(tag):
    out = io.BytesIO()

    def text(s):
        b = s.encode("utf-8")
        out.write(struct.pack(">H", len(b)))
        out.write(b)

    def payload(t):
        t = t.t if isinstance(t, Tag) else t
        v = t.v if isinstance(t, Tag) else t
        pass

    def put(tag):
        t, v = tag.t, tag.v
        if t in FMTS:
            out.write(struct.pack(FMTS[t], v))
        elif t == STRING:
            text(v)
        elif t == LIST:
            elem_t, items = v if isinstance(v, tuple) else (0, v)
            if items:
                elem_t = items[0].t if isinstance(items[0], Tag) else elem_t
            out.write(struct.pack(">bi", elem_t, len(items)))
            for it in items:
                if isinstance(it, Tag):
                    put(it)
                else:
                    if elem_t == COMPOUND:
                        # dict -> compound
                        for k, tv in it.items():
                            out.write(struct.pack(">b", tv.t))
                            text(k)
                            put(tv)
                        out.write(b"\x00")
                    elif elem_t in FMTS:
                        out.write(struct.pack(FMTS[elem_t], it))
                    elif elem_t == STRING:
                        text(it)
                    else:
                        raise ValueError("list elem %s" % elem_t)
        elif t == COMPOUND:
            for k, tv in v.items():
                out.write(struct.pack(">b", tv.t))
                text(k)
                put(tv)
            out.write(b"\x00")
        elif t == BYTE_ARR:
            out.write(struct.pack(">i", len(v)))
            out.write(v)
        elif t == INT_ARR:
            out.write(struct.pack(">i", len(v)))
            out.write(struct.pack(">%di" % len(v), *v))
        elif t == LONG_ARR:
            out.write(struct.pack(">i", len(v)))
            out.write(struct.pack(">%dq" % len(v), *v))
        else:
            raise ValueError("bad tag %s" % t)

    out.write(b"\x0a\x00\x00")
    put(tag)
    raw = out.getvalue()
    return gzip.compress(raw, mtime=0)


def plain(tag):
    if isinstance(tag, dict):
        return {k: plain(v) for k, v in tag.items()}
    if isinstance(tag, Tag):
        if tag.t == COMPOUND:
            return {k: plain(v) for k, v in tag.v.items()}
        if tag.t == LIST:
            return [plain(x) if isinstance(x, Tag) else plain(x) for x in tag.v]
        return tag.v
    if isinstance(tag, list):
        return [plain(x) for x in tag]
    return tag


def comp(tag, name, default=None):
    if tag is None:
        return default
    if isinstance(tag, dict):
        return tag.get(name, default)
    if tag.t == COMPOUND:
        return tag.v.get(name, default)
    return default


def val(tag, default=None):
    if tag is None:
        return default
    if isinstance(tag, Tag):
        return tag.v
    return tag


def state_str(entry):
    name = val(comp(entry, "Name"))
    props = comp(entry, "Properties")
    if props:
        ps = {k: val(v) for k, v in props.v.items()}
        return name + "[" + ",".join(f"{k}={ps[k]}" for k in sorted(ps)) + "]"
    return name


def ground(y):
    return ("minecraft:bedrock" if y == -64 else "minecraft:stone" if y < 57 else
            "minecraft:dirt" if y < 60 else "minecraft:grass_block[snowy=false]" if y == 60 else
            "minecraft:air")


def iter_chunks(folder, x0, z0, x1, z1, _cache={}):
    for rx in range(x0 >> 9, (x1 >> 9) + 1):
        for rz in range(z0 >> 9, (z1 >> 9) + 1):
            f = pathlib.Path(folder) / f"r.{rx}.{rz}.mca"
            key = str(f)
            raw = _cache.get(key)
            if raw is None:
                raw = f.read_bytes() if f.exists() else b""
                if raw:
                    _cache[key] = raw
            for i in range(1024 if len(raw) >= 8192 else 0):
                at = int.from_bytes(raw[i * 4:i * 4 + 3], "big") * 4096
                cx, cz = rx * 32 + i % 32, rz * 32 + i // 32
                if at and x0 >> 4 <= cx <= x1 >> 4 and z0 >> 4 <= cz <= z1 >> 4:
                    n = int.from_bytes(raw[at:at + 4], "big")
                    if n <= 1:
                        continue
                    comp_type = raw[at + 4]
                    data = raw[at + 5:at + 4 + n]
                    if comp_type == 2:
                        data = zlib.decompress(data)
                    elif comp_type == 1:
                        data = gzip.decompress(data)
                    elif comp_type == 3:
                        pass
                    else:
                        continue
                    yield cx, cz, read_nbt(data)


def cut(world, x0, z0, x1, z1):
    """Changed blocks {(x,y,z): state}, tiles [(x,y,z,tag)], mobs [plain entity]."""
    blocks, tiles, mobs = {}, [], []
    for cx, cz, root in iter_chunks(world / "region", x0, z0, x1, z1):
        be = comp(root, "block_entities")
        if be is not None:
            for t in be.v:
                x, y, z = val(comp(t, "x")), val(comp(t, "y")), val(comp(t, "z"))
                if x0 <= x <= x1 and z0 <= z <= z1:
                    tiles.append((x, y, z, t))
        secs = comp(root, "sections")
        if secs is None:
            continue
        for s in secs.v:
            bs = comp(s, "block_states")
            if bs is None:
                continue
            pal_t = comp(bs, "palette")
            pal = [state_str(p) for p in pal_t.v]
            base = val(comp(s, "Y")) * 16
            if len(pal) == 1 and (pal[0] == "minecraft:air" and base >= 64 or
                                  all(ground(base + i) == pal[0] for i in range(16))):
                continue
            longs_t = comp(bs, "data")
            longs = longs_t.v if longs_t is not None else None
            bits = max(4, (len(pal) - 1).bit_length())
            per, mask = 64 // bits, (1 << bits) - 1
            for i in range(4096):
                if longs is not None:
                    b = pal[(longs[i // per] >> (i % per * bits)) & mask]
                else:
                    b = pal[0]
                y = base + (i >> 8)
                if b == "minecraft:air" and y >= 61:
                    continue
                x, z = cx * 16 + (i & 15), cz * 16 + (i >> 4 & 15)
                if x0 <= x <= x1 and z0 <= z <= z1 and b != ground(y):
                    blocks[(x, y, z)] = b
    for cx, cz, root in iter_chunks(world / "entities", x0, z0, x1, z1):
        ents = comp(root, "Entities")
        if ents is None:
            continue
        for e in ents.v:
            ep = plain(e)
            p = ep.get("Pos", [0, 0, 0])
            if x0 <= p[0] <= x1 + 1 and z0 <= p[2] <= z1 + 1:
                mobs.append(ep)
    return blocks, tiles, mobs


def state_parts(s):
    if "[" in s:
        name, rest = s.split("[", 1)
        props = rest.rstrip("]")
        out = {}
        if props:
            for kv in props.split(","):
                k, v = kv.split("=", 1)
                out[k] = v
        return name, out
    return s, {}


def write_structure(path, blocks, tiles, x0, y0, z0, x1, y1, z1, ground_y=60):
    """Write blocks dict with coordinates in world; tiles list (x,y,z,tag)."""
    size = [x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1]
    # index solids for enclosure flood fill
    W, H, D = size
    solid = set()

    def inside(x, y, z):
        return 0 <= x < W and 0 <= y < H and 0 <= z < D

    for (x, y, z), s in blocks.items():
        if not inside(x - x0, y - y0, z - z0):
            continue
        nm = s.split("[", 1)[0]
        if nm not in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air"):
            solid.add((x - x0, y - y0, z - z0))

    # Flood fill exterior air from boundary cells
    exterior = set()
    dq = collections.deque()
    for x in range(W):
        for y in range(H):
            for z in (0, D - 1):
                p = (x, y, z)
                if p not in solid and p not in exterior:
                    exterior.add(p); dq.append(p)
    for z in range(D):
        for y in range(H):
            for x in (0, W - 1):
                p = (x, y, z)
                if p not in solid and p not in exterior:
                    exterior.add(p); dq.append(p)
    for x in range(W):
        for z in range(D):
            for y in (0, H - 1):
                p = (x, y, z)
                if p not in solid and p not in exterior:
                    exterior.add(p); dq.append(p)
    while dq:
        x, y, z = dq.popleft()
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (x + dx, y + dy, z + dz)
            if inside(*q) and q not in solid and q not in exterior:
                exterior.add(q); dq.append(q)

    out_blocks = {}
    for (x, y, z), s in blocks.items():
        lx, ly, lz = x - x0, y - y0, z - z0
        if not inside(lx, ly, lz):
            continue
        out_blocks[lx, ly, lz] = s
    # enclosed air inside structure bbox
    for x in range(W):
        for y in range(H):
            for z in range(D):
                p = (x, y, z)
                if p in out_blocks or p in solid:
                    continue
                if p not in exterior:
                    out_blocks[p] = "minecraft:air"

    pal = sorted(set(out_blocks.values()))
    pi = {s: i for i, s in enumerate(pal)}
    pal_tag = Tag(LIST, (COMPOUND, []))
    pl = []
    for s in pal:
        name, props = state_parts(s)
        d = {"Name": Tag(STRING, name)}
        if props:
            d["Properties"] = Tag(COMPOUND, {k: Tag(STRING, v) for k, v in props.items()})
        pl.append(Tag(COMPOUND, d))
    pal_tag = Tag(LIST, (COMPOUND, pl))
    bl = []
    for (lx, ly, lz), s in sorted(out_blocks.items()):
        bl.append(Tag(COMPOUND, {
            "pos": Tag(LIST, (INT, [lx, ly, lz])),
            "state": Tag(INT, pi[s]),
        }))
    # tile entities
    for (tx, ty, tz, t) in tiles:
        if not (x0 <= tx <= x1 and y0 <= ty <= y1 and z0 <= tz <= z1):
            continue
        key = (tx - x0, ty - y0, tz - z0)
        if key not in out_blocks:
            # block entity without a block? keep only if block present
            continue
        d = {k: tv for k, tv in t.v.items()}
        d["x"] = Tag(INT, key[0]); d["y"] = Tag(INT, key[1]); d["z"] = Tag(INT, key[2])
        for drop in ("UUID", "uuid", "ForgeData"):
            d.pop(drop, None)
        for b in bl:
            if b.v["pos"].v == list(key):
                b.v["nbt"] = Tag(COMPOUND, d)
                break
    root = Tag(COMPOUND, {
        "DataVersion": Tag(INT, 3955),
        "size": Tag(LIST, (INT, size)),
        "palette": pal_tag,
        "blocks": Tag(LIST, (COMPOUND, bl)),
        "entities": Tag(LIST, (0, [])),
    })
    pathlib.Path(path).parent.mkdir(parents=True, exist_ok=True)
    pathlib.Path(path).write_bytes(write_nbt(root))
    return size, len(out_blocks), len(pal), len(tiles)


def entity_row(e, ox, oy, oz):
    p = e.get("Pos", [0, 0, 0])
    rot = e.get("Rotation", [0, 0])
    eid = e.get("id", "")
    role = ""
    for k in ("Company", "Nation", "Faction", "Shop", "Team", "Role"):
        v = e.get(k)
        if v:
            role = (role + ":" if role else "") + str(v)
    keep = {}
    for k, v in e.items():
        if k in ("Pos", "Motion", "Rotation", "UUID", "id", "Dimension", "PortalCooldown", "Air", "OnGround",
                 "FallDistance", "Fire", "Invulnerable", "TicksFrozen", "Brain", "Attributes", "ActiveEffects",
                 "Inventory", "Passengers", "Health", "HurtTime", "HurtByTimestamp", "DeathTime", "AbsorptionAmount",
                 "foodLevel", "XpP", "XpTotal", "XpSeed", "Score", "SelectedItemSlot", "ShouldBeSaved", "leashed"):
            continue
        if isinstance(v, (str, int, float, bool)):
            keep[k] = v
        elif isinstance(v, list) and len(v) <= 8 and all(isinstance(x, (str, int, float, bool)) for x in v):
            keep[k] = v
    return [eid, role, round(p[0] - ox, 3), round(p[1] - oy, 3), round(p[2] - oz, 3),
            round(rot[0], 1), json.dumps(keep, separators=(",", ":"), ensure_ascii=True)]


def cut_manifest(world, manifest, outdir, spawns_path, meta_path):
    rows = [line.rstrip("\n").split("\t") for line in open(manifest, encoding="utf-8") if line.strip()]
    head = rows[0]
    spawn_rows = []
    meta_rows = []
    for r in rows[1:]:
        m = dict(zip(head, r))
        sid, group = m["id"], m["group"]
        cx, cz = int(m["cx"]), int(m["cz"])
        hx, hz = int(m["hx"]), int(m["hz"])
        gy = int(m.get("ground_y", 60))
        blocks, tiles, mobs = cut(world, cx - hx, cz - hz, cx + hx, cz + hz)
        if not blocks and not tiles:
            print("EMPTY", group, sid)
            meta_rows.append([group, sid, "EMPTY", "0", "0", "0", "0", "0", "0", "0"])
            continue
        # tight bounds
        xs = [p[0] for p in blocks] or [cx]
        ys = [p[1] for p in blocks] or [gy]
        zs = [p[2] for p in blocks] or [cz]
        x0, x1, y0, y1, z0, z1 = min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)
        out = pathlib.Path(outdir) / group / (sid + ".nbt")
        size, nblocks, npal, ntiles = write_structure(out, blocks, tiles, x0, y0, z0, x1, y1, z1, gy)
        for e in mobs:
            row = entity_row(e, x0, y0, z0)
            spawn_rows.append([sid, row[0], row[1], row[2], row[3], row[4], row[5], row[6]])
        meta_rows.append([group, sid, m.get("nation", ""), m.get("variant", ""), str(size[0]), str(size[1]),
                          str(size[2]), str(gy - y0), str(nblocks), str(npal), str(ntiles), str(len(mobs)),
                          m.get("source", ""), m.get("notes", "")])
        print("CUT", group, sid, size, nblocks, "pal", npal, "tiles", ntiles, "mobs", len(mobs))
    if spawn_rows:
        p = pathlib.Path(spawns_path)
        new = not p.exists()
        with p.open("a", encoding="utf-8", newline="\n") as f:
            if new:
                f.write("structure\tentity\trole_or_company\tx\ty\tz\tyaw\tdata\n")
            for row in spawn_rows:
                f.write("\t".join(str(x).replace("\t", " ").replace("\n", " ") for x in row) + "\n")
    p = pathlib.Path(meta_path)
    new = not p.exists()
    with p.open("a", encoding="utf-8", newline="\n") as f:
        if new:
            f.write("group\tid\tnation\tvariant\tsx\tsy\tsz\tground_y\tblocks\tstates\ttiles\tmobs\tsource\tnotes\n")
        for row in meta_rows:
            f.write("\t".join(str(x).replace("\t", " ").replace("\n", " ") for x in row) + "\n")


if __name__ == "__main__":
    if sys.argv[1] == "--cut":
        cut_manifest(pathlib.Path(sys.argv[2]), sys.argv[3], sys.argv[4], sys.argv[5], sys.argv[6])
    else:
        blocks, tiles, mobs = cut(pathlib.Path(sys.argv[1]), *map(int, sys.argv[2:6]))
        if not blocks:
            sys.exit("nothing built here")
        lo, hi = [[f(p[a] for p in blocks) for a in range(3)] for f in (min, max)]
        kinds = collections.Counter(b.split("[")[0] for b in blocks.values())
        print(f"{len(blocks)} blocks, box {lo} to {hi}, {len(set(blocks.values()))} states, {len(kinds)} kinds")
        print(" ", ", ".join(f"{k.removeprefix('minecraft:')} {n}" for k, n in kinds.most_common(8)))
        print("  block entities", dict(collections.Counter(val(comp(t, "id"), "?") for _, _, _, t in tiles)))
        print("  entities", dict(collections.Counter(e.get("id", "?") for e in mobs)))
