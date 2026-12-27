#!/usr/bin/env python3
"""Makes models of what the original draws with code: sentries, drones, cameras and the missile truck.

  python -I tools/mesh/capture.py      (needs javac on the path: run it through tools/here.ps1, and ..\\ref)

The original's drawing code runs against capture/, which writes every face down. What comes out are data/mesh/NAME.icm
and NAME.mesh; build.py takes it from there. A sentry's lamps are the classes a prop's flags switch: `engine` ready,
`brake` out of ammo or shooting, `reverse` the muzzle flash; `look` is how far the barrel is kicked back, in ticks.
"""
import os
import re
import shutil
import struct
import subprocess
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(os.path.dirname(ROOT), 'ref', 'ic-src', 'src', 'main', 'java', 'net', 'indcomplex', 'client')
DATA = os.path.join(ROOT, 'data', 'mesh')


def read(folder, name):
    """-> joints {number: (parent, axis, degrees, pivot)}, faces [(joint, sprite, rgb, flags, points, normal, uv)]"""
    joints, faces = {}, []
    with open(os.path.join(folder, name + '.txt'), encoding='utf-8') as f:
        for line in f:
            t = line.split()
            if t[0] == 'J':
                joints[int(t[1])] = (int(t[2]), int(t[3]), float(t[4]), tuple(map(float, t[5:8])))
            else:
                v = list(map(float, t[5:]))
                faces.append((int(t[1]), t[2], int(t[3], 16), int(t[4]), tuple(tuple(v[i:i + 3]) for i in range(0, 12, 3)), tuple(v[12:15]), tuple(v[15:19])))
    return joints, faces


def write_icm(path, parts):
    """parts: {(name, far): faces}"""
    # Steps to a pixel: a corner must stay within 32767 of them.
    reach = max(abs(c) for faces in parts.values() for f in faces for p in f[4] for c in p)
    unit = 512
    while reach * unit > 32767:
        unit //= 2
    print(os.path.basename(path), f'reach {reach:g} pixels')
    mats = sorted({(f[1], f[2], f[3]) for faces in parts.values() for f in faces})
    text = lambda s: struct.pack('>H', len(s)) + s.encode()
    out = [struct.pack('>IHB', 0x49434D32, unit, len(mats))]
    out += [text(s) + struct.pack('>IB', 0xFF000000 | rgb, flags) for s, rgb, flags in mats]
    out.append(struct.pack('>H', len(parts)))
    for (name, far), faces in parts.items():
        used = [m for m in mats if any(f[1:4] == m for f in faces)]
        out.append(text(name) + struct.pack('>BB', far, len(used)))
        for m in used:
            mine = [f for f in faces if f[1:4] == m]
            out.append(struct.pack('>BH', mats.index(m), 4 * len(mine)))
            for *_, points, n, (u0, v0, u1, v1) in mine:
                for p, uv in zip(points, ((u0, v1), (u1, v1), (u1, v0), (u0, v0))):
                    out.append(struct.pack('>3h3b2H', *(round(c * unit) for c in p), *(round(c * 127) for c in n), *(round(c * 65535) for c in uv)))
            out.append(struct.pack(f'>i{4 * len(mine)}H', 4 * len(mine), *range(4 * len(mine))))
    with open(path, 'wb') as f:
        f.write(b''.join(out))


def shifted(face, dz, rgb=None):
    j, s, c, k, points, n, uv = face
    return j, s, c if rgb is None else rgb, k, tuple((x, y, z + dz) for x, y, z in points), n, uv


def smaller(faces, by):
    every = [p for f in faces for p in f[4]]
    mid = [(min(p[i] for p in every) + max(p[i] for p in every)) / 2 for i in range(3)]
    return [(*f[:4], tuple(tuple(m + (c - m) * by for c, m in zip(p, mid)) for p in f[4]), *f[5:]) for f in faces]


