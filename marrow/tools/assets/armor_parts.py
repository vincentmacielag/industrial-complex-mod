"""Worn armor in three dimensions: the boxes of the original as item models, one for each piece and limb.

The game hangs an item model on a limb with its own zero: y down, 16 pixels a block, which is how the original
counts too, so a box keeps its numbers and only moves by the 8 pixels that an item model has its middle at.
What glows is a model of its own, for it is drawn at full light, and only while there is power.

    armor/LOOK_SLOT_LIMB[_glow | _night | _minigun | _launcher], armor/LOOK_sleeve_LIMB[_glow]

`mod\\armor_client.blood` knows the same names. LOOK is the tier, for tactical with its camo.
"""
import os
import re
import shutil

NS = "indcomplex"
CAMOS = {"black": 0x2B2B2E, "tan": 0xC8AE7A, "woodland": 0x5B7A3A, "desert": 0xD2B48C, "arctic": 0xE8EEF4}
TACTICAL = ("helmet", "carrier", "pants", "boots")
SLOTS = {"HEAD": "head", "CHEST": "chest", "LEGS": "legs", "FEET": "feet"}


def looks_of(tier):
    return [tier + "_" + c for c in CAMOS] if tier == "tactical" else [tier]


def element(mats, mat, x, y, z, w, h, d, turn=None, grow=0.0):
    """A box with the skin of a game's box folded around it, on the 64 pixels of its material in a picture of 256."""
    k = mats.index(mat)
    u, v = k % 4 * 64, k // 4 * 64

    def face(a, b, c, e):
        return {"uv": [round(q / 16, 4) for q in (u + a, v + b, u + c, v + e)], "texture": "#0"}
    out = {"from": [round(q + 8 - grow, 4) for q in (x, y, z)], "to": [round(q + 8 + grow, 4) for q in (x + w, y + h, z + d)],
           "faces": {"down": face(d, 0, d + w, d), "up": face(d + w, d, d + w + w, 0), "west": face(0, d, d, d + h),
                     "north": face(d, d, d + w, d + h), "east": face(d + w, d, d + w + d, d + h), "south": face(d + w + d, d, d + w + d + w, d + h)}}
    if turn:
        angle, at = turn
        out["rotation"] = {"origin": [round(q + 8, 4) for q in at], "axis": "z", "angle": angle}
    return out


def boxes(java, tier, mats):
    """{(slot, limb, kind): elements}, read off the source of the original by running its lines."""
    text = re.search(r"private static void %s\(B b.*?\n    \}\n" % tier, java, re.S).group(0)
    out = {}

    class B:
        slot = None

        def put(self, limb, mat, *a, kind="", turn=None):
            kind = kind or ("glow" if mat.startswith("GLOW") else "")
            out.setdefault((self.slot, limb, kind), []).append(element(mats, mat, *a, turn=turn))

        def c(self, limb, mat, *a):
            self.put(limb, mat, *a)

        def cn(self, limb, mat, *a):
            self.put(limb, mat, *a, kind="night")

        def cm(self, tag, limb, mat, *a):
            self.put(limb, mat, *a, kind={"mg": "minigun", "gl": "launcher"}[tag])

        def bi(self, limb, mat, ox, y, z, w, h, d):
            self.put(limb, mat, ox - w / 2, y, z, w, h, d)
            self.put(limb, mat, -ox - w / 2, y, z, w, h, d)

        def arm(self, mat, ox, y, z, w, h, d):
            self.put("right_arm", mat, -1 - ox - w / 2, y, z, w, h, d)
            self.put("left_arm", mat, 1 + ox - w / 2, y, z, w, h, d)

        def leg(self, mat, ox, y, z, w, h, d):
            self.put("right_leg", mat, -ox - w / 2, y, z, w, h, d)
            self.put("left_leg", mat, ox - w / 2, y, z, w, h, d)

        def r(self, limb, mat, x, y, z, w, h, d, rx, ry, rz, px, py, pz):
            assert rx == 0 and ry == 0, "a box turned another way than about z"
            self.put(limb, mat, x, y, z, w, h, d, turn=(rz, (px, py, pz)))

    code, inside = [], False
    for line in text.splitlines()[1:]:
        line = re.sub(r"//.*", "", line).strip()
        line = re.sub(r"\bM\.(\w+)", r"'\1'", re.sub(r"(?<=\d)f\b", "", line))
        loop = re.match(r"for \(int i = 0; i < (\d+); i\+\+\) (.*)", line)
        case = re.match(r"case (\w+) -> \{", line)
        if case:
            code.append("b.slot = %r" % SLOTS[case.group(1)])
        elif loop and loop.group(2) == "{":
            code.append("for i in range(%s):" % loop.group(1))
            inside = True
        elif loop:
            code.append("for i in range(%s): %s" % loop.groups())
        elif line == "}":
            inside = False
        elif line.startswith(("b.", "float ")):
            code.append(" " * inside + line.replace("float ", ""))
        elif line and line not in ("switch (s) {", "default -> {}"):
            raise SystemExit("armor: a line nobody reads: " + line)
    exec("\n".join(code).replace(";", ""), {"b": B()})
    return out


