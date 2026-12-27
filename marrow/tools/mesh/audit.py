#!/usr/bin/env python3
"""Checks that nothing in a model hangs in the air, flickers or moves through a wall.

  python tools/mesh/audit.py [MODEL ...]     exits 1 when something is wrong
  python tools/mesh/audit.py --blocks        lists the blocks that still are plain cubes instead of their model

ground  every piece touches, over others, the floor, in every state
flicker no two pieces have faces in the same place looking the same way
mount   lamps, panels and screens sit on something solid
inside  what moves stays in the machine's blocks and out of its walls
"""
import json
import struct
import zlib
import os
import sys

import numpy as np

import build
import geo
from pose import Pose

# What swings or turns out of its blocks in the original too.
OUTSIDE = {('autoclave', 'door'), ('band_saw', 'bow'), ('crucible_furnace', 'lid'), ('gen_wind', 'rotor'), ('heat_treat_oven', 'door'),
           ('launch_pad', 'arm0'), ('launch_pad', 'arm1'), ('launch_pad', 'arm2'), ('missile_launcher', 'elev')}
MOUNTED = ('screen', 'panel', 'lamp_')
# Never seen together.
APART = [{'lamp_amber', 'lamp_red'}, {'lamp_green', 'lamp_amber'}, {'lamp_green', 'lamp_red'}, {'tail_off', 'brake'}, {'tail_off', 'tail_on'}, {'engine', 'ab'}, {'engine', 'brake'}, {'blur', 'blade'}, {'blur', 'opaque'}]
# Its pieces are held by blocks of the world.
ON_BLOCKS = {'plant_rotor'}
# Shows one of its switched parts at a time: the suit of a card.
ONE_OF = {'casino_card'}
MOTION = {'gear': 1.0, 'cargo': 4.0}
# Those whose `look` ends earlier.
LEAST = {'rail_boxcar': {'cargo': 1.0}}


class Piece:
    def __init__(self, part, tokens):
        self.part, self.joint, self.mat = part['name'], part['joint'], tokens[2 if tokens[0] in ('icm', 'own') else 1]
        found = [p for _, p in build.Icm.polys(tokens, False)] if tokens[0] in ('icm', 'own') else build.prim_polys(tokens, False)
        self.own = tokens[0] not in ('icm', 'own')
        self.polys = [p.pts / 16 for p in found if len(p.pts) > 2]
        self.mats = [p.mat for p in found if len(p.pts) > 2]
        pts = np.concatenate(self.polys)
        self.low, self.high = pts.min(0), pts.max(0)
        self.corners = np.array([[(self.low, self.high)[i >> k & 1][k] for k in range(3)] for i in range(8)])
        self.kind = build.part_class(part['flags'])
        self.when = {f for f in part['flags'] if f in build.CONDITIONS}
        self.number = next((f for f in part['flags'] if f.startswith('flown=')), None)
        self.mounted = self.kind.startswith('lamp_') or self.mat.startswith(MOUNTED)

# Solid on purpose: lenses, a face that glows, and liquid in a tank. `glass_dark` is the tinted window that nobody looks through.
SOLID_GLASS = {'agv_robot', 'humanoid_robot', 'manpads_missile', 'marine_outfit_shop', 'mount_recoilless', 'mount_spike', 'mount_tow', 'sinker_edm', 'waterjet', 'wire_edm'}


def boxes(model, pieces, state, t, age, run, progress):
    pose = Pose(model)
    pose.eval(t, state, age, run, progress, {**MOTION, **LEAST.get(model['id'], {})})
    out = np.empty((len(pieces), 2, 3))
    for i, p in enumerate(pieces):
        at = p.corners @ np.array(pose.mats[0][p.joint], float).T + pose.mats[1][p.joint]
        out[i] = at.min(0), at.max(0)
    return out


def gaps(b):
    """How far apart every two boxes are on each axis; below zero they overlap."""
    return np.maximum(b[:, None, 0] - b[None, :, 1], b[None, :, 0] - b[:, None, 1])


def reach(links, start):
    seen = start.copy()
    while True:
        more = seen | links[seen].any(0)
        if (more == seen).all():
            return seen
        seen = more


def apart(pieces):
    """Which pieces are never there at once, since they belong to different numbers of `flown=`."""
    names = np.array([p.number or '' for p in pieces])
    return (names[:, None] != names) & (names != '')[:, None] & (names != '')


def ground(model, pieces):
    if model['id'] in ON_BLOCKS:
        return set()
    bad, never = set(), apart(pieces)
    for state in range(7):
        for t in (0.0, 0.37, 1.13, 2.71, 4.9):
            b = boxes(model, pieces, state, t, 2.5, 8.0, (t * 0.31 + state * 0.17) % 1)
            seen = reach((gaps(b) <= 0.03).all(2) & ~never, b[:, 0, 1] <= max(0.03, b[:, 0, 1].min() + 0.01))
            bad |= {pieces[i].part for i in np.flatnonzero(~seen)}
    return bad


