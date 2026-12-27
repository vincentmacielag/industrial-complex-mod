/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.aircombat;

import net.indcomplex.client.graphics.PackDraw;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Light without edges: jet flames, flares and tracers are collected while the world is drawn and then added on top of it as many thin shells
 * that fade out. A flame needs only the nozzle's place and radius, so every jet can use it.
 */
public final class Glow {
    private Glow() {}
    private record Flame(Matrix4f m, float x, float y, float z, float rad, float power, float burner, float time) {}
    private static final List<Flame> FLAMES = new ArrayList<>();

    /** From a model: nozzle middle (x, y, z) and radius in pixels, pointing toward -z. burner 0..1. */
    public static void flame(Matrix4f pose, float x, float y, float z, float rad, float power, float burner, float time) {
        if ((power > 0.05f || burner > 0.02f) && !PackDraw.shadowPass()) FLAMES.add(new Flame(new Matrix4f(pose), x / 16, y / 16, z / 16, rad / 16, power, burner, time));
    }
    static void draw(MultiBufferSource.BufferSource bufs) {
        if (FLAMES.isEmpty()) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        float day = mc.level == null ? 0 : Mth.clamp((mc.level.getSkyDarken(1) - 0.25f) / 0.6f, 0, 1);   // light added to a bright sky turns white: by day the colour is laid over it instead
        if (day > 0.05f) {
            VertexConsumer s = PackDraw.glow(bufs, SOFT);
            for (Flame f : FLAMES) if (f.burner > 0.02f) tint(s, f, day);
            bufs.endBatch(SOFT);
        }
        VertexConsumer q = PackDraw.glow(bufs, ADD);
        for (Flame f : FLAMES) one(q, f, day);
        FLAMES.clear();
        bufs.endBatch(ADD);
    }