def sleeves(tier, mats):
    """What the wearer sees on their own arm, as `ArmorModel.sleeve` has it."""
    out = {}
    cloth = tier in ("ballistic", "tactical")
    for limb, x, gx in (("right_arm", -3, -3.55), ("left_arm", -1, 2.35)):
        out[limb, ""] = [element(mats, "FABRIC" if cloth else "PLATE_DARK", x, -2, -2, 4, 8, 4, grow=0.3),
                         element(mats, "METAL" if tier == "exo" else "WEBBING" if cloth else "PLATE", x, 4.6, -2, 4, 1.4, 4, grow=0.5)]
        if tier == "exo":
            out[limb, "glow"] = [element(mats, "GLOW_A", gx, 0.5, -1, 1.2, 4.5, 2)]
    return out


def armor_parts(java):
    """(models by path, item definitions by name, looks whose picture they need)."""
    mats = re.search(r"enum M \{\s*([A-Z_, ]+);", java).group(1).replace(" ", "").split(",")
    models, items, pictures = {}, {}, []
    for tier in ("ballistic", "tactical", "eod", "exo"):
        parts = {"%s_%s%s" % (slot, limb, kind and "_" + kind): e for (slot, limb, kind), e in boxes(java, tier, mats).items()}
        parts.update({"sleeve_%s%s" % (limb, kind and "_" + kind): e for (limb, kind), e in sleeves(tier, mats).items()})
        for n, look in enumerate(looks_of(tier)):
            pictures.append(look)
            skin = {"0": "%s:item/armor/%s" % (NS, look), "particle": "%s:item/armor/%s" % (NS, look)}
            for part, elements in parts.items():
                name = "armor/%s_%s" % (look, part)
                # The other camos are the first one in another picture.
                models["item/" + name] = {"parent": "%s:item/armor/%s_%s" % (NS, looks_of(tier)[0], part), "textures": skin} if n else {"textures": skin, "elements": elements}
                items[name] = {"model": {"type": "minecraft:model", "model": "%s:item/%s" % (NS, name)}}
    # In a slot a tactical piece shows its cloth in the colour it was painted.
    for piece in TACTICAL:
        def dyed(colour):
            return {"type": "minecraft:model", "model": "%s:item/tactical_%s" % (NS, piece),
                    "tints": [{"type": "minecraft:constant", "value": 0xFFFFFF}, {"type": "minecraft:constant", "value": colour}]}
        items["tactical_" + piece] = {"model": {"type": "minecraft:select", "property": "minecraft:custom_model_data", "index": 0,
                                                "cases": [{"when": c, "model": dyed(k)} for c, k in CAMOS.items() if c != "black"], "fallback": dyed(CAMOS["black"])}}
    return models, items, pictures


def painted(result):
    """What a painted piece carries in place of the original's own camo component: its look when worn and in a slot."""
    camo = result.pop("components")["%s:camo" % NS]
    slot, sound = dict(zip(TACTICAL, ("head", "chest", "legs", "feet")))[result["id"].rsplit("_", 1)[1]], "minecraft:item.armor.equip_chain"
    result["components"] = {"minecraft:equippable": {"slot": slot, "equip_sound": sound, "asset_id": "%s:tactical_%s" % (NS, camo)},
                            "minecraft:custom_model_data": {"strings": [camo]}}


def write(c):
    """Writes all of it below the mod's assets; `c` is the module `convert`."""
    with open(os.path.join(c.ROOT, "ref", "ic-src", "src", "main", "java", "net", "indcomplex", "client", "armor", "ArmorModels.java"), encoding="utf-8") as f:
        models, items, pictures = armor_parts(f.read())
    for rel, m in models.items():
        c.write_json(os.path.join(c.OUT_A, "models", rel + ".json"), m)
    for name, look in items.items():
        c.write_json(os.path.join(c.OUT_A, "items", name + ".json"), look)
    os.makedirs(os.path.join(c.OUT_A, "textures", "item", "armor"), exist_ok=True)
    for look in pictures:
        shutil.copyfile(os.path.join(c.UP_A, "textures", "armor", look + ".png"), os.path.join(c.OUT_A, "textures", "item", "armor", look + ".png"))
    print("armor models=%d boxes=%d pictures=%d" % (len(models), sum(len(m.get("elements", ())) for m in models.values()), len(pictures)))


if __name__ == "__main__":
    # The armor files and the recipes of painted pieces only; `convert.py` writes them along with all others.
    import sys
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import convert
    write(convert)
    for piece in TACTICAL:
        for camo in CAMOS:
            name = "tactical_%s_%s.json" % (piece, camo)
            ours, theirs = os.path.join(convert.OUT_D, "recipe", name), convert.read_json(os.path.join(convert.UP_D, "recipe", name))
            j = convert.read_json(ours)
            painted(theirs["result"])
            j["result"] = theirs["result"]
            convert.write_json(ours, j)
