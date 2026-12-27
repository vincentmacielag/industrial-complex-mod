#!/usr/bin/env python3
"""Pack captured structures, templates, plans and arch indexes into ic/site/pack.bin.

One compact file: shared block-state palette, delta-coded block lists,
zlib per entry, index at the front. Run from the repo root:
    python ic/tools/pack/pack.py
Use --report to measure sizes/load counts without writing.
"""
import gzip, json, os, struct, sys, zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
IC = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
STRUCT = os.path.join(IC, "data", "structures")
UP = os.path.join(ROOT, "ref", "ic-src", "src", "main", "resources", "data", "indcomplex")
OUT = os.path.join(IC, "site", "pack.bin")

class Nbt:
    def __init__(self, data):
        self.d, self.i = data, 0
    def u(self, n, signed=False):
        v = int.from_bytes(self.d[self.i:self.i+n], "big", signed=signed); self.i += n; return v
    def s(self):
        n = self.u(2); v = self.d[self.i:self.i+n].decode("utf-8"); self.i += n; return v
    def payload(self, t):
        if t == 1: return self.u(1, True)
        if t == 2: return self.u(2, True)
        if t == 3: return self.u(4, True)
        if t == 4: return self.u(8, True)
        if t == 5: return struct.unpack(">f", self.d[self.i:self.i+4])[0] if not self.adv(4) else 0
        if t == 6:
            v = struct.unpack(">d", self.d[self.i:self.i+8])[0]; self.i += 8; return v
        if t == 7:
            n = self.u(4); v = list(self.d[self.i:self.i+n]); self.i += n; return v
        if t == 8: return self.s()
        if t == 9:
            et = self.u(1); n = self.u(4); return [self.payload(et) for _ in range(n)]
        if t == 10:
            out = {}
            while True:
                tt = self.u(1)
                if tt == 0: return out
                k = self.s(); out[k] = self.payload(tt)
        if t == 11:
            n = self.u(4); v = [self.u(4, True) for _ in range(n)]; return v
        if t == 12:
            n = self.u(4); v = [self.u(8, True) for _ in range(n)]; return v
        raise ValueError("tag %d" % t)
    def adv(self, n):
        self.i += n; return False
    def root(self):
        t = self.u(1)
        if t == 0: return {}
        self.s(); return self.payload(t)

def nbt_file(path):
    with gzip.open(path, "rb") as f: return Nbt(f.read()).root()

def state_str(p):
    name = p.get("Name", "minecraft:air")
    props = p.get("Properties") or {}
    if not props: return name
    return name + "[" + ",".join("%s=%s" % (k, props[k]) for k in sorted(props)) + "]"

def read_structure(root):
    w, h, d = root["size"]
    pal = [state_str(p) for p in root["palette"]]
    blocks, bes = [], []
    for b in root.get("blocks", []):
        x, y, z = b["pos"]; idx = b["state"]
        blocks.append((((y * d) + z) * w + x, idx))
        if b.get("nbt"):
            bes.append(((((y * d) + z) * w + x), json.dumps(b["nbt"], sort_keys=True, separators=(",", ":"))))
    blocks.sort(); bes.sort()
    return w, h, d, pal, blocks, bes

def read_spawns():
    out = {}
    path = os.path.join(STRUCT, "spawns.tsv")
    with open(path, encoding="utf-8") as f:
        next(f, None)
        for line in f:
            p = line.rstrip("\n").split("\t", 7)
            if len(p) < 7: continue
            sid, ent, role = p[0], p[1], p[2]
            try: x, y, z, yaw = float(p[3]), float(p[4]), float(p[5]), float(p[6])
            except ValueError: continue
            data = p[7] if len(p) > 7 else ""
            out.setdefault(sid, []).append((x, y, z, yaw, ent, role, data))
    return out

