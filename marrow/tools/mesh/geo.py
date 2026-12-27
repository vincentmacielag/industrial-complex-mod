"""Geometry of .mesh primitives, .mesh parsing, and the sprites the models are painted with."""
import collections
import math
import os
import struct
import zlib

import numpy as np

AXIS = {'x': 0, 'y': 1, 'z': 2}


def vadd(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def vsub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def vmul(a, s):
    return (a[0] * s, a[1] * s, a[2] * s)


def vdot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def vcross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def vnorm(a):
    l = math.sqrt(vdot(a, a))
    if l < 1e-9:
        return (0.0, 1.0, 0.0)
    return (a[0] / l, a[1] / l, a[2] / l)


def axis_pt(axis, c, along, a, b):
    if axis == 0:
        return (c[0] + along, c[1] + a, c[2] + b)
    if axis == 1:
        return (c[0] + a, c[1] + along, c[2] + b)
    return (c[0] + a, c[1] + b, c[2] + along)


def rot_axis(p, axis, deg, pivot):
    if abs(deg) < 1e-9:
        return p
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y, z = p[0] - pivot[0], p[1] - pivot[1], p[2] - pivot[2]
    if axis == 0:
        y, z = y * c - z * s, y * s + z * c
    elif axis == 1:
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + pivot[0], y + pivot[1], z + pivot[2])


