#!/usr/bin/env python3
"""Convert the original mod's 1.21.1 assets and data to Minecraft 26.1.2.

Reads upstream/jar/{assets,data}/indcomplex and ic/data/registry/*.tsv, writes
ic/mod/assets/indcomplex and ic/mod/data/indcomplex. Reports every blockstate,
model or texture that is missing and exits non-zero when any is missing.
"""
import csv
import json
import os
import re
import shutil
import struct
import sys
import tempfile
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gun_parts import gun_parts  # noqa: E402
import armor_parts  # noqa: E402
import garage_doors  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
IC = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
UP_A = os.path.join(ROOT, "ref", "ic-src", "src", "main", "resources", "assets", "indcomplex")
UP_D = os.path.join(ROOT, "ref", "ic-src", "src", "main", "resources", "data", "indcomplex")
OUT_A = os.path.join(IC, "mod", "assets", "indcomplex")
OUT_D = os.path.join(IC, "mod", "data", "indcomplex")
REG = os.path.join(IC, "data", "registry")
NS = "indcomplex"
GUN_CLASSES = ("defense.GunItem", "defense.RpgLauncherItem", "heavy.SamLauncherItem")
# Drawn as moving models (tools/mesh), so their blocks stay empty. A name comes here in the commit that draws it in the game, never earlier.
DRAWN = {"block/machine_part"} | {"block/" + _n for _n in ("charging_dock conveyor_belt desktop_cnc_lathe desktop_cnc_mill drone_pad fuel_pump moon_ship_shell oil_unit_hidden part_bin robot_arm security/vault_particle slot_machine roulette_table blackjack_table craps_table "
    "aa_gun aircraft_assembly_robot engine_test_stand radar_dish range_console range_hulk range_radar range_target sam_launcher welding_robot "
    "backroom_card_table cashier_window casino_sign jackpot_display").split()}
with open(os.path.join(IC, "data", "machines", "machines.tsv"), encoding="utf-8", newline="") as _f:
    DRAWN |= {"block/" + _r["id"] for _r in csv.DictReader(_f, delimiter="\t")}
with open(os.path.join(IC, "data", "fight", "sentry_kinds.tsv"), encoding="utf-8", newline="") as _f:
    DRAWN |= {"block/" + _r["id"] for _r in csv.DictReader(_f, delimiter="\t")}


def read_tsv(name):
    path = os.path.join(REG, name)
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def read_json(path):
    """Reads a file of the original; what it keeps under names like indcomplex_hq is ours too."""
    with open(path, encoding="utf-8") as f:
        return json.loads(re.sub(r'"indcomplex_\w+:', '"%s:' % NS, f.read()))


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")


def ns_parts(ref):
    if ":" in ref:
        ns, path = ref.split(":", 1)
        return ns, path
    return "minecraft", ref


def model_roots(blockstates, items):
    roots = set()
    problems = []

    def add_apply(apply, bid):
        if isinstance(apply, dict):
            refs = [apply.get("model")]
        elif isinstance(apply, list):
            refs = [a.get("model") for a in apply if isinstance(a, dict)]
        else:
            refs = []
        for ref in refs:
            if not ref:
                continue
            ns, path = ns_parts(ref)
            if ns == NS:
                roots.add(path)
            elif ns == "minecraft":
                pass
            else:
                problems.append(("model", bid, ref))

    for bid, bs in blockstates.items():
        for key in ("variants",):
            for variant in bs.get(key, {}).values():
                add_apply(variant, bid)
        for part in bs.get("multipart", []):
            add_apply(part.get("apply"), bid)
    for it in items:
        roots.add("item/" + it["id"])
    return roots, problems


def strip_neoforge(obj):
    if isinstance(obj, dict):
        for k in list(obj.keys()):
            if "neoforge" in k or k.startswith("forge:"):
                del obj[k]
            else:
                strip_neoforge(obj[k])
    elif isinstance(obj, list):
        for x in obj:
            strip_neoforge(x)


