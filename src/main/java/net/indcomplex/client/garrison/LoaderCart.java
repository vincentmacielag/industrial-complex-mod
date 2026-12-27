/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.garrison;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.airdef.AirUnitBE;
import net.indcomplex.client.airdef.AirDefModels;
import net.indcomplex.client.military.MilClient;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.garrison.AmmoRunner;
import net.indcomplex.military.Gear;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

public final class LoaderCart {
    private LoaderCart() {}
    /** launcher -> {tubes being filled, game time} */
    private static final Map<BlockPos, long[]> BUSY = new HashMap<>();
    /** The empty tube somebody fills now is drawn too: the missile goes into it. */
    public static boolean loads(Gear.TurretBE be, int tube) {
        long[] b = BUSY.get(be.getBlockPos());
        long now = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        return b != null && now >= b[1] && now - b[1] < 5 && (b[0] >> tube & 1) != 0;
    }

    private static float ease(float t) { t = Mth.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    private static float part(float t, float a, float b) { return ease((t - a) / (b - a)); }
    static float crank(AmmoRunner r, float hoist) { return hoist <= 0 ? 0 : hoist * (r.work() == 2 ? 18 * Math.max(1, r.cargo().getCount()) : 60); }

    /** the hoist: end of its boom, and how the clamp on it is turned */
    private static final Vector3f FOLD = new Vector3f(0, 0, 19);

    static void draw(AmmoRunner r, float pt, PoseStack ps, MultiBufferSource buf, int light) {
        boolean big = r.longCart();
        float w = big ? 9 : 7, len = big ? 60 : 48, body = Mth.rotLerp(pt, r.yBodyRotO, r.yBodyRot);
        RenderCtx c = new RenderCtx(ps, buf, light);
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(-body));
        float lift = r.hoist(pt), turn = crank(r, lift);
        frame(c, w, len, big, turn);

        int n = Math.min(big ? 2 : 4, r.cargo().getCount());
        Vector3f foot = new Vector3f(w + 1.4f, 14, 29.5f), end = new Vector3f(foot).add(FOLD);
        Quaternionf way = new Quaternionf();
        Vec3 me = r.getPosition(pt);
        if (r.work() == 2 && n > 0) {
            // out of the store and onto the cart, the lowest first
            float all = Math.min(lift, 0.9999f) * n, t = all % 1;
            int i = (int) all;
            for (int k = 0; k < i; k++) missile(c, ps, slot(k, big), new Quaternionf(), big);
            Vector3f from = local(Vec3.atBottomCenterOf(r.worksAt()).add(0, 0.8, 0), me, body), to = slot(i, big);
            float go = part(t, 0.25f, 0.85f);
            Vector3f at = new Vector3f(from).lerp(to, go).add(0, 14 * Mth.sin(go * Mth.PI), 0);
            end.lerp(at, t < 0.85f ? part(t, 0, 0.25f) : 1 - part(t, 0.85f, 1));
            if (t > 0.2f) missile(c, ps, at, way, big);
        } else {
            boolean loads = r.work() == 4 && lift > 0 && n > 0;
            for (int k = 0; k < (loads ? n - 1 : n); k++) missile(c, ps, slot(k, big), new Quaternionf(), big);
            if (loads) {
                Vector3f rest = slot(n - 1, big);
                Vec3[] tube = tube(r);
                if (tube == null) missile(c, ps, rest, way, big);
                else {
                    float k = scale(big), nose = 49 * k, tail = 40 * k;
                    Vector3f mouth = local(tube[0], me, body), dir = local(tube[1].add(me), me, body).normalize();
                    Vector3f before = new Vector3f(dir).mul(-nose - 2).add(mouth), inside = new Vector3f(dir).mul(tail + 3).add(mouth);
                    // up first, then across and round to the way the tube points, then in
                    float up = part(lift, 0.12f, 0.45f), across = part(lift, 0.22f, 0.58f), in = part(lift, 0.6f, 0.88f);
                    Vector3f at = new Vector3f(Mth.lerp(across, rest.x, before.x), Mth.lerp(up, rest.y, before.y), Mth.lerp(across, rest.z, before.z));
                    way.slerp(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), dir), across);
                    end.lerp(at, lift < 0.88f ? part(lift, 0, 0.12f) : 1 - part(lift, 0.88f, 1));
                    if (in < 1) missile(c, ps, new Vector3f(at).lerp(inside, in), way, big);
                    if (in > 0 && lift < 0.9f) {   // the push rod
                        Vector3f push = new Vector3f(dir).mul(-tail).add(new Vector3f(at).lerp(inside, in));
                        c.sprite("steel_bare").noTint();
                        bar(c, ps, new Vector3f(dir).mul(-nose * 0.4f).add(at), push, 0.5f);
                    }
                }
            }
        }
        hoist(c, ps, foot, end, way, big, r.work() == 2 && lift > 0 || r.work() == 4 && lift > 0);
        c.noTint();
        ps.popPose();
    }

    private static float scale(boolean big) { return big ? 0.6f : 0.45f; }
    /** Middle of the k-th missile on the cart, resting on its rack. */
    private static Vector3f slot(int k, boolean big) { return big ? new Vector3f(k % 2 == 0 ? -4.2f : 4.2f, 13.6f, 38.5f) : new Vector3f(k % 2 == 0 ? -3 : 3, k < 2 ? 12.6f : 18.6f, 31.5f); }

    private static Vec3[] tube(AmmoRunner r) {
        BlockPos p = r.worksAt();
        var be = r.level().getBlockEntity(p);
        if (be instanceof AirUnitBE b) return AirDefModels.rear(b, r.tube());
        if (!(be instanceof Gear.TurretBE t)) return null;
        long now = r.level().getGameTime();
        if (BUSY.size() > 64) BUSY.clear();
        long[] b = BUSY.computeIfAbsent(p.immutable(), q -> new long[]{0, now});
        b[0] = now == b[1] ? b[0] | 1L << r.tube() : 1L << r.tube();
        b[1] = now;
        return MilClient.tubeRear(t, r.tube());
    }
    /** From the world into the space of the cart. */
    private static Vector3f local(Vec3 q, Vec3 me, float body) { return new Vector3f((float) (q.x - me.x) * 16, (float) (q.y - me.y) * 16, (float) (q.z - me.z) * 16).rotateY(body * Mth.DEG_TO_RAD); }

    private static void missile(RenderCtx c, PoseStack ps, Vector3f at, Quaternionf way, boolean big) {
        float k = scale(big);
        c.noTint();
        c.push().translate(at.x, at.y, at.z);
        ps.mulPose(way);
        ps.scale(k, k, k);
        AirDefModels.cargo(c);
        c.pop();
    }
    private static void bar(RenderCtx c, PoseStack ps, Vector3f a, Vector3f b, float half) {
        Vector3f v = new Vector3f(b).sub(a);
        float l = v.length();
        if (l < 0.1f) return;
        c.push().translate(a.x, a.y, a.z);
        ps.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), v.normalize()));
        c.box(-half, -half, 0, half, half, l);
        c.pop();
    }

    private static void frame(RenderCtx c, float w, float len, boolean big, float turn) {
        c.sprite("paint_white").tint(0xFF5B6B4A).box(-w, 8, 12, w, 9.5f, len);
        c.tint(0xFF3C4732).box(-w, 9.5f, 12, 1 - w, 11, len).box(w - 1, 9.5f, 12, w, 11, len).box(-w, 9.5f, 12, w, 11, 13);
        // racks the missiles lie on
        float[] at = big ? new float[]{24, 50} : new float[]{24, 41};
        c.tint(0xFF2B2F33);
        for (float z : at) {
            c.box(1 - w, 9.5f, z, w - 1, big ? 11.5f : 11, z + 1.5f);
            if (!big) c.box(-w, 9.5f, z, 1 - w, 17, z + 1.5f).box(w - 1, 9.5f, z, w, 17, z + 1.5f).box(-w, 15.8f, z, w, 17, z + 1.5f);
        }
        // push bar and the winch with its two cranks
        c.box(-6, 9, 8, -5, 17.5f, 9.5f).box(5, 9, 8, 6, 17.5f, 9.5f).box(-6, 8.5f, 8, -5, 9.5f, 13).box(5, 8.5f, 8, 6, 9.5f, 13);
        c.sprite("steel_bare").noTint().cylinder(0, 0, 15.5f, 9.6f, 1.5f, 8, 10).cylinder(0, 0, 15.5f, 9.6f, 0.5f, 13, 6);
        for (int s = -1; s <= 1; s += 2) {
            c.push().rotate(0, s * 90 + turn * Mth.RAD_TO_DEG, 0, 15.5f, 9.6f);
            c.sprite("steel_bare").box(s * 6.4f - 0.4f, 15.1f, 9.2f, s * 6.4f + 0.4f, 18.4f, 10);
            c.sprite("rubber_black").box(Math.min(s * 4.4f, s * 6.4f), 17.6f, 9.1f, Math.max(s * 4.4f, s * 6.4f), 18.6f, 10.1f);
            c.pop();
        }
        c.sprite("paint_white").tint(0xFF2B2F33);
        for (float z : new float[]{19, len - 9}) c.box(-w - 0.6f, 3.7f, z, w + 0.6f, 4.7f, z + 1).box(-1, 4, z, 1, 8, z + 1);
        for (int s = -1; s <= 1; s += 2) for (float z : new float[]{19.5f, len - 8.5f}) {
            c.sprite("rubber_black").noTint().cylinder(0, s * (w + 1.6f), 4.2f, z, 4.2f, 2, 12);
            c.sprite("steel_bare").cylinder(0, s * (w + 1.7f), 4.2f, z, 1.6f, 2.2f, 8);
        }
    }
    /** Three-stage boom from its foot on the side of the cart; a clamp round the missile at its end, and the rope from the winch. */
    private static void hoist(RenderCtx c, PoseStack ps, Vector3f foot, Vector3f end, Quaternionf way, boolean big, boolean works) {
        c.sprite("paint_white").tint(0xFFC79A2B).box(foot.x - 1.4f, 9, foot.z - 2, foot.x + 1.4f, foot.y + 1.4f, foot.z + 2);
        Vector3f v = new Vector3f(end).sub(foot);
        float l = v.length();
        c.push().translate(foot.x, foot.y, foot.z);
        ps.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), new Vector3f(v).normalize()));
        float one = Math.min(18, l), two = one + (l - one) / 2;
        c.box(-1.3f, -1.3f, 0, 1.3f, 1.3f, one);
        c.sprite("steel_bare").noTint();
        if (l > one) c.box(-0.9f, -0.9f, one, 0.9f, 0.9f, two).box(-0.6f, -0.6f, two, 0.6f, 0.6f, l);
        c.pop();
        if (works) {
            float h = 3.5f * scale(big) + 0.7f;
            c.sprite("paint_white").tint(0xFFC79A2B);
            c.push().translate(end.x, end.y, end.z);
            ps.mulPose(way);
            for (float z : new float[]{-4, 3}) c.box(-h, -h, z, h, 0.8f - h, z + 1).box(-h, h - 0.8f, z, h, h, z + 1).box(-h, -h, z, 0.8f - h, h, z + 1).box(h - 0.8f, -h, z, h, h, z + 1);
            c.box(h - 0.6f, -0.8f, -4, h + 0.4f, 0.8f, 4);
            c.pop();
        }
        c.sprite("rubber_black").noTint();
        bar(c, ps, new Vector3f(4, 15.5f, 9.6f), new Vector3f(foot.x, foot.y + 1, foot.z - 2), 0.2f);
    }
}
