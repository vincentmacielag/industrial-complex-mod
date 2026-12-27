package net.indcomplex.client.model;

import java.util.ArrayList;
import java.util.List;

/** Stands in for the original's RenderCtx and writes down every face instead of drawing it. Angles from 1000 up mark a joint. */
public final class RenderCtx {
    /** Row major 3 x 4, in pixels, and the joint everything hangs on. */
    private float[] m = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
    private int joint;
    private final List<Object[]> stack = new ArrayList<>();
    private String sprite = "paint_light";
    private int color = -1, joints = 1;
    private boolean glow;
    public final StringBuilder out = new StringBuilder();

    public RenderCtx sprite(String n) { sprite = n.equals("minecraft:block/white_concrete") ? "paint_white" : n; return this; }
    public RenderCtx tint(int argb) { color = argb; return this; }
    public RenderCtx noTint() { color = -1; return this; }
    public RenderCtx glow(boolean on) { glow = on; return this; }
    public RenderCtx push() { stack.add(new Object[] {m.clone(), joint}); return this; }
    public RenderCtx pop() { Object[] s = stack.removeLast(); m = (float[]) s[0]; joint = (Integer) s[1]; return this; }
    public RenderCtx translate(float x, float y, float z) {
        for (int r = 0; r < 3; r++) m[r * 4 + 3] += m[r * 4] * x + m[r * 4 + 1] * y + m[r * 4 + 2] * z;
        return this;
    }
    public RenderCtx scale(float x, float y, float z) {
        float[] by = {x, y, z};
        for (int r = 0; r < 3; r++) for (int k = 0; k < 3; k++) m[r * 4 + k] *= by[k];
        return this;
    }
    private float[] point(float x, float y, float z, float w) {
        float[] o = new float[3];
        for (int r = 0; r < 3; r++) o[r] = m[r * 4] * x + m[r * 4 + 1] * y + m[r * 4 + 2] * z + m[r * 4 + 3] * w;
        return o;
    }
    public RenderCtx rotate(int axis, float deg, float px, float py, float pz) {
        if (Math.abs(deg) >= 1000) {
            float[] p = point(px, py, pz, 1);
            out.append(String.format("J %d %d %d %s %.4f %.4f %.4f%n", joints, joint, axis, deg, p[0], p[1], p[2]));
            joint = joints++;
            return this;
        }
        translate(px, py, pz);
        int a = (axis + 1) % 3, b = (axis + 2) % 3;
        float c = (float) Math.cos(Math.toRadians(deg)), s = (float) Math.sin(Math.toRadians(deg));
        for (int r = 0; r < 3; r++) {
            float u = m[r * 4 + a], v = m[r * 4 + b];
            m[r * 4 + a] = u * c + v * s;
            m[r * 4 + b] = v * c - u * s;
        }
        return translate(-px, -py, -pz);
    }

