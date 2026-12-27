"""Packs the models of the guns and what is fitted to them for the picture on the gunsmith bench (`mod/gun_show.blood`).

    python -I tools/assets/gun_show.py            writes data/fight/gun_show.bin
    python -I tools/assets/gun_show.py OUT.png    also draws a sheet as a check

A part is its name and its boxes. A box: from and to (6 x i16, thousandths of a model pixel), the turn about z in half
degrees and its middle (4 x i16), then for north, south, west, east, up and down where the face lies in the texture
(u, v, wide, high in texels). The texture follows, 256 x 256 RGB.
"""
import csv
import json
import math
import os
import struct
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
IC = os.path.dirname(os.path.dirname(HERE))
ASSETS = os.path.join(IC, "mod", "assets", "indcomplex")
OUT = os.path.join(ASSETS, "data", "fight", "gun_show.bin")
FACES = ("north", "south", "west", "east", "up", "down")
SIDE = 256


def milli(v):
    n = round(v * 1000)
    assert abs(n - v * 1000) < 0.01 and -32768 <= n <= 32767, v
    return n


def read_parts():
    out = {}
    for sub in ("gun", "att"):
        folder = os.path.join(ASSETS, "models", "item", sub)
        for f in sorted(os.listdir(folder)):
            with open(os.path.join(folder, f), encoding="utf-8") as h:
                m = json.load(h)
            if "elements" not in m:
                continue  # an icon, or an attachment again with the size of one gun
            assert set(m["textures"].values()) == {"indcomplex:item/gun/parts"}, f
            boxes = []
            for e in m["elements"]:
                r = e.get("rotation", {"angle": 0, "axis": "z", "origin": [0, 0, 0]})
                assert r["axis"] == "z" and not r.get("rescale") and set(e["faces"]) == set(FACES), f
                uv = []
                for face in FACES:
                    t = [v * SIDE / 16 for v in e["faces"][face]["uv"]]
                    w = [round(v) for v in t]
                    assert max(abs(a - b) for a, b in zip(t, w)) < 0.02 and not e["faces"][face].get("rotation"), (f, t)
                    uv.append((w[0], w[1], w[2] - w[0], w[3] - w[1]))
                boxes.append(([milli(v) for v in e["from"] + e["to"]], [round(r["angle"] * 2)] + [milli(v) for v in r["origin"]], uv))
            out[sub + "/" + f[:-5]] = boxes
    return out


def pack(parts, rgb):
    raw = struct.pack("<I", len(parts))
    for name, boxes in parts.items():
        raw += struct.pack("<B", len(name)) + name.encode() + struct.pack("<H", len(boxes))
        for ends, turn, uv in boxes:
            raw += struct.pack("<10h", *ends, *turn) + b"".join(struct.pack("<4B", *f) for f in uv)
    return raw + rgb


# ---- the check: the same drawing as in Blood, slow and plain ----

SCALE = 0.92 / 2.9 / 16 * 135  # GUI pixels of a model pixel, as in the original
LIGHTS = None


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def rx(a):
    return [[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]]


def ry(a):
    return [[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]]


def lights():
    """The two lights of the game's 3D items in a screen, y down."""
    m = mul([[1, 0, 0], [0, -1, 0], [0, 0, 1]], mul(mul(ry(1.0821041), rx(3.2375858)), mul(ry(-math.pi / 8), rx(math.pi * 3 / 4))))
    out = []
    for v in ((0.2, 1.0, -0.7), (-0.2, 1.0, 0.7)):
        n = math.sqrt(sum(c * c for c in v))
        out.append([sum(m[i][k] * v[k] / n for k in range(3)) for i in range(3)])
    return out


def corners(ends):
    (x0, y0, z0, x1, y1, z1) = [v / 1000 for v in ends]
    w, h, d = x1 - x0, y1 - y0, z1 - z0
    return (((x1, y1, z0), (-w, 0, 0), (0, -h, 0), (0, 0, -1)), ((x0, y1, z1), (w, 0, 0), (0, -h, 0), (0, 0, 1)),
            ((x0, y1, z0), (0, 0, d), (0, -h, 0), (-1, 0, 0)), ((x1, y1, z1), (0, 0, -d), (0, -h, 0), (1, 0, 0)),
            ((x0, y1, z0), (w, 0, 0), (0, 0, d), (0, 1, 0)), ((x0, y0, z1), (w, 0, 0), (0, 0, -d), (0, -1, 0)))


