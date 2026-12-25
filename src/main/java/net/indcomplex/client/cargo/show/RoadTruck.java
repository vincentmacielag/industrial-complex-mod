/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo.show;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.cargo.ShowSnapshot;
import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.Traffic;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

final class RoadTruck {
    private RoadTruck() {}
    private static final double MIN = 8;

    /** Points one block apart, with the distance along the way; revAt = from this distance on it drives backwards. */
    private record Way(double[][] p, double[] cum, double revAt) {
        double len() { return cum[cum.length - 1]; }

        double[] at(double s) {
            s = Mth.clamp(s, 0, len());
            int i = 0;
            while (i < cum.length - 2 && cum[i + 1] < s) i++;
            double l = cum[i + 1] - cum[i], t = l < 1e-6 ? 0 : (s - cum[i]) / l;
            return new double[]{Mth.lerp(t, p[i][0], p[i + 1][0]), Mth.lerp(t, p[i][1], p[i + 1][1]), Mth.lerp(t, p[i][2], p[i + 1][2])};
        }

        /** Which way the truck's nose points at s. */
        float yaw(double s, boolean back) {
            // never look across the point where it stops and backs up: the two sides run opposite ways
            double lo = 0, hi = len();
            if (revAt < hi) { if (s > revAt) lo = revAt; else hi = revAt; }
            double mid = Mth.clamp(s, Math.min(lo + 1.5, hi), Math.max(hi - 1.5, lo));
            double[] a = at(Math.max(lo, mid - 1.5)), b = at(Math.min(hi, mid + 1.5));
            float y = (float) (Mth.atan2(-(b[0] - a[0]), b[2] - a[2]) * Mth.RAD_TO_DEG);
            return back ? y + 180 : y;
        }
    }

    private record Ways(Way in, Way out, boolean outBack) {}

    static boolean draw(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now, float pt) {
        Ways w = CargoScenes.spot(lv, "way|" + s.place() + "|" + s.in().hashCode() + "|" + s.out().hashCode(), () -> ways(lv, s));
        if (w == null) return false;   // blocked: the truck stands at the stop as before
        int kind = s.vehicle().equals("box_truck") ? Kinds.BOX : Kinds.SEMI;
        boolean arrive = s.doing().equals("arrive"), leave = s.doing().equals("leave");
        Way way = leave ? w.out : w.in;
        double at = way.len();
        if (arrive || leave) {
            float u = CargoScenes.moving(s, now);
            if (leave && u >= 1) return true;
            at = way.len() * (leave ? u * u : 1 - (1 - u) * (1 - u));
        }
        boolean back = leave ? w.outBack : at > way.revAt;
        double[] p = way.at(at);
        float yaw = way.yaw(at, back);
        double x = p[0], y = p[1], z = p[2];
        TrafficVehicle v = (TrafficVehicle) CargoScenes.MODELS.computeIfAbsent(s.job() + "|" + kind, k -> new TrafficVehicle(Traffic.TYPES[kind].get(), lv, kind));
        v.setPos(x, y, z);
        v.setYRot(yaw);
        v.visYaw = v.visYawO = yaw;
        if (arrive || leave) v.spinO = v.spin = (float) ((back ? -at : at) / Kinds.WHEEL[kind]) * Mth.RAD_TO_DEG;
        v.showColor(s.colour());
        v.setOldPosAndRot();
        CargoScenes.render(ps, buf, v, x, y, z, yaw, pt, CargoScenes.light(lv, x, y + 2, z));
        CargoScenes.sign(ps, buf, s, x, y + Kinds.HGT[kind] + 0.7, z);
        if (arrive || leave || s.doing().equals("wait")) return true;
        double fx = -Math.sin(yaw * Mth.DEG_TO_RAD), fz = Math.cos(yaw * Mth.DEG_TO_RAD), half = Kinds.LEN[kind] / 2 + 0.3;
        Vec3 rear = new Vec3(x - fx * half, y, z - fz * half);
        Vec3 side = new Vec3(-fz, 0, fx);
        Vec3 store = s.place().startsWith("bay:") ? Vec3.atBottomCenterOf(s.pos()).add(side.scale(2)) : rear.add(side.scale(5));
        CargoScenes.crew(lv, ps, buf, s, now, rear, store);
        return true;
    }