def egg_png(r, g, b):
    rows = []
    for y in range(16):
        row = bytearray([0])
        for x in range(16):
            dx = (x - 7.5) / 5.2
            dy = (y - 9.0) / 6.0
            inside = dx * dx + dy * dy <= 1.0 and y >= 2 and y <= 15
            if inside:
                shade = 1.0 - 0.25 * (1.0 - y / 15.0)
                row += bytes([int(r * shade), int(g * shade), int(b * shade), 255])
            else:
                row += bytes([0, 0, 0, 0])
        rows.append(bytes(row))
    raw = b"".join(rows)

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def clamp_uv(v):
    return round(max(0.0, min(16.0, v)), 4)


def fix_uv(model):
    for el in model.get("elements", []):
        f = el.get("from", [0, 0, 0])
        t = el.get("to", [16, 16, 16])
        x1, y1, z1 = f
        x2, y2, z2 = t
        auto = {
            "down": [x1, 16 - z2, x2, 16 - z1],
            "up": [x1, z1, x2, z2],
            "north": [16 - x2, 16 - y2, 16 - x1, 16 - y1],
            "south": [x1, 16 - y2, x2, 16 - y1],
            "west": [z1, 16 - y2, z2, 16 - y1],
            "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
        }
        for name, face in el.get("faces", {}).items():
            uv = face.get("uv")
            if uv is None:
                uv = auto.get(name, [0, 0, 16, 16])
            face["uv"] = [clamp_uv(c) for c in uv]


def convert_model(rel, model, textures_dir):
    changed = []
    strip_neoforge(model)
    parent = model.get("parent")
    has_elements = "elements" in model
    tex = model.get("textures", {})
    if parent == "minecraft:block/chain":
        model["parent"] = "minecraft:block/iron_chain"
        parent = "minecraft:block/iron_chain"
        changed.append("chain")
    if parent == "minecraft:item/chain":
        model["parent"] = "minecraft:item/iron_chain"
        parent = "minecraft:item/iron_chain"
        changed.append("chain")
    for k, v in list(tex.items()):
        if v == "minecraft:block/chain":
            tex[k] = "minecraft:block/iron_chain"
        elif v == "minecraft:item/chain":
            tex[k] = "minecraft:item/iron_chain"
    # 26.1.2 rejects auto UVs that leave the 16x16 sprite; materialize and clamp them.
    fix_uv(model)
    # Item model with the NeoForge builtin/entity loader: make it a plain generated item.
    if parent in ("builtin/entity", "minecraft:builtin/entity"):
        layer = tex.get("layer0")
        if layer is None:
            for cand in ("indcomplex:item/" + os.path.basename(rel), "indcomplex:item/machined_part"):
                ns, path = ns_parts(cand)
                if os.path.exists(os.path.join(textures_dir, path + ".png")):
                    layer = cand
                    break
        model.clear()
        model["parent"] = "minecraft:item/generated"
        if layer:
            model["textures"] = {"layer0": layer}
        changed.append("builtin/entity")
    # Particle-only block model (original geometry came from a block entity renderer):
    # give it a visible cube using its particle texture.
    elif not parent and not has_elements and rel not in DRAWN:
        particle = tex.get("particle") or (list(tex.values())[0] if tex else None)
        if particle:
            ns, path = ns_parts(particle)
            if ns == NS and os.path.exists(os.path.join(textures_dir, path + ".png")):
                model.clear()
                model["parent"] = "minecraft:block/cube_all"
                model["textures"] = {"all": particle, "particle": particle}
                changed.append("particle-only")
    # NeoForge-only model loaders should never survive into 26.1.2.
    loader = model.get("loader") or model.get("type")
    if loader in ("neoforge:composite", "neoforge:separate_transforms", "neoforge:fluid_container", "obj"):
        raise SystemExit("unsupported model loader %s in %s" % (loader, rel))
    return changed


def rewrite_condition(cond, names):
    if isinstance(cond, dict):
        return {names.get(k, k): v for k, v in cond.items()}
    if isinstance(cond, list):
        return [rewrite_condition(x, names) for x in cond]
    if isinstance(cond, str) and "=" in cond and "," not in cond:
        k, v = cond.split("=", 1)
        return names.get(k, k) + "=" + v
    return cond


def fix_model_refs(obj):
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k == "model" and v == "minecraft:block/chain":
                obj[k] = "minecraft:block/iron_chain"
            elif k == "model" and v == "minecraft:item/chain":
                obj[k] = "minecraft:item/iron_chain"
            else:
                fix_model_refs(v)
    elif isinstance(obj, list):
        for x in obj:
            fix_model_refs(x)


