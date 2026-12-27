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
    /** Shorts per vertex in {@link Group#v}: x y z (steps), normal (127 = 1, low byte), u v (unsigned, 65535 = 1). The high byte of the fourth is the baked shade. */
    static final int STRIDE = 8;
    /** Floats per quad in {@link Group#planes}: normal of the face, distance from the origin (blocks), how bent the quad is (sine). */
    static final int PLANE = 5;
    /** The shade that changes nothing; less is darker, 255 a touch lighter (tools/mesh/icm_shade.py). */
    static final int PLAIN = 224;
    /** Full shade weight for {@link Group#tones(int, int)}; 0 leaves the colour plain (glow, clear glass, or active .skn skin). */
    static final int FULL_SHADE = 256;

    record Material(String sprite, int tint, int flags) {}
    /** Quads of one material, four vertices each, unpacked so drawing is one flat loop. skin = its own painted picture (or null), uv = places in it (u v per vertex). */
    static final class Group {
        private final Material mat;
        private final short[] v;
        private final float[] planes;
        private final Skin skin;
        private final short[] uv;
        private final int[] tones = new int[256];   // the last colour times every shade: made once, not in every frame
        private int of, weight = -1;
        private boolean made;

        Group(Material mat, short[] v, float[] planes, Skin skin, short[] uv) { this.mat = mat; this.v = v; this.planes = planes; this.skin = skin; this.uv = uv; }
        Material mat() { return mat; }
        short[] v() { return v; }
        float[] planes() { return planes; }
        Skin skin() { return skin; }
        short[] uv() { return uv; }

        /**
         * The colour for each shade byte (0..255):
         * weight &lt;= 0 leaves every entry equal to {@code colour} (plain, never double-darkened);
         * weight &gt;= {@link #FULL_SHADE} applies full colour * shade / PLAIN with hue-preserving white clamp;
         * values in between blend smoothly toward {@link #PLAIN}.
         */
        int[] tones(int colour, int weight) {
            int w = Math.max(0, Math.min(FULL_SHADE, weight));
            if (made && of == colour && this.weight == w) return tones;
            made = true; of = colour; this.weight = w;
            if (w == 0) {
                java.util.Arrays.fill(tones, colour);
                return tones;
            }
            int a = colour & 0xFF000000, r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255;
            int top = 255 * PLAIN / Math.max(1, Math.max(r, Math.max(g, b)));
            for (int i = 0; i < 256; i++) {
                int raw = w == FULL_SHADE ? i : PLAIN + ((i - PLAIN) * w >> 8);
                int s = Math.min(Math.max(raw, 0), top);
                tones[i] = a | r * s / PLAIN << 16 | g * s / PLAIN << 8 | b * s / PLAIN;
            }
            return tones;
        }
    }
    /** reach = the farthest corner from the part's own origin, in blocks. */
    record Part(Group[] groups, float reach) {}

    /** Blocks per position step. */
    final float step;
    private boolean baked;
    private final Map<String, Part> near = new HashMap<>(), far = new HashMap<>();

    private Mesh(float step) { this.step = step; }

    java.util.Set<String> names() { return near.keySet(); }
    boolean baked() { return baked; }

    /** A part the far version does not have (moving bits, lamps, panes) is drawn from the near one, so nothing vanishes. */
    Part part(String name, boolean distant) {
        Part p = distant ? far.get(name) : null;
        return p != null ? p : near.get(name);
    }

    static Mesh read(byte[] file, Skin.Map skins) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file);   // big endian, as written
        int magic = in.getInt();
        if (magic != 0x49434D31 && magic != 0x49434D32) throw new IOException("not an ICM file");
        int unit = magic == 0x49434D32 ? in.getShort() & 0xFFFF : 256;   // ICM2: coarser steps, for things over 8 blocks
        Material[] mats = new Material[in.get() & 0xFF];
        for (int i = 0; i < mats.length; i++) mats[i] = new Material(text(in), in.getInt(), in.get() & 0xFF);
        Mesh mesh = new Mesh(1f / (unit * 16f));
        java.util.List<Group> all = new java.util.ArrayList<>();   // in file order, for the shade behind the parts
        java.util.List<char[]> corners = new java.util.ArrayList<>();
        java.util.List<Integer> counts = new java.util.ArrayList<>();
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
                    verts[i + 3] = (short) (PLAIN << 8 | verts[i + 3] & 0xFF);
                    for (int k = 6; k < 8; k++) verts[i + k] = in.getShort();
                    reach = Math.max(reach, far);
                }
                short[] flat = new short[in.getInt() * STRIDE];
                char[] index = new char[flat.length / STRIDE];
                for (int at = 0; at < index.length; at++) System.arraycopy(verts, (index[at] = in.getChar()) * STRIDE, flat, at * STRIDE, STRIDE);
                short[] uv = skins == null ? null : skins.next(flat.length / STRIDE);
                all.add(groups[g] = new Group(mat, flat, planes(flat, mesh.step), uv == null ? null : skins.skin(), uv));
                corners.add(index);
                counts.add(verts.length / STRIDE);
            }
            // glass last, or everything drawn after it is missing behind it
            java.util.Arrays.sort(groups, java.util.Comparator.comparingInt(g -> g.mat().flags() & CLEAR));
            (distant ? mesh.far : mesh.near).put(name, new Part(groups, (float) Math.sqrt(reach) * mesh.step));
        }
        // "SHD1": one shade byte per vertex, groups in file order. Older/unbaked files end before it.
        if (in.remaining() >= 4 && in.getInt() == 0x53484431) {
            boolean complete = true;
            for (int g = 0; g < all.size(); g++) {
                byte[] shade = new byte[counts.get(g)];
                if (in.remaining() < shade.length) { complete = false; break; }
                in.get(shade);
                short[] v = all.get(g).v();
                char[] index = corners.get(g);
                for (int at = 0; at < index.length; at++) {
                    int idx = index[at];
                    if (idx < shade.length) v[at * STRIDE + 3] = (short) (shade[idx] << 8 | v[at * STRIDE + 3] & 0xFF);
                }
            }
            mesh.baked = complete;
        }
        if (!mesh.baked) shadeFallback(mesh);
        return mesh;
    }

    /**
     * Fast load-time concavity AO + subtle hemisphere &amp; base-contact shading for meshes without an offline SHD1 block.
     * Stored in the exact same high byte of v[i + 3], so it respects meshshade/MeshDebug and is automatically skipped (weight 0)
     * on glowing, clear glass, and active .skn skinned groups (never double-darkening).
     */
    private static void shadeFallback(Mesh mesh) {
        for (Part part : mesh.near.values()) shadePart(part, mesh.step);
        for (Part part : mesh.far.values()) shadePart(part, mesh.step);
    }

    private static void shadePart(Part part, float step) {
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        Map<Long, float[]> adj = new HashMap<>();
        for (Group g : part.groups()) {
            if ((g.mat().flags() & (GLOW | CLEAR)) != 0) continue;
            short[] v = g.v();
            for (int q = 0; q < v.length; q += STRIDE * 4) {
                boolean tri = v[q + STRIDE * 2] == v[q + STRIDE * 3]
                        && v[q + STRIDE * 2 + 1] == v[q + STRIDE * 3 + 1]
                        && v[q + STRIDE * 2 + 2] == v[q + STRIDE * 3 + 2];
                int n = tri ? 3 : 4;
                float cx = 0, cy = 0, cz = 0;
                for (int k = 0; k < n; k++) {
                    int i = q + k * STRIDE;
                    int y = v[i + 1];
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                    cx += v[i]; cy += y; cz += v[i + 2];
                }
                cx /= n; cy /= n; cz /= n;
                for (int k = 0; k < n; k++) {
                    int i = q + k * STRIDE;
                    long key = posKey(v[i], v[i + 1], v[i + 2]);
                    float[] acc = adj.get(key);
                    if (acc == null) adj.put(key, acc = new float[4]);
                    acc[0] += cx; acc[1] += cy; acc[2] += cz; acc[3] += 1f;
                }
            }
        }
        if (adj.isEmpty()) return;
        float spanY = (maxY - minY) * step;
        float groundBand = spanY > 0.25f ? Math.min(spanY, 1.5f) : 0f;
        for (Group g : part.groups()) {
            if ((g.mat().flags() & (GLOW | CLEAR)) != 0) continue;
            short[] v = g.v();
            for (int i = 0; i < v.length; i += STRIDE) {
                float nx = (byte) v[i + 3] / 127f, ny = v[i + 4] / 127f, nz = v[i + 5] / 127f;
                float nlen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nlen > 1e-4f) { nx /= nlen; ny /= nlen; nz /= nlen; } else { nx = 0; ny = 1; nz = 0; }
                float s = 1.0f;
                float[] acc = adj.get(posKey(v[i], v[i + 1], v[i + 2]));
                if (acc != null && acc[3] > 1.5f) {
                    float dx = acc[0] / acc[3] - v[i], dy = acc[1] / acc[3] - v[i + 1], dz = acc[2] / acc[3] - v[i + 2];
                    float dlen = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (dlen > 1e-3f) {
                        float dot = (dx * nx + dy * ny + dz * nz) / dlen;
                        if (dot > 0.06f) {
                            float t = Math.min(1f, (dot - 0.06f) / 0.65f);
                            s -= 0.24f * t;
                        } else if (dot < -0.06f) {
                            float t = Math.min(1f, (-dot - 0.06f) / 0.65f);
                            s += 0.055f * t * Math.max(0.3f, 0.5f + 0.5f * ny);
                        }
                    }
                }
                if (ny < -0.1f) s *= 1.0f + 0.14f * (ny + 0.1f);
                else if (ny > 0.2f) s *= 1.0f + 0.03f * (ny - 0.2f);
                float side = Math.max(0f, 1f - Math.abs(ny));
                s *= 1.0f + side * (0.025f * nx - 0.015f * nz);
                if (groundBand > 0f) {
                    float h = Math.max(0f, Math.min(1f, ((v[i + 1] - minY) * step) / groundBand));
                    float ground = (1f - h) * (1f - h) * (1f - Math.max(0f, ny));
                    s *= 1.0f - 0.10f * ground;
                }
                int b = Math.max(1, Math.min(255, Math.round(Math.max(0.55f, Math.min(1.12f, s)) * PLAIN)));
                v[i + 3] = (short) (b << 8 | v[i + 3] & 0xFF);
            }
        }
    }

    private static long posKey(short x, short y, short z) {
        return ((long) (x & 0xFFFF) << 32) | ((long) (y & 0xFFFF) << 16) | (z & 0xFFFFL);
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
