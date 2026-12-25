/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.aviation.CargoStands;
import net.indcomplex.cargo.show.PlaneWay;
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;

import java.util.*;

/** The cargo planes that can be seen: how they move, where they stand, and that every step of a trip has a picture. */
final class PlaneShowCheck {
    private PlaneShowCheck() {}

    /** Outline of a plane in blocks {left, up, forward}: hull, wings (front and back edge) and tail. */
    private static float[][] shape(float tail, float nose, float half, float wing, float wingY, float tipBack, float finUp) {
        List<float[]> l = new ArrayList<>();
        for (float z = tail; z <= nose; z += 0.9f) for (float x : new float[]{-half, 0, half}) for (float y = 1; y < 7; y += 1) l.add(new float[]{x, y, z});
        for (float u = 0; u <= 1; u += 0.04f) for (int s = -1; s <= 1; s += 2) for (float z = -3; z <= 3; z += 1) for (float y = -1.6f; y <= 1; y += 0.8f) l.add(new float[]{s * u * wing, wingY + y, z - tipBack * u});
        for (float y = 5; y < finUp; y += 1) l.add(new float[]{0, y, tail + 1});
        return l.toArray(new float[0][]);
    }

    private static CargoData.Job job(CargoData d, int id, int vehicle, Step step, long a, long b, String from, String to) {
        CargoData.Job j = new CargoData.Job();
        j.id = id; j.vehicle = vehicle; j.kind = JobKind.AIR; j.step = step; j.stepStart = a; j.stepEnd = b;
        j.account = new UUID(1, 2).toString(); j.from = from; j.to = to; j.home = from;
        d.jobs.put(id, j);
        return j;
    }
    private static CargoData.Vehicle plane(CargoData d, int id, VehicleType t, String place) {
        CargoData.Vehicle v = new CargoData.Vehicle();
        v.id = id; v.type = t; v.place = place; v.account = new UUID(1, 2).toString();
        d.vehicles.put(id, v);
        return v;
    }
    private static String see(CargoEngine g, long now, Map<Integer, PlaneShow.Want> firm) {
        StringBuilder s = new StringBuilder();
        for (PlaneShow.Want w : PlaneShow.wants(g, now, firm)) s.append(w.doing()).append('@').append(w.place()).append(' ');
        return s.toString().trim();
    }