def rewrite_blockstate(bs, names):
    fix_model_refs(bs)
    if not names:
        return bs
    out = {}
    if "variants" in bs:
        nv = {}
        for key, val in bs["variants"].items():
            if key:
                parts = []
                for tok in key.split(","):
                    if "=" in tok:
                        k, v = tok.split("=", 1)
                        parts.append(names.get(k, k) + "=" + v)
                    else:
                        parts.append(tok)
                key = ",".join(parts)
            nv[key] = val
        out["variants"] = nv
    if "multipart" in bs:
        np = []
        for part in bs["multipart"]:
            p2 = dict(part)
            if "when" in p2:
                p2["when"] = rewrite_condition(p2["when"], names)
            np.append(p2)
        out["multipart"] = np
    return out


def convert_assets(blocks, items):
    bdir = os.path.join(UP_A, "blockstates")
    blockstates = {}
    for f in sorted(os.listdir(bdir)):
        if f.endswith(".json"):
            blockstates[f[:-5]] = read_json(os.path.join(bdir, f))
    runtime_by_block = {}
    rp_path = os.path.join(REG, "prop_renames.tsv")
    if os.path.exists(rp_path):
        with open(rp_path, encoding="utf-8", newline="") as f:
            for row in csv.DictReader(f, delimiter="\t"):
                runtime_by_block.setdefault(row["id"], {})[row["orig"]] = row["prop"]
    mdir = os.path.join(UP_A, "models")
    gen_tex = {}
    models = {}
    for dp, _, fns in os.walk(mdir):
        for f in fns:
            if f.endswith(".json"):
                p = os.path.join(dp, f)
                rel = os.path.relpath(p, mdir).replace(os.sep, "/")[:-5]
                models[rel] = read_json(p)
    garage_doors.looks(blockstates, models)
    # 26.1.2 removed the vanilla spawn egg template model; give those two items their own egg icon.
    for rel, m in models.items():
        if m.get("parent") == "minecraft:item/template_spawn_egg":
            base = os.path.basename(rel)
            m.clear()
            m["parent"] = "minecraft:item/generated"
            m["textures"] = {"layer0": "%s:item/%s" % (NS, base)}
            dgt = (150, 40, 40) if "insurgent" in base else (60, 90, 150)
            gen_tex["item/%s.png" % base] = egg_png(*dgt)
    textures_dir = os.path.join(UP_A, "textures")
    available_textures = set()
    for dp, _, fns in os.walk(textures_dir):
        for f in fns:
            rel = os.path.relpath(os.path.join(dp, f), textures_dir).replace(os.sep, "/")
            available_textures.add(rel)

    roots, problems = model_roots(blockstates, items)
    gun_roots, gun_looks = gun_parts(os.path.join(IC, "data", "fight", "gun_view.tsv"), models)
    roots |= gun_roots
    used_models = set()
    used_textures = set()
    converted = []
    stack = sorted(roots)
    while stack:
        rel = stack.pop()
        if rel in used_models:
            continue
        if rel not in models:
            problems.append(("model-file", rel, rel + ".json"))
            continue
        used_models.add(rel)
        model = models[rel]
        changed = convert_model(rel, model, textures_dir)
        if changed:
            converted.append((rel, changed[0]))
        for tex in model.get("textures", {}).values():
            if not isinstance(tex, str) or tex.startswith("#"):
                continue
            ns, path = ns_parts(tex)
            if ns == NS:
                if path + ".png" in gen_tex:
                    used_textures.add(path + ".png")
                elif path + ".png" not in available_textures:
                    problems.append(("texture", rel, tex))
                else:
                    used_textures.add(path + ".png")
                    if path + ".png.mcmeta" in available_textures:
                        used_textures.add(path + ".png.mcmeta")
            elif ns == "minecraft":
                pass
            else:
                problems.append(("texture-ext", rel, tex))
        parent = model.get("parent")
        if parent:
            ns, path = ns_parts(parent)
            if ns == NS:
                stack.append(path)

    for name in os.listdir(OUT_A) if os.path.isdir(OUT_A) else []:
        if name not in ("mesh", "site", "build"):  # made by tools/mesh/build.py, tools/worldgen_pack.py and tools/build_pack.py
            path = os.path.join(OUT_A, name)
            shutil.rmtree(path) if os.path.isdir(path) else os.remove(path)
    os.makedirs(os.path.join(OUT_A, "blockstates"), exist_ok=True)
    os.makedirs(os.path.join(OUT_A, "models"), exist_ok=True)
    os.makedirs(os.path.join(OUT_A, "items"), exist_ok=True)
    os.makedirs(os.path.join(OUT_A, "textures"), exist_ok=True)

    for bid, bs in blockstates.items():
        write_json(os.path.join(OUT_A, "blockstates", bid + ".json"),
                   rewrite_blockstate(bs, runtime_by_block.get(bid, {})))
    for rel in sorted(used_models):
        write_json(os.path.join(OUT_A, "models", rel + ".json"), models[rel])
    for it in items:
        look = {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, it["id"])}}
        if it["class"] in GUN_CLASSES:
            look["hand_animation_on_swap"] = False  # every shot changes the magazine on the item
        write_json(os.path.join(OUT_A, "items", it["id"] + ".json"), look)
    for name, look in gun_looks.items():
        write_json(os.path.join(OUT_A, "items", name + ".json"), look)
    # Pictures that pages and the screen name themselves.
    used_textures.update(t for t in available_textures if t.startswith("gui/looks/") or t in ("gui/wanted_star.png", "gui/wanted_star_off.png"))
    for rel in sorted(used_textures):
        dst = os.path.join(OUT_A, "textures", rel)
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        if rel in gen_tex:
            with open(dst, "wb") as f:
                f.write(gen_tex[rel])
        else:
            shutil.copyfile(os.path.join(textures_dir, rel), dst)

    # Armor on the body; the ballistic sets have models of their own instead of these two layers.
    for f in sorted(os.listdir(os.path.join(textures_dir, "models", "armor"))):
        name, part = f[:-4].rsplit("_layer_", 1)
        dst = os.path.join(OUT_A, "textures", "entity", "equipment", "humanoid" if part == "1" else "humanoid_leggings", name + ".png")
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copyfile(os.path.join(textures_dir, "models", "armor", f), dst)
        layer = [{"texture": "%s:%s" % (NS, name)}]
        write_json(os.path.join(OUT_A, "equipment", name + ".json"), {"layers": {"humanoid": layer, "humanoid_leggings": layer}})

    armor_parts.write(sys.modules[__name__])

    # Sounds and sound index.
    sdir = os.path.join(UP_A, "sounds")
    os.makedirs(os.path.join(OUT_A, "sounds"), exist_ok=True)
    write_json(os.path.join(OUT_A, "sounds.json"), read_json(os.path.join(UP_A, "sounds.json")))
    for f in sorted(os.listdir(sdir)):
        if f.endswith(".ogg"):
            shutil.copyfile(os.path.join(sdir, f), os.path.join(OUT_A, "sounds", f))

    # Language: real names from the registry dump, everything else from upstream.
    lang_src = os.path.join(UP_A, "lang", "en_us.json")
    lang = read_json(lang_src) if os.path.exists(lang_src) else {}
    for r in blocks:
        lang["block.%s.%s" % (NS, r["id"])] = r["name"]
    for r in items:
        lang["item.%s.%s" % (NS, r["id"])] = r["name"]
    for r in read_tsv("entities.tsv"):
        lang["entity.%s.%s" % (NS, r["id"])] = r["name"]
    for r in read_tsv("tabs.tsv"):
        lang["itemGroup.%s.%s" % (NS, r["id"])] = r["title"]
    write_json(os.path.join(OUT_A, "lang", "en_us.json"), lang)

    # Every blockstate must exist for every registered block.
    for b in blocks:
        if b["id"] not in blockstates:
            problems.append(("blockstate", b["id"], "blockstates/%s.json" % b["id"]))
    for bid in blockstates:
        if bid not in {b["id"] for b in blocks}:
            problems.append(("blockstate-extra", bid, bid))

    up_tex = sorted(x for x in available_textures if x.endswith(".png"))
    kept_tex = sorted(x for x in used_textures if x.endswith(".png"))
    return {
        "blockstates": len(blockstates),
        "models_used": len(used_models),
        "models_all": len(models),
        "textures_used": len(kept_tex),
        "textures_all": len(up_tex),
        "converted_models": converted,
        "problems": problems,
    }