class W:
    def __init__(self): self.b = bytearray()
    def u8(self, v): self.b += struct.pack(">B", v & 255)
    def u16(self, v): self.b += struct.pack(">H", v & 65535)
    def i16(self, v): self.b += struct.pack(">h", max(-32768, min(32767, int(v))))
    def u32(self, v): self.b += struct.pack(">I", v & 0xffffffff)
    def i32(self, v): self.b += struct.pack(">i", max(-2147483648, min(2147483647, int(v))))
    def i64(self, v): self.b += struct.pack(">q", int(v))
    def f32(self, v): self.b += struct.pack(">f", float(v))
    def f64(self, v): self.b += struct.pack(">d", float(v))
    def s(self, v):
        q = str(v).encode("utf-8"); self.u16(len(q)); self.b += q
    def var(self, v):
        if v < 0: raise ValueError("negative varint %d" % v)
        while v >= 128: self.b.append((v & 127) | 128); v >>= 7
        self.b.append(v)

def encode_structure(w, h, d, ground_y, pal, blocks, bes, spawns, global_pal):
    o = W()
    o.u8(0)
    o.i16(w); o.i16(h); o.i16(d); o.i32(ground_y)
    o.u16(len(pal))
    for s in pal: o.u16(global_pal[s])
    o.u32(len(blocks)); prev = 0
    for pos, idx in blocks:
        o.var(pos - prev); prev = pos; o.u16(idx)
    o.u16(len(bes)); prev = 0
    for pos, text in bes:
        o.var(pos - prev); prev = pos; o.s(text)
    o.u16(len(spawns))
    for x, y, z, yaw, ent, role, data in spawns:
        o.f32(x); o.f32(y); o.f32(z); o.f32(yaw); o.s(ent); o.s(role); o.s(data)
    return bytes(o.b)

def encode_structure_delta(base_id, base, final, global_pal):
    bw, bh, bd, bgy, bpal, bblocks, bbes, bspawns = base
    w, h, d, ground_y, pal, blocks, bes, spawns = final
    o = W()
    o.u8(1); o.s(base_id)
    o.i16(w); o.i16(h); o.i16(d); o.i32(ground_y)
    o.u16(len(pal))
    for s in pal: o.u16(global_pal[s])
    bmap = {p: bpal[i] for p, i in bblocks}
    fmap = {p: pal[i] for p, i in blocks}
    fidx = {s: i for i, s in enumerate(pal)}
    changes = []
    for p in sorted(set(bmap) | set(fmap)):
        fs = fmap.get(p); bs = bmap.get(p)
        if fs != bs:
            changes.append((p, fidx[fs] if fs is not None else 0xffff))
    o.u32(len(changes)); prev = 0
    for p, idx in changes:
        o.var(p - prev); prev = p; o.u16(idx)
    o.u16(len(bes)); prev = 0
    for pos, text in bes:
        o.var(pos - prev); prev = pos; o.s(text)
    o.u16(len(spawns))
    for x, y, z, yaw, ent, role, data in spawns:
        o.f32(x); o.f32(y); o.f32(z); o.f32(yaw); o.s(ent); o.s(role); o.s(data)
    return bytes(o.b)

def delta_group(row):
    sid = row["id"]; g = row["group"]; nat = row.get("nation", "")
    if g == "padlots":
        kind = "shop" if "_shop_" in sid else "warehouse"
        return ("padlots", nat, kind)
    if g == "plans" or sid.startswith("town_plan_") or sid.startswith("colony_") or sid.startswith("hamlet_"):
        if sid.startswith("town_plan_") or "_town_" in sid: kind = "town"
        elif sid.startswith("colony_") or "_colony_" in sid: kind = "colony"
        elif sid.startswith("hamlet_") or "_hamlet_" in sid: kind = "hamlet"
        else: kind = "capital"
        return ("plan", nat, kind)
    if g == "factions" and "faction_outpost" in sid:
        return ("faction_outpost",)
    return None

def joinv(v): return "|".join(str(x) for x in v) if isinstance(v, list) else str(v or "")