    static void run(Checks.Report r) {
        // ---- the way: no jump, no sideways slide, no turn on the spot, never under the ground, wheels down on the ground and up in the air
        List<CargoStands.Stand> all = new ArrayList<>();
        for (Ap a : Airports.all()) all.addAll(CargoStands.of(a));
        String bad = "";
        for (CargoStands.Stand s : all) {
            PlaneWay w = new PlaneWay(s.points());
            for (boolean in : new boolean[]{true, false}) {
                int n = in ? w.arriveTicks() : w.leaveTicks();
                PlaneWay.Pose last = null;
                for (int t = 0; t <= n && bad.isEmpty(); t++) {
                    PlaneWay.Pose p = in ? w.arrive(t / (double) n, 0.14) : w.leave(t / (double) n, 0.2);
                    double up = p.y() - s.at().getY();
                    if (up < 0) bad = "under the ground";
                    if (up < 0.01 && p.gear() < 1) bad = "wheels up on the ground";
                    if (up > 25 && !in && p.gear() > 0) bad = "wheels down in the climb at " + up;
                    if (last != null) {
                        double dx = p.x() - last.x(), dz = p.z() - last.z(), d = Math.hypot(dx, dz), turn = Math.abs(net.minecraft.util.Mth.wrapDegrees(p.yaw() - last.yaw()));
                        double a = Math.toRadians((p.yaw() + last.yaw() + (Math.abs(p.yaw() - last.yaw()) > 180 ? 360 : 0)) / 2), side = Math.abs(dx * Math.cos(a) + dz * Math.sin(a));
                        if (d > 4) bad = "a jump of " + d;
                        if (side > 0.03 + d * 0.02) bad = "slides sideways " + side;
                        if (turn > 0.01 && d < turn / 180 * Math.PI * PlaneWay.TURN * 0.8) bad = "turns on the spot " + turn;
                    }
                    if (!bad.isEmpty()) bad += (in ? " in " : " out ") + t + "/" + n + " " + s.at();
                    last = p;
                }
                PlaneWay.Pose e = in ? w.arrive(1, 0.14) : w.leave(0, 0.2), k = w.parked();
                if (bad.isEmpty() && (Math.hypot(e.x() - s.at().getX() - 0.5, e.z() - s.at().getZ() - 0.5) > 0.1 || Math.abs(net.minecraft.util.Mth.wrapDegrees(e.yaw() - k.yaw())) > 0.5)) bad = "not at its stand " + s.at() + " " + e;
            }
        }
        r.check("planes: every way in and out is smooth, on the wheels and ends at the stand (" + all.size() + " stands)", bad.isEmpty() && all.size() > 60, bad);
        PlaneWay hill = new PlaneWay(all.get(0).points());
        double steep = hill.slope(false, 0.2, 6, (x, z) -> 40);
        r.check("planes: a hill beyond the runway makes them climb steeper", steep > 0.2 && hill.slope(true, 0.14, 6, (x, z) -> 0) == 0.14, steep);

        // ---- nothing of the airport in the way
        float[][] prop = shape(-11.5f, 10.5f, 1.7f, 12.2f, 5.2f, 0, 9.5f), jet = shape(-22.5f, 21.3f, 2.7f, 19, 3.6f, 9.5f, 14.5f);
        StringBuilder hits = new StringBuilder();
        for (Ap a : Airports.all()) { String h = CargoStands.touches(a, prop, jet); if (!h.isEmpty()) hits.append(a.id).append(": ").append(h); }
        r.check("planes: no building, pole or parked plane is in the way at any airport", hits.isEmpty(), hits.length() > 900 ? hits.substring(0, 900) : hits);

        // ---- the same in the real world, at one big airport and one airstrip that are built here (none in a fresh test world: "/indc air build <id>" first)
        var sv = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        String real = "", where = "";
        boolean[] did = new boolean[2];
        if (sv != null) for (Ap a : Airports.all()) if (!did[a.intl() ? 0 : 1] && CargoStands.built(sv, a)) {
            did[a.intl() ? 0 : 1] = true;
            where += a.id + " ";
            var lv = sv.overworld();
            for (CargoStands.Stand q : CargoStands.of(a)) {
                for (double[] p : new PlaneWay(q.points()).ground()) lv.getChunkAt(BlockPos.containing(p[0], q.at().getY(), p[1]));
                lv.getChunkAt(q.at());
                int h = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q.at().getX(), q.at().getZ());
                if (h != q.at().getY()) real += "stand " + q.at() + " ground " + h + "; ";
                if (!PlaneShow.clear(lv, q)) real += "way to " + q.at() + " blocked; ";
            }
        }
        r.check("planes: runway and stands are free at the airports built here (" + (where.isEmpty() ? "none, not tested" : where.trim()) + ")", real.isEmpty(), real);

        String wrong = "";
        for (Ap a : Airports.all()) if (a.intl() && wrong.isEmpty()) {
            CargoStands.Stand s = CargoStands.of(a).get(2);
            wrong = CargoStands.touches(a, List.of(new CargoStands.Stand(s.at(), s.corner(), s.far(), true)), prop, jet);
        }
        r.check("planes: the check does see a jet between the two parked airliners", wrong.contains("jet"), wrong);

        // ---- every step has its picture
        String A = "air:ferrum_intl", B = "air:auric_intl", C = "air:other";
        for (Place p : Places.of(Place.Type.AIRPORT)) { if (A.equals("air:ferrum_intl") && Airports.byId(p.id().substring(4)) != null) A = p.id(); else if (!p.id().equals(A) && Airports.byId(p.id().substring(4)) != null) { B = B.equals("air:auric_intl") ? p.id() : B; if (!p.id().equals(B)) C = p.id(); } }
        CargoData d = new CargoData();
        CargoEngine g = new CargoEngine(d, null, new Random(3));
        Map<Integer, PlaneShow.Want> firm = new HashMap<>();
        CargoData.Vehicle v = plane(d, 1, VehicleType.JET, C);
        r.check("planes: an idle one stands at its airport", see(g, 0, firm).equals("wait@" + C), see(g, 0, firm));
        CargoData.Job j = job(d, 5, 1, Step.POSITION, 0, 9000, A, B);
        String s = see(g, 10, firm) + "|" + see(g, 4500, firm) + "|" + see(g, 8990, firm);
        r.check("planes: the empty leg is seen leaving and arriving", s.equals("leave@" + C + "||arrive@" + A), s);
        v.place = A; j.step = Step.LOAD; j.stepEnd = 1200;
        s = see(g, 100, firm);
        j.step = Step.TRAVEL; j.stepEnd = 9000;
        s += "|" + see(g, 10, firm) + "|" + see(g, 4500, firm) + "|" + see(g, 8990, firm);
        v.place = B; j.step = Step.UNLOAD; j.stepEnd = 1200;
        s += "|" + see(g, 100, firm);
        j.step = Step.RETURN; j.stepEnd = 9000;
        s += "|" + see(g, 10, firm) + "|" + see(g, 8990, firm);
        r.check("planes: load, fly, unload and the way home are all seen", s.equals("load@" + A + "|leave@" + A + "||arrive@" + B + "|unload@" + B + "|leave@" + B + "|arrive@" + A), s);
        j.turned = true; v.place = C;
        s = see(g, 8990, firm);
        r.check("planes: one that turned back comes in where it stood", s.equals("arrive@" + C), s);
        j.stepEnd = 300;
        s = see(g, 10, firm);
        r.check("planes: a short step never shows two planes or a half flight", s.equals("wait@" + C), s);