def sentry(folder, name):
    joints, near = read(folder, name + '.near')
    names = {0: 'base', 1: 'turret', 2: 'gun', 3: 'kick'}
    parts, back = {}, 0.0
    for far, faces, other in ((0, near, 'kicked'), (1, read(folder, name + '.far')[1], 'far_kicked')):
        for a, b in zip(faces, read(folder, f'{name}.{other}')[1], strict=True):
            moved = a[4] != b[4]
            if moved and a[0] == 2 and not back:
                back = (a[4][0][2] - b[4][0][2]) / 2
            if not a[3] & 1:
                parts.setdefault((names[3 if moved else a[0]], far), []).append(a)
    # Lamps and flash look the same from everywhere.
    solid = set(near)
    lens = [f for f in read(folder, name + '.off')[1] if f not in solid]
    parts['turret', 0] += smaller(lens, 0.9)
    parts['red', 0] = [shifted(f, 0, 0xFFFFFF) for f in near if f[3] & 1]
    parts['green', 0] = [f for f in read(folder, name + '.ready')[1] if f[3] & 1]
    parts['flash', 0] = [shifted(f, 5 * back) for f in read(folder, name + '.flash')[1] if f[3] & 1 and f[1] == 'paint_yellow']
    high = joints[2][3][1]
    top = max(p[1] for f in near for p in f[4])
    lines = ['mesh 1', f'model {name} 1 1 {int(top // 16) + 1} far=48 thing', 'joint base - 0 0 0 axis=none', 'joint turret base 0 0 0 axis=y',
             f'joint gun turret 0 {high:g} 0 axis=x', f'joint kick gun 0 {high:g} 0 axis=z']
    for part, joint, kind in (('base', 'base', ''), ('turret', 'turret', ''), ('gun', 'gun', ''), ('kick', 'kick', ''), ('red', 'turret', ' brake'),
                              ('green', 'turret', ' engine'), ('flash', 'kick', ' reverse')):
        if (part, 0) in parts:
            lines += [f'part {part} {joint}{kind}', f'icm {name} {part}']
    lines += ['drive turret turret y -1 0', 'drive gun gun_pitch x -1 0', f'drive kick cargo tz {-back:g} 0']
    write_icm(os.path.join(DATA, name + '.icm'), parts)
    return lines


def drone(folder, name):
    joints, faces = read(folder, name + '.near')
    parts = {}
    for f in faces:
        spins = f[0] and abs(joints[f[0]][2]) >= 3000
        kind = 'body' if not f[0] else 'eye' if not spins else f'blur{f[0]}' if f[3] & 2 else f'blade{f[0]}'
        parts.setdefault((kind, 0), []).append(f if not kind.startswith('blur') else (*f[:3], 0, *f[4:]))
    lines = ['mesh 1', f'model {name} 1 1 1 far=48 thing', 'joint base - 0 0 0 axis=none']
    drives = []
    for i, (parent, axis, degrees, p) in joints.items():
        lines.append(f"joint j{i} {'base' if not parent else f'j{parent}'} {p[0]:g} {p[1]:g} {p[2]:g} axis={'xyz'[axis]}")
        drives.append(f"drive j{i} {'rotor' if abs(degrees) >= 3000 else 'gun_pitch'} {'xyz'[axis]} {degrees / 3000 if abs(degrees) >= 3000 else -1:g} 0")
    for part, _ in parts:
        number = re.sub(r'\D', '', part) or next((str(i) for i, j in joints.items() if abs(j[2]) < 3000), '')
        joint = 'base' if part == 'body' else 'j' + number
        lines += [f"part {part} {joint}{' blur' if part.startswith('blur') else ' blade' if part.startswith('blade') else ''}", f'icm {name} {part}']
    write_icm(os.path.join(DATA, name + '.icm'), parts)
    return lines + drives