def encode_plan(d, nation, kind, variant):
    o = W()
    o.s(nation); o.s(kind); o.s(variant)
    o.s(d.get("name", nation + " " + kind + " " + variant))
    o.i16(d.get("w", 0)); o.i16(d.get("d", 0))
    g = d.get("ground") or {}
    gp = g.get("pal", []); gr = g.get("rows", [])
    o.u16(len(gp))
    for s in gp: o.s(s)
    o.u16(len(gr))
    for s in gr: o.s(s)
    b = d.get("blocks") or {}
    bp = b.get("pal", [])
    o.u16(len(bp))
    for s in bp: o.s(s)
    # cells and fills: flatten one nesting level
    cells = []
    for e in b.get("cells", []):
        if isinstance(e, list): cells.extend(e)
        else: cells.append(e)
    fills = []
    for e in b.get("fills", []):
        if isinstance(e, list): fills.extend(e)
        else: fills.append(e)
    o.u32(len(cells))
    for x in cells: o.i16(x)
    o.u32(len(fills))
    for x in fills: o.i16(x)
    bl = d.get("buildings", [])
    o.u16(len(bl))
    for x in bl:
        o.s(x.get("use", "home")); o.s(x.get("name", "")); o.s(x.get("front", "south"))
        o.i16(x.get("x", 0)); o.i16(x.get("z", 0)); o.i16(x.get("y", 0))
        o.i64(int(x.get("seed", 0))); o.s(x.get("func", "")); o.s(x.get("shop", ""))
        o.u8(1 if x.get("sale") else 0)
        sw = x.get("swap") or {}
        o.u16(len(sw))
        for k, v in sw.items(): o.s(k); o.s(v)
    def arr(name, n): 
        a = d.get(name) or []; o.u16(len(a))
    arr("props", 4)
    for x in d.get("props") or []:
        o.s(x.get("kind", "")); o.s(x.get("front", "south")); o.i16(x.get("x", 0)); o.i16(x.get("z", 0))
    arr("lamps", 4)
    for x in d.get("lamps") or []:
        o.i16(x.get("x", 0)); o.i16(x.get("y", 1)); o.i16(x.get("z", 0)); o.s(x.get("facing", "south"))
    arr("lots", 5)
    for x in d.get("lots") or []:
        o.s(x.get("kind", "")); o.s(x.get("front", "south")); o.i16(x.get("x", 0)); o.i16(x.get("z", 0))
        o.i16(x.get("w", 11)); o.i16(x.get("d", 11))
    arr("cars", 3)
    for x in d.get("cars") or []:
        o.s(x.get("kind", "any")); o.i16(x.get("x", 0)); o.i16(x.get("z", 0)); o.f32(x.get("yaw", 0.0))
    arr("people", 4)
    for x in d.get("people") or []:
        o.s(x.get("kind", "civilian")); o.i16(x.get("x", 0)); o.i16(x.get("y", 1)); o.i16(x.get("z", 0))
    arr("gates", 3)
    for x in d.get("gates") or []:
        o.s(x.get("side", "south")); o.i16(x.get("at", 0)); o.i16(x.get("w", 7))
    arr("marks", 4)
    for x in d.get("marks") or []:
        o.s(x.get("kind", "")); o.i16(x.get("x", 0)); o.i16(x.get("z", 0)); o.i16(x.get("r", 0))
    return bytes(o.b)

