#!/usr/bin/env python3
"""Turns data/mesh/*.mesh and the original's *.icm files into what the game loads.

  python tools/mesh/build.py [--icm DIR] [MODEL ...]

Writes mod/assets/indcomplex/data/mesh/NAME.bin and atlas.bin, and mesh/models.blood (the list of models).
A .mesh part may hold `icm FILE PART[,PART...]` lines beside its boxes. Every part gets a near and a middle
version; `far` is the whole model in one mesh of plain colours, so that it costs one draw and does not shimmer.
"""
import argparse
import csv
import math
import os
import struct
import zlib
import sys

import numpy as np

import geo

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = os.path.join(ROOT, 'data', 'mesh')
OUT = os.path.join(ROOT, 'mod', 'assets', 'indcomplex', 'data', 'mesh')
ORIGINAL = os.path.join(os.path.dirname(ROOT), 'ref', 'ic-src', 'src', 'main', 'resources', 'assets', 'indcomplex')
SPRITES = os.path.join(ORIGINAL, 'textures', 'block')
ICM = os.path.join(ORIGINAL, 'mesh')

TILE, ATLAS_W, PAGE_H = 32, 1024, 512
SHADES = (1.16, 1.0, 0.8, 0.6)
LIGHT, PLAIN, SHADED, DEEP = range(4)
# Pictures: stretched over their face as a whole. Everything else keeps 16 texels to the block.
PICTURES = {'screen', 'panel', 'button', 'lamp_green', 'lamp_amber', 'lamp_red', 'lamp_off', 'flame', 'interior', 'solar', 'card_back', 'sym_cherry', 'sym_lemon',
            'sym_bell', 'sym_bar', 'sym_seven', 'sym_diamond'}
METALS = {'steel', 'chrome', 'aluminum', 'titanium', 'inconel', 'nickel', 'copper', 'pipe_steel', 'cast'}
CLASSES = ('opaque glow glass brand_body brand_accent inside lamp_green lamp_amber lamp_red glow_glass active hot far driver brake '
           'reverse head tail_off tail_on blur blade cargo1 cargo2 cargo3 cargo4 dmg4 dmg8 dmg16 dmg32 nodmg4 nodmg8 nodmg16 '
           'nodmg32 engine ab gunfire shadow soot flown worn frost landed blink red_light blue_light').split()
# Said with a number, as in soot=80.
NUMBERED = ('soot', 'flown', 'worn')
ROCKET_KINDS = ('rocket', 'lander', 'arms', 'piece', 'reach', 'rig')
# How far out, in blocks, what the game's own code moves gets: what is in sight is judged by it.
SWEEP = {'rig': ((-3, -27, -4), (3, 1, 26)), 'reach': ((-4, 0, -4), (4, 5, 4))}
CONDITIONS = 'blade dmg4 dmg8 dmg16 dmg32 nodmg4 nodmg8 nodmg16 nodmg32'.split()
# What takes the maker's colours when an `icm` line says `brand`.
BODY_PAINT, ACCENT_PAINT = {'paint_light', 'paint_green', 'paint_white'}, {'paint_blue', 'paint_navy'}
SOLID_FAR = {'opaque', 'glow', 'glass', 'brand_body', 'brand_accent', 'tail_off', 'head', 'blade', 'hot',
             'nodmg4', 'nodmg8', 'nodmg16', 'nodmg32', 'soot'}
STATES = 'idle starting running changing finished broken no_power'.split()
AXES = {'x': 0, 'y': 1, 'z': 2, 'none': 3}
MOVES = ('rx', 'ry', 'rz', 'tx', 'ty', 'tz')
KINDS = 'spin osc step travel path door press ik2 drive belt build link'.split()
FIELDS = 'speed wheel steer throttle rotor tail turret gun_pitch gun_fire cargo spool gear recoil'.split()
PUFFS = ('spark', 'chip', 'steam', 'coolant', 'flame')
GATES = ('always', 'engine', 'moving', 'wreck')


def store(name, data):
    """Writes a file of the mod's mesh folder: its length, then DEFLATE. mesh/load.blood opens it again."""
    packer = zlib.compressobj(9, zlib.DEFLATED, -15)
    packed = struct.pack('<I', len(data)) + packer.compress(data) + packer.flush()
    assert opened(packed) == data
    with open(os.path.join(OUT, name), 'wb') as f:
        f.write(packed)


def opened(packed):
    data = zlib.decompress(packed[4:], -15)
    assert len(data) == struct.unpack_from('<I', packed)[0]
    return data


def load(name):
    with open(os.path.join(OUT, name), 'rb') as f:
        return opened(f.read())


class Poly:
    """A flat polygon: points in model pixels, a normal per point, texture coordinates of a picture or None."""
    __slots__ = ('pts', 'normals', 'uvs', 'mat', 'edge')

    def __init__(self, pts, normals, uvs, mat, edge=False):
        self.pts, self.normals, self.uvs, self.mat, self.edge = pts, normals, uvs, mat, edge

    def moved(self, turn, by):
        return Poly(self.pts @ turn.T + by, self.normals @ turn.T, self.uvs, self.mat, self.edge)


