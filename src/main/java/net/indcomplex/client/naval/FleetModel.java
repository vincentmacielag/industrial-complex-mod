/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.client.mesh.Mesh;
import net.indcomplex.client.mesh.MeshDraw;
import net.indcomplex.client.mesh.Meshes;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.FleetGeo;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipHangar;
import net.indcomplex.naval.ShipOps;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

public final class FleetModel {
    private FleetModel() {}
    static ShipRenderer<FleetShip> renderer(EntityRendererProvider.Context c) { return new ShipRenderer<>(c, FleetModel::render, 14f, 0.012f); }

    static void render(FleetShip s, RenderCtx r, float pt) {
        FleetGeo g = s.fleet();
        Mesh m = Meshes.get(g.mesh);
        if (m == null) return;
        long start = System.nanoTime();
        boolean far = ShipRenderer.far(s, g.length / 2);
        int hull = s.hurtFlash > 0 ? 0xFFFFE6DE : 0xFFFFFFFF;
        r.push().scale(2);
        MeshDraw.part(r, m, far, "body", hull, false);
        MeshDraw.part(r, m, far, "fac", hull, false);
        r.pop();
        List<FleetGeo.Elem> rig = g.rig;
        Matrix4f[] at = new Matrix4f[rig.size()];
        boolean known = s.part.length == at.length;
        CompoundTag hv = s.hangarVis();
        boolean hideBoat = hv.contains("rhib") && hv.getInt("rhib") <= 0;
        for (int i = 0; i < at.length; i++) {
            FleetGeo.Elem e = rig.get(i);
            at[i] = place(e, e.parent < 0 ? null : at[e.parent], known ? Mth.lerp(pt, s.partO[i], s.part[i]) : e.rest);
            if (far && e.lid >= 0 && s.lids() == 0) continue;
            if (hideBoat && "boat".equals(e.id)) continue;
            draw(r, m, far, e.part, at[i], hull);
        }
        int no = s.hullNumber();
        for (float[] n : g.number) {
            Matrix4f p = new Matrix4f(n[1], n[2], n[3], 0, n[4], n[5], n[6], 0, n[7], n[8], n[9], 0, n[10], n[11], n[12], 1);
            draw(r, m, far, "digit_" + (n[0] == 0 ? no / 10 : no % 10), p, hull);
        }
        net.indcomplex.client.mesh.MeshDebug.drawn(start);
        parkedHelis(s, r, pt, far, hull, hv);
        ladders(s, r);
        if (!far && net.indcomplex.naval.inside.InsidePlan.of(g.mesh) == null) desks(s, r);
        net.indcomplex.client.naval.inside.InsideDraw.draw(s, r, pt);
    }
    /** Draws shipboard helicopters visibly parked inside the hangar, rolling out, or sitting on the aft flight deck. */
    private static void parkedHelis(FleetShip s, RenderCtx r, float pt, boolean far, int tint, CompoundTag hv) {
        ListTag list = hv.getList("h", Tag.TAG_COMPOUND);
        if (list.isEmpty()) return;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            int st = c.getByte("s");
            if (st == ShipHangar.EMPTY || st == ShipHangar.AIRBORNE) continue;
            int kind = c.getByte("k");
            float p = Mth.clamp(c.getFloat("p"), 0f, 1f);
            float[] a = s.ops.hangar.stowedPos(i);
            float[] b = s.ops.hangar.deckPos(i);
            float hx = Mth.lerp(p, a[0], b[0]);
            float hy = Mth.lerp(p, a[1], b[1]);
            float hz = Mth.lerp(p, a[2], b[2]);
            // Folded while inside/rolling through hangar door, unfolds smoothly on the open flight deck
            float fold = 1f - Mth.clamp((p - 0.55f) / 0.45f, 0f, 1f);
            float rotorDeg = st == ShipHangar.ON_DECK ? ((s.tickCount + pt) * 8f) % 360f : 0f;
            r.push();
            r.pose.translate(hx, hy, hz);
            NavalHeliModel.render(r, kind, fold, rotorDeg, 0f, 0f, far, tint);
            r.pop();
        }
    }
    /** Station desks in front of the house, see FleetShip.desk; the name comes on the screen (GunView.desk). */
    private static void desks(FleetShip s, RenderCtx r) {
        int[] col = {0xFF50C8FF, 0xFF50FF90, 0xFFFFB040, 0xFFFF6050, 0xFFE8E8E8, 0xFFFFE060, 0xFFB080FF, 0xFFFF7040, 0xFF48E0D0, 0xFF80A8FF};
        for (int i = 0; i < Math.min(col.length, ShipOps.TABS); i++) {
            float[] d = s.desk(i); float x = d[0] * 16, y = d[1] * 16, z = d[2] * 16;
            r.sprite("paint_dark").noTint().box(x - 4, y, z - 3, x + 4, y + 13, z + 2).sprite("steel_bare").box(x - 5.5f, y + 13, z - 3, x + 5.5f, y + 14.5f, z + 4).box(x - 5.5f, y + 14.5f, z - 3, x + 5.5f, y + 19, z - 1.5f);
            r.glow(true).sprite("paint_white").tint(col[i]).box(x - 4.6f, y + 15.2f, z - 1.6f, x + 4.6f, y + 18.4f, z - 1.4f);
            r.noTint().glow(false);
        }
    }
    private static void draw(RenderCtx r, Mesh m, boolean far, String part, Matrix4f at, int colour) {
        r.push();
        r.pose.mulPose(at);
        r.scale(2);
        MeshDraw.part(r, m, far, part, colour, false);
        r.pop();
    }
    /** As places() in tools/mesh/navy_rig.py. A parent always stands before its children in the table. */
    static Matrix4f place(FleetGeo.Elem e, Matrix4f parent, float v) {
        Matrix4f m = parent == null ? new Matrix4f() : new Matrix4f(parent);
        Vector3f ax = new Vector3f(e.axis[0], e.axis[1], e.axis[2]);
        if (e.keys != null) {
            float[] a = e.keys[0], b = a;
            for (float[] k : e.keys) { b = k; if (k[0] >= v) break; a = k; }
            float t = b[0] > a[0] ? Mth.clamp((v - a[0]) / (b[0] - a[0]), 0, 1) : 0;
            m.translate(Mth.lerp(t, a[1], b[1]), Mth.lerp(t, a[2], b[2]), Mth.lerp(t, a[3], b[3])).rotate(Mth.lerp(t, a[4], b[4]) * Mth.DEG_TO_RAD, ax);
        } else m.translate(e.at[0], e.at[1], e.at[2]).rotateY(e.yaw * Mth.DEG_TO_RAD).rotate(v * Mth.DEG_TO_RAD, ax);
        if (e.level) { Vector3f t = m.getTranslation(new Vector3f()); m = new Matrix4f().translate(t); }
        return m;
    }

    /** The ladders that are not in the mesh. */
    private static void ladders(FleetShip s, RenderCtx r) {
        var g = s.geo();
        if (g == null) return;
        r.sprite("steel_bare").noTint();
        for (float[] l : g.ladders) {
            if (l[7] == 0) continue;
            float x = (l[0] + l[2] * (l[6] + 0.08f)) * 16, z = (l[1] + l[3] * (l[6] + 0.08f)) * 16, y0 = l[4] * 16, y1 = (l[5] + 0.9f) * 16, sx = Math.abs(l[3]) * 5.5f, sz = Math.abs(l[2]) * 5.5f;
            for (int k = -1; k <= 1; k += 2) r.box(x + k * sx - 0.7f, y0, z + k * sz - 0.7f, x + k * sx + 0.7f, y1, z + k * sz + 0.7f);
            for (float y = y0 + 4; y < l[5] * 16; y += 5) r.box(x - sx - 0.4f, y, z - sz - 0.4f, x + sx + 0.4f, y + 0.9f, z + sz + 0.4f);
        }
    }
}
