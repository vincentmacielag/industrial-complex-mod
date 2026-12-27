#!/usr/bin/env python3
"""How everything that is worn looks on a body (equipment assets). Which item has which look stands in data/registry/items.tsv.

The original draws its four armor tiers as boxes of their own. Marrow has no call that ties a model to
a player's limbs, so here the same materials are laid on the game's own armor shape."""
import json, os, shutil
from PIL import Image

IC = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
UP = os.path.join(IC, "..", "ref", "ic-src", "src", "main", "resources", "assets", "indcomplex", "textures")
OUT = os.path.join(IC, "mod", "assets", "indcomplex")
LOOKS = ["aluminum", "ballistic", "eod", "exo", "hard_hat", "space_suit", "steel"] + ["tactical_" + c for c in ("black", "tan", "woodland", "desert", "arctic")]
MATERIALS = "PLATE PLATE_DARK FABRIC WEBBING TRIM METAL GLOW_A GLOW_B VISOR RUBBER ACCENT PIPE CHROME VENT PAD LIGHT".split()


def tier_layers(tier, atlas):
    def paint(img, material, box):
        m = MATERIALS.index(material)
        tile = atlas.crop((m % 4 * 64, m // 4 * 64, m % 4 * 64 + 64, m // 4 * 64 + 64)).resize((32, 32), Image.LANCZOS)
        x0, y0, x1, y1 = box
        img.paste(tile.crop((0, 0, x1 - x0, y1 - y0)), (x0, y0))
    outer, legs = Image.new("RGBA", (64, 32)), Image.new("RGBA", (64, 32))
    closed = tier in ("eod", "exo")
    cloth = "PLATE_DARK" if closed else "FABRIC"
    # head: top, then the four sides
    paint(outer, "PLATE", (8, 0, 24, 8))
    paint(outer, "PLATE", (0, 8, 32, 16 if closed else 13))
    paint(outer, "PLATE_DARK", (0, 12, 8, 13)); paint(outer, "PLATE_DARK", (16, 12, 32, 13))
    if closed:
        paint(outer, "VISOR", (9, 10, 15, 13))
        if tier == "exo": paint(outer, "GLOW_A", (9, 11, 15, 12))
    else:
        outer.paste((0, 0, 0, 0), (8, 11, 16, 16))
    # body: shoulders, sides, front and back
    paint(outer, "WEBBING", (20, 16, 36, 20)); paint(outer, cloth, (16, 20, 40, 32))
    paint(outer, "PLATE", (21, 21, 27, 28)); paint(outer, "PLATE", (33, 21, 39, 28))
    paint(outer, "WEBBING", (16, 29, 40, 31))
    if tier == "exo": paint(outer, "GLOW_A", (23, 23, 25, 25))
    elif tier != "eod": paint(outer, "ACCENT", (22, 22, 24, 23))
    # arms: shoulder plate and sleeve
    paint(outer, "PLATE", (44, 16, 52, 20)); paint(outer, "PLATE", (40, 20, 56, 24)); paint(outer, cloth, (40, 24, 56, 32 if closed else 27))
    # boots
    paint(outer, "RUBBER", (0, 27, 16, 32)); paint(outer, "PLATE", (4, 28, 8, 30)); paint(outer, "RUBBER", (8, 16, 12, 20))
    # leggings
    paint(legs, "WEBBING", (16, 27, 40, 32)); paint(legs, cloth, (0, 20, 16, 32)); paint(legs, cloth, (4, 16, 8, 20))
    paint(legs, "PLATE", (4, 25, 8, 28)); paint(legs, "PLATE_DARK", (0, 24, 16, 25))
    return outer, legs


def main():
    for sub in ("humanoid", "humanoid_leggings"):
        os.makedirs(os.path.join(OUT, "textures", "entity", "equipment", sub), exist_ok=True)
    os.makedirs(os.path.join(OUT, "equipment"), exist_ok=True)
    for a in LOOKS:
        dst = [os.path.join(OUT, "textures", "entity", "equipment", s, a + ".png") for s in ("humanoid", "humanoid_leggings")]
        atlas = os.path.join(UP, "armor", a + ".png")
        if os.path.exists(atlas):
            for img, path in zip(tier_layers(a.split("_")[0], Image.open(atlas).convert("RGBA")), dst):
                img.save(path)
        else:
            for n, path in enumerate(dst):
                shutil.copyfile(os.path.join(UP, "models", "armor", "%s_layer_%d.png" % (a, n + 1)), path)
        layer = [{"texture": "indcomplex:" + a}]
        # Tactical armor is black until it is painted.
        for name in [a] + ["tactical"] * (a == "tactical_black"):
            with open(os.path.join(OUT, "equipment", name + ".json"), "w", encoding="utf-8", newline="\n") as f:
                json.dump({"layers": {"humanoid": layer, "humanoid_leggings": layer}}, f, separators=(",", ":"))
                f.write("\n")
    print("looks=%d" % len(LOOKS))


if __name__ == "__main__":
    main()