def rot_vec(v, axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y, z = v
    if axis == 0:
        return (x, y * c - z * s, y * s + z * c)
    if axis == 1:
        return (x * c + z * s, y, -x * s + z * c)
    return (x * c - y * s, x * s + y * c, z)


class Builder:
    def __init__(self, model):
        self.model = model
        self.verts = []  # (pos px, normal, uv(fu,fv))
        self.tris = []  # (mat, i0,i1,i2, glow)
        self.cur_mat = 'dark'
        self.cur_glow = False
        self.cur_part = None
        self.rot = None
        self.model_parts = []

    def _add_v(self, p, n, uv):
        if self.rot is not None:
            p = rot_axis(p, self.rot[0], self.rot[1], self.rot[2])
            n = rot_vec(n, self.rot[0], self.rot[1])
        self.verts.append((p, n, uv))
        return len(self.verts) - 1

    def _quad(self, pts, normals, uvs, want_n=None):
        # pts ordered; fix winding using cross product against desired normal
        p0, p1, p2, p3 = pts
        cr = vcross(vsub(p1, p0), vsub(p2, p0))
        nn = want_n if want_n is not None else normals[0]
        if vdot(cr, nn) < 0:
            pts = [p0, p3, p2, p1]
            normals = [normals[0], normals[3], normals[2], normals[1]]
            uvs = [uvs[0], uvs[3], uvs[2], uvs[1]]
        ids = [self._add_v(pts[i], normals[i], uvs[i]) for i in range(4)]
        g = self.cur_glow
        self.tris.append((self.cur_mat, ids[0], ids[1], ids[2], g))
        self.tris.append((self.cur_mat, ids[0], ids[2], ids[3], g))

    def _tri(self, pts, normals, uvs, want_n):
        p0, p1, p2 = pts
        cr = vcross(vsub(p1, p0), vsub(p2, p0))
        if vdot(cr, want_n) < 0:
            pts = [p0, p2, p1]
            normals = [normals[0], normals[2], normals[1]]
            uvs = [uvs[0], uvs[2], uvs[1]]
        ids = [self._add_v(pts[i], normals[i], uvs[i]) for i in range(3)]
        self.tris.append((self.cur_mat, ids[0], ids[1], ids[2], self.cur_glow))

    def box(self, mat, x0, y0, z0, x1, y1, z1, bevel=0.0):
        self.cur_mat = mat
        x0, x1 = min(x0, x1), max(x0, x1)
        y0, y1 = min(y0, y1), max(y0, y1)
        z0, z1 = min(z0, z1), max(z0, z1)
        if x1 - x0 <= 1e-4 or y1 - y0 <= 1e-4 or z1 - z0 <= 1e-4:
            return
        if bevel <= 0.02 or min(x1 - x0, y1 - y0, z1 - z0) < 2.2:
            self._plain_box(x0, y0, z0, x1, y1, z1)
        else:
            b = min(bevel, 0.45 * min(x1 - x0, y1 - y0, z1 - z0))
            self._bevel_box(x0, y0, z0, x1, y1, z1, b)

    def _plain_box(self, x0, y0, z0, x1, y1, z1):
        uv = [(0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0)]
        faces = [
            ([x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1], (1, 0, 0)),
            ([x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0], (-1, 0, 0)),
            ([x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0], (0, 1, 0)),
            ([x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1], (0, -1, 0)),
            ([x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1], (0, 0, 1)),
            ([x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0], (0, 0, -1)),
        ]
        for f in faces:
            pts = [tuple(p) for p in f[:4]]
            n = f[4]
            self._quad(pts, [n] * 4, uv, n)

    def _bevel_box(self, x0, y0, z0, x1, y1, z1, b):
        # 6 inset face rectangles
        uv = [(0.04, 0.04), (0.96, 0.04), (0.96, 0.96), (0.04, 0.96)]
        faces = [
            ([(x1, y0 + b, z1 - b), (x1, y0 + b, z0 + b), (x1, y1 - b, z0 + b), (x1, y1 - b, z1 - b)], (1, 0, 0)),
            ([(x0, y0 + b, z0 + b), (x0, y0 + b, z1 - b), (x0, y1 - b, z1 - b), (x0, y1 - b, z0 + b)], (-1, 0, 0)),
            ([(x0 + b, y1, z0 + b), (x0 + b, y1, z1 - b), (x1 - b, y1, z1 - b), (x1 - b, y1, z0 + b)], (0, 1, 0)),
            ([(x0 + b, y0, z0 + b), (x1 - b, y0, z0 + b), (x1 - b, y0, z1 - b), (x0 + b, y0, z1 - b)], (0, -1, 0)),
            ([(x0 + b, y0 + b, z1), (x1 - b, y0 + b, z1), (x1 - b, y1 - b, z1), (x0 + b, y1 - b, z1)], (0, 0, 1)),
            ([(x1 - b, y0 + b, z0), (x0 + b, y0 + b, z0), (x0 + b, y1 - b, z0), (x1 - b, y1 - b, z0)], (0, 0, -1)),
        ]
        for pts, n in faces:
            self._quad(pts, [n] * 4, uv, n)
        # 12 edges: each connects two face-inset edges
        def edge(pts, n):
            self._quad(pts, [n] * 4, [(0.04, 0.04), (0.96, 0.04), (0.96, 0.96), (0.04, 0.96)], n)
        s2 = 1.0 / math.sqrt(2.0)
        # x-varying edges (along X) between y/z faces
        for y in (y0, y1):
            for z in (z0, z1):
                sy = 1 if y == y1 else -1
                sz = 1 if z == z1 else -1
                ys = y - sy * b
                zs = z - sz * b
                pts = [(x0 + b, y, zs), (x1 - b, y, zs), (x1 - b, ys, z), (x0 + b, ys, z)]
                edge(pts, (0, sy * s2, sz * s2))
        # y-varying edges (along Y) between x/z faces
        for x in (x0, x1):
            for z in (z0, z1):
                sx = 1 if x == x1 else -1
                sz = 1 if z == z1 else -1
                xs = x - sx * b
                zs = z - sz * b
                pts = [(xs, y0 + b, z), (xs, y1 - b, z), (x, y1 - b, zs), (x, y0 + b, zs)]
                edge(pts, (sx * s2, 0, sz * s2))
        # z-varying edges (along Z) between x/y faces
        for x in (x0, x1):
            for y in (y0, y1):
                sx = 1 if x == x1 else -1
                sy = 1 if y == y1 else -1
                xs = x - sx * b
                ys = y - sy * b
                pts = [(x, ys, z0 + b), (x, ys, z1 - b), (xs, y, z1 - b), (xs, y, z0 + b)]
                edge(pts, (sx * s2, sy * s2, 0))
        # 8 corners
        s3 = 1.0 / math.sqrt(3.0)
        for x in (x0, x1):
            for y in (y0, y1):
                for z in (z0, z1):
                    sx = 1 if x == x1 else -1
                    sy = 1 if y == y1 else -1
                    sz = 1 if z == z1 else -1
                    p1 = (x, y - sy * b, z - sz * b)
                    p2 = (x - sx * b, y, z - sz * b)
                    p3 = (x - sx * b, y - sy * b, z)
                    n = (sx * s3, sy * s3, sz * s3)
                    self._tri([p1, p2, p3], [n, n, n], [(0.2, 0.2), (0.8, 0.2), (0.8, 0.8)], n)

    def cyl(self, mat, axis, c, r, length, sides=12, r1=None, cap=True):
        self.cur_mat = mat
        if r <= 1e-4 or length <= 1e-4:
            return
        if r1 is None:
            r1 = r
        half = length / 2.0
        if axis == 0:
            def ring_pt(along, ang, rad):
                return (c[0] + along, c[1] + math.cos(ang) * rad, c[2] + math.sin(ang) * rad)

            def rad_dir(ang):
                return (0.0, math.cos(ang), math.sin(ang))
            ax = (1.0, 0.0, 0.0)
        elif axis == 1:
            def ring_pt(along, ang, rad):
                return (c[0] + math.cos(ang) * rad, c[1] + along, c[2] + math.sin(ang) * rad)

            def rad_dir(ang):
                return (math.cos(ang), 0.0, math.sin(ang))
            ax = (0.0, 1.0, 0.0)
        else:
            def ring_pt(along, ang, rad):
                return (c[0] + math.cos(ang) * rad, c[1] + math.sin(ang) * rad, c[2] + along)

            def rad_dir(ang):
                return (math.cos(ang), math.sin(ang), 0.0)
            ax = (0.0, 0.0, 1.0)
        slope = 0.0 if abs(r - r1) < 1e-6 else (r - r1) / length
        for i in range(sides):
            a0 = 2 * math.pi * i / sides
            a1 = 2 * math.pi * (i + 1) / sides
            p00 = ring_pt(-half, a0, r)
            p01 = ring_pt(-half, a1, r)
            p10 = ring_pt(half, a0, r1)
            p11 = ring_pt(half, a1, r1)
            n0 = vnorm(vadd(rad_dir(a0), vmul(ax, slope)))
            n1 = vnorm(vadd(rad_dir(a1), vmul(ax, slope)))
            u0, u1 = i / sides, (i + 1) / sides
            self._quad([p00, p01, p11, p10], [n0, n1, n1, n0], [(u0, 0.0), (u1, 0.0), (u1, 1.0), (u0, 1.0)], n0)
        if cap:
            for end, rad, nrm in ((-half, r, vmul(ax, -1.0)), (half, r1, ax)):
                if rad <= 1e-4:
                    continue
                ctr = ring_pt(end, 0.0, 0.0)
                for i in range(sides):
                    a0 = 2 * math.pi * i / sides
                    a1 = 2 * math.pi * (i + 1) / sides
                    pa = ring_pt(end, a0, rad)
                    pb = ring_pt(end, a1, rad)
                    ua = (0.5 + 0.48 * math.cos(a0), 0.5 + 0.48 * math.sin(a0))
                    ub = (0.5 + 0.48 * math.cos(a1), 0.5 + 0.48 * math.sin(a1))
                    self._tri([ctr, pa, pb], [nrm, nrm, nrm], [(0.5, 0.5), ua, ub], nrm)

    def cone(self, mat, axis, c, r0, r1, length, sides=12):
        self.cyl(mat, axis, c, r0, length, sides, r1=r1, cap=True)

    def gear(self, mat, axis, c, r, length, teeth, depth=0.0):
        if depth <= 0:
            depth = max(0.35, r * 0.22)
        self.cyl(mat, axis, c, r - depth, length, max(12, min(24, teeth * 2)))
        half = length / 2.0
        if axis == 0:
            def pt(along, ang, rad):
                return (c[0] + along, c[1] + math.cos(ang) * rad, c[2] + math.sin(ang) * rad)
        elif axis == 1:
            def pt(along, ang, rad):
                return (c[0] + math.cos(ang) * rad, c[1] + along, c[2] + math.sin(ang) * rad)
        else:
            def pt(along, ang, rad):
                return (c[0] + math.cos(ang) * rad, c[1] + math.sin(ang) * rad, c[2] + along)
        ax = (1.0 if axis == 0 else 0.0, 1.0 if axis == 1 else 0.0, 1.0 if axis == 2 else 0.0)
        self.cur_mat = mat
        for t in range(teeth):
            ac = 2 * math.pi * (t + 0.5) / teeth
            hw = 0.40 * 2 * math.pi / teeth
            a0, a1 = ac - hw, ac + hw
            ri, ro = r - depth, r
            # 5 faces: outer tip, two flanks, two axial ends
            def quad_pts(fn):
                return fn()
            p = [
                pt(-half, a0, ri), pt(-half, a0, ro), pt(half, a0, ro), pt(half, a0, ri),
                pt(-half, a1, ro), pt(half, a1, ro),
                pt(-half, a1, ri), pt(half, a1, ri),
                pt(-half, ac, ro), pt(half, ac, ro),
                pt(-half, ac, ri), pt(half, ac, ri),
            ]
            # local frame around ac: radial rdir, tangent tdir
            if axis == 0:
                rdir = (0.0, math.cos(ac), math.sin(ac))
                tdir = (0.0, -math.sin(ac), math.cos(ac))
            elif axis == 1:
                rdir = (math.cos(ac), 0.0, math.sin(ac))
                tdir = (-math.sin(ac), 0.0, math.cos(ac))
            else:
                rdir = (math.cos(ac), math.sin(ac), 0.0)
                tdir = (-math.sin(ac), math.cos(ac), 0.0)
            # outer tip
            self._quad([pt(-half, ac, ro), pt(half, ac, ro), pt(half, ac, ro), pt(-half, ac, ro)] if False else
                       [pt(-half, a0, ro), pt(-half, a1, ro), pt(half, a1, ro), pt(half, a0, ro)],
                       [rdir] * 4, [(0, 0), (1, 0), (1, 1), (0, 1)], rdir)
            # flanks
            n0 = vnorm(vsub(vmul(rdir, math.cos(hw)), vmul(tdir, math.sin(hw))))
            n1 = vnorm(vsub(vmul(rdir, math.cos(hw)), vmul(tdir, -math.sin(hw))))
            self._quad([pt(-half, a0, ri), pt(-half, a0, ro), pt(half, a0, ro), pt(half, a0, ri)], [n0] * 4,
                       [(0, 0), (1, 0), (1, 1), (0, 1)], n0)
            self._quad([pt(-half, a1, ro), pt(-half, a1, ri), pt(half, a1, ri), pt(half, a1, ro)], [n1] * 4,
                       [(0, 0), (1, 0), (1, 1), (0, 1)], n1)
            # axial end caps
            self._quad([pt(-half, a0, ri), pt(-half, a1, ri), pt(-half, a1, ro), pt(-half, a0, ro)],
                       [vmul(ax, -1.0)] * 4, [(0, 0), (1, 0), (1, 1), (0, 1)], vmul(ax, -1.0))
            self._quad([pt(half, a0, ro), pt(half, a1, ro), pt(half, a1, ri), pt(half, a0, ri)],
                       [ax] * 4, [(0, 0), (1, 0), (1, 1), (0, 1)], ax)
        # hub
        self.cyl(mat, axis, c, max(0.5, r * 0.34), length * 1.25, 10)

    def lathe(self, mat, axis, c, profile, sides=12, inside=False, hollow=False):
        self.cur_mat = mat
        if len(profile) < 2:
            return
        # build side rings
        rings = []
        for t, r in profile:
            if r < 1e-4:
                rings.append(None)
            else:
                rings.append([axis_pt(axis, c, t, math.cos(2 * math.pi * i / sides) * r, math.sin(2 * math.pi * i / sides) * r) for i in range(sides)])
        for k in range(len(profile) - 1):
            r0, r1 = rings[k], rings[k + 1]
            if r0 is None or r1 is None:
                continue
            t0, rad0 = profile[k]
            t1, rad1 = profile[k + 1]
            dt = t1 - t0
            dr = rad1 - rad0
            ln = math.hypot(dt, dr)
            for i in range(sides):
                j = (i + 1) % sides
                a0 = 2 * math.pi * i / sides
                a1 = 2 * math.pi * j / sides
                rprime = dr / dt if abs(dt) > 1e-6 else 0.0
                if axis == 0:
                    def nrm(ang):
                        return vnorm((-rprime, math.cos(ang), math.sin(ang)))
                elif axis == 1:
                    def nrm(ang):
                        return vnorm((math.cos(ang), -rprime, math.sin(ang)))
                else:
                    def nrm(ang):
                        return vnorm((math.cos(ang), math.sin(ang), -rprime))
                na, nb = nrm(a0), nrm(a1)
                if inside:
                    na, nb = vmul(na, -1.0), vmul(nb, -1.0)
                va, vb = k / (len(profile) - 1), (k + 1) / (len(profile) - 1)
                self._quad([r0[i], r0[j], r1[j], r1[i]], [na, nb, nb, na],
                           [(i / sides, va), (j / sides, va), (j / sides, vb), (i / sides, vb)], na)
        # caps
        for end, nsign in () if inside or hollow else ((0, -1.0), (len(profile) - 1, 1.0)):
            t, rad = profile[end]
            if rad < 1e-4:
                continue
            ring = rings[end]
            ctr = axis_pt(axis, c, t, 0.0, 0.0)
            ax = (1.0 if axis == 0 else 0.0, 1.0 if axis == 1 else 0.0, 1.0 if axis == 2 else 0.0)
            nrm = vmul(ax, nsign)
            for i in range(sides):
                j = (i + 1) % sides
                self._tri([ctr, ring[i], ring[j]], [nrm] * 3, [(0.5, 0.5), (0.5 + 0.45 * math.cos(2 * math.pi * i / sides), 0.5 + 0.45 * math.sin(2 * math.pi * i / sides)), (0.5 + 0.45 * math.cos(2 * math.pi * j / sides), 0.5 + 0.45 * math.sin(2 * math.pi * j / sides))], nrm)

    def tube(self, mat, pts, radius, sides=6):
        self.cur_mat = mat
        if len(pts) < 2:
            return
        rings = []
        norms = []
        for k, p in enumerate(pts):
            if k == 0:
                t = vnorm(vsub(pts[1], pts[0]))
            elif k == len(pts) - 1:
                t = vnorm(vsub(pts[-1], pts[-2]))
            else:
                t = vnorm(vadd(vnorm(vsub(pts[k], pts[k - 1])), vnorm(vsub(pts[k + 1], pts[k]))))
            up = (0.0, 1.0, 0.0)
            if abs(vdot(t, up)) > 0.95:
                up = (1.0, 0.0, 0.0)
            u = vnorm(vcross(t, up))
            v = vnorm(vcross(t, u))
            ring = []
            nr = []
            for i in range(sides):
                a = 2 * math.pi * i / sides
                rd = vadd(vmul(u, math.cos(a)), vmul(v, math.sin(a)))
                ring.append(vadd(p, vmul(rd, radius)))
                nr.append(rd)
            rings.append(ring)
            norms.append(nr)
        for k in range(len(pts) - 1):
            for i in range(sides):
                j = (i + 1) % sides
                self._quad([rings[k][i], rings[k][j], rings[k + 1][j], rings[k + 1][i]],
                           [norms[k][i], norms[k][j], norms[k + 1][j], norms[k + 1][i]],
                           [(i / sides, k / max(1, len(pts) - 1)), (j / sides, k / max(1, len(pts) - 1)),
                            (j / sides, (k + 1) / max(1, len(pts) - 1)), (i / sides, (k + 1) / max(1, len(pts) - 1))],
                           norms[k][i])
        # end caps
        for end, sgn in ((0, -1.0), (len(pts) - 1, 1.0)):
            if end == 0:
                nrm = vnorm(vsub(pts[0], pts[1]))
            else:
                nrm = vnorm(vsub(pts[-1], pts[-2]))
            for i in range(1, sides - 1):
                self._tri([pts[end], rings[end][0], rings[end][i]], [nrm] * 3, [(0, 0), (1, 0), (1, 1)], nrm) if end == 0 else \
                    self._tri([pts[end], rings[end][i], rings[end][i + 1]], [nrm] * 3, [(0, 0), (1, 0), (1, 1)], nrm)

    def quad(self, mat, direction, x0, y0, z0, x1, y1, z1):
        self.cur_mat = mat
        d = direction.lower()
        n = {'+z': (0, 0, 1), '-z': (0, 0, -1), '+x': (1, 0, 0), '-x': (-1, 0, 0), '+y': (0, 1, 0), '-y': (0, -1, 0)}[d]
        x0, x1 = min(x0, x1), max(x0, x1)
        y0, y1 = min(y0, y1), max(y0, y1)
        z0, z1 = min(z0, z1), max(z0, z1)
        if d in ('+z', '-z'):
            z = z1 if d == '+z' else z0
            pts = [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)]
        elif d in ('+x', '-x'):
            x = x1 if d == '+x' else x0
            pts = [(x, y0, z0), (x, y0, z1), (x, y1, z1), (x, y1, z0)]
        else:
            y = y1 if d == '+y' else y0
            pts = [(x0, y, z0), (x1, y, z0), (x1, y, z1), (x0, y, z1)]
        self._quad(pts, [n] * 4, [(0, 0), (1, 0), (1, 1), (0, 1)], n)

    def plate(self, mat, thick, corners):
        self.cur_mat = mat
        nc = len(corners)
        if nc < 3:
            return
        a, b, c = corners[0], corners[1], corners[2]
        d = corners[3] if nc >= 4 else c
        n = vnorm(vcross(vsub(b, a), vsub(c, a)))
        nb = vmul(n, -1.0)
        off = vmul(nb, abs(thick))
        a2, b2, c2, d2 = [vadd(p, off) for p in (a, b, c, d)]
        uv = [(0, 0), (1, 0), (1, 1), (0, 1)]
        if nc >= 4:
            self._quad([a, b, c, d], [n] * 4, uv, n)
            self._quad([a2, b2, c2, d2], [nb] * 4, uv, nb)
        else:
            self._tri([a, b, c], [n] * 3, [(0, 0), (1, 0), (0.5, 1)], n)
            self._tri([a2, b2, c2], [nb] * 3, [(0, 0), (1, 0), (0.5, 1)], nb)
        top = [a, b, c, d, a]
        ne = 4 if nc >= 4 else 3
        for e in range(ne):
            p0, p1 = top[e], top[e + 1]
            q0, q1 = vadd(p0, off), vadd(p1, off)
            sn = vnorm(vcross(vsub(p1, p0), n))
            self._quad([p0, p1, q1, q0], [sn] * 4, uv, sn)

    def hull(self, mat, axis, nums, sides, power, arcs, side):
        """A smooth body along an axis. Stations of five: place, from and to on the second axis, half width, middle of the width.
        The second axis is y (z when the axis is x or y), the width goes along x (y when the axis is x)."""
        self.cur_mat = mat
        a, b, c = ((0, 2, 1), (1, 2, 0), (2, 1, 0))[axis]
        st = [nums[i:i + 5] for i in range(0, len(nums), 5)]
        if len(st) < 2 or len(nums) % 5:
            raise ValueError(f'hull of {mat}: {len(nums)} numbers')
        curve = lambda v: math.copysign(abs(v) ** (2 / power), v)
        fine = [(curve(math.cos(math.tau * i / 2000)), curve(math.sin(math.tau * i / 2000))) for i in range(2001)]
        way = [0.0]
        for p, q in zip(fine, fine[1:]):
            way.append(way[-1] + math.dist(p, q))
        ring, k = [], 0
        for i in range(sides):
            while way[k] < way[-1] * i / sides:
                k += 1
            ring.append(fine[k])

        def at(s, r):
            p = [0.0, 0.0, 0.0]
            p[a], p[b], p[c] = s[0], (s[1] + s[2]) / 2 + (s[2] - s[1]) / 2 * r[1], (s[4] + s[3] * r[0]) * (side if c == 0 else 1)
            p[0] *= side if c else 1
            return tuple(p)
        points = [[at(s, r) for r in ring] for s in st]
        middle = [at(s, (0, 0)) for s in st]
        normals = []
        for i, row in enumerate(points):
            before, after = points[max(0, i - 1)], points[min(len(points) - 1, i + 1)]
            out = []
            for j in range(sides):
                around, along = vsub(row[(j + 1) % sides], row[j - 1]), vsub(after[j], before[j])
                n = vcross(around, along)
                away = vsub(row[j], middle[i])
                if vdot(n, n) < 1e-12:
                    n = away
                out.append(vnorm(n if vdot(n, away) >= 0 else vmul(n, -1.0)))
            normals.append(out)
        uv = [(0.5, 0.5), (0.5, 0.5), (0.5, 0.5), (0.5, 0.5)]
        for i in range(len(points) - 1):
            for j in range(sides):
                k = (j + 1) % sides
                if arcs and not any(lo <= (j + 0.5) * 360 / sides < hi for lo, hi in arcs):
                    continue
                quad = [points[i][j], points[i][k], points[i + 1][k], points[i + 1][j]]
                n = [normals[i][j], normals[i][k], normals[i + 1][k], normals[i + 1][j]]
                self._quad(quad, n, uv, vnorm(tuple(sum(v) for v in zip(*n))))
        if not arcs:
            for row, i, sign in ((points[0], 0, -1), (points[-1], -1, 1)):
                n = [0.0, 0.0, 0.0]
                n[a] = (sign if st[-1][0] > st[0][0] else -sign) * (side if a == 0 else 1)
                for j in range(sides):
                    self._tri([middle[i], row[j], row[(j + 1) % sides]], [tuple(n)] * 3, uv[:3], tuple(n))

    def band(self, mat, nums, thick):
        """A body along z that is the same left and right: stations of place, bottom, top, half width at the bottom and at the top.
        With `thick` only its two side walls."""
        self.cur_mat = mat
        st = [nums[i:i + 5] for i in range(0, len(nums), 5)]
        uv = [(0, 0), (1, 0), (1, 1), (0, 1)]
        slope = []
        for i in range(len(st)):
            p, q = st[max(0, i - 1)], st[min(len(st) - 1, i + 1)]
            slope.append((q[3] + q[4] - p[3] - p[4]) / 2 / max(0.01, q[0] - p[0]))
        for i, (p, q) in enumerate(zip(st, st[1:])):
            for side in (1, -1):
                def wall(near, inner):
                    corner = lambda s, top: (side * (max(0, s[4 if top else 3] - inner)), s[2 if top else 1], s[0])
                    lean = lambda s, k: vnorm((side * near, near * (s[3] - s[4]) / max(0.1, s[2] - s[1]), -near * slope[k]))
                    pts, n = [corner(p, 0), corner(q, 0), corner(q, 1), corner(p, 1)], [lean(p, i), lean(q, i + 1), lean(q, i + 1), lean(p, i)]
                    self._quad(pts, n, uv, n[0])
                    return pts
                out = wall(1, 0)
                if thick:
                    inside = wall(-1, thick)
                    self._quad([out[3], out[2], inside[2], inside[3]], [(0, 1, 0)] * 4, uv, (0, 1, 0))
            if not thick:
                for k, w, n in ((2, 4, (0, 1, 0)), (1, 3, (0, -1, 0))):
                    self._quad([(-p[w], p[k], p[0]), (p[w], p[k], p[0]), (q[w], q[k], q[0]), (-q[w], q[k], q[0])], [n] * 4, uv, n)
        if not thick:
            for s, n in ((st[0], (0, 0, -1)), (st[-1], (0, 0, 1))):
                self._quad([(-s[3], s[1], s[0]), (s[3], s[1], s[0]), (s[4], s[2], s[0]), (-s[4], s[2], s[0])], [n] * 4, uv, n)

    def wheel(self, mat, x, y, z, r, width, out, sides, plain):
        """A tyre with round shoulders on a dished rim; `out` is the side its face is on, 0 for both (a motorcycle's)."""
        h, rim = width / 2, r * (0.64 if out else 0.74)
        def band(m, a, b, way):
            # A ring round the axle from (across, radius) to (across, radius), seen from where `way` points.
            self.cur_mat = m
            n = (b[1] - a[1], a[0] - b[0])
            size = math.hypot(*n) * (1 if n[0] * way[0] + n[1] * way[1] >= 0 else -1)
            spot = lambda p, t: (x + p[0], y + p[1] * math.cos(t), z + p[1] * math.sin(t))
            for i in range(sides):
                s, t = math.tau * i / sides, math.tau * (i + 1) / sides
                ns, nt = [(n[0] / size, n[1] / size * math.cos(v), n[1] / size * math.sin(v)) for v in (s, t)]
                self._quad([spot(a, s), spot(a, t), spot(b, t), spot(b, s)], [ns, nt, nt, ns], [(0.1, 0.1), (0.6, 0.1), (0.6, 0.6), (0.1, 0.6)], ns)
        tread = h * 0.72
        band('rubber', (-tread, r), (tread, r), (0, 1))
        for s in (1, -1):
            band('rubber', (s * tread, r), (s * h, r * 0.86), (s, 1))
            band('rubber', (s * h, r * 0.86), (s * h * 0.9, rim), (s, 0))
        if not out:
            self.cyl(mat, 0, (x, y, z), r * 0.16, width * 1.1, max(6, sides // 2))
            for i in range(1 if plain else 6):
                self.rot = (0, i * 30, (x, y, z))
                self.box(mat, x - width * 0.14, y - rim, z - r * 0.03, x + width * 0.14, y + rim, z + r * 0.03)
            self.rot = None
            return
        self.cyl('dark', 0, (x, y, z), rim, width * 0.7, sides)
        if plain:
            self.cyl(mat, 0, (x + out * h * 0.1, y, z), rim * 0.9, width * 0.8, max(6, sides // 2))
            return
        band(mat, (out * h * 0.96, rim * 1.02), (out * h * 0.94, rim * 0.88), (out, 0))
        band(mat, (out * h * 0.94, rim * 0.88), (out * h * 0.6, rim * 0.84), (0, -1))
        for i in range(5):
            self.rot = (0, i * 72, (x, y, z))
            self.box(mat, x + out * h * 0.55, y, z - r * 0.11, x + out * h * 0.86, y + rim * 0.93, z + r * 0.11)
        self.rot = None
        self.cyl(mat, 0, (x + out * h * 0.8, y, z), r * 0.2, h * 0.36, 10)

    def solid(self, mat, corners):
        """The flat faces around a cloud of corners."""
        self.cur_mat = mat
        pts = sorted(set(corners))
        seen = set()
        for i in range(len(pts)):
            for j in range(i + 1, len(pts)):
                for k in range(j + 1, len(pts)):
                    n = vcross(vsub(pts[j], pts[i]), vsub(pts[k], pts[i]))
                    if vdot(n, n) < 1e-9:
                        continue
                    n = vnorm(n)
                    far = [vdot(n, vsub(p, pts[i])) for p in pts]
                    if max(far) > 1e-4:
                        if min(far) < -1e-4:
                            continue
                        n, far = vmul(n, -1.0), [-f for f in far]
                    face = tuple(m for m, f in enumerate(far) if f > -1e-4)
                    if face in seen:
                        continue
                    seen.add(face)
                    mid = vmul(tuple(sum(v) for v in zip(*[pts[m] for m in face])), 1 / len(face))
                    u = vnorm(vsub(pts[face[0]], mid))
                    w = vcross(n, u)
                    turn = sorted((pts[m] for m in face), key=lambda p: math.atan2(vdot(vsub(p, mid), w), vdot(vsub(p, mid), u)))
                    for m in range(1, len(turn) - 1, 2):
                        if m + 2 < len(turn):
                            self._quad([turn[0], turn[m], turn[m + 1], turn[m + 2]], [n] * 4, [(0, 0), (1, 0), (1, 1), (0, 1)], n)
                        else:
                            self._tri([turn[0], turn[m], turn[m + 1]], [n] * 3, [(0, 0), (1, 0), (1, 1)], n)

    def loft(self, mat, nst, caps, nums):
        self.cur_mat = mat
        n = nst
        if n < 2 or len(nums) != n * 4:
            raise ValueError(f'loft of {mat}: {nst} stations but {len(nums)} numbers')
        zs = [nums[i * 4] for i in range(n)]
        hws = [nums[i * 4 + 1] for i in range(n)]
        ybs = [nums[i * 4 + 2] for i in range(n)]
        yts = [nums[i * 4 + 3] for i in range(n)]
        shs = [0.0] * n
        sybs = [0.0] * n
        syts = [0.0] * n
        for i in range(n):
            ia = max(0, i - 1)
            ib = min(n - 1, i + 1)
            dz = zs[ib] - zs[ia]
            if dz > 1e-5:
                shs[i] = (hws[ib] - hws[ia]) / dz
                sybs[i] = (ybs[ib] - ybs[ia]) / dz
                syts[i] = (yts[ib] - yts[ia]) / dz
        uv = [(0, 0), (0, 1), (1, 1), (1, 0)]
        for i in range(n - 1):
            j = i + 1
            npi = vnorm((1.0, 0.0, -shs[i])); npj = vnorm((1.0, 0.0, -shs[j]))
            nsi = vnorm((-1.0, 0.0, -shs[i])); nsj = vnorm((-1.0, 0.0, -shs[j]))
            self._quad([(hws[i], ybs[i], zs[i]), (hws[i], yts[i], zs[i]), (hws[j], yts[j], zs[j]), (hws[j], ybs[j], zs[j])],
                       [npi, npi, npj, npj], uv, npi)
            self._quad([(-hws[i], ybs[i], zs[i]), (-hws[i], yts[i], zs[i]), (-hws[j], yts[j], zs[j]), (-hws[j], ybs[j], zs[j])],
                       [nsi, nsi, nsj, nsj], uv, nsi)
            if caps & 1:
                nbi = vnorm((0.0, -1.0, sybs[i])); nbj = vnorm((0.0, -1.0, sybs[j]))
                self._quad([(-hws[i], ybs[i], zs[i]), (hws[i], ybs[i], zs[i]), (hws[j], ybs[j], zs[j]), (-hws[j], ybs[j], zs[j])],
                           [nbi, nbi, nbj, nbj], uv, nbi)
            if caps & 2:
                nti = vnorm((0.0, 1.0, -syts[i])); ntj = vnorm((0.0, 1.0, -syts[j]))
                self._quad([(hws[i], yts[i], zs[i]), (-hws[i], yts[i], zs[i]), (-hws[j], yts[j], zs[j]), (hws[j], yts[j], zs[j])],
                           [nti, nti, ntj, ntj], uv, nti)


def parse_mesh(path):
    model = {'id': None, 'w': 0, 'd': 0, 'h': 0, 'scale': 1.0, 'far': 0.0, 'grain': 1.0, 'ground': 0.0, 'thing': False, 'made': False, 'kind': None, 'joints': collections.OrderedDict(), 'parts': [], 'anims': [], 'fx': []}
    cur = None
    for raw in open(path, encoding='utf-8'):
        line = raw.strip()
        if not line or line.startswith('#'):
            continue
        t = line.split()
        k = t[0]
        if k == 'mesh':
            continue
        if k == 'model':
            model['id'] = t[1]
            model['w'], model['d'], model['h'] = int(t[2]), int(t[3]), int(t[4])
            for tok in t[5:]:
                if tok.startswith('scale='):
                    model['scale'] = float(tok[6:])
                if tok.startswith('ground='):
                    model['ground'] = None if tok[7:] == 'none' else float(tok[7:])
                elif tok == 'made':
                    model['made'] = True
                elif tok == 'thing':
                    model['thing'] = True
                elif tok in ('rocket', 'lander', 'arms', 'piece', 'reach', 'rig'):
                    model['thing'], model['kind'] = True, tok
                elif tok.startswith('grain='):
                    model['grain'] = float(tok[6:])
                elif tok.startswith('far='):
                    model['far'] = float(tok[4:])
        elif k == 'joint':
            jn, parent = t[1], t[2]
            px, py, pz = float(t[3]), float(t[4]), float(t[5])
            axis = t[6].split('=')[1] if len(t) > 6 else 'none'
            model['joints'][jn] = {'parent': None if parent == '-' else parent, 'pivot': (px / 16.0, py / 16.0, pz / 16.0), 'axis': axis}
        elif k == 'part':
            cur = {'name': t[1], 'joint': t[2], 'flags': t[3:], 'prims': []}
            model['parts'].append(cur)
        elif k in ('box', 'cyl', 'cone', 'gear', 'tube', 'lathe', 'quad', 'plate', 'loft', 'hull', 'solid', 'wheel', 'band', 'arch', 'icm', 'own'):
            if k == 'box' and model['thing']:
                # Boxes of a vehicle grow by a hair, each by another one, so that no two faces lie in one plane.
                grow = 0.01 * (sum(len(p['prims']) for p in model['parts']) % 7)
                ends = [float(v) for v in t[2:8]]
                for a in range(3):
                    s = grow if ends[a] <= ends[a + 3] else -grow
                    t[2 + a], t[5 + a] = str(ends[a] - s), str(ends[a + 3] + s)
            cur['prims'].append(t)
        elif k == 'fx':
            model['fx'].append(t[1:])
        elif k in ('spin', 'osc', 'step', 'travel', 'path', 'door', 'press', 'ik2', 'drive', 'belt', 'build', 'link'):
            model['anims'].append(t)
    return model


def emit_prim(b, t):
    k = t[0]
    mat = t[1]

    def fv(s):
        return float(s)
    # strip key=val trailing options
    lo = True
    bevel = 0.0
    sides = None
    depth = None
    rot = None
    more = {}
    args, turns = [], []
    for tok in t[2:]:
        if '=' in tok:
            key, val = tok.split('=', 1)
            if key == 'lo':
                lo = val != '0'
            elif key == 'bevel':
                bevel = float(val)
            elif key == 'sides':
                sides = int(val)
            elif key == 'depth':
                depth = float(val)
            elif key == 'rot':
                axis_s, deg, px, py, pz = val.split(':')
                turn = (AXIS[axis_s], float(deg), (float(px), float(py), float(pz)))
                rot, turns = rot or turn, turns + [turn]
            else:
                more[key] = val
        else:
            args.append(tok)
    b.rot = rot
    first = len(b.verts)
    try:
        if k == 'box':
            b.box(mat, *[fv(x) for x in args[:6]], bevel=bevel)
        elif k == 'cyl':
            axis = AXIS[args[0]]
            c = (float(args[1]), float(args[2]), float(args[3]))
            b.cyl(mat, axis, c, float(args[4]), float(args[5]), sides or 12)
        elif k == 'cone':
            axis = AXIS[args[0]]
            c = (float(args[1]), float(args[2]), float(args[3]))
            b.cone(mat, axis, c, float(args[4]), float(args[5]), float(args[6]), sides or 12)
        elif k == 'gear':
            axis = AXIS[args[0]]
            c = (float(args[1]), float(args[2]), float(args[3]))
            b.gear(mat, axis, c, float(args[4]), float(args[5]), int(args[6]), depth if depth is not None else max(0.35, float(args[4]) * 0.22))
            if sides:
                pass
        elif k == 'tube':
            radius = float(args[0])
            ns = int(args[1])
            nums = [float(x) for x in args[2:]]
            pts = [(nums[i], nums[i + 1], nums[i + 2]) for i in range(0, len(nums), 3)]
            b.tube(mat, pts, radius, ns)
        elif k == 'lathe':
            axis = AXIS[args[0]]
            c = (float(args[1]), float(args[2]), float(args[3]))
            ns = int(args[4])
            nums = [float(x) for x in args[5:]]
            prof = [(nums[i], nums[i + 1]) for i in range(0, len(nums), 2)]
            b.lathe(mat, axis, c, prof, ns, 'inside' in more, 'open' in more)
        elif k == 'quad':
            d = args[0]
            vals = [float(x) for x in args[1:7]]
            b.quad(mat, d, *vals)
        elif k == 'plate':
            thick = float(args[0])
            nums = [float(x) for x in args[1:]]
            corners = [(nums[i], nums[i + 1], nums[i + 2]) for i in range(0, len(nums), 3)]
            b.plate(mat, thick, corners)
        elif k == 'hull':
            arcs = [tuple(float(x) for x in a.split(':')) for a in more['arc'].split(',')] if 'arc' in more else ()
            for side in (1, -1) if 'mirror' in more else (1,):
                b.hull(mat, AXIS[args[0]], [float(x) for x in args[1:]], sides or 20, float(more.get('pow', 2)), arcs, side)
                b.rot = rot and (rot[0], -rot[1], (-rot[2][0], rot[2][1], rot[2][2]))
        elif k == 'solid':
            nums = [float(x) for x in args]
            corners = [tuple(nums[i:i + 3]) for i in range(0, len(nums), 3)]
            flip = [(-x, y, z) for x, y, z in corners]
            for cloud in (corners, flip) if 'mirror' in more else (corners + flip if 'both' in more else corners,):
                b.solid(mat, cloud)
        elif k == 'loft':
            nst = int(float(args[0])); caps = int(float(args[1]))
            nums = [float(x) for x in args[2:]]
            b.loft(mat, nst, caps, nums)
        elif k == 'band':
            b.band(mat, [float(x) for x in args], float(more.get('thick', 0)))
        elif k == 'arch':
            x0, x1, y, z, r, foot = [float(x) for x in args]
            b.solid(mat, [(x, y + h, z + d) for x in (x0, x1) for h, d in [(foot - y, -r), (foot - y, r)] + [(r * math.sin(math.pi * i / 9), r * math.cos(math.pi * i / 9)) for i in range(1, 9)]])
        elif k == 'wheel':
            b.wheel(mat, *[float(x) for x in args], sides or 20, 'plain' in more)
    finally:
        b.rot = None
    for axis, deg, pivot in turns[1:]:
        b.verts[first:] = [(rot_axis(p, axis, deg, pivot), rot_vec(n, axis, deg), uv) for p, n, uv in b.verts[first:]]


# ------------------------------------------------------------------ animation (preview subset mirrors Blood)


def read_png(path):
    b = open(path, 'rb').read()
    pos = 8
    idat = b''
    w = h = ct = 0
    pal = trns = None
    while pos < len(b):
        ln = struct.unpack('>I', b[pos:pos + 4])[0]
        typ = b[pos + 4:pos + 8]
        data = b[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b'IHDR':
            w, h, _, ct = struct.unpack('>IIBB', data[:10])
        elif typ == b'PLTE':
            pal = data
        elif typ == b'tRNS':
            trns = data
        elif typ == b'IDAT':
            idat += data
        elif typ == b'IEND':
            break
    raw = zlib.decompress(idat)
    bpp = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ct]
    stride = w * bpp
    out = bytearray()
    prev = bytearray(stride)
    p = 0
    for y in range(h):
        ft = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        for i in range(stride):
            a = line[i - bpp] if i >= bpp else 0
            bb = prev[i]
            c = prev[i - bpp] if i >= bpp else 0
            if ft == 1:
                line[i] = (line[i] + a) & 255
            elif ft == 2:
                line[i] = (line[i] + bb) & 255
            elif ft == 3:
                line[i] = (line[i] + ((a + bb) // 2)) & 255
            elif ft == 4:
                pp = a + bb - c
                pa, pb, pc = abs(pp - a), abs(pp - bb), abs(pp - c)
                pr = a if (pa <= pb and pa <= pc) else (bb if pb <= pc else c)
                line[i] = (line[i] + pr) & 255
        out += line
        prev = line
    px = []
    for i in range(w * h):
        if ct == 6:
            r, g, bl, a = out[i * 4:i * 4 + 4]
        elif ct == 2:
            r, g, bl = out[i * 3:i * 3 + 3]
            a = 255
        elif ct == 3:
            idx = out[i]
            r, g, bl = pal[idx * 3:idx * 3 + 3]
            a = trns[idx] if trns and idx < len(trns) else 255
        else:
            r = g = bl = out[i]
            a = 255
        px.append((r, g, bl, a))
    return w, h, px


def custom_sprite(name):
    """16x16 RGBA custom procedural sprites (row-major list of tuples)."""
    out = []
    for y in range(16):
        for x in range(16):
            if name == 'glass_new':
                # translucent blue-green pane with diagonal highlight
                d = (x + y) % 7
                shine = (x - y) in (1, 2, 3)
                if (x in (0, 15) or y in (0, 15)):
                    out.append((60, 100, 130, 150))
                elif shine:
                    out.append((220, 240, 255, 70))
                elif d < 2:
                    out.append((160, 210, 235, 45))
                else:
                    out.append((110, 170, 205, 30))
            elif name == 'glass_water':
                if x in (0, 15) or y in (0, 15):
                    out.append((175, 225, 250, 255))
                elif (x + 2 * y) % 5 == 0:
                    out.append((130, 210, 245, 255))
                else:
                    out.append((55, 135, 205, 255))
            elif name == 'copper_new':
                if x in (0, 15) or y in (0, 15):
                    c = (120, 70, 40, 255)
                elif x % 5 == 0 or y % 5 == 0:
                    c = (150, 85, 48, 255)
                elif x % 5 == 2 and y % 5 == 2:
                    c = (235, 165, 105, 255)
                elif x % 5 == 3 and y % 5 == 3:
                    c = (95, 55, 32, 255)
                else:
                    c = (200, 125, 75, 255)
                out.append(c)
            elif name in ('lamp_green_new', 'lamp_amber_new', 'lamp_red_new'):
                col = {'lamp_green_new': (70, 255, 95), 'lamp_amber_new': (255, 180, 40), 'lamp_red_new': (255, 70, 60)}[name]
                dist = max(abs(x - 7.5), abs(y - 7.5))
                if dist > 6.6:
                    out.append((40, 40, 46, 255))
                else:
                    k = max(0.35, 1.15 - dist / 8.5)
                    if (x in (4, 11) and 4 <= y <= 11) or (y in (4, 11) and 4 <= x <= 11):
                        k *= 0.65
                    out.append((min(255, int(col[0] * k + 30)), min(255, int(col[1] * k + 30)), min(255, int(col[2] * k + 30)), 255))
            elif name == 'lamp_off_new':
                dist = max(abs(x - 7.5), abs(y - 7.5))
                if dist > 6.6:
                    out.append((30, 32, 38, 255))
                else:
                    k = max(0.45, 1.0 - dist / 12.0)
                    shine = 1.25 if (x - y) in (1, 2, 3) else 1.0
                    base = (58 * k * shine, 70 * k * shine, 78 * k * shine, 255)
                    out.append((min(150, int(base[0])), min(165, int(base[1])), min(175, int(base[2])), 255))
            elif name == 'screen_new':
                if x in (0, 15) or y in (0, 15):
                    out.append((16, 42, 56, 255))
                elif y in (4, 7, 11, 12) and 2 <= x <= 14:
                    out.append((60, 230, 255, 255) if (x + y) % 3 else (40, 200, 235, 255))
                elif y in (2, 9) and 2 <= x <= 10:
                    out.append((35, 130, 170, 255))
                else:
                    out.append((12, 50, 70, 255))
            elif name == 'flame_new':
                dx = (x - 7.5) / 8.0
                dy = (y - 8.5) / 7.5
                d = min(1.0, (dx * dx + dy * dy) ** 0.5)
                r = 255
                g = int(215 - 155 * d)
                b = int(60 - 44 * d)
                out.append((r, max(55, g), max(14, b), 255))
            elif name == 'hot_metal':
                band = (x * 3 + y * 2) % 7
                if band == 0:
                    out.append((245, 120, 35, 255))
                elif band < 3:
                    out.append((255, 155, 45, 255))
                else:
                    out.append((255, 188, 70, 255))
            elif name == 'interior_new':
                if x in (0, 15) or y in (0, 15):
                    out.append((225, 195, 125, 255))
                elif x % 5 == 0 or y % 5 == 0:
                    out.append((238, 222, 175, 255))
                else:
                    out.append((255, 246, 210, 255))
            else:
                out.append((255, 0, 255, 255))
    return out


BASE_NAMES = ['paint_light', 'paint_dark', 'paint_blue', 'paint_green', 'paint_yellow', 'paint_white', 'paint_red',
              'paint_olive', 'paint_navy', 'rubber_black', 'steel_bare', 'cast_iron', 'chrome', 'concrete',
              'warning_stripes', 'vent_grille', 'control_panel', 'control_screen', 'red_button', 'laser_bed',
              'firebrick', 'copper_coil', 'rust', 'grating', 'deck_wood', 'glass', 'pipe_red', 'pipe_steel',
              'pipe_yellow', 'solar_blue', 'carbon', 'flame']
CUSTOM = ['glass_new', 'glass_water', 'copper_new', 'lamp_green_new', 'lamp_amber_new', 'lamp_red_new',
          'lamp_off_new', 'screen_new', 'flame_new', 'hot_metal', 'interior_new']


SPRITE_FILES = {}


def sprite(name, folder, whole=False):
    """16 x 16 x 4 bytes: one drawn here, or the picture of that name in or under the folder. A `whole` one of 32 x 32 stays that large."""
    if name in CUSTOM:
        return np.array(custom_sprite(name), np.uint8).reshape(16, 16, 4)
    if not SPRITE_FILES:
        for where, _, files in os.walk(folder):
            for f in files:
                if f.endswith('.png'):
                    SPRITE_FILES.setdefault(f[:-4], os.path.join(where, f))
    w, h, px = read_png(SPRITE_FILES[name])
    size = 32 if whole and w == h == 32 else 16
    return np.array(px, np.uint8).reshape(h, w, -1)[:size, :size]