def camera(folder, name):
    joints, calm = read(folder, name + '.near')
    lamp = [f for f in read(folder, name + '.alert')[1] if f not in calm]
    parts = {}
    for f in calm:
        parts.setdefault(('dark' if f[1].endswith('led_off') else 'head' if f[0] else 'arm', 0), []).append(f)
    parts['red', 0] = lamp
    p = joints[1][3]
    lines = ['mesh 1', f'model {name} 1 1 1 far=48 thing', 'joint base - 0 0 0 axis=none', f'joint head base {p[0]:g} {p[1]:g} {p[2]:g} axis=y']
    for part, joint in (('arm', 'base'), ('head', 'head'), ('dark', 'head engine'), ('red', 'head brake')):
        lines += [f'part {part} {joint}', f'icm {name} {part}']
    write_icm(os.path.join(DATA, name + '.icm'), parts)
    return lines + ['drive head turret y -1 0']


def from_afar(parts, most=300):
    """Adds what is left of the parts from far away: the largest faces of all of them."""
    def area(f):
        a, b, c = f[4][:3]
        u, v = [b[i] - a[i] for i in range(3)], [c[i] - b[i] for i in range(3)]
        return sum((u[i] * v[(i + 1) % 3] - u[(i + 1) % 3] * v[i]) ** 2 for i in range(3))
    least = sorted((area(f) for faces in parts.values() for f in faces), reverse=True)[:most][-1]
    for name, _ in list(parts):
        parts[name, 1] = [f for f in parts[name, 0] if area(f) > least] or parts[name, 0][:1]


def truck(folder, name):
    joints, low = read(folder, name + '.near')
    high, loaded, flash = (read(folder, f'{name}.{s}')[1] for s in ('raised', 'loaded', 'flash'))
    names = {0: 'base', 1: 'turret', 2: 'boom'}
    # Legs and rams have two places; what is in only one of them goes by the damage switches, which leave paint as it is.
    groups = {'': [f for f in low if f in set(high)], 'low': [f for f in low if f not in set(high)], 'high': [f for f in high if f not in set(low)],
              'load': [f for f in loaded if f not in set(low)], 'fire': [f for f in flash if f not in set(high)]}
    parts, lines = {}, ['mesh 1', f'model {name} 3 1 5 far=64 thing', 'joint base - 0 0 0 axis=none']
    for i, parent, axis in ((1, 'base', 'y'), (2, 'turret', 'x')):
        lines.append(f"joint {names[i]} {parent} {' '.join(f'{c:g}' for c in joints[i][3])} axis={axis}")
    for group, kind in (('', ''), ('low', ' nodmg8'), ('high', ' dmg8'), ('load', ' dmg4'), ('fire', ' reverse')):
        for j, joint in names.items():
            mine = [f for f in groups[group] if f[0] == j]
            if mine:
                parts[joint + group, 0] = mine
                lines += [f'part {joint}{group} {joint}{kind}', f'icm {name} {joint}{group}']
    from_afar(parts)
    write_icm(os.path.join(DATA, name + '.icm'), parts)
    return lines + ['drive turret turret y -1 0', 'drive boom gun_pitch x -1 0']


def missile(folder, name):
    body = read(folder, name + '.near')[1]
    parts = {('body', 0): body, ('fire', 0): [f for f in read(folder, name + '.burn')[1] if f not in set(body)]}
    from_afar(parts)
    write_icm(os.path.join(DATA, name + '.icm'), parts)
    return ['mesh 1', f'model {name} 1 1 1 far=64 thing', 'joint base - 0 0 0 axis=none', 'part body base', f'icm {name} body', 'part fire base engine', f'icm {name} fire']