# What is made here; the rest of mod/data belongs to others, such as the terrain of tools/worldgen_pack.py.
MADE = ("indcomplex/recipe", "indcomplex/loot_table", "indcomplex/tags", "indcomplex/damage_type",
        "c", "minecraft/tags/block", "minecraft/tags/item", "minecraft/tags/damage_type")


def convert_tags(ids):
    """The tags other mods and the game look things up by: c:ingots/steel, minecraft:mineable/pickaxe."""
    problems, n = [], 0
    for top in ("c/tags", "minecraft/tags/block", "minecraft/tags/item", "minecraft/tags/damage_type"):
        for dp, _, fns in os.walk(os.path.join(os.path.dirname(UP_D), top)):
            for f in sorted(fns):
                rel = os.path.relpath(os.path.join(dp, f), os.path.dirname(UP_D)).replace(os.sep, "/")
                j = read_json(os.path.join(dp, f))
                for v in j["values"]:
                    name = v if isinstance(v, str) else v["id"]
                    if name.startswith(NS + ":") and name.split(":")[1] not in ids:
                        problems.append(("tag", rel, name))
                rel = rel.replace("snow_layer_cannot_survive_on", "cannot_support_snow_layer")
                write_json(os.path.join(os.path.dirname(OUT_D), rel), j)
                n += 1
    return n, problems