class Atlas:
    def __init__(self):
        self.page = np.zeros((PAGE_H, ATLAS_W, 4), np.uint8)
        self.tiles, self.plain, self.names = {}, {}, {}
        with open(os.path.join(DATA, 'materials.tsv'), encoding='utf-8') as f:
            for row in csv.DictReader(f, delimiter='\t'):
                tint = (255, 255, 255) if row['tint'] == '-' else tuple(int(row['tint'][i:i + 2], 16) for i in (1, 3, 5))
                self.names[row['name']] = (row['sprite'], tint)
        # Fixed order, so that building one model alone never moves another model's tiles.
        for name in self.names:
            self.tile(name)

    def tile(self, mat):
        if mat in self.tiles:
            return self.tiles[mat]
        sprite, tint = self.names[mat] if isinstance(mat, str) else mat
        index = len(self.tiles)
        if index >= (ATLAS_W // TILE) * (PAGE_H // TILE):
            raise SystemExit('the atlas is full')
        picture = isinstance(mat, str) and mat in PICTURES
        img = geo.sprite(sprite, SPRITES, picture).astype(np.float32)
        img[..., :3] *= np.array(tint, np.float32) / 255
        if picture and mat.startswith('sym_'):
            img = img[::-1]     # a face starts at its lower edge, and these have a right way up
        if picture:
            img = img.repeat(TILE // len(img), 0).repeat(TILE // len(img), 1)
        else:
            img = np.tile(img, (TILE // 16, TILE // 16, 1))
            # Broad soft stains hide that the 16 texel sprite repeats.
            rng = np.random.default_rng(index)
            soft = rng.random((4, 4))
            t = np.arange(TILE) / 8
            i, f = t.astype(int) % 4, t % 1
            f = f * f * (3 - 2 * f)
            rows = soft[i] * (1 - f)[:, None] + soft[(i + 1) % 4] * f[:, None]
            field = rows[:, i] * (1 - f) + rows[:, (i + 1) % 4] * f
            img[..., :3] *= (0.965 + 0.07 * field)[..., None]
        img = np.clip(img, 0, 255).astype(np.uint8)
        x, y = index % (ATLAS_W // TILE) * TILE, index // (ATLAS_W // TILE) * TILE
        self.page[y:y + TILE, x:x + TILE] = img
        colours = img[..., :3].reshape(-1, 3).astype(int)
        nearest = int(np.abs(colours - colours.mean(0)).sum(1).argmin())
        self.plain[mat] = (x + nearest % TILE + 0.5, y + nearest // TILE + 0.5)
        self.tiles[mat] = (x, y)
        return x, y

    def write(self):
        store('atlas.bin', struct.pack('<4sHHI4f', b'ICA1', ATLAS_W, PAGE_H, len(SHADES), *SHADES) + self.page.tobytes())


def read_icm(path):
    """-> {(part, far): [(sprite, rgb, flags, points in pixels, normals, uvs)]}"""
    data = open(path, 'rb').read()
    at = 0

    def take(form):
        nonlocal at
        values = struct.unpack_from('>' + form, data, at)
        at += struct.calcsize('>' + form)
        return values if len(values) > 1 else values[0]

    def text():
        nonlocal at
        size = take('H')
        at += size
        return data[at - size:at].decode()

    magic = take('I')
    unit = {0x49434D31: lambda: 256, 0x49434D32: lambda: take('H')}[magic]()
    mats = [(text(), *take('IB')) for _ in range(take('B'))]
    parts = {}
    for _ in range(take('H')):
        name, far = text(), take('B') == 1
        groups = parts[name, far] = []
        for _ in range(take('B')):
            sprite, tint, flags = mats[take('B')]
            count = take('H')
            raw = np.frombuffer(data, np.dtype([('p', '>i2', 3), ('n', 'i1', 3), ('t', '>u2', 2)]), count, at)
            at += 13 * count
            corners = take('i')
            order = np.frombuffer(data, '>u2', corners, at).astype(int)
            at += 2 * corners
            rgb = (tint >> 16 & 255, tint >> 8 & 255, tint & 255)
            groups.append((os.path.basename(sprite), rgb, flags, (raw['p'] / unit)[order].reshape(-1, 4, 3),
                           (raw['n'] / 127)[order].reshape(-1, 4, 3), (raw['t'] / 65535)[order].reshape(-1, 4, 2)))
    return parts


class Icm:
    folder, files = ICM, {}

    @classmethod
    def polys(cls, tokens, far):
        """The polygons of an `icm FILE PART[,PART] [option...]` line -> [(class or None, Poly)]. Options: scale=x,y,z  turn=axis:degrees
        at=x,y,z (in that order)  copies=n:dx,dy,dz  ring=n:degrees:x,z (around an upright axis)  tint=RRGGBB  mat=NAME  brand.
        `own MODEL PART[,PART] [option...]` takes them from another .mesh file.
        Glowing and clear materials leave their part, since Marrow lights whole meshes."""
        file, names = tokens[1:3]
        option = dict(t.partition('=')[::2] for t in tokens[3:])
        numbers = lambda text: np.array([float(x) for x in text.split(',')])
        parts = None
        if tokens[0] == 'icm':
            parts = cls.files.get(file)
            if parts is None:
                own = os.path.join(DATA, file + '.icm')
                parts = cls.files[file] = read_icm(own if os.path.exists(own) else os.path.join(cls.folder, file + '.icm'))
        size, at = numbers(option.get('scale', '1,1,1')), numbers(option.get('at', '0,0,0'))
        axis, _, degrees = option.get('turn', 'y:0').partition(':')
        turn = rotation(AXES[axis], float(degrees))
        tint = int(option.get('tint', 'FFFFFF'), 16)
        found = []
        for name in names.split(',') if parts is None else ():
            for part in geo.parse_mesh(os.path.join(DATA, file + '.mesh'))['parts']:
                if part['name'] == name:
                    kind = 'glass' if 'translucent' in part['flags'] else None
                    for p in (p for t in part['prims'] for p in prim_polys(t, far)):
                        p = Poly(p.pts * size, p.normals, p.uvs, p.mat, p.edge).moved(turn, at)
                        found.append((kind, p))
        for name in names.split(',') if parts else ():
            groups = parts.get((name, True)) if far else None
            for sprite, rgb, flags, points, normals, uvs in groups or parts[name, False]:
                kind = 'glow' if flags & 1 else 'glass' if flags & 2 else None
                if 'brand' in option and kind is None and rgb == (255, 255, 255):
                    kind = 'brand_body' if sprite in BODY_PAINT else 'brand_accent' if sprite in ACCENT_PAINT else None
                # Steps of 8, so that paints nobody can tell apart share a tile.
                shade = tuple(min(255, (c * (tint >> k & 255) // 255 + 4) // 8 * 8) for c, k in zip(rgb, (16, 8, 0)))
                mat = option.get('mat') or ('glass' if kind == 'glass' else (sprite, shade))
                for p, n, t in zip(points, normals, uvs):
                    keep = [i for i in range(4) if not np.allclose(p[i], p[i - 1], atol=1e-4)]
                    if len(keep) > 2:
                        n = n[keep] / size @ turn.T
                        if not n.any(1).all():
                            n = np.tile(np.cross(p[keep[1]] - p[keep[0]], p[keep[2]] - p[keep[0]]) @ turn.T, (len(keep), 1))
                        found.append((kind, Poly(p[keep] * size @ turn.T + at, n / np.maximum(np.linalg.norm(n, axis=1), 1e-9)[:, None], t[keep], mat)))
        count, _, step = option.get('copies', '1:0,0,0').partition(':')
        out = [(k, p.moved(np.eye(3), numbers(step) * i)) for i in range(int(count)) for k, p in found]
        if 'ring' in option:
            count, degrees, middle = option['ring'].split(':')
            x, z = numbers(middle)
            for i in range(1, int(count)):
                r = rotation(1, float(degrees) * i)
                out += [(k, p.moved(r, (x, 0, z) - r @ (x, 0, z))) for k, p in found]
        return out


def rotation(axis, degrees):
    c, s = math.cos(math.radians(degrees)), math.sin(math.radians(degrees))
    a, b = (axis + 1) % 3, (axis + 2) % 3
    r = np.eye(3)
    r[a, a], r[a, b], r[b, a], r[b, b] = c, -s, s, c
    return r


def prim_polys(tokens, far):
    """The polygons of one .mesh primitive. The middle version drops small detail, bevels and half of the sides."""
    if far:
        if 'lo=0' in tokens:
            return []
        tokens = [t for t in tokens if t != 'hi=0']
        tokens = [t for t in tokens if not t.startswith('bevel=')]
        tokens = [f'sides={max(6, int(t[6:]) // 2)}' if t.startswith('sides=') else t for t in tokens] + (['sides=10', 'plain=1'] if tokens[0] == 'wheel' else [])
    elif 'hi=0' in tokens:     # stands in for small detail in the middle version
        return []
    b = geo.Builder(None)
    geo.emit_prim(b, tokens)
    verts, out, i = b.verts, [], 0
    square = tokens[0] == 'box'
    turned = any(t.startswith('rot=') for t in tokens)
    while i < len(b.tris):
        mat, *ids = b.tris[i][:4]
        if i + 1 < len(b.tris) and b.tris[i + 1][1] == ids[0] and b.tris[i + 1][2] == ids[2]:
            ids.append(b.tris[i + 1][3])
            i += 1
        i += 1
        pts, normals = np.array([verts[k][0] for k in ids], float), np.array([verts[k][1] for k in ids], float)
        # A hull keeps its own texels: None.
        edge = None if tokens[0] in ('hull', 'wheel') else square and not turned and np.abs(normals[0]).max() < 0.95
        out.append(Poly(pts, normals, np.array([verts[k][2] for k in ids], float), mat, edge))
    if 'flat=1' in tokens:
        for p in out:
            p.uvs, p.edge = np.full_like(p.uvs, 0.5), None
    more = next((t[7:] for t in tokens if t.startswith('copies=')), None)
    if more:
        count, _, step = more.partition(':')
        step = np.array([float(x) for x in step.split(',')])
        out = [p.moved(np.eye(3), step * i) for i in range(int(count)) for p in out]
    if 'mirror=1' in tokens and tokens[0] not in ('hull', 'solid'):
        out += [Poly(p.pts[::-1] * (-1, 1, 1), p.normals[::-1] * (-1, 1, 1), p.uvs[::-1], p.mat, p.edge) for p in out]
    return out


def face_normal(pts):
    n = np.zeros(3)
    for i in range(1, len(pts) - 1):
        n += np.cross(pts[i] - pts[0], pts[i + 1] - pts[0])
    size = np.linalg.norm(n)
    return n / size if size > 1e-9 else None


def flat_coords(pts, n):
    axis = int(np.abs(n).argmax())
    if abs(n[axis]) > 0.99:
        return pts[:, [(2, 1), (0, 2), (0, 1)][axis]] * ((1, 1) if axis == 1 else (1, -1))
    side = np.cross((0, 1, 0), n)
    side /= np.linalg.norm(side)
    return np.stack([pts @ side, -(pts @ np.cross(n, side))], 1)


def clip(rows, column, limit, keep_low):
    out = []
    for i in range(len(rows)):
        a, b = rows[i - 1], rows[i]
        ina, inb = (a[column] <= limit) == keep_low or a[column] == limit, (b[column] <= limit) == keep_low or b[column] == limit
        if ina != inb:
            out.append(a + (b - a) * ((limit - a[column]) / (b[column] - a[column])))
        if inb:
            out.append(b)
    return np.array(out)


def cut_to_tiles(poly, n, grain):
    """Splits a polygon where it is larger than a tile and gives every piece its texels inside the tile."""
    if poly.uvs is not None and (poly.edge is None or poly.mat in PICTURES if isinstance(poly.mat, str) else True):
        span = TILE if isinstance(poly.mat, str) else 16
        return [(poly.pts, poly.normals, np.clip(poly.uvs, 0, 1) * span)]
    rows = np.concatenate([poly.pts, poly.normals, flat_coords(poly.pts, n) / grain], 1)
    room = TILE - 2
    pieces = [rows]
    for column in (6, 7):
        cut = []
        for piece in pieces:
            low, high = piece[:, column].min(), piece[:, column].max()
            parts = max(1, math.ceil((high - low) / room - 1e-6))
            for k in range(1, parts):
                limit = low + (high - low) * k / parts
                cut.append(clip(piece, column, limit, True))
                piece = clip(piece, column, limit, False)
            cut.append(piece)
        pieces = [p for p in cut if len(p) > 2]
    out = []
    for piece in pieces:
        t = piece[:, 6:8]
        low = np.floor(t.min(0) + 1e-6)
        free = np.maximum(0, TILE - np.ceil(t.max(0) - low))
        shift = np.array([hash((int(low[0]) * 7 + int(low[1]) * 13, k)) % (int(free[k]) + 1) for k in range(2)])
        out.append((piece[:, :3], piece[:, 3:6], t - low + shift))
    return out


class Shade:
    """How much of the open space over a face is blocked by the rest of the model, on a grid of voxels."""
    DIRS = np.array([d for d in np.ndindex(3, 3, 3) if d != (1, 1, 1)], float) - 1

    def __init__(self, polys, grounded):
        pts = np.concatenate([p.pts for p in polys]) if polys else np.zeros((1, 3))
        self.low = pts.min(0) - 2
        size = pts.max(0) + 2 - self.low
        self.cell = max(1.0, (size.prod() / 6e6) ** (1 / 3))
        self.grid = np.zeros(np.ceil(size / self.cell).astype(int) + 1, bool)
        self.floor = 0.0 if grounded else -1e9
        for p in polys:
            for i in range(1, len(p.pts) - 1):
                a, u, v = p.pts[0], p.pts[i] - p.pts[0], p.pts[i + 1] - p.pts[0]
                steps = int(max(np.linalg.norm(u), np.linalg.norm(v)) / (0.7 * self.cell)) + 2
                s, t = np.meshgrid(np.linspace(0, 1, steps), np.linspace(0, 1, steps))
                inside = s + t <= 1.0001
                at = a + s[inside][:, None] * u + t[inside][:, None] * v
                self.grid[tuple(((at - self.low) / self.cell).astype(int).T)] = True

    def blocked(self, points, normals):
        total, weight = np.zeros(len(points)), np.zeros(len(points))
        for d in self.DIRS / np.linalg.norm(self.DIRS, axis=1)[:, None]:
            facing = np.maximum(0, normals @ d)
            hit = np.zeros(len(points))
            for reach in (2.0, 3.2, 5.0, 7.5, 11.0):
                at = points + normals * 0.9 * self.cell + d * reach * self.cell ** 0.5
                cell = ((at - self.low) / self.cell).astype(int)
                ok = ((cell >= 0) & (cell < self.grid.shape)).all(1)
                solid = at[:, 1] < self.floor
                solid[ok] |= self.grid[tuple(cell[ok].T)]
                hit = np.maximum(hit, solid * (1 - reach / 16))
            total += hit * facing
            weight += facing
        return total / np.maximum(weight, 1e-6)


def finish(polys, atlas, shade, grain):
    """Polygons -> vertex records (position, normal, texel) and triangles."""
    pieces = []
    for p in polys:
        n = face_normal(p.pts)
        if n is None:
            continue
        for pts, normals, texels in cut_to_tiles(p, n, grain):
            pieces.append((pts, normals, texels, n, p))
    if not pieces:
        return np.zeros((0, 8)), np.zeros(0, int)
    # Four points towards the corners: one alone would paint a whole wall by what touches its middle.
    dark = np.zeros(len(pieces))
    facing = np.array([p[3] for p in pieces])
    for corner in range(4):
        at = np.array([0.5 * p[0].mean(0) + 0.5 * p[0][corner % len(p[0])] for p in pieces])
        dark += shade.blocked(at, facing) / 4
    rows, tris = [], []
    count = 0
    for (pts, normals, texels, n, poly), d in zip(pieces, dark):
        picture = isinstance(poly.mat, str) and poly.mat in PICTURES
        if picture:
            level = PLAIN
        else:
            level = DEEP if d > 0.62 else SHADED if d > 0.34 else PLAIN
            if poly.edge and level < DEEP:
                level -= 1
            elif isinstance(poly.mat, str) and poly.mat in METALS and level == PLAIN and n[1] > 0.55:
                level = LIGHT
        x, y = atlas.tile(poly.mat)
        inset = np.clip(texels, 0.02, TILE - 0.02)
        rows.append(np.concatenate([pts, normals, inset + (x, y + level * PAGE_H)], 1))
        tris += [count + k for i in range(1, len(pts) - 1) for k in (0, i, i + 1)]
        count += len(pts)
    return np.concatenate(rows), np.array(tris)


def finish_plain(polys, atlas):
    rows, tris, count = [], [], 0
    for p in polys:
        n = face_normal(p.pts)
        if n is None:
            continue
        u, v = (atlas.tile(p.mat), atlas.plain[p.mat])[1]
        rows.append(np.concatenate([p.pts, p.normals, np.tile((u, v + PLAIN * PAGE_H), (len(p.pts), 1))], 1))
        tris += [count + k for i in range(1, len(p.pts) - 1) for k in (0, i, i + 1)]
        count += len(p.pts)
    return (np.concatenate(rows), np.array(tris)) if rows else (np.zeros((0, 8)), np.zeros(0, int))


# One vertex, as numbers that wrap around.
ROW = np.dtype([('x', '<u2'), ('y', '<u2'), ('z', '<u2'), ('n', 'u1'), ('m', 'u1'), ('u', '<u2'), ('v', '<u2')])


def pack_mesh(rows, tris, unit, coarse=1):
    """12 bytes a vertex: i16 x 3 position, i8 x 2 octahedral normal, u16 x 2 texture; equal vertices once. See columns().
    Positions go in steps of `coarse` units and pictures in eighths of a pixel: finer numbers only fill the file."""
    if len(rows) == 0:
        return b'', b'', 0, 0
    n = rows[:, 3:6] / np.maximum(np.linalg.norm(rows[:, 3:6], axis=1), 1e-9)[:, None]
    n /= np.abs(n).sum(1)[:, None]
    fold = (1 - np.abs(n[:, [1, 0]])) * np.where(n[:, :2] >= 0, 1, -1)
    octa = np.where(n[:, 2:3] < 0, fold, n[:, :2])
    out = np.zeros(len(rows), np.dtype([('p', '<i2', 3), ('n', 'i1', 2), ('t', '<u2', 2)]))
    out['p'] = np.round(rows[:, :3] / 16 / unit / coarse) * coarse
    out['n'] = np.round(octa * 127)
    out['t'] = np.round(np.round(rows[:, 6:8] * 8) / 8 / (ATLAS_W, PAGE_H * len(SHADES)) * 65535)
    kept, back = np.unique(out, return_inverse=True)
    if len(kept) > 65535:
        raise SystemExit('more than 65535 vertices in one part')
    return *columns(kept.view(np.uint8).reshape(-1, 12), back.reshape(-1)[tris]), len(kept), len(tris)


def columns(verts, tris):
    """Vertices and indices the way they compress best, less than half of what rows take: vertices in the order they are first
    used, each number as what it is more than the one before, the first byte of all vertices, then the second of all and so on.
    An index is how far it lies below the first number not used yet, 0 being that one."""
    used, first = np.unique(tris, return_index=True)
    order = used[np.argsort(first)]
    place = np.zeros(len(verts), int)
    place[order] = np.arange(len(order))
    tris = place[tris]
    fresh = np.maximum.accumulate(np.concatenate([[-1], tris]))[:-1] + 1
    rows = np.ascontiguousarray(verts[order]).view(ROW).ravel()
    steps = np.zeros(len(rows), ROW)
    for name in ROW.names:
        steps[name] = np.diff(rows[name], prepend=rows[name].dtype.type(0))
    planes = lambda a, wide: np.ascontiguousarray(a).view(np.uint8).reshape(-1, wide).T.tobytes()
    return planes(steps, 12), planes((fresh - tris).astype('<u2'), 2)


def rows_of(raw, at, count, indices):
    """The other way: vertices as rows of bytes, and indices."""
    steps = np.ascontiguousarray(np.frombuffer(raw, np.uint8, count * 12, at).reshape(12, count).T).view(ROW).ravel()
    rows = np.zeros(count, ROW)
    for name in ROW.names:
        rows[name] = np.cumsum(steps[name], dtype=steps[name].dtype)
    below = np.ascontiguousarray(np.frombuffer(raw, np.uint8, indices * 2, at + count * 12).reshape(2, indices).T).view('<u2').ravel().astype(int)
    fresh = np.concatenate([[0], np.cumsum(below == 0)])[:-1]
    return rows.view(np.uint8).reshape(-1, 12), fresh - below


def number(tokens, i, default=0.0):
    return float(tokens[i]) if i < len(tokens) else default


def channel(t, joints):
    """One animation line as the runtime wants it: kind, up to three joints, axis, mode, state mask, twelve numbers."""
    kind, joint = t[0], list(joints).index
    j, j2, j3, axis, mode, mask, a = joint(t[1]), 0, 0, 0, 0, 0, [0.0] * 12
    if kind == 'spin':
        axis = min(AXES[joints[t[1]]['axis']], 3)
        axis = 1 if axis == 3 else axis
        a[:4] = number(t, 2), max(0.05, number(t, 3)), float(t[4] == 'always'), number(t, 5)
    elif kind == 'osc':
        axis, mode = MOVES.index(t[2]), {'run': 0, 'always': 1, 'idle': 2}[t[7]]
        a[1:5] = number(t, 3), number(t, 4), math.tau / max(0.05, number(t, 5)), math.radians(number(t, 6))
    elif kind == 'step':
        count, period = max(1.0, number(t, 3)), max(0.1, number(t, 4))
        axis, mode = AXES[t[2]], int(t[5] == 'progress')
        a[:5] = count, period, number(t, 6), 360 / count, 1 / period
    elif kind == 'travel':
        a[:3] = number(t, 2), number(t, 3), number(t, 4)
    elif kind == 'path' and t[2] == 'lathe':
        passes = max(1.0, number(t, 7))
        axis = AXES[t[8]]
        a[:7] = number(t, 3), number(t, 4), number(t, 5), number(t, 6), passes, number(t, 9), 1 / passes
    elif kind == 'path':
        layers, rows, mode = max(1.0, number(t, 3)), max(1.0, number(t, 4)), 1
        a[:7] = layers, rows, number(t, 5), number(t, 6), number(t, 7), 1 / layers, 1 / rows
    elif kind == 'door':
        axis = AXES[t[2]]
        a[:2] = number(t, 3), number(t, 4)
        mask = sum(1 << STATES.index(s) for s in t[5].split('|'))
    elif kind == 'press':
        axis, period, duty = MOVES.index(t[2]), max(0.1, number(t, 4)), min(0.98, max(0.05, number(t, 5)))
        a[1:8] = number(t, 3), period, duty, number(t, 6), 1 / period, 1 / duty, 1 / (1 - duty)
    elif kind == 'drive':
        axis, mode = AXES[t[3]] if t[3] in AXES else MOVES.index(t[3]), FIELDS.index(t[2])
        a[:2] = number(t, 4), number(t, 5)
    elif kind == 'belt':
        axis, length, mode = MOVES.index(t[2]), max(0.1, number(t, 4)), int(t[-1] == 'wheel')
        a[:3] = number(t, 3) / length, length, number(t, 5)
    elif kind == 'build':
        first, last = number(t, 5), number(t, 6)
        a[:5] = number(t, 2), number(t, 3), number(t, 4), first, 1 / max(0.001, last - first)
    elif kind == 'link':
        j2 = joint(t[2])
        a[:6] = number(t, 3) / 16, number(t, 4) / 16, number(t, 5) / 16, number(t, 6) / 16, number(t, 7), number(t, 8, 1.0)
    elif kind == 'ik2':
        j2, j3 = joint(t[2]), joint(t[3])
        a[:10] = [number(t, i + 4) for i in range(10)]
        a[8] = math.tau / max(0.1, a[8])
    return struct.pack('<8BI12f', KINDS.index(kind), j, j2, j3, axis, mode, 0, 0, mask, *a)


def part_class(flags):
    for f in flags:
        # A light that is only there in one condition stays a light.
        if f in CONDITIONS and 'glow' in flags:
            continue
        if f.partition('=')[0] in CLASSES[12:]:
            return f.partition('=')[0]
    lamp = next((f for f in ('lamp_green', 'lamp_amber', 'lamp_red') if f in flags), None)
    if lamp:
        return lamp
    for f in ('inside', 'brand_body', 'brand_accent', 'active', 'hot'):
        if f in flags:
            return f
    if 'glow' in flags:
        return 'glow_glass' if 'translucent' in flags else 'glow'
    return 'glass' if 'translucent' in flags else 'opaque'


def gather(model, far):
    """-> {(joint, class, conditions): polygons}. Parts that always move and look alike become one mesh."""
    groups, lenses = {}, set()
    for part in model['parts']:
        kind = part_class(part['flags'])
        cond = sum(1 << i for i, c in enumerate(CONDITIONS) if c in part['flags'])
        cond = next((int(f.partition('=')[2]) for f in part['flags'] if f.partition('=')[0] in NUMBERED), cond)
        for tokens in part['prims']:
            if tokens[0] in ('icm', 'own'):
                found = Icm.polys(tokens, far)
            else:
                found = [(None, p) for p in prim_polys(tokens, far)]
            for own, poly in found:
                clear = (256 if own == 'glass' else 512 if 'glow' in part['flags'] else 0) if kind == 'flown' else 0     # glass and lights of a numbered part
                groups.setdefault((part['joint'], own if own and kind == 'opaque' else kind, cond | clear), []).append(poly)
            place = (part['joint'], *(t for t in tokens if not t.startswith('tint=')))
            if tokens[0] == 'icm' and kind.startswith('lamp_') and place not in lenses:
                # The unlit lens, a little smaller, stays when the lamp is off. Lamps of several colours in one place share it.
                lenses.add(place)
                for _, poly in found:
                    lens = Poly(poly.pts - poly.normals * 0.06, poly.normals, poly.uvs, 'lamp_off')
                    groups.setdefault((part['joint'], 'opaque', cond), []).append(lens)
    return groups


def far_polys(groups, least=2.5):
    out = []
    for (_, kind, cond), polys in groups.items():
        # From far a thing looks whole: bits 1 to 4 are pieces that only show when it is not.
        if kind in SOLID_FAR and (kind in NUMBERED or not cond & 30):
            for p in polys:
                if np.ptp(p.pts, 0).max() >= least:
                    out.append(Poly(p.pts, p.normals, None, 'glass_dark' if kind == 'glass' else p.mat))
    # A ball or a chip has nothing but small faces.
    return out if out or not least else far_polys(groups, 0)


def made_polys(groups, number, least=2.5):
    """What a machine makes under that number of `flown=`, whole, for far away."""
    return [Poly(p.pts, p.normals, None, 'glass_dark' if cond & 256 else p.mat) for (_, kind, cond), polys in groups.items()
            if kind == 'flown' and cond & 255 == number for p in polys if np.ptp(p.pts, 0).max() >= least]


def outside(polys, across=128):
    """The polygons that show from outside, seen from 26 sides. Dropping any that shows tears a hole that is seen from far too."""
    if len(polys) < 60:
        return polys
    every = np.concatenate([p.pts for p in polys])
    cell = max(1.0, np.ptp(every, 0).max() / across)
    points, owner = [], []
    for n, p in enumerate(polys):
        for i in range(1, len(p.pts) - 1):
            a, u, v = p.pts[0], p.pts[i] - p.pts[0], p.pts[i + 1] - p.pts[0]
            us, vs = (np.arange(0.5, k) / k for k in (int(max(np.linalg.norm(w) / cell * 1.6, 1)) + 1 for w in (u, v)))
            x, y = np.meshgrid(us, vs)
            inside = x + y <= 1
            points.append(a + x[inside][:, None] * u + y[inside][:, None] * v)
            owner.append(np.full(len(points[-1]), n))
    points, owner = np.concatenate(points), np.concatenate(owner)
    normals = np.array([(0, 0, 0) if n is None else n for n in (face_normal(p.pts) for p in polys)])
    best = np.zeros(len(polys))
    for d in Shade.DIRS / np.linalg.norm(Shade.DIRS, axis=1)[:, None]:
        side = np.cross(d, (0, 1, 0) if abs(d[1]) < 0.9 else (1, 0, 0))
        side /= np.linalg.norm(side)
        x, y = (np.floor(points @ w / cell).astype(int) for w in (side, np.cross(d, side)))
        at = (x - x.min()) * (np.ptp(y) + 1) + y - y.min()
        front = points @ d
        near = np.full(at.max() + 1, -np.inf)
        np.maximum.at(near, at, front)
        last = np.flatnonzero(front >= near[at] - 1e-9)     # the nearest of each pixel
        last = last[normals[owner[last]] @ d > 1e-3]
        best = np.maximum(best, np.bincount(owner[last], minlength=len(polys)))
    return [p for p, n in zip(polys, best) if n > 0]


# Cells across a model for its coarsest version, tried in turn. It is used where the model is some 50 pixels high.
COARSE = (40, 32, 26, 20)


def coarser(polys, steps):
    """The same surface with all corners in one cell of a grid drawn together: closed as before, and without what is thinner than a cell."""
    every = np.concatenate([p.pts for p in polys])
    low, cell = every.min(0), max(np.ptp(every, 0).max() / steps, 0.01)
    names, at = np.unique(np.floor((every - low) / cell).astype(int), axis=0, return_inverse=True)
    at = at.reshape(-1)
    middle = np.zeros((len(names), 3))
    np.add.at(middle, at, every)
    middle /= np.bincount(at)[:, None]
    out, seen, n = [], set(), 0
    for p in polys:
        ring = [k for i, k in enumerate(at[n:n + len(p.pts)]) if k != at[n + i - 1 if i else n + len(p.pts) - 1]]
        n += len(p.pts)
        for i in range(1, len(ring) - 1):
            t = (ring[0], ring[i], ring[i + 1])
            k = t.index(min(t))
            key = t[k:] + t[:k]
            if len(set(t)) < 3 or key in seen:
                continue
            pts = middle[list(t)]
            normal = face_normal(pts)
            if normal is None:
                continue
            seen.add(key)
            out.append(Poly(pts, np.tile(normal, (3, 1)), None, p.mat))
    return out


def coarsest(polys):
    """The finest grid that saves at least half, else the widest if it saves a third, else nothing."""
    full = sum(len(p.pts) - 2 for p in polys)
    for steps in COARSE if full else ():
        out = coarser(polys, steps)
        if len(out) <= (0.5 if steps != COARSE[-1] else 0.67) * full:
            return out
    return []


def build(model, atlas):
    joints = model['joints']
    near, middle = gather(model, False), gather(model, True)
    solid = [p for (_, kind, _), polys in near.items() if kind in ('opaque', 'brand_body', 'hot') for p in polys]
    every = np.concatenate([p.pts for polys in near.values() for p in polys]) / 16
    # Boxes of a vehicle differ by a hundredth of a pixel, see geo.py, and may not fall into one plane.
    unit = max(np.abs(every).max() / 32000, 1 / (2048 if model['thing'] else 1024))
    shade = Shade(solid, every[:, 1].min() > -0.3)
    head, body = [], []
    totals = [0, 0, 0]

    def add(kind, joint, cond, hi, lo):
        coarse = 1 if kind != 'far' or model['thing'] else max(1, round(1 / 512 / unit))
        v, i, nv, ni = pack_mesh(*hi, unit, coarse)
        lv, li, nlv, nli = pack_mesh(*lo, unit, coarse)
        head.append(struct.pack('<BBH4I', CLASSES.index(kind), joint, cond, nv, ni, nlv, nli))
        body.extend((v, i, lv, li))
        return ni // 3, nli // 3

    for (joint, kind, cond), polys in near.items():
        lo = middle.get((joint, kind, cond), [])
        low_mesh = finish_plain(coarsest(polys), atlas) if kind == 'far' else finish(lo, atlas, shade, model['grain'])
        a, b = add(kind, list(joints).index(joint), cond, finish(polys, atlas, shade, model['grain']), low_mesh)
        totals[0] += a
        totals[1] += b
    if not any(kind == 'far' for _, kind, _ in near):
        far = outside(far_polys(middle))
        totals[2] = add('far', 0, 0, finish_plain(far, atlas), finish_plain(coarsest(far), atlas))[0]
        # Behind it, in the order of their numbers, what the machine makes.
        for n in range(1, max(cond & 255 for _, kind, cond in middle if kind == 'flown') + 1) if model['made'] else ():
            far = outside(made_polys(middle, n))
            add('far', 0, n, finish_plain(far, atlas), finish_plain(coarsest(far), atlas))
    channels = [channel(t, joints) for t in model['anims']]
    puffs = []
    for t in model['fx']:
        gate = next((GATES.index(x[5:]) for x in t if x.startswith('when=')), 0)
        numbers = [float(x) for x in t[1:] if not x.startswith('when=')][:6]
        puffs.append(struct.pack('<BBH6f', PUFFS.index(t[0]), gate, 0, *(x / 16 for x in numbers[:3]), *(x / (16 if t[0] == 'flame' else 1) for x in (numbers[3:] + [0, 0, 0])[:3])))
    low, high = every.min(0), every.max(0)
    if model['kind'] in SWEEP:
        low, high = np.minimum(low, SWEEP[model['kind']][0]), np.maximum(high, SWEEP[model['kind']][1])
    out = [struct.pack('<4s4H9f', b'ICP3', len(joints), len(channels), len(head), len(puffs), unit, model['scale'], model['far'],
                       *low, *high)]
    for j in joints.values():
        parent = 255 if j['parent'] is None else list(joints).index(j['parent'])
        out.append(struct.pack('<BBH3f', parent, AXES[j['axis']], 0, *j['pivot']))
    data = b''.join(out + channels + head + puffs + [shadow(model, solid)] + body)
    store(model['id'] + '.bin', data)
    return len(head), totals, len(data)


def shadow(model, solid):
    """A soft dark patch for the ground under a model: 64 x 64 alpha and the square of blocks it covers.
    What stands high above the ground darkens it less. The first row is never dark: its first four bytes are how high the patch lies."""
    if model['ground'] is None:
        return bytes(4112)
    size = 64
    pts = np.concatenate([p.pts for p in solid]) / 16
    low, high = pts.min(0)[[0, 2]] - 0.8, pts.max(0)[[0, 2]] + 0.8
    grid = np.zeros((size, size))
    for p in solid:
        for i in range(1, len(p.pts) - 1):
            a, u, v = p.pts[0] / 16, (p.pts[i] - p.pts[0]) / 16, (p.pts[i + 1] - p.pts[0]) / 16
            steps = min(80, int(max(np.linalg.norm(u), np.linalg.norm(v)) / ((high - low).min() / size) * 1.5) + 2)
            s, t = np.meshgrid(np.linspace(0, 1, steps), np.linspace(0, 1, steps))
            inside = s + t <= 1.0001
            at = a + s[inside][:, None] * u + t[inside][:, None] * v
            cell = ((at[:, [2, 0]] - low[[1, 0]]) / (high - low)[[1, 0]] * size).astype(int).clip(0, size - 1)
            np.maximum.at(grid, tuple(cell.T), np.clip(1 - np.maximum(at[:, 1], 0) / 2.5, 0, 1))
    for axis, blocks in ((0, high[1] - low[1]), (1, high[0] - low[0])):
        sigma = max(0.6, 0.27 * size / blocks)
        k = np.arange(-int(3 * sigma) - 1, int(3 * sigma) + 2)
        kernel = np.exp(-k * k / (2 * sigma * sigma))
        grid = np.apply_along_axis(lambda r: np.convolve(np.pad(r, len(k) // 2), kernel / kernel.sum(), 'valid'), axis, grid)
    grid[[0, -1]] = 0
    grid[:, [0, -1]] = 0
    return struct.pack('<5f', low[0], low[1], high[0], high[1], model['ground'] / 16) + (grid * 150).astype(np.uint8).tobytes()[4:]


def model_ids():
    with open(os.path.join(ROOT, 'data', 'machines', 'machines.tsv'), encoding='utf-8') as f:
        machines = [r['id'] for r in csv.DictReader(f, delimiter='\t')]
    files = {f[:-5] for f in os.listdir(DATA) if f.endswith('.mesh')}
    # What stands on blocks has a size in blocks; only vehicles and things say `thing`.
    rest = sorted(files - set(machines))
    machines += [n for n in rest if not geo.parse_mesh(os.path.join(DATA, n + '.mesh'))['thing']]
    return machines, machines + [n for n in rest if n not in machines], files


def write_list(machines, ids, files):
    with open(os.path.join(DATA, 'aliases.tsv'), encoding='utf-8') as f:
        aliases = {r['id']: r for r in csv.DictReader(f, delimiter='\t')}
    lines = []
    # A vehicle that is another one with a paint of its own.
    ids = ids + sorted(set(aliases) - set(ids))
    for name in ids:
        a = aliases.get(name)
        if a:
            lines.append(' '.join([name, a['source'], a['w'], a['d'], a['h'], a['scale'], a['ox'], a['oy'], a['oz']]))
        elif name in files:
            m = geo.parse_mesh(os.path.join(DATA, name + '.mesh'))
            lines.append(f"{name} {name} {m['w']} {m['d']} {m['h']} 1 0 0 0 {ROCKET_KINDS.index(m['kind']) + 1 if m['kind'] else 0}")
        else:
            print(f'machine {name} has no model')
            machines = [m for m in machines if m != name]
    with open(os.path.join(ROOT, 'mesh', 'models.blood'), 'w', encoding='utf-8', newline='\n') as f:
        f.write('namespace ic_mesh\n\n// Written by tools/mesh/build.py: name, file, width, depth, height, scale, offset x y z, what it is (MK_*).\n')
        f.write('// The line number is the model number; machines come first.\n')
        f.write(f'pub const MACHINE_COUNT: u64 = {len(machines)}\n\n')
        f.write('pub fn models_text() -> str { r####"' + '\n'.join(lines) + '\n"#### }\n')
        for column, plain in (('body_color', 'E4E8ECFF'), ('accent_color', '3A6FB0FF')):
            with open(os.path.join(ROOT, 'data', 'machines', 'brands.tsv'), encoding='utf-8') as t:
                values = [int(r[column]) & 0xFFFFFF for r in csv.DictReader(t, delimiter='\t')]
            shown = [f'0x{v:06X}FFu32' if i and v else f'0x{plain}u32' for i, v in enumerate(values)]
            f.write(f"\npub const BRAND_{column.split('_')[0].upper()}: [u32; {len(shown)}] = [{', '.join(shown)}]\n")
    return len(lines)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--icm', default=ICM)
    ap.add_argument('models', nargs='*')
    args = ap.parse_args()
    Icm.folder = args.icm
    os.makedirs(OUT, exist_ok=True)
    machines, ids, files = model_ids()
    atlas = Atlas()
    models = {n: geo.parse_mesh(os.path.join(DATA, n + '.mesh')) for n in ids if n in files}
    # Every material of every file gets its tile first, in a fixed order.
    for name in sorted(models):
        for part in models[name]['parts']:
            for t in part['prims']:
                if t[0] == 'icm':
                    for _, poly in Icm.polys(t, False) + Icm.polys(t, True):
                        atlas.tile(poly.mat)
    size = 0
    for name in ids:
        if name in files and (not args.models or name in args.models):
            parts, (near, middle, far), data = build(models[name], atlas)
            size += data
            print(f'{name:32} {parts:3} parts {near:6} {middle:6} {far:5} triangles {data // 1024:5} KiB')
    atlas.write()
    print(f'{write_list(machines, ids, files)} models, {len(atlas.tiles)} tiles, {size / 1048576:.1f} MiB')


if __name__ == '__main__':
    sys.exit(main())