def main():
    with tempfile.TemporaryDirectory() as tmp:
        src = os.path.join(tmp, 'src')
        shutil.copytree(os.path.join(HERE, 'capture'), src)
        there = os.path.join(src, 'net', 'indcomplex', 'client', 'sentry')
        shutil.copy(os.path.join(SRC, 'sentry', 'SentryModels.java'), there)
        with open(os.path.join(SRC, 'drones', 'DroneRenderer.java'), encoding='utf-8') as f:
            body = f.read()
        body = body[body.index('    private static boolean blink'):].replace('DroneEntity', 'E').replace('Mth.clamp(xRot, -70, 70)', '2000f').replace('private void', 'void')
        with open(os.path.join(there, 'DroneShapes.java'), 'w', encoding='utf-8') as f:
            f.write('package net.indcomplex.client.sentry;\nimport net.indcomplex.client.model.RenderCtx;\nimport net.minecraft.util.Mth;\nclass DroneShapes {\n'
                    '    static class E { double xo, zo; float bankO, bankCur; double getX() { return 0; } double getZ() { return 0; } float getYRot() { return 0; } boolean isPiloted() { return true; } }\n' + body)
        with open(os.path.join(SRC, 'defense', 'LauncherModel.java'), encoding='utf-8') as f:
            body = f.read()
        with open(os.path.join(SRC, 'defense', 'MissileModel.java'), encoding='utf-8') as f:
            rocket = f.read()
        body = body[body.index('        // ------------------------------------------------------------ hardstand'):].replace('rotate(1, phi,', 'rotate(1, 1000f,') \
            .replace('rotate(0, -elev, HX', 'rotate(0, 2000f, HX').replace('MissileLauncherBlockEntity.IDLE', '0').replace('MissileLauncherBlockEntity.COOLDOWN', '3').replace('MissileModel.', '')
        rocket = rocket[rocket.index('    public static final float LENGTH'):].replace('r.pose.pushPose()', 'r.push()').replace('r.pose.popPose()', 'r.pop()').replace('r.pose.scale(', 'r.scale(')
        with open(os.path.join(there, 'LauncherShape.java'), 'w', encoding='utf-8') as f:
            f.write('package net.indcomplex.client.sentry;\nimport net.indcomplex.client.model.RenderCtx;\nimport net.minecraft.util.Mth;\nclass LauncherShape {\n'
                    '    static class E { boolean loaded; int phase, flash; boolean loaded() { return loaded; } }\n'
                    '    static final float HX = 24, HY = 56, HZ = 12, TX = 24, TZ = 12, time = 0;\n'
                    '    static void draw(RenderCtx r, E be, float elev) {\n' + body[:body.rindex('}')] + rocket)
        with open(os.path.join(SRC, 'security', 'CameraRenderer.java'), encoding='utf-8') as f:
            body = f.read()
        with open(os.path.join(there, 'CameraShape.java'), 'w', encoding='utf-8') as f:
            f.write('package net.indcomplex.client.sentry;\nimport net.indcomplex.client.model.RenderCtx;\nclass CameraShape {\n'
                    '    static void draw(RenderCtx c, boolean ceil, boolean alert, float sweep) {\n' + body[body.index('        if (!ceil) {'):body.index('        ps.popPose();')] + '    }\n'
                    + body[body.index('    private static void drawHead'):body.index('    @Override public boolean shouldRender')] + '}\n')
        files = [os.path.join(d, f) for d, _, fs in os.walk(src) for f in fs]
        subprocess.run(['javac', '-encoding', 'UTF-8', '-d', os.path.join(tmp, 'cls'), *files], check=True)
        out = os.path.join(tmp, 'out')
        os.mkdir(out)
        subprocess.run(['java', '-cp', os.path.join(tmp, 'cls'), 'net.indcomplex.client.sentry.Capture', out], check=True)
        for name in sorted({f.split('.')[0] for f in os.listdir(out)}):
            lines = (sentry if name.startswith('sentry') else camera if name.startswith('camera') else truck if name.endswith('truck') else missile if name.endswith('missile') else drone)(out, name)
            with open(os.path.join(DATA, name + '.mesh'), 'w', encoding='utf-8', newline='\n') as f:
                f.write('\n'.join(lines) + '\n')
            print(name)


if __name__ == '__main__':
    main()