    /** Laid over the picture instead of added to it, without hiding anything behind it. */
    static final RenderType SOFT = Soft.make(false);
    /** Added light. The game's own lightning type writes depth, so hot air would cut holes into flares behind it. */
    static final RenderType ADD = Soft.make(true);
    private static final class Soft extends RenderType {
        private Soft() { super("", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }
        static RenderType make(boolean add) {
            return create(add ? "indcomplex_glow" : "indcomplex_soft", com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, 65536, false, true,
                    CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(add ? LIGHTNING_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY).setCullState(CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }
    }
    private static void tint(VertexConsumer q, Flame f, float day) {
        float len = f.rad * 17 * (0.25f + 0.75f * f.burner);
        for (int i = 0; i < 5; i++) shell(q, f, f.rad * (0.88f - 0.16f * i), 0, 0, len * (1 - 0.07f * i), 62 * f.burner * day, 0x8C84F0, 0xF08A50, 0xFF6A1C, f.time, i);
    }

    private static final int VIOLET = 0xB9B4FF, BLUE = 0x7F78FF, ROSE = 0xFF8E78, ORANGE = 0xFF7A2E;

    private static void one(VertexConsumer q, Flame f, float day) {
        float t = f.time, b = f.burner, r = f.rad;
        float flick = 1 + 0.035f * Mth.sin(t * 2.9f + f.x * 9) + 0.025f * Mth.sin(t * 5.3f);
        // inside the nozzle: a dim ember, white-violet with the burner
        disc(q, f, r * 0.92f, f.z + 0.02f, Mth.lerp(b, 40 * f.power, 190), b > 0.4f ? 0xDCD4FF : 0xFF6A28);
        // hot air: hardly visible, never a cone
        for (int i = 0; i < 3; i++) {
            float w = r * (0.75f + 0.12f * i + 0.05f * Mth.sin(t * 1.7f + i * 2));
            shell(q, f, w, w * 1.25f, 0, r * (7 + 2 * i), (3 + 3 * f.power) * (1 - b) * (1 - day), 0xC8B8B0, 0xA8A8B0, 0xA8A8B0, t, i);
        }
        if (b <= 0.02f) return;
        float len = r * 17 * flick * (0.25f + 0.75f * b);
        float[] k = {1.0f, 0.88f, 0.76f, 0.64f, 0.52f, 0.40f, 0.29f, 0.18f, 0.09f};
        for (int i = 0; i < k.length; i++) {   // the wide shells are short of light and long, the thin ones make the bright core
            float in = i / (k.length - 1f);
            int c0 = mix(BLUE, 0xE8E4FF, in), c1 = mix(ORANGE, VIOLET, in), c2 = mix(ORANGE, ROSE, in);
            shell(q, f, r * 0.9f * k[i], 0, 0, len * (1 - 0.34f * in), (26 + 40 * in) * b * (1 - 0.62f * day), c0, c1, c2, t, i);
        }
        for (int i = 0; i < 6; i++) {   // shock diamonds, weaker one by one
            float z = r * (1.6f + 1.75f * i) * (0.97f + 0.03f * flick), w = r * (0.50f - 0.055f * i), h = r * 0.85f, a = 95 * b * (1 - 0.35f * day) * (1 - i * 0.15f) * (0.92f + 0.08f * Mth.sin(t * 4.1f + i));
            for (float s : new float[]{1, 0.7f, 0.42f, 0.2f}) {
                ring(q, f, 0.001f, z - h * s, 0, w * s, z, a * 0.5f, 0xE6E0FF, 0xFFE2D0);
                ring(q, f, w * s, z, a * 0.5f, 0.001f, z + h * s, 0, 0xFFE2D0, 0xFFB890);
            }
        }
    }
    /** Radius from r0 to r1 over the length, light fading to nothing at the end and softly at the start of the taper. */
    private static void shell(VertexConsumer q, Flame f, float r0, float r1, float z0, float z1, float a, int c0, int c1, int c2, float t, int salt) {
        int n = 10;
        for (int i = 0; i < n; i++) {
            float u = i / (float) n, v = (i + 1) / (float) n;
            ring(q, f, radius(r0, r1, u, t, salt), Mth.lerp(u, z0, z1), a * fade(u), radius(r0, r1, v, t, salt), Mth.lerp(v, z0, z1), a * fade(v), color(c0, c1, c2, u), color(c0, c1, c2, v));
        }
    }
    private static float radius(float r0, float r1, float u, float t, int salt) {
        float body = r1 > r0 ? Mth.lerp(u, r0, r1) : r0 * (float) Math.pow(1 - u, 0.62) * (1 + 0.16f * Mth.sin(u * Mth.PI));
        return Math.max(0.0005f, body * (1 + 0.05f * u * Mth.sin(t * 3.3f + u * 9 + salt)));
    }
    private static float fade(float u) { return (1 - u) * (1 - u * 0.55f); }
    private static int color(int a, int b, int c, float u) { return u < 0.45f ? mix(a, b, u / 0.45f) : mix(b, c, (u - 0.45f) / 0.55f); }
    static int mix(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s <= 16; s += 8) r |= (int) Mth.lerp(t, a >> s & 255, b >> s & 255) << s;
        return r;
    }

    private static final int SIDES = 16;
    /** A band around the axis, both sides drawn. Distances run backward from the nozzle. */
    private static void ring(VertexConsumer q, Flame f, float r0, float d0, float a0, float r1, float d1, float a1, int c0, int c1) {
        int p0 = (int) Mth.clamp(a0, 0, 255) << 24 | c0, p1 = (int) Mth.clamp(a1, 0, 255) << 24 | c1;
        for (int i = 0; i < SIDES; i++) {
            float s = Mth.TWO_PI * i / SIDES, e = Mth.TWO_PI * (i + 1) / SIDES;
            float sx = Mth.cos(s), sy = Mth.sin(s), ex = Mth.cos(e), ey = Mth.sin(e);
            for (int side = 0; side < 2; side++) {
                if (side == 1) { float x = sx, y = sy; sx = ex; sy = ey; ex = x; ey = y; }
                q.addVertex(f.m, f.x + sx * r0, f.y + sy * r0, f.z - d0).setColor(p0);
                q.addVertex(f.m, f.x + ex * r0, f.y + ey * r0, f.z - d0).setColor(p0);
                q.addVertex(f.m, f.x + ex * r1, f.y + ey * r1, f.z - d1).setColor(p1);
                q.addVertex(f.m, f.x + sx * r1, f.y + sy * r1, f.z - d1).setColor(p1);
            }
        }
    }
    private static void disc(VertexConsumer q, Flame f, float r, float z, float a, int c) {
        Flame g = new Flame(f.m, f.x, f.y, z, 0, 0, 0, 0);
        ring(q, g, 0.001f, 0, a, r * 0.6f, 0, a * 0.8f, c, c);
        ring(q, g, r * 0.6f, 0, a * 0.8f, r, 0, 0, c, c);
    }

    // ------------------------------------------------------------------ in the world, relative to the camera
    /** A round soft light that always faces the camera. */
    static void puff(VertexConsumer q, Vec3 rel, double size, int rgb, int alpha) {
        Vec3 d = rel.normalize(), right = new Vec3(-d.z, 0, d.x);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(d);
        for (int i = 0; i < 20; i++) {
            double s = Math.PI * 2 * i / 20, e = Math.PI * 2 * (i + 1) / 20;
            Vec3 a = right.scale(Math.cos(s) * size).add(up.scale(Math.sin(s) * size)), b = right.scale(Math.cos(e) * size).add(up.scale(Math.sin(e) * size));
            for (int side = 0; side < 2; side++) {
                Vec3 x = side == 0 ? a : b, y = side == 0 ? b : a;
                v(q, rel, alpha << 24 | rgb); v(q, rel.add(x.scale(0.35)), alpha / 2 << 24 | rgb); v(q, rel.add(y.scale(0.35)), alpha / 2 << 24 | rgb); v(q, rel, alpha << 24 | rgb);
                v(q, rel.add(x.scale(0.35)), alpha / 2 << 24 | rgb); v(q, rel.add(x), rgb); v(q, rel.add(y), rgb); v(q, rel.add(y.scale(0.35)), alpha / 2 << 24 | rgb);
            }
        }
    }
    /** A streak of light from a to b (camera at 0), bright at b. */
    static void streak(VertexConsumer q, Vec3 a, Vec3 b, double w, int rgb, int alpha) {
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5));
        if (side.lengthSqr() < 1e-8) return;
        for (double k : new double[]{1, 0.4}) {
            Vec3 s = side.normalize().scale(w * k);
            int c = alpha << 24 | (k < 1 ? 0xFFFFE8 : rgb);
            v(q, a, rgb); v(q, b.subtract(s), rgb); v(q, b, c); v(q, a, rgb);
            v(q, a, rgb); v(q, b, c); v(q, b.subtract(s), rgb); v(q, a, rgb);
            v(q, a, rgb); v(q, b.add(s), rgb); v(q, b, c); v(q, a, rgb);
            v(q, a, rgb); v(q, b, c); v(q, b.add(s), rgb); v(q, a, rgb);
        }
    }
    private static void v(VertexConsumer q, Vec3 p, int argb) { q.addVertex((float) p.x, (float) p.y, (float) p.z).setColor(argb); }
}
