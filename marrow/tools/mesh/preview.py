#!/usr/bin/env python3
"""Pictures of the packed models as the game loads them, without the game.

  python tools/mesh/preview.py OUT.png MODEL[@running|@idle][:number behind flown=] ... [--views front,side,back,top] [--size 480x360]
"""
import argparse
import math
import os
import struct

import numpy as np
from PIL import Image, ImageDraw

import build
import geo
from pose import ACTIVE, STATE_IDLE, STATE_RUNNING, Pose

VIEWS = {'front': (32, 18), 'side': (90, 6), 'back': (212, 18), 'top': (180, 89), 'low': (20, -4), 'nose': (0, 8)}
MOVING = {'speed': 0.4, 'wheel_deg': 500.0, 'steer_deg': 14.0, 'rotor_deg': 40.0, 'rotor_spool': 1.0, 'cargo': 4.0, 'gear': 0.0,
          'turret_yaw': 28.0, 'gun_pitch': 9.0, 'throttle': 0.8}
HIDDEN = {'shadow', 'far', 'brake', 'reverse', 'tail_on', 'ab', 'gunfire', 'dmg4', 'dmg8', 'dmg16', 'dmg32', 'lamp_red'} - set(os.environ.get('SHOW', '').split())
SEEN_DAMAGE = sum(2 << i for i, c in enumerate(('dmg4', 'dmg8', 'dmg16', 'dmg32')) if c in HIDDEN)
LIGHTS = np.array([[0.2, 1.0, -0.7], [-0.2, 1.0, 0.7]])
LIGHTS /= np.linalg.norm(LIGHTS, axis=1)[:, None]


class Packed:
    """One model file."""

    def __init__(self, name):
        raw = build.load(name + '.bin')
        _, joints, channels, parts, puffs, unit, _, _, *box = struct.unpack_from('<4s4H9f', raw)
        self.low, self.high = np.array(box[:3]), np.array(box[3:])
        at = 48 + joints * 16 + channels * 60
        heads = [struct.unpack_from('<BBH4I', raw, at + i * 20) for i in range(parts)]
        at += parts * 20 + puffs * 28
        self.patch = struct.unpack_from('<4f', raw, at)
        self.shadow = np.frombuffer(raw, np.uint8, 4096, at + 16).reshape(64, 64).copy()
        self.shadow[0] = 0     # how high it lies stands there
        at += 4112
        self.parts = []
        for kind, joint, cond, *counts in heads:
            meshes = []
            for nv, ni in (counts[:2], counts[2:]):
                v, tris = build.rows_of(raw, at, nv, ni)
                v, tris = v.reshape(-1).view(np.dtype([('p', '<i2', 3), ('n', 'i1', 2), ('t', '<u2', 2)])), tris.reshape(-1, 3)
                at += nv * 12 + ni * 2
                n = v['n'] / 127.0
                z = 1 - np.abs(n).sum(1)
                fold = (1 - np.abs(n[:, ::-1])) * np.where(n >= 0, 1, -1)
                n = np.column_stack([np.where(z[:, None] < 0, fold, n), z])
                meshes.append((v['p'] * unit, n / np.linalg.norm(n, axis=1)[:, None], v['t'] / 65535.0, tris))
            self.parts.append((build.CLASSES[kind], joint, cond, meshes))


def load_atlas():
    raw = build.load('atlas.bin')
    _, w, h, shades = struct.unpack_from('<4sHHI', raw)
    bright = struct.unpack_from(f'<{shades}f', raw, 12)
    page = np.frombuffer(raw, np.uint8, w * h * 4, 12 + shades * 4).reshape(h, w, 4).astype(float)
    return np.concatenate([np.concatenate([np.minimum(page[..., :3] * b, 255), page[..., 3:]], 2) for b in bright])


# Which number of `flown=` is there, when a model is asked for as NAME@running:4.
NUMBER = None


def shown(kind, cond, running, brand):
    """-> (tint, glow, opacity), or None when the class is not drawn in this state."""
    off = ('glow active inside glow_glass engine blur lamp_green' if not running else 'lamp_amber blade').split()
    if kind in ('soot', 'flown', 'worn', 'frost', 'landed'):
        flown = NUMBER if NUMBER is not None else 3 if running else 0
        show = {'soot': True, 'flown': cond & 255 == flown, 'worn': cond <= flown, 'frost': not running, 'landed': running}[kind]
        k = min(flown, 5) * 0.17 * cond / 100 if kind == 'soot' else 0
        return ((255 - k * np.array([161, 171, 181])) / 255, kind == 'flown' and cond & 512 > 0, 1.0) if show else None
    if kind in HIDDEN or (kind in off and kind not in ('glow', 'glow_glass')) or cond & SEEN_DAMAGE:
        return None
    tint = {'brand_body': brand[0], 'brand_accent': brand[1], 'tail_off': (122, 26, 22)}.get(kind, (255, 255, 255))
    if kind == 'hot' and not running:
        tint = (106, 74, 66)
    lit = kind in ('glow', 'blink', 'red_light', 'blue_light', 'active', 'inside', 'glow_glass', 'engine') or kind.startswith('lamp_') or (kind == 'hot' and running)
    return np.array(tint) / 255, lit, 0.32 if kind == 'blur' else 1.0


