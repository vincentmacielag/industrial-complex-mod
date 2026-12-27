"""people.py: packs everything people are drawn from into mod/assets/indcomplex/data/mesh/people.bin and their names into
mesh/people_names.blood. Skins, armor boxes and guns come from the original's files.

people.bin, little endian:
  "ICF2", u16 skins, u16 outfits, u16 shapes, u16 gear width, u16 gear height, u16 0
  one u32 per picture (skins, outfits, gear): where it starts
  per shape: u32 start, u16 vertices, u16 indices, 3 f32 left hand, 3 f32 muzzle (guns only, from the right hand)
  picture: u8 colours - 1, that many RGBA, then u32 runs, the colour (u8) of every run, the length (u8) of every run
  shape: i16 x y z in 1/128 pixel, i8 x 2 normal, u16 u v, u8 bone, u8 second bone, u8 share of the second, then u16 indices; by
  columns, first all x, low bytes before high bytes, each number as what it is more than the one before
A person looks along +z, right is -x, 16 pixels to 15/16 of a block, feet at 0. Bones: see mesh/person.blood.
"""
import json, math, os, re, struct, sys
import numpy as np
from PIL import Image
import build

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(os.path.dirname(ROOT), 'ref', 'ic-src', 'src', 'main')
PICTURES = os.path.join(SRC, 'resources', 'assets', 'indcomplex', 'textures')
MODELS = os.path.join(SRC, 'resources', 'assets', 'indcomplex', 'models', 'item', 'gun')
JAVA = os.path.join(SRC, 'java', 'net', 'indcomplex', 'client')

HIPS, CHEST, HEAD, ARM_R, FORE_R, ARM_L, FORE_L, LEG_R, SHIN_R, LEG_L, SHIN_L = range(11)
WAIST, ELBOW, KNEE = 14.0, 17.5, 6.0
TIERS = ['ballistic', 'tactical', 'eod', 'exo', 'space']
CAMOS = ['ballistic', 'eod', 'exo', 'tactical_black', 'tactical_woodland', 'tactical_tan', 'tactical_desert', 'tactical_arctic']
TILE = 256


# Where the numbers of a corner lie in its 16 bytes, and how wide they are.
COLUMNS = [(0, 2), (2, 2), (4, 2), (6, 1), (7, 1), (8, 2), (10, 2), (12, 1), (13, 1), (14, 1)]


def steps(column, wide):
    numbers = np.ascontiguousarray(column).view('<u%d' % wide).ravel()
    return np.diff(numbers, prepend=numbers.dtype.type(0)).view(np.uint8).reshape(-1, wide).T.tobytes()


class Shape:
    def __init__(self):
        self.verts, self.index, self.left, self.muzzle = [], [], (0, 0, 0), (0, 0, 0)

    def quad(self, pts, uvs, bones):
        """`pts` run counterclockwise seen from outside; `bones` gives (bone, second, share) for a point."""
        n = np.cross(np.subtract(pts[1], pts[0]), np.subtract(pts[2], pts[0]))
        size = np.linalg.norm(n)
        if size < 1e-9:
            return
        n = n / size
        middle = np.mean(uvs, 0)
        base = len(self.verts)
        for p, uv in zip(pts, uvs):
            uv = np.array(uv) + np.sign(middle - uv) * 0.0002    # keeps clear of the neighbour's pixels
            self.verts.append((p, n, uv, bones(p)))
        self.index += [base, base + 1, base + 2, base, base + 2, base + 3]

    def pack(self):
        rows = bytearray()
        for p, n, uv, (a, b, w) in self.verts:
            o = n / np.abs(n).sum()
            x, y = o[0], o[1]
            if n[2] < 0:
                x, y = (1 - abs(o[1])) * (1 if o[0] >= 0 else -1), (1 - abs(o[0])) * (1 if o[1] >= 0 else -1)
            rows += struct.pack('<3h2b2H4B', *(round(float(v) * 128) for v in p), round(x * 127), round(y * 127),
                               *(max(0, min(65535, round(float(v) * 65535))) for v in uv), a, b, round(w * 255), 0)
        assert len(self.verts) < 65536
        # By columns, each number as what it is more than the one before: a third of what rows take in the file.
        return b''.join(steps(np.frombuffer(bytes(rows), np.uint8).reshape(-1, 16)[:, at:at + wide], wide) for at, wide in COLUMNS) + steps(np.array(self.index, '<u2').view(np.uint8).reshape(-1, 2), 2)