def convert_data(ids):
    for made in MADE:
        shutil.rmtree(os.path.join(os.path.dirname(OUT_D), made), ignore_errors=True)
    counts = {}
    problems = []

    kinds = os.listdir(os.path.join(UP_D, "damage_type"))
    for f in kinds:
        write_json(os.path.join(OUT_D, "damage_type", f), read_json(os.path.join(UP_D, "damage_type", f)))
    counts["game_tags"], problems = convert_tags(ids | {f[:-5] for f in kinds})

    # Recipes. 26.1.2 takes inline ingredients (item id or "#tag" strings, arrays of
    # item ids) and no custom indcomplex:* result components.
    def inline_ing(v):
        if isinstance(v, dict):
            if "item" in v:
                return v["item"]
            if "tag" in v:
                return "#" + v["tag"]
        if isinstance(v, list):
            return [inline_ing(x) for x in v]
        return v

    src = os.path.join(UP_D, "recipe")
    n = 0
    for f in sorted(os.listdir(src)):
        if not f.endswith(".json"):
            continue
        j = read_json(os.path.join(src, f))
        if isinstance(j.get("key"), dict):
            j["key"] = {k: inline_ing(v) for k, v in j["key"].items()}
        if "ingredient" in j:
            j["ingredient"] = inline_ing(j["ingredient"])
        if isinstance(j.get("ingredients"), list):
            j["ingredients"] = [inline_ing(x) for x in j["ingredients"]]
        r = j.get("result")
        if isinstance(r, dict) and "components" in r:
            armor_parts.painted(r)
        # 26.1.2 renamed the vanilla chain item.
        def fix_chain(v):
            if isinstance(v, str):
                return "minecraft:iron_chain" if v == "minecraft:chain" else v
            if isinstance(v, list):
                return [fix_chain(x) for x in v]
            if isinstance(v, dict):
                return {k: fix_chain(x) for k, x in v.items()}
            return v
        j = fix_chain(j)
        write_json(os.path.join(OUT_D, "recipe", f), j)
        n += 1
    counts["recipes"] = n

    # The bullet damage type, and what it passes by: armor values, and the half second of safety after a hit
    # (the original sets that to 0 by hand).
    write_json(os.path.join(OUT_D, "damage_type", "bullet.json"), read_json(os.path.join(UP_D, "damage_type", "bullet.json")))
    for tag in ("is_projectile", "bypasses_armor", "bypasses_cooldown"):
        write_json(os.path.join(os.path.dirname(OUT_D), "minecraft", "tags", "damage_type", tag + ".json"), {"values": [NS + ":bullet"]})

    # Loot tables of the blocks that do not simply drop themselves: Marrow makes the others, see DROPS_NOTHING in mod/lib.blood.
    # Strip indcomplex:* custom data components (not registered on 26.1.2) and rename block-state properties to runtime names.
    rename = {}
    rp = os.path.join(REG, "prop_renames.tsv")
    if os.path.exists(rp):
        with open(rp, encoding="utf-8", newline="") as f:
            for row in csv.DictReader(f, delimiter="\t"):
                rename.setdefault(row["id"], {})[row["orig"]] = row["prop"]

    def clean_loot(v):
        if isinstance(v, list):
            out = []
            for x in v:
                c = clean_loot(x)
                if c is not None:
                    out.append(c)
            return out
        if isinstance(v, dict):
            if v.get("condition") == "minecraft:block_state_property" and isinstance(v.get("properties"), dict):
                bid = str(v.get("block", ""))
                if bid.startswith(NS + ":"):
                    bid = bid.split(":", 1)[1]
                mp = rename.get(bid, {})
                v["properties"] = {mp.get(k, k): val for k, val in v["properties"].items()}
            if v.get("function") == "minecraft:copy_components":
                inc = [x for x in v.get("include", []) if not str(x).startswith(NS + ":")]
                if not inc:
                    return None
                v["include"] = inc
            for k in list(v.keys()):
                c = clean_loot(v[k])
                if c is None:
                    del v[k]
                else:
                    v[k] = c
        return v

    def is_plain(pools, bid):
        pools = json.loads(json.dumps(pools).replace(', "functions": []', "").replace(', "bonus_rolls": 0', ""))
        return pools in ([], [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": NS + ":" + bid}],
                               "conditions": [{"condition": "minecraft:survives_explosion"}]}])

    src = os.path.join(UP_D, "loot_table")
    n = 0
    for dp, _, fns in os.walk(src):
        for f in sorted(fns):
            if not f.endswith(".json"):
                continue
            rel = os.path.relpath(os.path.join(dp, f), src).replace(os.sep, "/")
            j = clean_loot(read_json(os.path.join(dp, f)))
            if is_plain(j["pools"], f[:-5]) or re.search(r"_slab$|^steel_door$", f[:-5]):
                continue
            write_json(os.path.join(OUT_D, "loot_table", rel), j)
            n += 1
    counts["loot_tables"] = n

    # Tags: 20 files. Skip the stale worldgen/structure/port tag: it names indcomplex:port,
    # a custom structure registry entry that is not ported/served on 26.1.2.
    src = os.path.join(UP_D, "tags")
    n = 0
    for dp, _, fns in os.walk(src):
        for f in sorted(fns):
            if not f.endswith(".json"):
                continue
            rel = os.path.relpath(os.path.join(dp, f), src).replace(os.sep, "/")
            if rel == "worldgen/structure/port.json":
                continue
            write_json(os.path.join(OUT_D, "tags", rel), read_json(os.path.join(dp, f)))
            n += 1
    counts["tags"] = n

    return {"counts": counts, "problems": problems}


