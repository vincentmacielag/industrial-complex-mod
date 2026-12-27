#!/usr/bin/env python3
"""Build ic/mod/out/tables.blood from the registry tables plus derived look/sound tables.

Reads ic/data/registry/{blocks,items,entities,tabs,shapes}.tsv and upstream sounds.json.
Writes ic/data/registry/block_looks.tsv, ic/data/registry/sounds.tsv and ic/mod/out/tables.blood.
"""
import csv
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), "assets"))
import garage_doors

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
IC = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
REG = os.path.join(IC, "data", "registry")
UP_A = os.path.join(ROOT, "ref", "ic-src", "src", "main", "resources", "assets", "indcomplex")
OUT = os.path.join(IC, "mod", "out")


def read(path):
    with open(path, encoding="utf-8", newline="") as f:
        return f.read()


def write(path, text):
    if os.path.exists(path):
        try:
            with open(path, encoding="utf-8", newline="") as f:
                if f.read() == text:
                    return
        except OSError:
            pass
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def read_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def vault_opening(facing, col, row):
    """What stays solid of one of the nine blocks of an open vault door: all but a circle of 21.5 pixels, as `VaultShapes` cuts it."""
    cx, cy = 8 - (col - 1) * 16, 24 - row * 16
    runs = []
    for xi in range(8):
        dx = xi * 2 + 1 - cx
        h2 = 21.5 * 21.5 - dx * dx
        h = h2 ** 0.5 if h2 > 0 else 0
        lo, hi = cy - h, cy + h
        if h2 <= 0 or lo > 16 or hi < 0:
            solid = [(0, 16)]
        else:
            a, b = max(0, lo), min(16, hi)
            solid = ([(0, a)] if a > 0.01 else []) + ([(b, 16)] if b < 15.99 else [])
        for r in solid:
            if runs and runs[-1][1] == xi * 2 and runs[-1][2] == r:
                runs[-1][1] = xi * 2 + 2
            else:
                runs.append([xi * 2, xi * 2 + 2, r])
    n = lambda v: ("%.4f" % v).rstrip("0").rstrip(".")
    out = []
    for x0, x1, (y0, y1) in runs:
        if facing == "north": x0, x1 = 16 - x1, 16 - x0
        box = {"north": (x0, x1, 0, 16), "south": (x0, x1, 0, 16), "west": (0, 16, x0, x1), "east": (0, 16, 16 - x1, 16 - x0)}[facing]
        out.append(",".join(n(v) for v in (box[0], y0, box[2], box[1], y1, box[3])))
    return "|".join(out) or "empty"


def blocks_text():
    """blocks.tsv, with states of our own: how far a garage door is up, and whether a vault door is open, for its frame. The original asks
    the door what the frame looks like; a table of shapes cannot."""
    text = read(os.path.join(REG, "blocks.tsv"))
    for a, b in (("col=0,1,2|facing=north,south,west,east|row=0,1,2", "col=0,1,2|facing=north,south,west,east|open=true,false|row=0,1,2"),
                 ("col=0,facing=north,row=0", "col=0,facing=north,open=false,row=0")):
        if text.count(a) != 1:
            raise SystemExit("vault_frame is not as expected in blocks.tsv")
        text = text.replace(a, b)
    lifts = "|lift=" + ",".join(map(str, range(garage_doors.LIFTS)))
    return "\n".join(l.replace("|lift=0,1,2,3,4", lifts) if garage_doors.is_panel(l.split("\t")[0]) else l for l in text.split("\n"))


def frame_shapes():
    out, i = [], 0
    for col in range(3):
        for facing in ("north", "south", "west", "east"):
            for opened in (True, False):
                for row in range(3):
                    shape = vault_opening(facing, col, row) if opened else "full"
                    out.append({"id": "vault_frame", "index": str(i), "outline": shape, "collision": shape})
                    i += 1
    return out


def look_table():
    root = os.path.join(UP_A, "blockstates")
    if not os.path.isdir(root):  # a checkout without the original beside it
        return read(os.path.join(REG, "block_looks.tsv"))
    rows = []
    with open(os.path.join(REG, "blocks.tsv"), encoding="utf-8", newline="") as f:
        blocks = list(csv.DictReader(f, delimiter="\t"))

    def refs(j):
        out = []
        for v in j.get("variants", {}).values():
            if isinstance(v, dict):
                out.append(v.get("model"))
            else:
                out.extend(x.get("model") for x in v)
        for part in j.get("multipart", []):
            a = part.get("apply")
            if isinstance(a, dict):
                out.append(a.get("model"))
            else:
                out.extend(x.get("model") for x in a)
        return [x for x in out if x]

    for b in blocks:
        bid = b["id"]
        p = os.path.join(root, bid + ".json")
        layer = 0
        if os.path.exists(p):
            for ref in refs(read_json(p)):
                if not ref.startswith("indcomplex"):
                    continue
                space, rel = ref.split(":", 1)
                for _ in range(8):
                    mp = os.path.join(os.path.dirname(UP_A), space, "models", rel + ".json")
                    if not os.path.exists(mp):
                        break
                    m = read_json(mp)
                    rt = str(m.get("render_type", ""))
                    if "translucent" in rt:
                        layer = max(layer, 2)
                    elif "cutout" in rt or "tripwire" in rt:
                        layer = max(layer, 1)
                    par = m.get("parent")
                    if par and par.startswith("indcomplex"):
                        space, rel = par.split(":", 1)
                    else:
                        break
        rows.append((bid, str(layer)))
    text = "id\trender_layer\n" + "".join("%s\t%s\n" % r for r in rows)
    write(os.path.join(REG, "block_looks.tsv"), text)
    return text