def motion_of(model, running):
    if model['kind'] == 'arms':
        reach = 224 if running else 176
        return {'gun_pitch': 5 if running else 40, 'cargo': min(42, max(14, 44 - (reach - 40) * 0.0874887)), 'speed': (reach - 48) * 1.0038 + 60}
    if model['kind'] == 'rig':
        return {'speed': 160, 'cargo': 90 if running else 24}
    if model['kind'] == 'piece':
        held = 40.6 if running else 12.6
        wide = 14 if held > 30 else 0
        return {'cargo': wide, 'speed': held - wide, 'gun_pitch': 0 if running else 38, 'turret_yaw': 50 if running else 0}
    if model['kind']:
        return dict.fromkeys(('turret_yaw', 'gun_pitch', 'wheel_deg'), 90 if running else 0)
    return dict(MOVING) if running else {'cargo': 4.0, 'gear': 1.0}


def draw(name, running, view, size, atlas, far=False, zoom=1.0, brand=((228, 232, 236), (58, 111, 176))):
    model = geo.parse_mesh(os.path.join(build.DATA, name + '.mesh'))
    if model['kind'] == 'piece':
        brand = (47, 111, 208), brand[1]     # a flag's owner
    packed = Packed(name)
    pose = Pose(model)
    pose.eval(1.37, STATE_RUNNING if running else STATE_IDLE, 3.0, 5.0, 0.5, motion_of(model, running))
    names = list(model['joints'])
    w, h = size
    yaw, pitch = (math.radians(a) for a in VIEWS[view])
    out = np.array([math.sin(yaw) * math.cos(pitch), math.sin(pitch), math.cos(yaw) * math.cos(pitch)])
    side = np.array([math.cos(yaw), 0, -math.sin(yaw)])
    up = np.cross(out, side)
    middle = (packed.low + packed.high) / 2
    corners = np.array([[(packed.low, packed.high)[i >> k & 1][k] for k in range(3)] for i in range(8)]) - middle
    away = np.linalg.norm(corners[0]) * 3.2
    seen = lambda p: np.column_stack([(p - middle) @ side, (p - middle) @ up, away - (p - middle) @ out])
    c = seen(corners + middle)
    focal = zoom * min(w * 0.46 / np.abs(c[:, 0] / c[:, 2]).max(), h * 0.44 / np.abs(c[:, 1] / c[:, 2]).max())
    color = np.zeros((h, w, 3)) + (126, 168, 220)
    depth = np.full((h, w), 1e9)
    # Grass, and the model's own shadow on it.
    ys, xs = np.mgrid[0:h, 0:w] + 0.5
    ray = ((xs - w / 2) / focal)[..., None] * side + ((h / 2 - ys) / focal)[..., None] * up - out
    eye = middle + out * away
    # What hangs below its origin gets a lower lawn.
    floor = packed.low[1] if packed.low[1] < -1.2 or packed.high[1] < 0.01 else 0.0
    t = np.where(np.abs(ray[..., 1]) > 1e-6, (floor - eye[1]) / ray[..., 1], -1)
    ground = (t > 0) & (t < away * 6)
    gx, gz = eye[0] + ray[..., 0] * t, eye[2] + ray[..., 2] * t
    color[ground] = (104, 140, 74)
    color[ground & ((np.floor(gx) + np.floor(gz)) % 2 == 0)] = (100, 135, 71)
    x0, z0, x1, z1 = packed.patch
    u, v = (gx - x0) / max(x1 - x0, 1e-9), (gz - z0) / max(z1 - z0, 1e-9)
    under = ground & (x1 > x0) & (u >= 0) & (u < 1) & (v >= 0) & (v < 1)
    color[under] *= 1 - packed.shadow[(v[under] * 64).astype(int), (u[under] * 64).astype(int)][:, None] / 255
    depth[ground] = t[ground]
    later = []
    for kind, joint, cond, meshes in packed.parts:
        look = (np.ones(3), False, 1.0) if far and kind == 'far' and cond in (0, NUMBER) else None if far else shown(kind, cond, running, brand)
        if look is None:
            continue
        pts, normals, uvs, tris = meshes[1 if far == 'coarse' and len(meshes[1][3]) else 0]
        if len(tris) == 0:
            continue
        r, move = np.array(pose.mats[0][names[joint]], float), np.array(pose.mats[1][names[joint]], float)
        item = seen(pts @ r.T + move), normals @ r.T, uvs, tris, look
        (later if kind in ('glass', 'glow_glass', 'blur') else later[:0]).append(item)
        if kind not in ('glass', 'glow_glass', 'blur'):
            raster(color, depth, focal, atlas, *item, True)
    for item in later:
        raster(color, depth, focal, atlas, *item, False)
    return Image.fromarray(color.clip(0, 255).astype(np.uint8))