    public RenderCtx box(float x0, float y0, float z0, float x1, float y1, float z1) {
        if (x1 < x0) { float t = x0; x0 = x1; x1 = t; }
        if (y1 < y0) { float t = y0; y0 = y1; y1 = t; }
        if (z1 < z0) { float t = z0; z0 = z1; z1 = t; }
        return box(x0, y0, z0, x1, y1, z1, 63);
    }
    /** `faces`: 1 down, 2 up, 4 north, 8 south, 16 west, 32 east. */
    public RenderCtx box(float x0, float y0, float z0, float x1, float y1, float z1, int faces) {
        float x = x1 - x0, y = y1 - y0, z = z1 - z0;
        if ((faces & 8) != 0) side(x0, y0, z1, 1, 0, 0, x, 0, 1, 0, y, 0, 0, 1);
        if ((faces & 4) != 0) side(x1, y0, z0, -1, 0, 0, x, 0, 1, 0, y, 0, 0, -1);
        if ((faces & 32) != 0) side(x1, y0, z1, 0, 0, -1, z, 0, 1, 0, y, 1, 0, 0);
        if ((faces & 16) != 0) side(x0, y0, z0, 0, 0, 1, z, 0, 1, 0, y, -1, 0, 0);
        if ((faces & 2) != 0) side(x0, y1, z1, 1, 0, 0, x, 0, 0, -1, z, 0, 1, 0);
        if ((faces & 1) != 0) side(x0, y0, z0, 1, 0, 0, x, 0, 0, 1, z, 0, -1, 0);
        return this;
    }
    private void side(float ox, float oy, float oz, float ux, float uy, float uz, float lu, float vx, float vy, float vz, float lv, float nx, float ny, float nz) {
        for (float s = 0; s < lu - 0.001f; s += 16) for (float t = 0; t < lv - 0.001f; t += 16) {
            float a = Math.min(lu, s + 16), b = Math.min(lv, t + 16);
            float[][] c = new float[4][];
            float[][] st = {{s, t}, {a, t}, {a, b}, {s, b}};
            for (int i = 0; i < 4; i++) c[i] = new float[] {ox + ux * st[i][0] + vx * st[i][1], oy + uy * st[i][0] + vy * st[i][1], oz + uz * st[i][0] + vz * st[i][1]};
            quad(c, 0, 1 - (b - t) / 16, (a - s) / 16, 1, new float[] {nx, ny, nz});
        }
    }
    private static float[] at(int axis, float cx, float cy, float cz, float along, float a, float b) {
        return axis == 0 ? new float[] {cx + along, cy + a, cz + b} : axis == 1 ? new float[] {cx + a, cy + along, cz + b} : new float[] {cx + a, cy + b, cz + along};
    }
    public RenderCtx cylinder(int axis, float cx, float cy, float cz, float radius, float length, int sides) { return round(axis, cx, cy, cz, radius, radius, length, sides, true); }
    public RenderCtx cone(int axis, float cx, float cy, float cz, float r0, float r1, float length, int sides) { return round(axis, cx, cy, cz, r0, r1, length, sides, false); }
    private RenderCtx round(int axis, float cx, float cy, float cz, float r0, float r1, float len, int n, boolean caps) {
        boolean turn = axis == 1;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float[] a = at(axis, cx, cy, cz, -len / 2, c0 * r0, s0 * r0), b = at(axis, cx, cy, cz, -len / 2, c1 * r0, s1 * r0);
            float[] c = at(axis, cx, cy, cz, len / 2, c1 * r1, s1 * r1), d = at(axis, cx, cy, cz, len / 2, c0 * r1, s0 * r1);
            quad(turn ? new float[][] {b, a, d, c} : new float[][] {a, b, c, d}, 0, 0, (float) Math.min(1, Math.max(r0, r1) * (a1 - a0) / 16), Math.min(1, len / 16),
                    at(axis, 0, 0, 0, (r0 - r1) / Math.max(0.001f, len), (float) Math.cos((a0 + a1) / 2), (float) Math.sin((a0 + a1) / 2)));
            if (!caps) continue;
            float[] e = at(axis, cx, cy, cz, len / 2, 0, 0), f = at(axis, cx, cy, cz, -len / 2, 0, 0);
            quad(turn ? new float[][] {e, c, d, e} : new float[][] {e, d, c, e}, 0.3f, 0.3f, 0.7f, 0.7f, at(axis, 0, 0, 0, 1, 0, 0));
            quad(turn ? new float[][] {f, a, b, f} : new float[][] {f, b, a, f}, 0.3f, 0.3f, 0.7f, 0.7f, at(axis, 0, 0, 0, -1, 0, 0));
        }
        return this;
    }
    public RenderCtx arc(float y0, float r0, float y1, float r1, int sides, int from, int count) {
        float rise = y1 - y0, in = r0 - r1, slant = (float) Math.hypot(rise, in);
        for (int i = from; i < from + count; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides, mid = (a0 + a1) / 2;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            quad(new float[][] {{c1 * r0, y0, s1 * r0}, {c0 * r0, y0, s0 * r0}, {c0 * r1, y1, s0 * r1}, {c1 * r1, y1, s1 * r1}}, 0, 0,
                    (float) Math.min(1, Math.max(r0, r1) * (a1 - a0) / 16), Math.min(1, slant / 16), new float[] {(float) Math.cos(mid) * rise / slant, in / slant, (float) Math.sin(mid) * rise / slant});
        }
        return this;
    }
    private static float far(float[] a, float[] b) { return (float) Math.hypot(b[0] - a[0], Math.hypot(b[1] - a[1], b[2] - a[2])); }
    public RenderCtx face4(float[] a, float[] b, float[] c, float[] d, float[] way) {
        float ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2], vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
        float[] n = {uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx};
        if (Math.hypot(n[0], Math.hypot(n[1], n[2])) < 0.0001) return this;
        boolean flip = n[0] * way[0] + n[1] * way[1] + n[2] * way[2] < 0;
        if (flip) n = new float[] {-n[0], -n[1], -n[2]};
        quad(flip ? new float[][] {b, a, d, c} : new float[][] {a, b, c, d}, 0, 0, Math.min(1, Math.max(far(a, b), far(c, d)) / 16), Math.min(1, Math.max(far(a, d), far(b, c)) / 16), n);
        return this;
    }

    private void quad(float[][] p, float u0, float v0, float u1, float v1, float[] n) {
        float[] w = point(n[0], n[1], n[2], 0);
        double l = Math.hypot(w[0], Math.hypot(w[1], w[2]));
        out.append(String.format("Q %d %s %06X %d", joint, sprite, color & 0xFFFFFF, (glow ? 1 : 0) | (sprite.equals("glass") ? 2 : 0)));
        for (float[] c : p) { float[] q = point(c[0], c[1], c[2], 1); out.append(String.format(" %.4f %.4f %.4f", q[0], q[1], q[2])); }
        out.append(String.format(" %.4f %.4f %.4f %.4f %.4f %.4f %.4f%n", w[0] / l, w[1] / l, w[2] / l, u0, v0, u1, v1));
    }
}
