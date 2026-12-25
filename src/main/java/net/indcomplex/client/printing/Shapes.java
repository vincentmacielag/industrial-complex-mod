/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.printing;

import net.indcomplex.client.model.RenderCtx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Printable part shapes: lists of boxes / vertical cylinders / cones (pixels, centred on the bed at 0,0) that are clipped at the current
 * print height, so the part visibly grows layer by layer. The top layer is drawn as a hot, glowing slab.
 */
final class Shapes {
    private Shapes() {}

    /** kind 0 = box (cx,cz,hw,hd,y0,y1,rot) | 1 = vertical cylinder (cx,cz,r,-,y0,y1) | 2 = vertical cone (cx,cz,r0,r1,y0,y1). */
    record Pc(int kind, float cx, float cz, float a, float b, float y0, float y1, float rot) {}

    static final class Shape {
        final String id; final float height, fw, fd; final int color; final boolean metal; final List<Pc> pcs = new ArrayList<>();
        Shape(String id, float height, float fw, float fd, int color, boolean metal) { this.id = id; this.height = height; this.fw = fw; this.fd = fd; this.color = color; this.metal = metal; }
        Shape box(float cx, float cz, float hw, float hd, float y0, float y1) { return box(cx, cz, hw, hd, y0, y1, 0); }
        Shape box(float cx, float cz, float hw, float hd, float y0, float y1, float rot) { pcs.add(new Pc(0, cx, cz, hw, hd, y0, y1, rot)); return this; }
        Shape cyl(float cx, float cz, float r, float y0, float y1) { pcs.add(new Pc(1, cx, cz, r, 0, y0, y1, 0)); return this; }
        Shape cone(float cx, float cz, float r0, float r1, float y0, float y1) { pcs.add(new Pc(2, cx, cz, r0, r1, y0, y1, 0)); return this; }
    }

    static final Map<String, Shape> BY_JOB = new HashMap<>();
    static final Shape GENERIC = new Shape("generic", 3.2f, 2.4f, 2.4f, 0xFFE8802A, false).box(0, 0, 2.4f, 2.4f, 0, 3.2f);

    private static Shape add(Shape s) { BY_JOB.put(s.id, s); return s; }
    static Shape of(String jobId) { Shape s = jobId == null ? null : BY_JOB.get(jobId); return s == null ? GENERIC : s; }