def overlap(a, b, n):
    """The area two convex polygons in one plane share, and its middle."""
    u = np.cross(n, [1.0, 0, 0] if abs(n[0]) < 0.9 else [0, 1.0, 0])
    u /= np.linalg.norm(u)
    v = np.cross(n, u)
    poly, clip = [np.column_stack([p @ u, p @ v]) for p in (a, b)]
    for i in range(len(clip)):
        p, q = clip[i], clip[(i + 1) % len(clip)]
        side = (q[0] - p[0]) * (poly[:, 1] - p[1]) - (q[1] - p[1]) * (poly[:, 0] - p[0])
        out = []
        for k in range(len(poly)):
            j = (k + 1) % len(poly)
            if side[k] >= 0:
                out.append(poly[k])
            if side[k] * side[j] < 0:
                out.append(poly[k] + (poly[j] - poly[k]) * side[k] / (side[k] - side[j]))
        if len(out) < 3:
            return 0.0, None
        poly = np.array(out)
    x, y = poly.T
    return abs(x @ np.roll(y, -1) - y @ np.roll(x, -1)) / 2, x.mean() * u + y.mean() * v + (a[0] @ n) * n


SIDES = build.Shade.DIRS / np.linalg.norm(build.Shade.DIRS, axis=1)[:, None]
ATLAS = build.Atlas()


def colour(mat):
    """What a material looks like from a few steps away."""
    x, y = ATLAS.tile(mat)
    return ATLAS.page[y:y + build.TILE, x:x + build.TILE, :3].reshape(-1, 3).mean(0)


def in_sight(point, n, tris):
    """Whether a straight way out leads from just over that point of a face."""
    a, u, v = tris
    for d in SIDES[SIDES @ n > 0.2]:
        h = np.cross(d, v)
        k = (u * h).sum(1)
        ok = np.abs(k) > 1e-12
        f = np.where(ok, 1 / np.where(ok, k, 1), 0)
        s = point + n * 0.004 - a
        x = f * (s * h).sum(1)
        q = np.cross(s, u)
        y = f * (q @ d)
        if not (ok & (x >= 0) & (y >= 0) & (x + y <= 1) & (f * (v * q).sum(1) > 1e-6)).any():
            return True
    return False


def flicker(model, pieces):
    faces = {}
    for i, piece in enumerate(pieces):
        for pts, mat in zip(piece.polys, piece.mats):
            n = build.face_normal(pts)
            if n is not None:
                key = (piece.joint, *np.round(n * 200).astype(int))
                faces.setdefault(key, []).append((n @ pts[0], i, pts, n, mat))
    bad = set()
    fans = [(p[0], p[i] - p[0], p[i + 1] - p[0]) for piece in pieces if not piece.when for p in piece.polys for i in range(1, len(p) - 1)]
    tris = [np.array(k) for k in zip(*fans)] if fans else [np.zeros((0, 3))] * 3
    for same in faces.values():
        same.sort(key=lambda f: f[0])
        for i, (d, a, pts, n, mat) in enumerate(same):
            for e, b, other, _, its in same[i + 1:]:
                if e - d > 0.0004:
                    break
                p, q = pieces[a], pieces[b]
                if a == b or p.number and q.number and p.number != q.number or (n[1] < -0.99 and abs(d) < 0.002) or {p.kind, q.kind} in APART or (model['kind'] == 'rig' or model['id'] in ONE_OF) and p.when and q.when and p.when != q.when or any('no' + w in q.when for w in p.when) or any('no' + w in p.when for w in q.when):
                    continue
                area, middle = overlap(pts, other, n)
                area *= 256
                # Two faces in one place are only a fault where they look different and somebody can see it.
                if area > 1.6 and np.abs(colour(mat) - colour(its)).sum() > 45 and in_sight(middle, n, tris):
                    at = ' '.join(f'{x:.1f}' for x in (pts.mean(0) + other.mean(0)) * 8)
                    bad.add(f'{p.part} {p.mat} and {q.part} {q.mat}, {area:.1f} px at {at} facing {np.round(n, 2)}')
    return bad


def mount(model, pieces):
    b = np.array([(p.low, p.high) for p in pieces])
    g = gaps(b)
    touch = np.zeros(g.shape[:2], bool)
    for k in range(3):
        touch |= (g[..., k] <= 0.004) & (g[..., (k + 1) % 3] <= -0.6 / 16) & (g[..., (k + 2) % 3] <= -0.6 / 16)
    solid = np.array([not p.mounted and p.mat != 'button' for p in pieces])
    return {p.part for i, p in enumerate(pieces) if p.mounted and p.own and not reach(touch, np.arange(len(pieces)) == i)[solid].any()}