def bend(upper, lower, joint):
    """Softly from one bone to the next around a joint's height."""
    def at(p):
        t = min(1.0, max(0.0, (joint + 1.5 - p[1]) / 3.0))
        return (upper, lower, t)
    return at


def rigid(bone):
    return lambda p: (bone, bone, 0.0)


def box(shape, lo, hi, u, v, size, bones, rings=(), grow=0.0, uv_size=None):
    """A box with the game's own layout of a box picture. `size` is the picture's edge, `rings` are cuts across y."""
    lo, hi = np.array(lo, float), np.array(hi, float)
    w, h, d = uv_size if uv_size is not None else hi - lo
    lo, hi = lo - grow, hi + grow
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    cuts = [y1] + sorted((r for r in rings if y0 + 0.1 < r < y1 - 0.1), reverse=True) + [y0]
    uv = lambda a, b: (a / size, b / size)
    for top, low in zip(cuts, cuts[1:]):
        vt, vl = (v + d + (y1 - y) / (y1 - y0) * h for y in (top, low))
        side = lambda a, b, ua, ub: shape.quad([(a[0], low, a[1]), (b[0], low, b[1]), (b[0], top, b[1]), (a[0], top, a[1])],
                                               [uv(ua, vl), uv(ub, vl), uv(ub, vt), uv(ua, vt)], bones)
        side((x0, z0), (x0, z1), u, u + d)
        side((x0, z1), (x1, z1), u + d, u + d + w)
        side((x1, z1), (x1, z0), u + d + w, u + 2 * d + w)
        side((x1, z0), (x0, z0), u + 2 * d + w, u + 2 * d + 2 * w)
    a, b = u + d, u + d + w
    shape.quad([(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], [uv(a, v + d), uv(b, v + d), uv(b, v), uv(a, v)], bones)
    a, b = b, b + w
    shape.quad([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], [uv(a, v), uv(b, v), uv(b, v + d), uv(a, v + d)], bones)


def rings(joint):
    return (joint + 1.5, joint, joint - 1.5)


def body():
    s = Shape()
    chest = bend(CHEST, HIPS, WAIST)
    arm = (bend(ARM_R, FORE_R, ELBOW), bend(ARM_L, FORE_L, ELBOW))
    leg = (bend(LEG_R, SHIN_R, KNEE), bend(LEG_L, SHIN_L, KNEE))
    for over, grow in ((0, 0.0), (1, 0.25)):
        box(s, (-4, 24, -4), (4, 32, 4), 32 * over, 0, 64, rigid(HEAD), grow=0.5 * over)
        box(s, (-4, 12, -2), (4, 24, 2), 16, 16 + 16 * over, 64, chest, rings(WAIST), grow or 0.03)
        for x, u, v, b in ((-8, 40, 16 + 16 * over, arm[0]), (4, 32 + 16 * over, 48, arm[1])):
            box(s, (x, 12, -2), (x + 4, 24, 2), u, v, 64, b, rings(ELBOW), grow or -0.02)
        for x, u, v, b in ((-4, 0, 16 + 16 * over, leg[0]), (0, 16 - 16 * over, 48, leg[1])):
            box(s, (x, 0, -2), (x + 4, 12, 2), u, v, 64, b, rings(KNEE), grow - 0.01 if grow else 0.0)
    return s


def armor(java, tier):
    """The boxes of the original's armor, all four pieces, and those that glow a second time a little larger."""
    names = re.search(r'enum M \{\s*([A-Z_, ]+);', java).group(1).replace(' ', '').split(',')
    text = re.search(r'private static void %s\(B b.*?\n    \}\n' % tier, java, re.S).group(0)
    # the two small loops of the source written out
    text = re.sub(r'for \(int i = 0; i < 3; i\+\+\) (b\.c\(.*?\);)', lambda m: '\n'.join(m.group(1).replace('i * 2.6f', str(i * 2.6)) for i in range(3)), text)
    def loop(m):
        out = []
        for i in range(3):
            x = -3.1 + i * 2.1
            out.append(m.group(1).replace('x - 0.05f', str(x - .05)).replace('x + 0.7f', str(x + .7)).replace(' x,', f' {x},'))
        return '\n'.join(out)
    text = re.sub(r'for \(int i = 0; i < 3; i\+\+\) \{.*?\n(.*?)\n                \}', loop, text, flags=re.S)
    solid, glow = Shape(), Shape()
    at = {'head': (0, 24), 'body': (0, 24), 'right_arm': (-5, 22), 'left_arm': (5, 22), 'right_leg': (-2, 12), 'left_leg': (2, 12)}
    limb = {'right_arm': (ARM_R, FORE_R, ELBOW), 'left_arm': (ARM_L, FORE_L, ELBOW),
            'right_leg': (LEG_R, SHIN_R, KNEE), 'left_leg': (LEG_L, SHIN_L, KNEE), 'body': (CHEST, HIPS, WAIST)}
    count = 0

    def put(part, mat, x, y, z, w, h, d, turn=None):
        nonlocal count
        count += 1
        px, py = at[part]
        lo, hi = (px + x, py - y - h, -z - d), (px + x + w, py - y, -z)
        k = names.index(mat)
        if part == 'head':
            bones, cuts = rigid(HEAD), ()
        else:
            upper, lower, joint = limb[part]
            if lo[1] < joint - 2.6 and hi[1] > joint + 2.6 and part != 'body' or mat == 'FABRIC' and part == 'body':
                bones, cuts = bend(upper, lower, joint), rings(joint)
            else:
                bones, cuts = rigid(upper if (lo[1] + hi[1]) / 2 > joint - (1.5 if part == 'body' else 0) else lower), ()
        for shape in (solid, glow) if mat.startswith('GLOW') else (solid,):
            first = len(shape.verts)
            box(shape, lo, hi, k % 4 * 64, k // 4 * 64, TILE, bones, cuts, 0.03 if shape is glow else 0.0)
            if turn:
                rz, (cx, cy) = math.radians(turn[0]), (px + turn[1], py - turn[2])
                c, sn = math.cos(-rz), math.sin(-rz)
                spin = lambda q, o: (o[0] + (q[0] - o[0]) * c - (q[1] - o[1]) * sn, o[1] + (q[0] - o[0]) * sn + (q[1] - o[1]) * c, q[2])
                for i in range(first, len(shape.verts)):
                    p, n, uv, b = shape.verts[i]
                    shape.verts[i] = (spin(p, (cx, cy)), np.array(spin(n, (0, 0))), uv, b)

    for call, args in re.findall(r'b\.(c|cn|bi|arm|leg|r)\((.*?)\);', text):
        t = [a.strip().strip('"') for a in args.split(',')]
        value = lambda a: sum(float(v) for v in re.sub(r'(?<=\d)f', '', a).replace(' ', '').replace('+-', '-').split('+')) if '+' in a else float(a.rstrip('f'))
        if call in ('arm', 'leg'):
            mat, (ox, y, z, w, h, d) = t[0][2:], map(value, t[1:7])
            out = 1 if call == 'arm' else 0
            put('right_' + call, mat, -out - ox - w / 2, y, z, w, h, d)
            put('left_' + call, mat, out + ox - w / 2, y, z, w, h, d)
            continue
        part, mat, (x, y, z, w, h, d) = t[0], t[1][2:], map(value, t[2:8])
        if call == 'bi':
            put(part, mat, x - w / 2, y, z, w, h, d)
            put(part, mat, -x - w / 2, y, z, w, h, d)
        else:
            put(part, mat, x, y, z, w, h, d, (value(t[10]), value(t[11]), value(t[12])) if call == 'r' else None)
    print(f'{tier}: {count} boxes')
    return solid, glow


def space_suit():
    """The suit is the game's own kind of armor: a skin's boxes a size larger, in the original's two pictures."""
    s = Shape()
    arm = (bend(ARM_R, FORE_R, ELBOW), bend(ARM_L, FORE_L, ELBOW))
    leg = (bend(LEG_R, SHIN_R, KNEE), bend(LEG_L, SHIN_L, KNEE))
    box(s, (-4, 24, -4), (4, 32, 4), 0, 0, TILE, rigid(HEAD), grow=1.0)
    for low, grow in ((32, 0.5), (0, 1.0)):
        box(s, (-4, 12, -2), (4, 24, 2), 16, 16 + low, TILE, bend(CHEST, HIPS, WAIST), rings(WAIST), grow)
        for x, b in ((-4, leg[0]), (0, leg[1])):
            box(s, (x, 0, -2), (x + 4, 12, 2), 0, 16 + low, TILE, b, rings(KNEE), grow - 0.02)
    for x, b in ((-8, arm[0]), (4, arm[1])):
        box(s, (x, 12, -2), (x + 4, 24, 2), 40, 16, TILE, b, rings(ELBOW), 0.98)
    sheet = np.zeros((TILE, TILE, 4), np.uint8)
    for i in (0, 1):
        sheet[32 * i:32 * i + 32, :64] = np.array(Image.open(os.path.join(PICTURES, 'models', 'armor', f'space_suit_layer_{i + 1}.png')).convert('RGBA'))[:32, :64]
    return s, sheet


FACES = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1)}