def raster(color, depth, focal, atlas, pts, normals, uvs, tris, look, solid):
    h, w = depth.shape
    tint, lit, opacity = look
    sx, sy = w / 2 + pts[:, 0] / pts[:, 2] * focal, h / 2 - pts[:, 1] / pts[:, 2] * focal
    light = np.ones(len(pts)) if lit else np.minimum(1, 0.4 + 0.6 * np.maximum(0, normals @ LIGHTS.T).sum(1))
    for a, b, c in tris:
        area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (sy[b] - sy[a])
        if area >= -1e-9 and solid or abs(area) < 1e-9:
            continue
        lx, hx = max(0, int(min(sx[a], sx[b], sx[c]))), min(w, int(max(sx[a], sx[b], sx[c])) + 1)
        ly, hy = max(0, int(min(sy[a], sy[b], sy[c]))), min(h, int(max(sy[a], sy[b], sy[c])) + 1)
        if lx >= hx or ly >= hy:
            continue
        y, x = np.mgrid[ly:hy, lx:hx] + 0.5
        wb = ((x - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (y - sy[a])) / area
        wc = ((sx[b] - sx[a]) * (y - sy[a]) - (x - sx[a]) * (sy[b] - sy[a])) / area
        wa = 1 - wb - wc
        q = wa / pts[a, 2] + wb / pts[b, 2] + wc / pts[c, 2]
        z = 1 / np.where(np.abs(q) < 1e-9, 1e-9, q)
        hit = (wa >= 0) & (wb >= 0) & (wc >= 0) & (z < depth[ly:hy, lx:hx])
        if not hit.any():
            continue
        z = z[hit]
        wa, wb, wc = wa[hit] / pts[a, 2] * z, wb[hit] / pts[b, 2] * z, wc[hit] / pts[c, 2] * z
        uv = wa[:, None] * uvs[a] + wb[:, None] * uvs[b] + wc[:, None] * uvs[c]
        texel = atlas[(uv[:, 1] * atlas.shape[0]).astype(int).clip(0, atlas.shape[0] - 1), (uv[:, 0] * atlas.shape[1]).astype(int).clip(0, atlas.shape[1] - 1)]
        rgb = texel[:, :3] * tint * (wa * light[a] + wb * light[b] + wc * light[c])[:, None]
        k = opacity if solid else texel[:, 3:] / 255 * opacity
        color[ly:hy, lx:hx][hit] = rgb if solid else color[ly:hy, lx:hx][hit] * (1 - k) + rgb * k
        if solid:
            depth[ly:hy, lx:hx][hit] = z


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('out')
    ap.add_argument('models', nargs='+')
    ap.add_argument('--views', default='front,side,back,top')
    ap.add_argument('--size', default='480x360')
    ap.add_argument('--zoom', type=float, default=1.0)
    ap.add_argument('--columns', type=int, default=0, help='pictures in a row; default is one row per model')
    ap.add_argument('--far', action='store_true', help='the version for far away')
    args = ap.parse_args()
    size = tuple(int(x) for x in args.size.split('x'))
    views = args.views.split(',')
    columns = args.columns or len(views)
    atlas = load_atlas()
    count = len(args.models) * len(views)
    sheet = Image.new('RGB', (size[0] * columns, size[1] * -(-count // columns)))
    for i in range(count):
        name, _, state = args.models[i // len(views)].partition('@')
        view = views[i % len(views)]
        global NUMBER
        state, _, number = state.partition(':')
        NUMBER = int(number) if number else None
        picture = draw(name, state == 'running', view, size, atlas, args.far, args.zoom)
        ImageDraw.Draw(picture).text((6, 4), f'{name} {state} {view}', fill=(255, 255, 255))
        sheet.paste(picture, (i % columns * size[0], i // columns * size[1]))
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    sheet.save(args.out)
    print(args.out)


if __name__ == '__main__':
    main()
