#!/usr/bin/env python3
"""Verify pack.bin against captures/templates and write/check pack_sums.tsv."""
import json, os, struct, sys, zlib
sys.path.insert(0, os.path.dirname(__file__))
import pack

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
PACK = os.path.join(ROOT, "site", "pack.bin")
STRUCT = os.path.join(ROOT, "data", "structures")
SUMS = os.path.join(STRUCT, "pack_sums.tsv")
BASE = os.path.join(os.path.dirname(ROOT), "upstream", "jar", "data", "indcomplex")
UP = os.path.join(BASE, "structure")

FNV_OFF = 14695981039346656037
FNV_PRIME = 1099511628211
MASK = (1 << 64) - 1

def fnv_byte(h, b):
    return ((h ^ b) * FNV_PRIME) & MASK

def fnv_u32(h, v):
    for sh in (24, 16, 8, 0):
        h = fnv_byte(h, (v >> sh) & 255)
    return h

def fnv_i32(h, v):
    return fnv_u32(h, v & 0xffffffff)

def fnv_u64(h, v):
    for sh in (56, 48, 40, 32, 24, 16, 8, 0):
        h = fnv_byte(h, (v >> sh) & 255)
    return h

def fnv_str(h, s):
    q = s.encode("utf-8")
    h = fnv_u32(h, len(q))
    for b in q:
        h = fnv_byte(h, b)
    return h

def fnv_f64(h, v):
    bits = struct.unpack(">Q", struct.pack(">d", float(v)))[0]
    return fnv_u64(h, bits)

def f32_round(v):
    return struct.unpack(">f", struct.pack(">f", float(v)))[0]

def struct_sum(w, h, d, gy, blocks, be, sp):
    """blocks: sorted [(pos, state)], be: sorted [(pos, text)], sp: capture tuples."""
    x = FNV_OFF
    x = fnv_i32(x, w); x = fnv_i32(x, h); x = fnv_i32(x, d); x = fnv_i32(x, gy)
    x = fnv_u32(x, len(blocks))
    for pos, st in blocks:
        x = fnv_u32(x, pos & 0xffffffff); x = fnv_str(x, st)
    x = fnv_u32(x, len(be))
    for pos, text in be:
        x = fnv_u32(x, pos & 0xffffffff); x = fnv_str(x, text)
    x = fnv_u32(x, len(sp))
    for row in sp:
        vx, vy, vz, yaw, ent, role, data = row
        for v in (vx, vy, vz, yaw):
            x = fnv_f64(x, f32_round(v))
        x = fnv_str(x, ent); x = fnv_str(x, role); x = fnv_str(x, data)
    return x

def raw_sum(raw):
    x = FNV_OFF
    for b in raw:
        x = fnv_byte(x, b)
    return x

class R:
    def __init__(self, b): self.b, self.i = b, 0
    def u8(self): v = self.b[self.i]; self.i += 1; return v
    def u16(self): v = struct.unpack_from(">H", self.b, self.i)[0]; self.i += 2; return v
    def i16(self): v = struct.unpack_from(">h", self.b, self.i)[0]; self.i += 2; return v
    def u32(self): v = struct.unpack_from(">I", self.b, self.i)[0]; self.i += 4; return v
    def i32(self): v = struct.unpack_from(">i", self.b, self.i)[0]; self.i += 4; return v
    def f32(self): v = struct.unpack_from(">f", self.b, self.i)[0]; self.i += 4; return v
    def s(self): n = self.u16(); v = self.b[self.i:self.i+n].decode("utf-8"); self.i += n; return v
    def var(self):
        v = 0; sh = 0
        while True:
            c = self.u8(); v |= (c & 127) << sh
            if not (c & 128): return v
            sh += 7

def load_plan_json():
    out = {}
    pdir = os.path.join(BASE, "plans")
    for nation in sorted(os.listdir(pdir)):
        nd = os.path.join(pdir, nation)
        if not os.path.isdir(nd): continue
        for f in sorted(os.listdir(nd)):
            if not f.endswith(".json"): continue
            stem = f[:-5]; kind, variant = stem.rsplit("_", 1)
            out[(nation, kind, variant)] = json.load(open(os.path.join(nd, f), encoding="utf-8"))
    return out