def window(name, model):
    """Glass in a part that is not translucent is a wall: nobody sees what is behind it."""
    for part in model['parts']:
        if 'translucent' in part['flags'] or 'far' in part['flags']:
            continue
        for mat in {t[1] for t in part['prims']}:
            if mat == 'glass' or mat == 'glass_blue' and name not in SOLID_GLASS:
                yield f"{mat} in {part['name']}, which is not translucent"


def inside(model, pieces):
    moving = {t[i] for t in model['anims'] for i in ((1, 2, 3) if t[0] == 'ik2' else (1,))}
    for name, joint in model['joints'].items():
        if joint['parent'] in moving:
            moving.add(name)
    # Pieces of the original's files are one big box here and move as they did there, so this looks at our own ones only.
    placed = {t[1] for t in model['anims'] if t[0] == 'build'}
    moves = np.array([p.joint in moving and p.own and p.joint not in placed and (model['id'], p.part) not in OUTSIDE for p in pieces])
    if not moves.any():
        return set()
    size = np.array([model['w'], model['h'], model['d']]) / model['scale']
    wall = np.zeros(len(pieces), bool)
    for i, p in enumerate(pieces):
        edge = (p.low[[0, 2]] < 0.25).any() or (p.high[[0, 2]] > size[[0, 2]] - 0.25).any() or p.high[1] > size[1] - 0.25
        wall[i] = p.own and p.joint not in moving and p.high[1] > 2.2 and edge and np.sort(p.high - p.low)[1] >= 0.3
    bad = set()
    for state in range(7):
        for k in range(32):
            b = boxes(model, pieces, state, k * 0.41 + 0.13, k * 0.19 + 0.07, 2 + 0.3 * k, k * 0.173 % 1)
            out = (b[:, 0] < -0.01).any(1) | (b[:, 1] > size + 0.01).any(1)
            through = ((gaps(b) < -0.03).all(2) & wall).any(1)
            bad |= {f'{pieces[i].part} leaves' for i in np.flatnonzero(out & moves)}
            bad |= {f'{pieces[i].part} in a wall' for i in np.flatnonzero(through & moves)}
    return bad


def cubes():
    """Blocks that a renderer drew in the original and that still are a plain cube here. Must be empty before a release."""
    blocks = 'src/main/resources/assets/indcomplex/models/block'
    old, new = os.path.join(build.ROOT, '..', 'ref', 'ic-src', blocks), os.path.join(build.ROOT, 'mod', 'assets', 'indcomplex', 'models', 'block')
    for folder, _, names in os.walk(old):
        for name in names:
            with open(os.path.join(folder, name), encoding='utf-8') as f:
                was = json.load(f)
            path = os.path.join(new, os.path.relpath(os.path.join(folder, name), old))
            if was.get('parent') or was.get('elements') or not os.path.exists(path):
                continue
            with open(path, encoding='utf-8') as f:
                if json.load(f).get('parent') == 'minecraft:block/cube_all':
                    yield os.path.relpath(path, new).replace(os.sep, '/')[:-5]


def main():
    if sys.argv[1:] == ['--blocks']:
        left = sorted(cubes())
        print('\n'.join(left) + f'\n{len(left)} blocks still are plain cubes')
        return len(left) > 0
    machines, ids, files = build.model_ids()
    wrong = 0
    for name in sys.argv[1:] or [n for n in ids if n in files]:
        model = geo.parse_mesh(os.path.join(build.DATA, name + '.mesh'))
        pieces = [Piece(part, t) for part in model['parts'] if 'far' not in part['flags'] for t in part['prims'] if 'hi=0' not in t]
        checks = [ground, flicker, mount] + ([inside] if name in machines else [])
        for check in checks:
            for what in sorted(check(model, pieces)):
                print(f'{name}: {check.__name__}: {what}')
                wrong += 1
        for what in sorted(window(name, model)):
            print(f'{name}: window: {what}')
            wrong += 1
    # What is packed opens again as what it was: `opened` compares the length, the first letters tell the kind.
    for file in sorted(os.listdir(build.OUT)):
        first = {'atlas.bin': b'ICA1', 'people.bin': b'ICF'}.get(file, b'ICP3')
        try:
            good = build.load(file).startswith(first)
        except (AssertionError, ValueError, zlib.error, struct.error):
            good = False
        if not good:
            print(f'{file}: packed: does not open')
            wrong += 1
        # marrow pack refuses what shrinks too well: over 256 KiB 25:1, over 4 KiB 50:1.
        with open(os.path.join(build.OUT, file), 'rb') as f:
            stored = f.read()
        if len(stored) > 4096 and len(stored) > (25 if len(stored) > 262144 else 50) * len(zlib.compress(stored, 9)):
            print(f'{file}: packed: shrinks too well for marrow pack')
            wrong += 1
    print(f'{wrong} wrong')
    return wrong > 0


if __name__ == '__main__':
    sys.exit(main())