    static {
        // ---------------- tier 1 (desktop scale: bed about +-3.5 px)
        add(new Shape("drone_frame", 1.8f, 2.6f, 2.6f, 0xFFE4E6EA, false)
                .box(0, 0, 1.5f, 1.5f, 0, 1.8f).box(0, 0, 4.5f, 0.55f, 0, 1.1f, 45).box(0, 0, 4.5f, 0.55f, 0, 1.1f, -45)
                .box(2.9f, 2.9f, .8f, .8f, 0, 1.8f).box(-2.9f, 2.9f, .8f, .8f, 0, 1.8f).box(2.9f, -2.9f, .8f, .8f, 0, 1.8f).box(-2.9f, -2.9f, .8f, .8f, 0, 1.8f));
        Shape pr = add(new Shape("propeller_set", 1.1f, 3f, 3f, 0xFF3A3E46, false));
        for (int i = 0; i < 4; i++) {
            float x = (i % 2 == 0 ? -1 : 1) * 2.3f, z = (i < 2 ? -1 : 1) * 2.2f;
            pr.box(x, z, 2.4f, .55f, 0, .5f, i % 2 == 0 ? 25 : -25).box(x, z, .5f, 2.4f, 0, .45f, i % 2 == 0 ? 25 : -25).cyl(x, z, .75f, 0, 1.1f);
        }
        add(new Shape("robot_shell", 4f, 2.8f, 2.6f, 0xFFF0F2F4, false)
                .box(0, 0, 3f, 2.8f, 0, 1.6f).box(0, 0, 2.6f, 2.5f, 1.6f, 3f).box(0, 0, 2.1f, 2f, 3f, 4f)
                .box(3.4f, 0, .6f, .9f, 1.2f, 3f).box(-3.4f, 0, .6f, .9f, 1.2f, 3f).box(0, 2.7f, 1.7f, .3f, 2.2f, 3.1f));
        add(new Shape("gimbal_housing", 3.5f, 2.5f, 2.5f, 0xFFB4BAC2, false)
                .box(0, 0, 2.6f, 2.6f, 0, 1.2f).box(-2.2f, 0, .45f, 2.4f, 1.2f, 3.5f).box(2.2f, 0, .45f, 2.4f, 1.2f, 3.5f)
                .box(0, -2.2f, 2.4f, .45f, 1.2f, 3.5f).box(0, 2.2f, 2.4f, .45f, 1.2f, 3.5f).cyl(0, 0, 1.0f, 1.2f, 2.8f));
        add(new Shape("desk_dragon", 4.6f, 3f, 2f, 0xFF4AB06A, false)
                .box(-2.8f, 0, .9f, .6f, 0, 1.0f).box(-1.2f, 0, 1.3f, 1.0f, 0, 1.8f).box(1.4f, 0, .5f, .7f, 0, 1.9f).box(1.4f, 0, .55f, .6f, 1.9f, 3.1f)
                .box(2.3f, 0, 1.0f, .8f, 3.0f, 4.0f).box(2.5f, .55f, .3f, .15f, 4.0f, 4.6f).box(2.5f, -.55f, .3f, .15f, 4.0f, 4.6f)
                .box(-1.0f, 2.0f, 1.2f, 1.1f, 1.8f, 2.3f, 20).box(-1.0f, -2.0f, 1.2f, 1.1f, 1.8f, 2.3f, -20)
                .box(-1.9f, 1.0f, .4f, .4f, 0, 0.6f).box(-1.9f, -1.0f, .4f, .4f, 0, 0.6f));
        Shape rk = add(new Shape("rocket_model", 4.1f, 2.4f, 2.4f, 0xFFD84A3A, false).cyl(0, 0, 1.05f, 0, 3.2f).cone(0, 0, 1.05f, .12f, 3.2f, 4.1f));
        for (int i = 0; i < 4; i++) rk.box(0, 0, 2.5f, .18f, 0, 1.5f, i * 45f);
        Shape gf = add(new Shape("gear_fidget", 2.0f, 2.8f, 2.8f, 0xFF7A4EB8, false).cyl(0, 0, 2.3f, 0, 1.6f).cyl(0, 0, .8f, 1.6f, 2.0f));
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + 10);
            gf.box((float) Math.cos(a) * 2.8f, (float) Math.sin(a) * 2.8f, .55f, .65f, 0, 1.6f, (float) -Math.toDegrees(a) + 90);
        }
        add(new Shape("mini_tank", 2.6f, 3f, 2.2f, 0xFF6A7A44, false)
                .box(0, 2.1f, 3.2f, .7f, 0, 1.3f).box(0, -2.1f, 3.2f, .7f, 0, 1.3f).box(0, 0, 2.9f, 1.5f, .3f, 1.5f)
                .box(-.3f, 0, 1.3f, 1.0f, 1.5f, 2.4f).box(2.5f, 0, 1.6f, .25f, 1.7f, 2.1f).box(-1.8f, 0, .4f, .4f, 1.5f, 2.6f));
        // ---------------- tier 2 (large-format bed about +-9 px)
        add(new Shape("uav_airframe", 5f, 8f, 7f, 0xFFF0F2F4, false)
                .box(0, 0, 1.3f, 7.5f, 0, 3.6f).box(0, 8.4f, .8f, 1.2f, 0, 2.2f).box(5.3f, -.8f, 4.6f, 1.5f, 0, .9f, 14).box(-5.3f, -.8f, 4.6f, 1.5f, 0, .9f, -14)
                .box(2.6f, -6.5f, .3f, 1.5f, 0, 5f).box(-2.6f, -6.5f, .3f, 1.5f, 0, 5f).box(0, -7f, 3.2f, .9f, 0, .8f).box(0, -3f, .6f, 1.6f, 3.6f, 4.4f));
        Shape ch = add(new Shape("robot_chassis", 5f, 8f, 6f, 0xFF4A4E56, false)
                .box(0, 0, 8.5f, 5.5f, 0, 1.2f).box(0, 5.6f, 8.5f, .7f, 1.2f, 3.4f).box(0, -5.6f, 8.5f, .7f, 1.2f, 3.4f)
                .box(8.6f, 0, .7f, 5.5f, 1.2f, 3.0f).box(-8.6f, 0, .7f, 5.5f, 1.2f, 3.0f).box(0, 0, 3f, 3f, 1.2f, 1.9f));
        for (int i = 0; i < 4; i++) ch.cyl((i % 2 == 0 ? -1 : 1) * 6.2f, (i < 2 ? -1 : 1) * 4.2f, 1.8f, 1.2f, 5f);
        add(new Shape("sentry_turret_housing", 9f, 6.5f, 6.5f, 0xFF8A94A0, false)
                .cyl(0, 0, 6.8f, 0, 3.2f).cyl(0, 0, 5.2f, 3.2f, 8.6f).box(0, 5.4f, 2.4f, 1.2f, 4f, 7.4f).box(3.2f, 0, 1.0f, 1.0f, 8.6f, 9f).cyl(0, 0, 2.0f, 8.6f, 9f));
        // ---------------- tier 3 (metal powder bed, part about +-4.5 px; drawn in metal)
        Shape inj = add(new Shape("inconel_injector", 4.4f, 3.6f, 3.6f, 0xFF8A7C68, true).cyl(0, 0, 4.4f, 0, 2.2f).cyl(0, 0, 1.4f, 2.2f, 4.4f));
        for (int i = 0; i < 9; i++) { double a = Math.toRadians(i * 40); inj.cyl((float) Math.cos(a) * 3.1f, (float) Math.sin(a) * 3.1f, .6f, 2.2f, 3.6f); }
        Shape imp = add(new Shape("inconel_turbopump_impeller", 4.4f, 3.6f, 3.6f, 0xFF7E7262, true).cone(0, 0, 4.2f, 1.1f, 0, 4.4f));
        for (int i = 0; i < 9; i++) { double a = Math.toRadians(i * 40); imp.box((float) Math.cos(a) * 2.3f, (float) Math.sin(a) * 2.3f, 1.7f, .22f, .6f, 3.4f, (float) -Math.toDegrees(a) + 20); }
        add(new Shape("titanium_lattice_bracket", 4f, 3.6f, 3f, 0xFFB4AEC8, true)
                .box(0, 1.6f, 4f, 1.3f, 0, 1f).box(-2.9f, -.9f, 1.1f, 3.2f, 0, 4f)
                .box(0, 0, 2.6f, .22f, 1f, 3.6f, 38).box(0, 0, 2.6f, .22f, 1f, 3.6f, -38).box(-2.9f, -.9f, .9f, .2f, 0, 4f, 0).box(0, 1.6f, .2f, 1.1f, 1f, 2.6f));
    }

    /** Draw the shape grown to height h (shape units), centred at the current origin on the bed. Sprite/tint set by caller via the given names. */
    static void draw(RenderCtx r, Shape s, float h, boolean hot, int tint) {
        for (Pc p : s.pcs) {
            if (h <= p.y0) continue;
            float top = Math.min(p.y1, h);
            boolean clipped = p.y1 > h + 0.001f;
            if (s.metal) r.sprite("steel_bare"); else r.sprite("indcomplex:block/printing/plastic_layers");
            r.tint(tint);
            piece(r, p, top, p.y0);
            if (clipped && hot) {
                r.sprite("indcomplex:block/printing/plastic_hot").glow(true).tint(s.metal ? 0xFFFFC080 : 0xFFFFB070);
                piece(r, p, top + 0.04f, Math.max(p.y0, top - Math.min(0.28f, (top - p.y0) * 0.5f)));
                r.glow(false);
            }
        }
        r.noTint();
    }

    private static void piece(RenderCtx r, Pc p, float top, float y0) {
        switch (p.kind) {
            case 0 -> {
                if (p.rot != 0) { r.push().rotate(1, p.rot, p.cx, 0, p.cz); }
                r.box(p.cx - p.a, y0, p.cz - p.b, p.cx + p.a, top, p.cz + p.b);
                if (p.rot != 0) r.pop();
            }
            case 1 -> r.cylinder(1, p.cx, (y0 + top) / 2, p.cz, p.a, top - y0, 12);
            default -> {
                float rA = p.a + (p.b - p.a) * (y0 - p.y0) / (p.y1 - p.y0), rB = p.a + (p.b - p.a) * (top - p.y0) / (p.y1 - p.y0);
                r.cone(1, p.cx, (y0 + top) / 2, p.cz, rA, rB, top - y0, 12);
            }
        }
    }
}