def main():
    global UP_A
    with tempfile.TemporaryDirectory() as all_assets:
        top = os.path.dirname(UP_A)
        for name in sorted(os.listdir(top), reverse=True):  # ours last, so that its lang and sound lists stay
            shutil.copytree(os.path.join(top, name), all_assets, dirs_exist_ok=True)
        UP_A = all_assets
        return convert()


def convert():
    blocks = read_tsv("blocks.tsv")
    items = read_tsv("items.tsv")
    a = convert_assets(blocks, items)
    d = convert_data({r["id"] for r in blocks + items})
    print("assets: blockstates=%d models=%d/%d textures=%d/%d converted_models=%d" % (
        a["blockstates"], a["models_used"], a["models_all"], a["textures_used"], a["textures_all"],
        len(a["converted_models"])))
    kinds = {}
    for kind, who, what in a["problems"]:
        kinds.setdefault(kind, []).append((who, what))
    for kind in sorted(kinds):
        print("MISSING %s: %d e.g. %s" % (kind, len(kinds[kind]), kinds[kind][:5]))
    print("assets missing total: %d" % len(a["problems"]))
    print("data: " + " ".join("%s=%d" % kv for kv in sorted(d["counts"].items())))
    for kind, who, what in d["problems"]:
        print("DATA PROBLEM %s %s %s" % (kind, who, what))
    return 1 if a["problems"] or d["problems"] else 0


if __name__ == "__main__":
    sys.exit(main())