def draw(shown, rgb, degrees, wide, high, k, ground=(0x12, 0x16, 0x1D)):
    """`shown` is a list of (boxes, offset). Gives the pixels and how many the gun covers."""
    pix = bytearray(bytes(ground) * (wide * high))
    deep = [-1e9] * (wide * high)
    m = mul([[k, 0, 0], [0, -k, 0], [0, 0, k]], mul(rx(math.radians(-12)), ry(math.radians(degrees - 90))))
    ls = lights()
    covered = set()
    for boxes, off in shown:
        for ends, turn, uv in boxes:
            a = math.radians(turn[0] / 2)
            ca, sa = math.cos(a), math.sin(a)
            mid = [v / 1000 for v in turn[1:]]

            def spin(p, about):
                x, y = p[0] - about[0], p[1] - about[1]
                return (about[0] + x * ca - y * sa, about[1] + x * sa + y * ca, p[2])

            def place(p):
                return [sum(m[i][j] * p[j] for j in range(3)) for i in range(3)]
            for (o, du, dv, n), (u0, v0, uw, vh) in zip(corners(ends), uv):
                nn = place(spin(n, (0, 0)))
                if nn[2] <= 0:
                    continue
                o = spin(o, mid)
                o = place([o[i] + off[i] - 8 for i in range(3)])
                du, dv = place(spin(du, (0, 0))), place(spin(dv, (0, 0)))
                ox, oy = o[0] + wide / 2, o[1] + high / 2
                det = du[0] * dv[1] - du[1] * dv[0]
                if abs(det) < 1e-4:
                    continue
                shade = min(1.0, 0.4 + 0.6 * sum(max(0.0, sum(l[i] * nn[i] / k for i in range(3))) for l in ls))
                xs = [ox, ox + du[0], ox + dv[0], ox + du[0] + dv[0]]
                ys = [oy, oy + du[1], oy + dv[1], oy + du[1] + dv[1]]
                for y in range(max(0, math.floor(min(ys))), min(high, math.ceil(max(ys)) + 1)):
                    for x in range(max(0, math.floor(min(xs))), min(wide, math.ceil(max(xs)) + 1)):
                        px, py = x + 0.5 - ox, y + 0.5 - oy
                        s, t = (px * dv[1] - py * dv[0]) / det, (py * du[0] - px * du[1]) / det
                        if not (0 <= s < 1 and 0 <= t < 1):
                            continue
                        z, i = o[2] + s * du[2] + t * dv[2], y * wide + x
                        if z <= deep[i]:
                            continue
                        deep[i] = z
                        at = ((v0 + int(t * vh)) * SIDE + u0 + int(s * uw)) * 3
                        pix[i * 3:i * 3 + 3] = bytes(int(rgb[at + c] * shade) for c in range(3))
                        covered.add(i)
    return bytes(pix), covered


def fbits(v):
    return struct.unpack("<f", struct.pack("<i", int(v)))[0]


def guns():
    with open(os.path.join(IC, "data", "fight", "gun_view.tsv"), encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def fitted(parts, g, camo="", optic="", muzzle="", under="", ext=False):
    name, tail = g["gun"], "__" + camo if camo else ""
    out = [(parts["gun/%s_%s%s" % (name, p, tail)], (0, 0, 0)) for p in ("body", "bolt") if "gun/%s_%s%s" % (name, p, tail) in parts]
    if g["has_mag"] == "1":
        out.append((parts["gun/%s_%s" % (name, "magx" if ext else "mag")], (0, 0, 0)))
    for what, mount, ok in ((optic, "optic", g["optic_ok"] == "1"), (muzzle, "muzzle_mount", True), (under, "under", g["under_ok"] == "1")):
        if what and ok:
            out.append((parts["att/" + what], tuple(fbits(v) - 8 for v in g[mount].split(","))))
    return out


def reach(shown):
    """How far a gun gets from the middle of its picture, in model pixels: to the side at any turn, and up or down."""
    side = up = 0
    for boxes, off in shown:
        for ends, _, _ in boxes:
            for i in range(8):
                p = [ends[a + 3 * (i >> a & 1)] / 1000 + off[a] - 8 for a in range(3)]
                r = math.hypot(p[0], p[2])
                side, up = max(side, r), max(up, abs(p[1]) * math.cos(math.radians(12)) + r * math.sin(math.radians(12)))
    return side, up


def main():
    from PIL import Image
    image = Image.open(os.path.join(ASSETS, "textures", "item", "gun", "parts.png")).convert("RGBA")
    assert image.size == (SIDE, SIDE)
    alpha = image.getchannel("A").tobytes()
    parts = read_parts()
    for name, boxes in parts.items():
        for _, _, uv in boxes:
            for u, v, w, h in uv:
                assert w > 0 and h > 0 and all(alpha[y * SIDE + x] == 255 for y in range(v, v + h) for x in range(u, u + w)), name
    rgb = image.convert("RGB").tobytes()
    raw = pack(parts, rgb)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "wb") as f:
        f.write(raw)
    print("%d parts, %d boxes, %d bytes" % (len(parts), sum(len(b) for b in parts.values()), len(raw)))
    if len(sys.argv) < 2:
        return
    full = dict(optic="scope_8x", muzzle="suppressor", under="vertical_grip", ext=True)
    all_guns = guns()
    far = [(g["gun"], [round(v * SCALE, 1) for v in reach(fitted(parts, g, **full))]) for g in all_guns]
    print("furthest, GUI pixels from the middle:", max(f[1][0] for f in far), max(f[1][1] for f in far), max(far, key=lambda f: f[1][0]))
    print("lights", lights())
    wide, high = 384, 200
    sheet = Image.new("RGB", (wide * 4, high * 4))
    pick = [g for g in all_guns if g["gun"] in ("assault_rifle", "service_pistol", "anti_materiel_rifle", "combat_shotgun")]
    for row, g in enumerate(pick):
        for col, (deg, more) in enumerate(((0, {}), (60, full), (135, dict(camo="woodland", optic="holo_sight")), (200, dict(camo="arctic", muzzle="compensator")))):
            pix, covered = draw(fitted(parts, g, **more), rgb, deg, wide, high, SCALE * 2)
            sheet.paste(Image.frombytes("RGB", (wide, high), pix), (col * wide, row * high))
            print(g["gun"], deg, len(covered), [round(sum(pix[i * 3 + c] for i in covered) / len(covered), 2) for c in range(3)])
    sheet.save(sys.argv[1])


if __name__ == "__main__":
    main()