def encode_index(nation, arr):
    o = W(); o.u16(len(arr))
    for t in arr:
        o.s(t.get("name", "")); o.s(t.get("use", "home"))
        file = t.get("file", "%s/%s/%s.nbt" % (nation, t.get("use", "home"), t.get("name", "")))
        o.s(file)
        o.i16(t.get("w", t.get("width", 0))); o.i16(t.get("d", t.get("depth", 0)))
        ori = t.get("origin", [0, 0, 0])
        for k in range(3): o.i16(ori[k] if k < len(ori) else 0)
        o.i16(t.get("floors", 1)); o.i16(t.get("height", 0)); o.u8(1 if t.get("corner") else 0)
        o.f64(t.get("weight", 1.0)); o.s(t.get("sample", ""))
        ls = t.get("labels", []); o.u16(len(ls))
        for l in ls:
            o.f64(l.get("x", 0)); o.f64(l.get("y", 0)); o.f64(l.get("z", 0))
            o.s(l.get("facing", "south")); o.f32(l.get("scale", 1.0)); o.s(l.get("text", "")); o.s(l.get("color", "#ffffff"))
        ms = t.get("marks", []); o.u16(len(ms))
        for m in ms:
            o.s(m.get("kind", "")); o.i16(m.get("x", 0)); o.i16(m.get("y", 0)); o.i16(m.get("z", 0))
            o.s(m.get("facing", "south")); o.f64(m.get("radius", 0.0))
    return bytes(o.b)

def plan_key(row):
    sid = row["id"]
    if sid.startswith("plan_"):
        rest = sid[5:]
        nat, kind, var = rest.rsplit("_", 2)
        return nat, kind, var
    if sid.startswith("town_plan_"):
        return row.get("nation", ""), "town", row.get("variant", "")
    if sid.startswith("capital_"):
        return row.get("nation", ""), "capital", row.get("variant", "a")
    if sid.startswith("colony_"):
        return row.get("nation", ""), "colony", row.get("variant", "")
    if sid.startswith("hamlet_"):
        return row.get("nation", ""), "hamlet", row.get("variant", "")
    return None