def main():
    write = "--write-sums" in sys.argv
    data = open(PACK, "rb").read()
    assert data[:6] == b"ICSP1\n"
    r = R(data); r.i = 6
    gp = [r.s() for _ in range(r.u32())]
    index = {}
    for _ in range(r.u32()):
        kind = r.u8(); eid = r.s(); off = r.u32(); cl = r.u32(); rl = r.u32()
        index[eid] = (kind, off, cl, rl)
    cache = {}
    def dec(eid):
        if eid in cache: return cache[eid]
        kind, off, cl, rl = index[eid]
        raw = zlib.decompress(data[off:off + cl]); assert len(raw) == rl
        rr = R(raw); mode = rr.u8()
        bid = None
        if mode == 1:
            bid = rr.s()
        w, h, d, gy = rr.i16(), rr.i16(), rr.i16(), rr.i32()
        pal = [gp[rr.u16()] for _ in range(rr.u16())]
        blocks = {}
        if mode == 0:
            prev = 0
            for i in range(rr.u32()):
                dl = rr.var(); lin = dl if i == 0 else prev + dl; prev = lin
                blocks[lin] = pal[rr.u16()]
        elif mode == 1:
            base = dec(bid)
            prev = 0
            ch = []
            for i in range(rr.u32()):
                dl = rr.var(); lin = dl if i == 0 else prev + dl; prev = lin
                ch.append((lin, rr.u16()))
            for p, st in base[4].items():
                if st in pal: blocks[p] = st
            for p, ix in ch:
                if ix == 0xffff: blocks.pop(p, None)
                else: blocks[p] = pal[ix]
        else: raise ValueError(mode)
        be = []; bp = 0
        for i in range(rr.u16()):
            dl = rr.var(); bp = dl if i == 0 else bp + dl; be.append((bp, rr.s()))
        sp = []
        for i in range(rr.u16()):
            sp.append((rr.f32(), rr.f32(), rr.f32(), rr.f32(), rr.s(), rr.s(), rr.s()))
        res = (w, h, d, gy, blocks, be, sp)
        cache[eid] = res
        return res
    def pack_raw(eid):
        kind, off, cl, rl = index[eid]
        raw = zlib.decompress(data[off:off + cl]); assert len(raw) == rl
        return raw
    idx = []
    with open(os.path.join(STRUCT, "index.tsv"), encoding="utf-8") as f:
        hdr = f.readline().rstrip("\n").split("\t")
        for line in f:
            if line.strip(): idx.append(dict(zip(hdr, line.rstrip("\n").split("\t"))))
    spawns = pack.read_spawns()
    plan_json = load_plan_json()
    expected = {}
    kinds = {}
    for eid, (kind, off, cl, rl) in index.items():
        kinds[kind] = kinds.get(kind, 0) + 1
    print("entry kinds", kinds)
    checked = blocks_n = bes = sps = 0
    expected_plan_rows = []
    for row in idx:
        eid = row["id"]
        w, h, d, gy, blocks, be, sp = dec(eid)
        root = pack.nbt_file(os.path.join(STRUCT, row["file"]))
        cw, ch, cd, cpal, cblocks, cbe = pack.read_structure(root)
        assert (w, h, d) == (cw, ch, cd), (eid, w, h, d, cw, ch, cd)
        assert gy == int(row.get("ground_y", 0) or 0), (eid, gy, row.get("ground_y"))
        cb = {p: cpal[i] for p, i in cblocks}
        assert blocks == cb, (eid, "blocks differ")
        assert be == cbe, (eid, "block entities differ", len(be), len(cbe))
        csp = spawns.get(eid, [])
        assert len(sp) == len(csp), (eid, "spawn count", len(sp), len(csp))
        for a, b in zip(sp, csp):
            assert a[4] == b[4] and a[5] == b[5] and a[6] == b[6], (eid, "spawn text")
            for x, y in zip(a[:4], b[:4]):
                assert struct.pack(">f", x) == struct.pack(">f", y), (eid, "spawn pos")
        src_blocks = [(p, cpal[i]) for p, i in cblocks]
        src_sum = struct_sum(cw, ch, cd, int(row.get("ground_y", 0) or 0), src_blocks, cbe, csp)
        pack_sum = struct_sum(w, h, d, gy, sorted(blocks.items()), be, sp)
        assert pack_sum == src_sum, (eid, "structure checksum differs")
        expected[(0, eid)] = src_sum
        checked += 1; blocks_n += len(blocks); bes += len(be); sps += len(sp)
        key = pack.plan_key(row)
        if key is not None:
            pd = plan_json.get(key, {})
            expected_plan_rows.append((key, eid, w, d, cpal, cblocks))
    tcount = 0
    for dp, dn, fn in os.walk(UP):
        if "arch_old030" in dp.replace("\\", "/"): continue
        for f in sorted(fn):
            if not f.endswith(".nbt"): continue
            path = os.path.join(dp, f)
            eid = "tpl:" + os.path.relpath(path, UP).replace("\\", "/")[:-4]
            w, h, d, gy, blocks, be, sp = dec(eid)
            cw, ch, cd, cpal, cblocks, cbe = pack.read_structure(pack.nbt_file(path))
            assert (w, h, d) == (cw, ch, cd)
            assert blocks == {p: cpal[i] for p, i in cblocks}
            assert be == cbe
            src_blocks = [(p, cpal[i]) for p, i in cblocks]
            src_sum = struct_sum(cw, ch, cd, 0, src_blocks, cbe, [])
            assert struct_sum(w, h, d, gy, sorted(blocks.items()), be, sp) == src_sum, (eid, "template checksum")
            expected[(0, eid)] = src_sum
            tcount += 1
    # non-structure entries from source data, not from pack bytes
    for (nation, kind, variant), d in sorted(plan_json.items()):
        eid = "plan:%s/%s/%s" % (nation, kind, variant)
        raw = pack.encode_plan(d, nation, kind, variant)
        assert pack_raw(eid) == raw, (eid, "plan raw differs")
        expected[(1, eid)] = raw_sum(raw)
    plan_map = []
    for key, cid, w, d, pal, blocks in expected_plan_rows:
        nat, kind, var = key
        plan_map.append((nat, kind, var, cid))
        pd = plan_json.get(key, {})
        raw = pack.plan_rows_text(key, cid, pd, w, d, pal, blocks).encode("utf-8")
        eid = "rows/" + cid
        assert pack_raw(eid) == raw, (eid, "rows raw differs")
        expected[(3, eid)] = raw_sum(raw)
    plan_map.sort()
    pm_raw = ("\n".join("%s\t%s\t%s\t%s" % x for x in plan_map) + "\n").encode("utf-8")
    assert pack_raw("planmap") == pm_raw, "planmap raw differs"
    expected[(3, "planmap")] = raw_sum(pm_raw)
    adir = os.path.join(BASE, "arch")
    for f in sorted(os.listdir(adir)):
        if not f.endswith(".json"): continue
        nation = f[:-5]
        d = json.load(open(os.path.join(adir, f), encoding="utf-8"))
        arr = d.get("templates", []) if isinstance(d, dict) else d
        raw = pack.encode_index(nation, arr)
        eid = "arch:" + nation
        assert pack_raw(eid) == raw, (eid, "arch raw differs")
        expected[(2, eid)] = raw_sum(raw)
    assert len(expected) == len(index), (len(expected), len(index))
    assert set(index) == {eid for _, eid in expected}, "entry ids differ"
    for kind, eid in expected:
        assert index[eid][0] == kind, (eid, "kind differs")
    lines = ["id\tkind\tsum"]
    for (kind, eid), sm in sorted(expected.items()):
        lines.append("%s\t%d\t%016x" % (eid, kind, sm))
    text = "\n".join(lines) + "\n"
    if write:
        open(SUMS, "w", encoding="utf-8", newline="\n").write(text)
        print("wrote", SUMS, "rows", len(expected))
    else:
        assert os.path.exists(SUMS), "run verify.py --write-sums first"
        have = open(SUMS, encoding="utf-8").read()
        assert have == text, "pack_sums.tsv does not match captures; run --write-sums"
    pm = zlib.decompress(data[index["planmap"][1]:index["planmap"][1]+index["planmap"][2]]).decode()
    keys = set()
    for line in pm.splitlines():
        if not line.strip(): continue
        nat, kind, var, cid = line.split("\t")
        assert cid in index and ("rows/" + cid) in index
        keys.add((nat, kind, var))
    assert len(keys) == 80, len(keys)
    print(f"verify ok: entries {len(expected)} captures {checked} blocks {blocks_n} be {bes} spawns {sps} templates {tcount} plan_keys {len(keys)}")
    return 0

if __name__ == "__main__":
    sys.exit(main())