def parse_props(b):
    vals = {}
    order = []
    spec = b.get("properties", "")
    if spec:
        for part in spec.split("|"):
            if "=" in part:
                n, v = part.split("=", 1)
                vals[n] = tuple(v.split(","))
                order.append(n)
    defs = {}
    for part in b.get("default", "").split(","):
        if "=" in part:
            n, v = part.split("=", 1)
            defs[n] = v
    return order, vals, defs


def is_builtin(n, vl):
    if n == "facing" and vl in (("north", "south", "west", "east"), ("down", "up", "north", "south", "west", "east")):
        return True
    if n in ("lit", "powered", "open", "active", "waterlogged") and set(vl) == {"true", "false"}:
        return True
    if n == "axis" and vl == ("x", "y", "z"):
        return True
    if n == "tier" and vl == ("0", "1", "2", "3"):
        return True
    return False


# These are the game's own blocks in Marrow too (`base_of` in mod/lib.blood): it brings their states and shapes along.
GAME_BLOCKS = {"TrapDoorBlock", "WallBlock", "StairBlock", "SlabBlock", "FenceGateBlock", "FenceBlock", "IronBarsBlock", "DoorBlock"}


def state_props_table(blocks):
    # Group custom properties by (name, value tuple); numeric groups with the same name merge.
    info = []
    for idx, b in enumerate(blocks):
        if b["class"] in GAME_BLOCKS:
            continue
        order, vals, defs = parse_props(b)
        info.append((idx, b["id"], order, vals, defs))
    by_name = {}
    for idx, bid, order, vals, defs in info:
        for n in order:
            vl = vals[n]
            if is_builtin(n, vl):
                continue
            by_name.setdefault(n, {}).setdefault(vl, []).append((idx, bid, defs.get(n, vl[0])))
    renamed = {}  # (name, value_tuple) -> runtime name
    specs = {}    # runtime name -> dict(kind, values, bit_width, count, min, default)
    for n in sorted(by_name):
        groups = by_name[n]
        numeric = [vl for vl in groups if all(v.lstrip("-").isdigit() for v in vl)]
        nonnum = [vl for vl in groups if vl not in numeric]
        ranked_num = sorted(numeric, key=lambda vl: (-len(groups[vl]), groups[vl][0][0]))
        for gi, vl in enumerate(ranked_num):
            nums = sorted(int(v) for v in vl)
            if gi == 0 and n not in specs:
                rn = n
            else:
                rn = "%s_%d" % (n, nums[-1])
                if rn in specs:
                    rn = "%s_%d" % (n, nums[0])
            renamed[(n, vl)] = rn
            defaults = [d for (_, _, d) in groups[vl]]
            best = max(defaults, key=lambda x: (defaults.count(x), -int(x)))
            specs[rn] = dict(kind=1, values="", count=nums[-1] - nums[0] + 1, min=nums[0],
                             default=max(0, min(nums[-1] - nums[0], int(best) - nums[0])))
        ranked = sorted(nonnum, key=lambda vl: (-len(groups[vl]), groups[vl][0][0]))
        for gi, vl in enumerate(ranked):
            rn = n if gi == 0 and n not in specs else "%s_%s" % (n, sorted(vl)[0])
            if rn in specs:
                rn = "%s_%s" % (n, sorted(vl)[0])
            renamed[(n, vl)] = rn
            defaults = [d for (_, _, d) in groups[vl]]
            best = max(set(defaults), key=lambda x: (defaults.count(x), sorted(vl).index(x) if x in vl else 0))
            vals = list(vl)
            if set(vals) == {"true", "false"}:
                specs[rn] = dict(kind=0, values="", count=2, min=0, default=1 if best == "true" else 0)
            else:
                specs[rn] = dict(kind=2, values=",".join(vals), count=len(vals), min=0,
                                 default=vals.index(best) if best in vals else 0)

    # block_props.tsv: per block custom property -> runtime name, in original property order.
    bp = ["id\tprop\n"]
    rn_rows = ["id\torig\tprop\n"]
    for idx, bid, order, vals, defs in info:
        for n in order:
            vl = vals[n]
            if is_builtin(n, vl):
                continue
            rn = renamed[(n, vl)]
            bp.append("%s\t%s\n" % (bid, rn))
            if rn != n:
                rn_rows.append("%s\t%s\t%s\n" % (bid, n, rn))
    write(os.path.join(REG, "block_props.tsv"), "".join(bp))
    write(os.path.join(REG, "prop_renames.tsv"), "".join(rn_rows))

    rows = []
    for rn in sorted(specs):
        s = specs[rn]
        bitw = max(1, (s["count"] - 1).bit_length())
        rows.append((rn, s["kind"], s["values"], bitw, s["count"], s["min"], s["default"]))
    text = "name\tkind\tvalues\tbit_width\tvalue_count\tmin_val\tdefault_val\n"
    text += "".join("%s\t%d\t%s\t%d\t%d\t%d\t%d\n" % r for r in rows)
    write(os.path.join(REG, "state_props.tsv"), text)
    return text