def plan_rows_text(key, cap_id, plan_d, w, d, pal, blocks):
    nat, kind, var = key
    out = ["kind\tx\ty\tz\ta\tb\tc\td"]
    for g in plan_d.get("gates") or []:
        side = g.get("side", "south"); at = int(g.get("at", 0)); gw = int(g.get("w", 7))
        gx = 0 if side == "west" else (int(plan_d.get("w", 0)) - 1 if side == "east" else at)
        gz = 0 if side == "north" else (int(plan_d.get("d", 0)) - 1 if side == "south" else at)
        out.append(f"gate\t{gx}\t0\t{gz}\t{side}\t{gw}\t\t")
    for l in plan_d.get("lots") or []:
        out.append(f"lot\t{l.get('x',0)}\t0\t{l.get('z',0)}\t{l.get('w',11)}\t{l.get('d',11)}\t{l.get('kind','')}\t{l.get('front','south')}")
    for l in plan_d.get("lamps") or []:
        out.append(f"lamp\t{l.get('x',0)}\t{l.get('y',1)}\t{l.get('z',0)}\t{l.get('facing','south')}\t\t\t")
    for pos, idx in blocks:
        x = pos % w; z = (pos // w) % d; y = pos // (w * d)
        st = pal[idx]
        name = st.split("[", 1)[0]
        props = st.split("[", 1)[1].rstrip("]") if "[" in st else ""
        p = dict(kv.split("=", 1) for kv in props.split(",") if "=" in kv)
        if name.endswith("_door") and p.get("half", "lower") == "lower":
            out.append(f"door\t{x}\t{y}\t{z}\t{p.get('facing','south')}\t{p.get('hinge','left')}\t\t")
        if name in ("indcomplex:lit_window", "indcomplex:lit_window_pane"):
            out.append(f"lit\t{x}\t{y}\t{z}\t{name.split(':')[1]}\t{p.get('lit','false')}\t\t")
        if name.startswith("indcomplex:light_") or (name == "indcomplex:street_light" and p.get("part") == "base"):
            out.append(f"lampblock\t{x}\t{y}\t{z}\t{name.split(':')[1]}\t{p.get('facing','')}\t{p.get('part','')}\t")
    return "\n".join(out) + "\n"

def main():
    report = "--report" in sys.argv
    entries = []  # (kind, id, raw)
    spawns = read_spawns()
    # plan json cache
    pdir = os.path.join(UP, "plans")
    plan_json = {}
    for nation in sorted(os.listdir(pdir)):
        nd = os.path.join(pdir, nation)
        if not os.path.isdir(nd): continue
        for f in sorted(os.listdir(nd)):
            if not f.endswith(".json"): continue
            stem = f[:-5]; kind, variant = stem.rsplit("_", 1)
            try: plan_json[(nation, kind, variant)] = json.load(open(os.path.join(nd, f), encoding="utf-8"))
            except Exception as e: print("bad plan", nation, f, e)
    # captured structures
    lines = open(os.path.join(STRUCT, "index.tsv"), encoding="utf-8").read().splitlines()
    hdr = lines[0].split("\t")
    captured = []
    for line in lines[1:]:
        p = line.split("\t")
        if len(p) < 10: continue
        row = dict(zip(hdr, p))
        path = os.path.join(STRUCT, row["file"])
        root = nbt_file(path)
        w, h, d, pal, blocks, bes = read_structure(root)
        captured.append((row, w, h, d, pal, blocks, bes))
    # templates
    tpls = []
    arch_dir = os.path.join(UP, "structure")
    for sub in ("arch", "fort"):
        base = os.path.join(arch_dir, sub)
        for dp, dn, fn in os.walk(base):
            if "arch_old030" in dp.replace("\\", "/"): continue
            for f in fn:
                if not f.endswith(".nbt"): continue
                path = os.path.join(dp, f)
                rel = os.path.relpath(path, arch_dir).replace("\\", "/")[:-4]
                root = nbt_file(path)
                w, h, d, pal, blocks, bes = read_structure(root)
                tpls.append(("tpl:" + rel, w, h, d, pal, blocks, bes))
    # global palette
    global_set = set()
    for _, _, _, _, pal, blocks, bes in captured:
        global_set.update(pal)
    for _, _, _, _, pal, blocks, bes in tpls:
        global_set.update(pal)
    gp = sorted(global_set)
    global_pal = {s: i for i, s in enumerate(gp)}
    bases = {}
    for row, w, h, d, pal, blocks, bes in captured:
        gy = int(row.get("ground_y", 0) or 0)
        sp = spawns.get(row["id"], [])
        final = (w, h, d, gy, pal, blocks, bes, sp)
        raw = encode_structure(w, h, d, gy, pal, blocks, bes, sp, global_pal)
        key = delta_group(row)
        if key is not None and key in bases:
            bid, btuple = bases[key]
            dloader = encode_structure_delta(bid, btuple, final, global_pal)
            if len(zlib.compress(dloader, 6)) < len(zlib.compress(raw, 6)):
                raw = dloader
        if key is not None and key not in bases:
            bases[key] = (row["id"], final)
        entries.append((0, row["id"], raw))
    for tid, w, h, d, pal, blocks, bes in tpls:
        entries.append((0, tid, encode_structure(w, h, d, 0, pal, blocks, bes, [], global_pal)))
    # plans
    for (nation, kind, variant), d in sorted(plan_json.items()):
        entries.append((1, "plan:%s/%s/%s" % (nation, kind, variant), encode_plan(d, nation, kind, variant)))
    # plan result map and rows
    plan_map = []
    seen_keys = set()
    for row, w, h, d, pal, blocks, bes in captured:
        key = plan_key(row)
        if key is None: continue
        if key in seen_keys:
            print("duplicate plan capture", key, row["id"]); continue
        seen_keys.add(key)
        plan_map.append("%s\t%s\t%s\t%s" % (key[0], key[1], key[2], row["id"]))
        pd = plan_json.get(key, {})
        entries.append((3, "rows/" + row["id"], plan_rows_text(key, row["id"], pd, w, d, pal, blocks).encode("utf-8")))
    plan_map.sort()
    entries.append((3, "planmap", ("\n".join(plan_map) + "\n").encode("utf-8")))
    # arch indexes
    adir = os.path.join(UP, "arch")
    for f in sorted(os.listdir(adir)):
        if not f.endswith(".json"): continue
        nation = f[:-5]
        d = json.load(open(os.path.join(adir, f), encoding="utf-8"))
        arr = d.get("templates", []) if isinstance(d, dict) else d
        entries.append((2, "arch:" + nation, encode_index(nation, arr)))
    write_pack(gp, entries, None if report else OUT)

def write_pack(gp, entries, path):
    """One pack file: the palette, the index and the packed entries. Without a path it only counts."""
    entries.sort(key=lambda e: (e[0], e[1]))
    hdr = W()
    hdr.b += b"ICSP1\n"
    hdr.u32(len(gp))
    for s in gp: hdr.s(s)
    hdr.u32(len(entries))
    blobs = []
    off = 0
    # compute header size first with placeholders
    head = W()
    head.b += hdr.b[:]
    for kind, eid, raw in entries:
        head.u8(kind); head.s(eid); head.u32(0); head.u32(0); head.u32(len(raw))
    base = len(head.b)
    for kind, eid, raw in entries:
        comp = zlib.compress(raw, 9)
        blobs.append((base + off, len(comp), len(raw)))
        off += len(comp)
    # rebuild index with real offsets
    out = W(); out.b += b"ICSP1\n"
    out.u32(len(gp))
    for s in gp: out.s(s)
    out.u32(len(entries)); cur = base
    for (kind, eid, raw), (_, clen, rawlen) in zip(entries, blobs):
        out.u8(kind); out.s(eid); out.u32(cur); out.u32(clen); out.u32(rawlen); cur += clen
    assert len(out.b) == base, (len(out.b), base)
    for kind, eid, raw in entries:
        out.b += zlib.compress(raw, 9)
    data = bytes(out.b)
    print("entries", len(entries), "palette", len(gp), "raw", sum(len(r) for _, _, r in entries), "packed", len(data))
    if path is None:
        return
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "wb").write(data)
    print("wrote", path)

