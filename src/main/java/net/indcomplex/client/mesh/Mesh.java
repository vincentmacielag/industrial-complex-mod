/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.mesh;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** One .icm mesh file (written by tools/mesh/icm.py): materials, and named parts in a near and a far version. */
public final class Mesh {
    static final int GLOW = 1, CLEAR = 2;
    /** Shorts per vertex in {@link Group#v}: x y z (steps), normal (127 = 1), u v (unsigned, 65535 = 1). */
    static final int STRIDE = 8;
    /** Floats per quad in {@link Group#planes}: normal of the face, distance from the origin (blocks), how bent the quad is (sine). */
    static final int PLANE = 5;

    record Material(String sprite, int tint, int flags) {}
    /** Quads of one material, four vertices each, unpacked so drawing is one flat loop. */
    record Group(Material mat, short[] v, float[] planes) {}
    /** reach = the farthest corner from the part's own origin, in blocks. */
    record Part(Group[] groups, float reach) {}

    /** Blocks per position step. */
    final float step;
    private final Map<String, Part> near = new HashMap<>(), far = new HashMap<>();

    private Mesh(float step) { this.step = step; }

    /** A part the far version does not have (moving bits, lamps, panes) is drawn from the near one, so nothing vanishes. */
    Part part(String name, boolean distant) {
        Part p = distant ? far.get(name) : null;
        return p != null ? p : near.get(name);
    }

    static Mesh read(byte[] file) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file);   // big endian, as written
        int magic = in.getInt();
        if (magic != 0x49434D31 && magic != 0x49434D32) throw new IOException("not an ICM file");
        int unit = magic == 0x49434D32 ? in.getShort() & 0xFFFF : 256;   // ICM2: coarser steps, for things over 8 blocks
        Material[] mats = new Material[in.get() & 0xFF];
        for (int i = 0; i < mats.length; i++) mats[i] = new Material(text(in), in.getInt(), in.get() & 0xFF);
        Mesh mesh = new Mesh(1f / (unit * 16f));
        for (int parts = in.getShort() & 0xFFFF; parts > 0; parts--) {
            String name = text(in);
            boolean distant = in.get() == 1;
            Group[] groups = new Group[in.get() & 0xFF];
            long reach = 0;
            for (int g = 0; g < groups.length; g++) {
                Material mat = mats[in.get() & 0xFF];
                short[] verts = new short[(in.getShort() & 0xFFFF) * STRIDE];
                for (int i = 0; i < verts.length; i += STRIDE) {
                    long far = 0;
                    for (int k = 0; k < 3; k++) { long c = verts[i + k] = in.getShort(); far += c * c; }
                    for (int k = 3; k < 6; k++) verts[i + k] = in.get();
                    for (int k = 6; k < 8; k++) verts[i + k] = in.getShort();
                    reach = Math.max(reach, far);
                }
                short[] flat = new short[in.getInt() * STRIDE];
                for (int at = 0; at < flat.length; at += STRIDE) System.arraycopy(verts, (in.getShort() & 0xFFFF) * STRIDE, flat, at, STRIDE);
                groups[g] = new Group(mat, flat, planes(flat, mesh.step));
            }
            // glass last, or everything drawn after it is missing behind it
            java.util.Arrays.sort(groups, java.util.Comparator.comparingInt(g -> g.mat().flags() & CLEAR));
            (distant ? mesh.far : mesh.near).put(name, new Part(groups, (float) Math.sqrt(reach) * mesh.step));
        }
        return mesh;
    }

    private static String text(ByteBuffer in) {
        byte[] b = new byte[in.getShort() & 0xFFFF];
        in.get(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    /** The plane of every quad, so that the ones turned away from the camera can be left out without touching their corners. */
    private static float[] planes(short[] v, float step) {
        float[] out = new float[v.length / (STRIDE * 4) * PLANE];
        double[] a = new double[3], b = new double[3];
        for (int q = 0, o = 0; o < out.length; q += STRIDE * 4, o += PLANE) {
            double la = cross(v, q, q + STRIDE, q + STRIDE * 2, a), lb = cross(v, q, q + STRIDE * 2, q + STRIDE * 3, b);
            double nx = a[0] + b[0], ny = a[1] + b[1], nz = a[2] + b[2], len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6) { out[o + 4] = 1e6f; continue; }   // no plane: always drawn
            nx /= len; ny /= len; nz /= len;
            double same = Math.min(la < 1e-6 ? 1 : (a[0] * nx + a[1] * ny + a[2] * nz) / la, lb < 1e-6 ? 1 : (b[0] * nx + b[1] * ny + b[2] * nz) / lb);
            double d = 0;
            for (int k = 0; k < 4; k++) d += (v[q + k * STRIDE] * nx + v[q + k * STRIDE + 1] * ny + v[q + k * STRIDE + 2] * nz) / 4;
            out[o] = (float) nx; out[o + 1] = (float) ny; out[o + 2] = (float) nz;
            out[o + 3] = (float) (d * step);
            out[o + 4] = same < 0.7 ? 1e6f : (float) Math.sqrt(Math.max(0, 1 - same * same));
        }
        return out;
    }

    private static double cross(short[] v, int p, int q, int r, double[] n) {
        double ux = v[q] - v[p], uy = v[q + 1] - v[p + 1], uz = v[q + 2] - v[p + 2], wx = v[r] - v[p], wy = v[r + 1] - v[p + 1], wz = v[r + 2] - v[p + 2];
        n[0] = uy * wz - uz * wy; n[1] = uz * wx - ux * wz; n[2] = ux * wy - uy * wx;
        return Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
    }
}