def sounds_table():
    src = os.path.join(UP_A, "sounds.json")
    if not os.path.exists(src):  # a checkout without the original beside it
        src = os.path.join(IC, "mod", "assets", "indcomplex", "sounds.json")
    rows = []
    if os.path.exists(src):
        data = read_json(src)
        for sid in sorted(data):
            e = data[sid]
            sub = e.get("subtitle", "")
            stream = "true" if e.get("stream") else "false"
            rows.append((sid, sub, stream))
    text = "id\tsubtitle\tstream\n" + "".join("%s\t%s\t%s\n" % r for r in rows)
    write(os.path.join(REG, "sounds.tsv"), text)
    return text


SIDE_NUMBERS = {"down": 0, "up": 1, "north": 2, "south": 3, "west": 4, "east": 5}


def shape_keys(blocks, state_props):
    """Marrow finds the shape of a state by a packed number (MarrowBlock.stateKeyFor), not by the state's place in the list: three
    bits for `facing`, then the properties Marrow knows itself, then ours in the order of block_props.tsv. `waterlogged` is left out."""
    kinds = {r["name"]: r for r in csv.DictReader(state_props.splitlines(), delimiter="\t")}
    renamed = {}
    with open(os.path.join(REG, "prop_renames.tsv"), encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f, delimiter="\t"):
            renamed[(r["id"], r["orig"])] = r["prop"]
    parsed = {b["id"]: parse_props(b)[:2] for b in blocks}

    def key(bid, index, state):
        order, vals = parsed[bid]
        if state:
            now = dict(part.split("=") for part in state.split(","))
        else:  # rows of our own go through the states as the game lists them, the last property fastest
            now = {}
            for n in reversed(order):
                index, i = divmod(index, len(vals[n]))
                now[n] = vals[n][i]
        own = [n for n in order if is_builtin(n, vals[n])]
        number, shift = 0, 0
        if "facing" in own:
            number, shift = SIDE_NUMBERS[now["facing"]], 3
        if "axis" in own:
            number |= "xyz".index(now["axis"]) << shift
            shift += 2
        for n in ("open", "lit", "powered", "active"):
            if n in own:
                number |= (now[n] == "true") << shift
                shift += 1
        for n in order:
            if n in own:
                continue
            k = kinds[renamed.get((bid, n), n)]
            i = int(now[n] == "true") if k["kind"] == "0" else int(now[n]) - int(k["min_val"]) if k["kind"] == "1" else k["values"].split(",").index(now[n])
            number |= i << shift
            shift += int(k["bit_width"])
        assert shift <= 15, bid
        return number

    return key


ANY_STATE = 0xFFFF  # content.MSH2_STATE_DEFAULT


def boxes(shape, past):
    """The boxes of a shape in quarter pixels, at most `past` pixels outside the block, as `boxes_of` in mod/lib.blood makes them."""
    if shape in ("", "none", "empty"):
        return ()
    if shape == "full":
        return ((0, 0, 0, 64, 64, 64),)
    return tuple(tuple(int(min(16 + past, max(-past, float(n))) * 4 + (0.5 if float(n) >= 0 else -0.5)) for n in box.split(",")) for box in shape.split("|"))


def needed_shapes(sided, usual, shapes):
    """Of `shapes` (key: outline and collision) and the block's `usual` ones only what Marrow does not find by itself. A state without
    a shape of its own takes that of its side alone, then the usual one; without any the outline is a full block and the collision the outline."""
    outlines, hits = {}, {}

    def find(table, k):
        for at in (k, k & 7 if sided else ANY_STATE, ANY_STATE):
            if at in table:
                return table[at]

    # the usual one first, then the sides alone, which are the lowest keys
    for k, (outline, hit) in [(ANY_STATE, usual)] + sorted(shapes.items()):
        if boxes(outline, 8) != boxes(find(outlines, k) or "full", 8):
            outlines[k] = outline or "none"
        now = find(hits, k)
        if boxes(hit, 16) != (boxes(find(outlines, k) or "full", 8) if now is None else boxes(now, 16)):
            hits[k] = hit or "none"
    return [(k, outlines.get(k), hits.get(k)) for k in sorted(outlines.keys() | hits.keys())]