        // ---- the air cargo firm
        d.jobs.clear(); d.vehicles.clear(); firm.clear();
        j = job(d, 7, 0, Step.LOAD, 0, 1200, A, B);
        j.kind = JobKind.CARRIED; j.carrier = PlaneShow.FIRM;
        s = see(g, 10, firm);
        long stop = firm.get(-7).end();
        see(g, stop, firm); see(g, stop + 20, firm);
        r.check("planes: the firm's plane opens its door only after it has stopped", stop > 0 && firm.get(-7).doing().equals("load") && firm.get(-7).start() == stop, firm.get(-7));
        j.step = Step.TRAVEL; j.stepEnd = 9000;
        s += "|" + see(g, 20, firm) + "|" + see(g, 8990, firm);
        j.step = Step.UNLOAD; j.stepStart = 9000; j.stepEnd = 10200;
        s += "|" + see(g, 9100, firm);
        d.jobs.clear();
        s += "|" + see(g, 10200, firm) + "|" + see(g, 10300, firm) + "|" + see(g, 20000, firm);
        r.check("planes: the firm's plane comes, flies, unloads and leaves again", s.equals("arrive@" + A + "|leave@" + A + "|arrive@" + B + "|unload@" + B + "|leave@" + B + "|leave@" + B + "|"), s);

        // ---- stands: one plane each, work before idle, a jet never between the parked airliners, the runway for one at a time
        List<CargoStands.Stand> three = List.of(new CargoStands.Stand(new BlockPos(29, 0, 40), new BlockPos(29, 0, 0), new BlockPos(319, 0, 0), true),
                new CargoStands.Stand(new BlockPos(291, 0, 40), new BlockPos(291, 0, 0), new BlockPos(0, 0, 0), true), new CargoStands.Stand(new BlockPos(155, 0, 32), new BlockPos(155, 0, 0), new BlockPos(319, 0, 0), false));
        d.jobs.clear();
        for (int i = 1; i <= 5; i++) plane(d, i, i == 5 ? VehicleType.TURBOPROP : VehicleType.JET, A);
        Map<String, int[]> hold = new HashMap<>();
        Map<Integer, Integer> m1 = PlaneShow.stands(PlaneShow.wants(g, 0, firm), hold, p -> three);
        job(d, 9, 4, Step.LOAD, 0, 1200, A, B);
        Map<Integer, Integer> m2 = PlaneShow.stands(PlaneShow.wants(g, 1, firm), hold, p -> three), m3 = PlaneShow.stands(PlaneShow.wants(g, 2, firm), hold, p -> three);
        r.check("planes: one to a stand, the one at work gets a stand and keeps it", m1.size() == 3 && new HashSet<>(m1.values()).size() == 3 && m1.get(5) == 2
                && m2.containsKey(4) && m2.size() == 3 && new HashSet<>(m2.values()).size() == 3 && m2.get(5) == 2 && m2.equals(m3), m1 + " " + m2 + " " + m3);
        d.jobs.clear();
        job(d, 9, 1, Step.TRAVEL, 0, 9000, A, B); job(d, 10, 2, Step.TRAVEL, 5, 9005, A, B);
        List<PlaneShow.Want> w = PlaneShow.wants(g, 20, firm);
        Map<String, Boolean> go = new HashMap<>();
        Set<Integer> h1 = PlaneShow.hidden(w, PlaneShow.stands(w, new HashMap<>(), p -> three), go, x -> true), h2 = PlaneShow.hidden(w, PlaneShow.stands(w, new HashMap<>(), p -> three), go, x -> true);
        r.check("planes: one on the runway at a time, and a blocked runway stops no trip", h1.equals(Set.of(2)) && h2.equals(h1)
                && PlaneShow.hidden(w, PlaneShow.stands(w, new HashMap<>(), p -> three), new HashMap<>(), x -> false).size() == 2, h1 + " " + h2);
    }
}