    private static Ways ways(ClientLevel lv, ShowSnapshot.Scene s) {
        Way in = way(lv, s.in(), s.rev(), true);
        if (in == null) return null;
        Way out = s.out().isEmpty() ? null : way(lv, s.out(), -1, false);
        if (out != null) return new Ways(in, out, s.outBack());
        // nowhere to go on: it backs out the way it came
        double[][] r = new double[in.p.length][];
        for (int i = 0; i < r.length; i++) r[i] = in.p[r.length - 1 - i];
        return new Ways(in, new Way(r, lengths(r), Double.MAX_VALUE), true);
    }

    private static double[] lengths(double[][] p) {
        double[] c = new double[p.length];
        for (int i = 1; i < p.length; i++) c[i] = c[i - 1] + Math.hypot(p[i][0] - p[i - 1][0], p[i][2] - p[i - 1][2]);
        return c;
    }

    /** The clear part of the way that touches the stop (its end for "in", its start for "out"), or null if that is too short. */
    private static Way way(ClientLevel lv, List<BlockPos> pts, int rev, boolean stopAtEnd) {
        List<double[]> all = new ArrayList<>();
        int revSample = Integer.MAX_VALUE;
        for (int i = 0; i + 1 < pts.size(); i++) {
            BlockPos a = pts.get(i), b = pts.get(i + 1);
            double dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ(), l = Math.hypot(dx, dz);
            int n = Math.max(1, (int) Math.ceil(l));
            if (i == rev) revSample = all.size();
            for (int k = 0; k < n + (i + 2 == pts.size() ? 1 : 0); k++) {
                double t = k / (double) n, x = a.getX() + 0.5 + dx * t, z = a.getZ() + 0.5 + dz * t;
                double y = floor(lv, x, Mth.lerp(t, a.getY(), b.getY()), z, l < 1e-6 ? 1 : -dz / l, l < 1e-6 ? 0 : dx / l);
                all.add(Double.isNaN(y) ? null : new double[]{x, y, z});
            }
        }
        int from = 0, to = all.size();
        if (stopAtEnd) { for (int i = all.size() - 1; i >= 0 && from == 0; i--) if (all.get(i) == null) from = i + 1; }
        else { for (int i = 0; i < all.size() && to == all.size(); i++) if (all.get(i) == null) to = i; }
        if (to - from < 2) return null;
        double[][] p = all.subList(from, to).toArray(double[][]::new);
        double[] cum = lengths(p);
        if (cum[cum.length - 1] < MIN) return null;
        int r = revSample - from;
        return new Way(p, cum, revSample == Integer.MAX_VALUE ? Double.MAX_VALUE : cum[Mth.clamp(r, 0, cum.length - 1)]);
    }

    /** The road surface under x/z near the expected height, if 3 blocks wide and 4 high are free above it; else NaN. */
    private static double floor(ClientLevel lv, double x, double expect, double z, double sideX, double sideZ) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (!lv.hasChunkAt(m.set(x, expect, z))) return Double.NaN;
        for (int y = Mth.floor(expect) + 1; y >= Mth.floor(expect) - 2; y--) {
            VoxelShape shape = lv.getBlockState(m.set(x, y, z)).getCollisionShape(lv, m);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(Direction.Axis.Y);
            if (top > expect + 0.75) return Double.NaN;   // something stands on the road: do not drive over it
            int air = Mth.ceil(top - 0.01);
            for (int w = -1; w <= 1; w++)
                for (int h = 0; h < 4; h++)
                    if (!lv.getBlockState(m.set(x + sideX * w, air + h + (w == 0 ? 0 : 1), z + sideZ * w)).getCollisionShape(lv, m).isEmpty()) return Double.NaN;
            return top;
        }
        return Double.NaN;
    }
}
