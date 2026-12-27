"""Gun items out of parts: body, bolt, magazine and what is fitted to them.

A gun in a hand, on the ground or in a frame shows all its parts at once; which camo and attachments
comes from the strings of `minecraft:custom_model_data` ([camo, optic, muzzle, under], first flag = extended
magazine). First person draws the parts one by one through `minecraft:item_model`, so that they can move.
"""
import csv
import os
import struct

NS = "indcomplex"
CAMOS = ("black", "tan", "woodland", "desert", "arctic", "carbon")
FITTED = (("optic", "optic", ("red_dot_sight", "holo_sight", "scope_4x", "scope_8x")),
          ("muzzle", "muzzle_mount", ("suppressor", "compensator")),
          ("under", "under", ("vertical_grip", "laser_module")))


def fbits(v):
    return struct.unpack("<f", struct.pack("<i", int(v)))[0]


def model(path, **more):
    return dict({"type": "minecraft:model", "model": "%s:%s" % (NS, path)}, **more)


def gun_parts(table, models):
    """Adds the models guns need to `models`; gives (models to keep, item definitions by name)."""
    with open(table, encoding="utf-8", newline="") as f:
        guns = list(csv.DictReader(f, delimiter="\t"))
    roots, looks = set(), {}
    for _, _, atts in FITTED:
        for a in atts:
            looks["att/" + a] = {"model": model("item/att/" + a)}
            roots.add("item/att/" + a)
    for g in guns:
        gid = g["gun"]
        px = {k: [fbits(v) for v in g[k].split(",")] for k in ("grip_r", "optic", "muzzle_mount", "under")}
        s = fbits(g["scale_bits"]) * 16.0

        def about(scale, move=None, turn=0):
            return {"rotation": [0, turn, 0], "translation": move or [0, 0, 0], "scale": [round(scale, 5)] * 3}
        hand = about(s * 0.75, [round(-s * 0.75 * (v - 8.0), 4) for v in px["grip_r"]])
        display = {"thirdperson_righthand": hand, "thirdperson_lefthand": hand, "ground": about(s * 0.42, [0, 1.92, 0]),
                   "fixed": about(0.92 / 2.9, turn=-90), "on_shelf": about(0.92 / 2.9, turn=-90)}

        def part(name):
            rel = "item/gun/%s_%s" % (gid, name)
            if rel not in models:
                return None
            models[rel]["display"] = display
            roots.add(rel)
            looks["gun/%s_%s" % (gid, name)] = {"model": model(rel)}
            return model(rel)

        def painted(name):
            plain = part(name)
            cases = [{"when": c, "model": m} for c in CAMOS for m in [part("%s__%s" % (name, c))] if m]
            return {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0, "cases": cases, "fallback": plain} if cases else plain

        shown = [m for m in (painted("body"), painted("bolt")) if m]
        mag, magx = part("mag"), part("magx")
        if mag and g["has_mag"] == "1":
            shown.append({"type": "minecraft:condition", "property": "minecraft:custom_model_data", "index": 0, "on_true": magx, "on_false": mag} if magx else mag)
        for i, (kind, mount, atts) in enumerate(FITTED):
            if (kind == "optic" and g["optic_ok"] != "1") or (kind == "under" and g["under_ok"] != "1"):
                continue
            off = [round((v - 8.0) / 16.0, 5) for v in px[mount]]
            cases = []
            for a in atts:
                rel = "item/gun/%s_with_%s" % (gid, a)
                models[rel] = {"parent": "%s:item/att/%s" % (NS, a), "display": display}
                roots.add(rel)
                cases.append({"when": a, "model": model(rel, transformation={
                    "translation": off, "left_rotation": [0, 0, 0, 1], "scale": [1, 1, 1], "right_rotation": [0, 0, 0, 1]})})
            shown.append({"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": i + 1, "cases": cases,
                          "fallback": {"type": "minecraft:empty"}})
        looks[gid] = {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
                                "cases": [{"when": "gui", "model": model("item/gun/%s_icon" % gid)}],
                                "fallback": {"type": "minecraft:composite", "models": shown}},
                      "hand_animation_on_swap": False}  # every shot changes the magazine on the item
        roots.add("item/gun/%s_icon" % gid)
    return roots, looks


def main():
    """Writes the gun files only; `convert.py` writes them along with all others."""
    import shutil
    import convert as c
    up = os.path.join(c.UP_A, "models")
    models = {}
    for sub in ("gun", "att"):
        for f in os.listdir(os.path.join(up, "item", sub)):
            models["item/%s/%s" % (sub, f[:-5])] = c.read_json(os.path.join(up, "item", sub, f))
    roots, looks = gun_parts(os.path.join(c.IC, "data", "fight", "gun_view.tsv"), models)
    for rel in sorted(roots):
        m = models[rel]
        c.convert_model(rel, m, os.path.join(c.UP_A, "textures"))
        c.write_json(os.path.join(c.OUT_A, "models", rel + ".json"), m)
        for tex in m.get("textures", {}).values():
            path = tex.split(":")[-1] + ".png"
            dst = os.path.join(c.OUT_A, "textures", path)
            if not tex.startswith("#") and not os.path.exists(dst):
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.copyfile(os.path.join(c.UP_A, "textures", path), dst)
    for name, look in looks.items():
        c.write_json(os.path.join(c.OUT_A, "items", name + ".json"), look)
    print("gun models=%d items=%d" % (len(roots), len(looks)))


if __name__ == "__main__":
    import sys
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    main()