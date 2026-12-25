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
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;

/** Small helpers shared by the four printer models. */
final class Pm {
    private Pm() {}
    static final String P = "indcomplex:block/printing/";

    static RenderCtx spr(RenderCtx r, String name) { return r.sprite(P + name); }
    static float smooth(float u) { u = Math.max(0, Math.min(1, u)); return u * u * (3 - 2 * u); }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float frac(float v) { return v - (float) Math.floor(v); }

    /** Animation state read from the machine. */
    static final class St {
        boolean active, running, hasJob; float time, prog; Shapes.Shape shape; String status = "IDLE";
        /** progress to draw (a finished part waits on the bed when the machine is idle). */
        float shown() { return active ? prog : hasJob ? 1f : 0f; }
        int color() { return hasJob ? shape.color : 0xFFDADDE0; }
    }

    static St state(MultiblockBlockEntity be, float pt) {
        St s = new St();
        s.active = be.animActive(); s.time = be.animTime(pt); s.prog = be.animProgress(pt);
        Job j = null;
        if (be instanceof ProductionMachineBlockEntity m) { j = m.job(); s.running = m.running(); s.status = m.status().name(); }
        s.hasJob = j != null; s.shape = Shapes.of(j == null ? null : j.id());
        return s;
    }

    /** Position of the print head over the part (shape units, relative to the part centre): perimeter loop, then serpentine infill, once per layer. */
    static float[] path(Shapes.Shape s, float time, float phase) {
        float lt = time * 0.8f + phase, tt = frac(lt), hw = s.fw, hd = s.fd;
        if (tt < 0.28f) {
            float q = tt / 0.28f * 4f; int e = (int) q; float f = q - e;
            return switch (e) {
                case 0 -> new float[]{-hw + 2 * hw * f, -hd};
                case 1 -> new float[]{hw, -hd + 2 * hd * f};
                case 2 -> new float[]{hw - 2 * hw * f, hd};
                default -> new float[]{-hw, hd - 2 * hd * f};
            };
        }
        int rows = 6;
        float v = (tt - 0.28f) / 0.72f * rows; int row = Math.min(rows - 1, (int) v); float f = v - row;
        float x = (row % 2 == 0 ? -hw + 2 * hw * f : hw - 2 * hw * f) * 0.92f;
        float z0 = -hd + (row + 0.5f) / rows * 2 * hd, z1 = -hd + (row + 1.5f) / rows * 2 * hd;
        float z = lerp(z0, Math.min(z1, hd), smooth((f - 0.82f) / 0.18f));
        return new float[]{x, z};
    }

    /** Beam-style cylinder from a to b (pixels); draws with whatever sprite/tint is set. */
    static void beam(RenderCtx r, float ax, float ay, float az, float bx, float by, float bz, float rad) {
        float dx = bx - ax, dy = by - ay, dz = bz - az, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.01f) return;
        float theta = (float) Math.toDegrees(Math.acos(dy / len)), psi = (float) Math.toDegrees(Math.atan2(dx, dz));
        r.push().translate(ax, ay, az);
        r.pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(psi));
        r.pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(theta));
        r.cylinder(1, 0, len / 2, 0, rad, len, 6);
        r.pop();
    }

    static void lamp(RenderCtx r, float x, float y, float z, float w, float h, int argb, boolean on) {
        r.sprite("paint_white").tint(argb).glow(on).box(x, y, z, x + w, y + h, z + w).noTint().glow(false);
    }
}