def shape_tables(blocks, state_props):
    blocks = [b for b in blocks if b["class"] not in GAME_BLOCKS]
    ours = {b["id"] for b in blocks}
    key = shape_keys(blocks, state_props)
    seen = {}
    p = os.path.join(REG, "shapes.tsv")
    defs = []
    def_idx = {}
    states = ["id\tindex\toutline\tcollision\n"]

    def add(shape):
        if shape is None:
            return -1
        if shape not in def_idx:
            def_idx[shape] = len(defs)
            defs.append(shape)
        return def_idx[shape]

    def put(bid, index, state, outline, collision):
        if seen.setdefault(bid, {}).setdefault(key(bid, index, state), (outline, collision)) != (outline, collision):
            raise SystemExit("two shapes for one state of %s: %s" % (bid, state))

    if os.path.exists(p):
        with open(p, encoding="utf-8", newline="") as f:
            rows = list(csv.DictReader(f, delimiter="\t"))
            # In the order of the blocks: the frame follows the door.
            at = max(i for i, r in enumerate(rows) if r["id"] == "vault_door") + 1
            for row in rows[:at] + frame_shapes() + rows[at:]:
                if garage_doors.is_panel(row["id"]):
                    if row["index"] == "0":
                        for n, facing in enumerate(FACINGS):
                            for lift in range(garage_doors.LIFTS):
                                put(row["id"], n * garage_doors.LIFTS + lift, "", *garage_doors.shape(facing, lift))
                    continue
                if row["id"] in ours:
                    put(row["id"], int(row["index"]), row.get("state", ""), row["outline"], row["collision"])
    for b in blocks:
        order, vals, _ = parse_props(b)
        sided = "facing" in order and is_builtin("facing", vals["facing"])
        for k, outline, hit in needed_shapes(sided, (b["shape"], b["collision"]), seen.get(b["id"], {})):
            states.append("%s\t%d\t%d\t%d\n" % (b["id"], k, add(outline), add(hit)))
    defs_text = "index\tboxes\n" + "".join("%d\t%s\n" % (i, s) for i, s in enumerate(defs))
    st_text = "".join(states)
    write(os.path.join(REG, "shape_defs.tsv"), defs_text)
    write(os.path.join(REG, "shape_states.tsv"), st_text)
    return defs_text, st_text


FACINGS = ("north", "south", "west", "east")


def raw(name, text):
    delim = "####"
    while ('"' + delim) in text:
        delim += "#"
    return 'pub fn %s() -> str { r%s"%s"%s }\n' % (name, delim, text, delim)


def main():
    looks = look_table()
    sounds = sounds_table()
    text = blocks_text()
    blocks = list(csv.DictReader(text.splitlines(), delimiter="\t"))
    state_props = state_props_table(blocks)
    shape_defs, shape_states = shape_tables(blocks, state_props)
    tables = [
        ("blocks_tsv", text),
        ("items_tsv", read(os.path.join(REG, "items.tsv"))),
        ("entities_tsv", read(os.path.join(REG, "entities.tsv"))),
        ("tabs_tsv", read(os.path.join(REG, "tabs.tsv"))),
        ("looks_tsv", looks),
        ("sounds_tsv", sounds),
        ("state_props_tsv", state_props),
        ("block_props_tsv", read(os.path.join(REG, "block_props.tsv"))),
        ("shape_defs_tsv", shape_defs),
        ("shape_states_tsv", shape_states),
        ("campuses_tsv", read(os.path.join(os.path.dirname(REG), "building", "campuses.tsv"))),
        ("spots_tsv", read(os.path.join(os.path.dirname(REG), "building", "spots.tsv"))),
        ("wall_lum_tsv", read(os.path.join(os.path.dirname(REG), "building", "wall_lum.tsv"))),
    ]
    out = "namespace ic_mod\n\n// Generated by ic/tools/dump/gen_tables.py from ic/data/registry and upstream sounds.json.\n"
    lines = {}
    for name, text in tables:
        if not text.endswith("\n"):
            text += "\n"
        out += raw(name, text) + "\n"
        lines[name] = len(text.splitlines()) - 1
    write(os.path.join(OUT, "tables.blood"), out)
    print("tables.blood: " + " ".join("%s=%d" % (k[:-4], v) for k, v in lines.items()))
    return 0


if __name__ == "__main__":
    sys.exit(main())