def refinery(look):
    """A refinery building of the original: the ground plan all four share, and over it the boxes of one look."""
    cells, w, d = {}, 0, 0
    for name in ("site", "look_" + look):
        with open(os.path.join(UP, "oil", "build", name + ".json"), encoding="utf-8") as f:
            plan = json.load(f)
        w, d, boxes = plan["w"], plan["d"], plan["boxes"]
        for i in range(0, len(boxes), 7):
            x0, y0, z0, x1, y1, z1, state = boxes[i:i + 7]
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    for x in range(x0, x1 + 1): cells[x, y, z] = plan["palette"][state]
    h = 1 + max(y for _, y, _ in cells)
    pal = sorted(set(cells.values()))
    index = {s: i for i, s in enumerate(pal)}
    return w, h, d, pal, sorted(((y * d + z) * w + x, index[s]) for (x, y, z), s in cells.items() if not s.endswith("air")), []

def sheds():
    """--sheds: only the buildings that crews put up while the game runs, in a pack of their own: the four warehouses of mines and the four refineries."""
    tpls = []
    folder = os.path.join(UP, "structure", "mine")
    for f in sorted(os.listdir(folder)):
        tpls.append(("tpl:mine/" + f[:-4],) + tuple(read_structure(nbt_file(os.path.join(folder, f)))))
    for look in ("steelworks", "brick", "concrete", "glasshouse"): tpls.append(("tpl:oil/" + look,) + refinery(look))
    gp = sorted({s for t in tpls for s in t[4]})
    index = {s: i for i, s in enumerate(gp)}
    write_pack(gp, [(0, tid, encode_structure(w, h, d, 0, pal, blocks, bes, [], index)) for tid, w, h, d, pal, blocks, bes in tpls],
               os.path.join(IC, "mod", "assets", "indcomplex", "data", "energy", "sheds.bin"))

if __name__ == "__main__":
    sheds() if "--sheds" in sys.argv else main()