def gun(name, java):
    """The parts of a gun in one shape: the right hand's grip at 0, the muzzle towards +z, in a person's pixels."""
    row = re.search(r'GEO\.put\("%s", new Geo\("%s", ([\d.]+)f, (.*?)\);\n' % (name, name), java, re.S)
    scale = float(row.group(1)) * 16 * 0.75
    points = [tuple(float(v.strip().rstrip('f')) for v in p.split(',')) for p in re.findall(r'new float\[\]\{(.*?)\}', row.group(2))]
    grip = points[0]
    place = lambda p: ((grip[0] - p[0]) * scale, (p[1] - grip[1]) * scale, (grip[2] - p[2]) * scale)
    s = Shape()
    s.left, s.muzzle = place(points[1]), place(points[2])
    for part in ('body', 'bolt', 'mag'):
        path = os.path.join(MODELS, f'{name}_{part}.json')
        if not os.path.exists(path):
            continue
        for e in json.load(open(path))['elements']:
            lo, hi, r = e['from'], e['to'], e.get('rotation')
            def turned(p):
                if not r or not r['angle']:
                    return p
                a, b = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[r['axis']]
                q, o, c, sn = list(p), r['origin'], math.cos(math.radians(r['angle'])), math.sin(math.radians(r['angle']))
                q[a], q[b] = o[a] + (p[a] - o[a]) * c - (p[b] - o[b]) * sn, o[b] + (p[a] - o[a]) * sn + (p[b] - o[b]) * c
                return q
            for side, f in e['faces'].items():
                (x0, y0, z0), (x1, y1, z1) = lo, hi
                pts = {'north': [(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)], 'south': [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
                       'west': [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], 'east': [(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)],
                       'up': [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], 'down': [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]}[side]
                ua, va, ub, vb = (v / 16 for v in f['uv'])
                uvs = [(ua, vb), (ub, vb), (ub, va), (ua, va)]
                k = f.get('rotation', 0) // 90
                s.quad([place(turned(p)) for p in pts], uvs[k:] + uvs[:k], rigid(0))
    return s


# The original shows these as flat pictures. Boxes of one colour each, in the hand like a gun: grip at 0, +z ahead.
SWATCHES = [(28, 29, 34), (58, 60, 70), (246, 194, 42), (232, 58, 46), (150, 214, 250), (108, 110, 122), (134, 96, 58), (198, 202, 208)]
# Raw iron lies behind the swatches: 32 by 16 pixels.
ORE_AT, ORE = 8 * 24, [(216, 175, 147), (190, 152, 126), (166, 128, 104), (142, 104, 82)]
TOOLS = {
    'police_taser': [(0, -.55, -3, -.7, .55, 1, .9), (1, -.6, -2.4, -.3, .6, -.4, .5), (2, -.7, .8, -1.5, .7, 2.5, 3), (0, -.62, .95, 3, .62, 2.35, 5.4),
                     (3, -.78, 1.5, -.4, .78, 2.1, .4), (4, -.45, 1.2, 5.4, -.1, 2.1, 5.9), (4, .1, 1.2, 5.4, .45, 2.1, 5.9), (0, -.25, 2.5, -1, .25, 2.9, 2.4)],
    'police_baton': [(5, -.55, -.55, -2.6, .55, .55, -2), (1, -.5, -.5, -2, .5, .5, 2.4), (5, -.6, -.6, 2.4, .6, .6, 2.9), (0, -.38, -.38, 2.9, .38, .38, 11), (1, -.45, -.45, 11, .45, .45, 11.6)],
    # Swung with both hands: the left one holds the end of the handle.
    'iron_pickaxe': [(6, -.45, -.45, -4.6, .45, .45, 10), (7, -.65, -1.7, 8.7, .65, 1.7, 10.3), (7, -.5, 1.7, 8.3, .5, 3.9, 9.7), (7, -.5, -3.9, 8.3, .5, -1.7, 9.7),
                     (7, -.35, 3.9, 7.6, .35, 5.6, 8.7), (7, -.35, -5.6, 7.6, .35, -3.9, 8.7)],
    'iron_shovel': [(6, -.45, -.45, -4.6, .45, .45, 7.2), (6, -1.2, -.4, -5.4, 1.2, .4, -4.6), (7, -.7, -.6, 6.4, .7, .6, 8), (7, -1.9, -.3, 7.8, 1.9, .3, 11.4), (7, -1.2, -.25, 11.4, 1.2, .25, 12.4)],
    # Upright before the body, a grip for each hand.
    'jackhammer': [(0, -1.3, -.55, -.55, 1.2, .55, .55), (0, 4.8, -.55, -.55, 7.3, .55, .55), (5, 1.2, -.7, -.8, 4.8, .7, .8), (2, 1.4, -1.6, .8, 4.6, 1.6, 6.6), (1, 1.2, -1.8, 2.2, 4.8, 1.8, 3),
                   (0, 2.2, 1.6, 3.6, 3.8, 2.2, 6), (5, 1.9, -1.1, 6.6, 4.1, 1.1, 9.8), (1, 2.2, -.8, 9.8, 3.8, .8, 10.8), (7, 2.6, -.4, 10.8, 3.4, .4, 16.2)],
    # What a miner carries to the shed.
    'raw_iron': [(None, -4, -4, -4, 4, 4, 4)],
}
LEFT = {'iron_pickaxe': (0, 0, -4), 'iron_shovel': (0, 0, -4), 'jackhammer': (6, 0, 0)}


def tool(name):
    s = Shape()
    for colour, *b in TOOLS[name]:
        if colour is None:
            box(s, b[:3], b[3:], ORE_AT, TILE - 24, TILE, rigid(0), uv_size=(8, 8, 8))
        else:
            box(s, b[:3], b[3:], colour * 24 + 8, TILE - 24, TILE, rigid(0), uv_size=(2, 2, 2))
    s.left, s.muzzle = LEFT.get(name, (0, 0, 0)), (0, 1.6, 5.9) if name == 'police_taser' else (0, 0, 11.6)
    return s


def crate():
    s = Shape()
    box(s, (-5, -4, -4), (5, 4, 4), 0, 0, TILE, rigid(0), uv_size=(40, 32, 32))
    img = np.zeros((TILE, TILE, 4), np.uint8)
    rnd = np.random.default_rng(5)
    img[:72, :160] = (176, 134, 86, 255)
    img[:72, :160, :3] = np.clip(img[:72, :160, :3] + rnd.integers(-5, 6, (72, 160, 1)), 0, 255)
    for x0, y0, w, h in ((0, 32, 32, 32), (32, 32, 40, 32), (72, 32, 32, 32), (104, 32, 40, 32), (32, 0, 40, 32), (72, 0, 40, 32)):
        f = img[y0:y0 + h, x0:x0 + w]
        for k, shade in ((0, .74), (1, .9)):
            f[[k, -1 - k]] = f[[k, -1 - k]] * np.array([shade] * 3 + [1])
            f[:, [k, -1 - k]] = f[:, [k, -1 - k]] * np.array([shade] * 3 + [1])
        if y0 == 0 or w == 40:
            c = w // 2
            f[:, c - 3:c + 3, :3] = (208, 184, 136)
    for x0 in (40, 112):
        img[50:58, x0:x0 + 9, :3] = (230, 226, 214)
        img[52:53, x0 + 1:x0 + 8, :3] = img[55:56, x0 + 1:x0 + 6, :3] = (70, 70, 74)
    return s, img


def packed_picture(img):
    flat = img.reshape(-1, 4).copy()
    flat[flat[:, 3] < 26] = 0
    colours, index = np.unique(flat, axis=0, return_inverse=True)
    if len(colours) > 256:      # the gear sheet: 256 colours are plenty
        rgb = Image.fromarray(flat.reshape(img.shape)[..., :3]).quantize(255, method=Image.Quantize.MEDIANCUT, dither=0)
        table = np.array(rgb.getpalette()[:765]).reshape(-1, 3)
        index = np.array(rgb).ravel().astype(int) + 1
        index[flat[:, 3] == 0] = 0
        colours = np.concatenate([[[0, 0, 0, 0]], np.concatenate([table, np.full((len(table), 1), 255)], 1)]).astype(np.uint8)
    index = index.ravel()
    out = bytearray([len(colours) - 1]) + colours.astype(np.uint8).tobytes()
    values, runs, i = [], [], 0
    while i < len(index):
        j = i
        while j < len(index) and index[j] == index[i] and j - i < 255:
            j += 1
        values.append(index[i])
        runs.append(j - i)
        i = j
    return bytes(out + struct.pack('<I', len(values)) + bytes(values) + bytes(runs))


def pictures(folder):
    path = os.path.join(PICTURES, 'entity', *folder.split('/'))
    out = []
    for f in sorted(os.listdir(path)):
        img = Image.open(os.path.join(path, f)).convert('RGBA')
        if img.size == (64, 64):
            out.append((f[:-4], np.array(img)))
    return out


def main():
    skins, outfits = pictures('people/base') + sorted(pictures('npc'), key=lambda p: p[0] != 'mining_robot'), pictures('people/outfit')
    guns_java = open(os.path.join(JAVA, 'arsenal', 'GunGeo.java'), encoding='utf-8').read()
    armor_java = open(os.path.join(JAVA, 'armor', 'ArmorModels.java'), encoding='utf-8').read()
    guns = re.findall(r'GEO\.put\("(\w+)"', guns_java)
    box_shape, box_picture = crate()
    shapes, glows = [body()], []
    for tier in TIERS:
        solid, glow = armor(armor_java, tier) if tier != 'space' else (space_suit()[0], Shape())
        shapes.append(solid)
        glows.append(glow)
    shapes += glows + [box_shape] + [gun(g, guns_java) for g in guns] + [tool(t) for t in TOOLS]
    guns += TOOLS
    gear = np.zeros((3 * TILE, 4 * TILE, 4), np.uint8)
    sheets = [np.array(Image.open(os.path.join(PICTURES, 'armor', c + '.png')).convert('RGBA')) for c in CAMOS]
    sheets += [np.array(Image.open(os.path.join(PICTURES, 'item', 'gun', 'parts.png')).convert('RGBA')), box_picture, space_suit()[1]]
    # The guns' sheet is empty below its middle.
    for i, c in enumerate(SWATCHES):
        sheets[len(CAMOS)][TILE - 24:, i * 24:i * 24 + 24] = (*c, 255)
    sheets[len(CAMOS)][TILE - 24:, ORE_AT:ORE_AT + 32] = [[(*ORE[k], 255) for k in row] for row in np.random.default_rng(3).choice(4, (24, 32), p=(.3, .35, .22, .13))]
    for i, s in enumerate(sheets):
        gear[i // 4 * TILE:(i // 4 + 1) * TILE, i % 4 * TILE:(i % 4 + 1) * TILE] = s
    images = [packed_picture(p) for _, p in skins + outfits] + [packed_picture(gear)]
    blobs = [s.pack() for s in shapes]
    at = 16 + 4 * len(images) + 32 * len(shapes)
    out = bytearray(b'ICF2' + struct.pack('<6H', len(skins), len(outfits), len(shapes), gear.shape[1], gear.shape[0], 0))
    for b in images:
        out += struct.pack('<I', at)
        at += len(b)
    for s, b in zip(shapes, blobs):
        out += struct.pack('<I2H6f', at, len(s.verts), len(s.index), *s.left, *s.muzzle)
        at += len(b)
    for b in images + blobs:
        out += b
    build.store('people.bin', bytes(out))
    names = '\n'.join(' '.join(n) for n in ([n for n, _ in skins], [n for n, _ in outfits], guns, TIERS, CAMOS))
    with open(os.path.join(ROOT, 'mesh', 'people_names.blood'), 'w', encoding='utf-8', newline='\n') as f:
        f.write('namespace ic_mesh\n\n// Written by tools/mesh/people.py: skins, outfits, guns, armor and armor colours, in the order of people.bin.\n\n'
                f'fn people_names() -> str {{ "{names}" }}\n'.replace('\n', '\\n').replace('ic_mesh\\n\\n', 'ic_mesh\n\n').replace('people.bin.\\n\\n', 'people.bin.\n\n').replace('" }\\n', '" }\n'))
    print(f'{len(skins)} skins, {len(outfits)} outfits, {len(guns)} guns, {len(shapes)} shapes, {len(out) / 1024:.0f} KiB; body {len(shapes[0].verts)} vertices, '
          f'exo {len(shapes[4].verts)}, guns up to {max(len(s.verts) for s in shapes[12:])}')
    if len(sys.argv) > 1:
        Image.fromarray(gear).save(sys.argv[1])


if __name__ == '__main__':
    main()
