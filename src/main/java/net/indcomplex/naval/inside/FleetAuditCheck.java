/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.DeckPhysics;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.InsideHook;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipGeo;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

final class FleetAuditCheck {
    private FleetAuditCheck() {}

    private static final UUID OWNER = UUID.nameUUIDFromBytes("fleet-audit-e2e-owner".getBytes());
    private static final int FAST_SET_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private record VesselDef(String id, boolean isSub, boolean isCivilian, Function<ServerLevel, ShipBase> factory) {}

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        r.limit(6000);
        BlockPos spawn = lv.getSharedSpawnPos();
        BlockPos airOrigin = new BlockPos((spawn.getX() & ~15) + 5408, lv.getMaxBuildHeight() - 60, (spawn.getZ() & ~15) + 608);
        int basinCenterX = (spawn.getX() & ~15) + 5808;
        int basinCenterZ = (spawn.getZ() & ~15) + 608;

        List<ChunkPos> forced = new ArrayList<>();
        // Force chunks for air audit area
        for (int cx = -5; cx <= 5; cx++) for (int cz = -5; cz <= 5; cz++) {
            ChunkPos cp = new ChunkPos((airOrigin.getX() >> 4) + cx, (airOrigin.getZ() >> 4) + cz);
            forced.add(cp);
            lv.setChunkForced(cp.x, cp.z, true);
        }
        // Force chunks for Phase C 56x42x130 water basin
        int bMinCx = (basinCenterX - 36) >> 4, bMaxCx = (basinCenterX + 36) >> 4;
        int bMinCz = (basinCenterZ - 76) >> 4, bMaxCz = (basinCenterZ + 76) >> 4;
        for (int cx = bMinCx; cx <= bMaxCx; cx++) for (int cz = bMinCz; cz <= bMaxCz; cz++) {
            ChunkPos cp = new ChunkPos(cx, cz);
            if (!forced.contains(cp)) {
                forced.add(cp);
                lv.setChunkForced(cp.x, cp.z, true);
            }
        }

        List<VesselDef> vessels = buildVesselList();
        long surfaceCnt = vessels.stream().filter(v -> !v.isSub && !v.isCivilian).count();
        long subCnt = vessels.stream().filter(v -> v.isSub).count();
        long civCnt = vessels.stream().filter(v -> v.isCivilian).count();
        r.check("vessel roster covers all 24 walkable ships (15 surface + 6 subs + 3 civilian)",
                vessels.size() == 24 && surfaceCnt == 15 && subCnt == 6 && civCnt == 3,
                "total=" + vessels.size() + " surface=" + surfaceCnt + " sub=" + subCnt + " civ=" + civCnt);

        List<WarClass> subs = new ArrayList<>();
        for (WarClass c : WarClass.values()) if (c.fleet != null && c.isSub()) subs.add(c);

        // Wait 60 ticks for forced chunks to load cleanly, then run Phases A+B one vessel per tick, then Phase C
        r.after(60, () -> {
            Mob walker = EntityType.BLAZE.create(lv);
            if (walker == null) {
                r.check("created 0.6x1.8 walker entity", false);
                unforce(lv, forced);
                r.done();
                return;
            }
            walker.setNoAi(true);
            walker.setSilent(true);
            walker.setInvulnerable(true);
            walker.moveTo(airOrigin.getX() + 0.5, airOrigin.getY(), airOrigin.getZ() + 0.5);
            lv.addFreshEntity(walker);
            r.check("walker entity matches 0.6m x 1.8m player hitbox",
                    Math.abs(walker.getBbWidth() - 0.6f) < 1e-3f && Math.abs(walker.getBbHeight() - 1.8f) < 1e-3f,
                    walker.getBbWidth() + "x" + walker.getBbHeight());

            stepVessel(r, lv, airOrigin, basinCenterX, basinCenterZ, forced, vessels, subs, walker, 0);
        });
    }

    private static List<VesselDef> buildVesselList() {
        List<VesselDef> list = new ArrayList<>();
        for (WarClass c : WarClass.values()) {
            if (c.fleet == null) continue;
            list.add(new VesselDef(c.id, c.isSub(), false, lv -> WarShip.forPlayer(lv, c, OWNER, "")));
        }
        list.add(new VesselDef("ship_box", false, true, lv -> Naval.NPC_SHIP.get().create(lv)));
        list.add(new VesselDef("ship_freighter", false, true, lv -> Naval.CARGO_FREIGHTER.get().create(lv)));
        list.add(new VesselDef("ship_patrol", false, true, lv -> Naval.PATROL_BOAT.get().create(lv)));
        return list;
    }

    private static void stepVessel(Checks.Report r, ServerLevel lv, BlockPos airOrigin, int basinCenterX, int basinCenterZ,
                                   List<ChunkPos> forced, List<VesselDef> vessels, List<WarClass> subs, Mob walker, int idx) {
        if (idx >= vessels.size()) {
            walker.discard();
            runPhaseC(r, lv, basinCenterX, basinCenterZ, forced, subs);
            return;
        }
        VesselDef def = vessels.get(idx);
        try {
            ShipBase ship = def.factory.apply(lv);
            if (ship == null) {
                r.check(def.id + ": ship entity instantiated", false);
            } else {
                ship.moveTo(airOrigin.getX() + 0.5, airOrigin.getY(), airOrigin.getZ() + 0.5, 0f, 0f);
                auditPhaseA(r, def.id, ship);
                auditPhaseB(r, def.id, ship, walker);
            }
        } catch (Throwable t) {
            IndComplex.LOG.error("fleet_audit_e2e vessel {} threw", def.id, t);
            r.check(def.id + ": Phase A+B completed without error", false, t);
        }
        r.after(1, () -> stepVessel(r, lv, airOrigin, basinCenterX, basinCenterZ, forced, vessels, subs, walker, idx + 1));
    }

    // ================================================================ Phase A: Geometry & Bulkhead Audit
    private static void auditPhaseA(Checks.Report r, String id, ShipBase s) {
        Inside in = s.inside();
        if (in == null || in.plan() == null || in.solids() == null) {
            r.check(id + " [Phase A]: InsidePlan & InsideSolids present", false);
            return;
        }
        openAllRollers(s);
        InsidePlan plan = in.plan();
        ShipGeo geo = s.geo();
        if (geo == null) {
            r.check(id + " [Phase A]: ShipGeo present", false);
            return;
        }
        float[][] all = geo.solidsFor(0, 0, 0);

        List<String> headroomBad = new ArrayList<>();
        for (InsidePlan.Room rm : plan.rooms) {
            float h = rm.box[4] - rm.box[1];
            if (h < 2.05f - 1e-4f) headroomBad.add(rm.id + "=" + f2(h));
        }
        r.check(id + " [Phase A]: room headroom >= 2.05m", headroomBad.isEmpty(), head(headroomBad));

        List<String> doorDimBad = new ArrayList<>();
        List<String> extBad = new ArrayList<>();
        for (InsidePlan.Door d : plan.doors) {
            if (d.type().equals("hatch") || d.id().isEmpty()) continue;
            float[] h = d.hole();
            float clearW = d.alongX() ? (h[5] - h[2]) : (h[3] - h[0]);
            float clearH = h[4] - h[1];
            if (clearW < 0.72f - 1e-4f || d.w() < 0.72f - 1e-4f) doorDimBad.add(d.id() + " w=" + f2(Math.min(clearW, d.w())));
            if (clearH < 1.85f - 1e-4f) doorDimBad.add(d.id() + " h=" + f2(clearH));

            float sillA = h[1] - nearestFloor(plan, plan.rooms.get(d.a()), h[1]);
            if (sillA > 0.48f + 1e-4f || sillA < -0.05f) doorDimBad.add(d.id() + " sillA=" + f2(sillA));
            if (d.b() >= 0) {
                float sillB = h[1] - nearestFloor(plan, plan.rooms.get(d.b()), h[1]);
                if (sillB > 0.48f + 1e-4f || sillB < -0.05f) doorDimBad.add(d.id() + " sillB=" + f2(sillB));
            } else {
                // Exterior door: verify clean shell cutout (no invisible wall) and clear walkable landing outside
                double cx = (h[0] + h[3]) * 0.5, cz = (h[2] + h[5]) * 0.5;
                double nx = d.alongX() ? d.side() : 0, nz = d.alongX() ? 0 : d.side();
                double halfThick = d.alongX() ? (h[3] - h[0]) * 0.5 : (h[5] - h[2]) * 0.5;
                float[][] near = geo.near(all, cz);

                boolean cutClean = true;
                for (double t = -halfThick - 0.15; t <= halfThick + 0.35; t += 0.10) {
                    double px = cx + nx * t, pz = cz + nz * t;
                    boolean okSlice = false;
                    for (double dy : new double[]{0.02, 0.16, -0.15}) {
                        if (InsideSolids.free(near, px, h[1] + dy, pz, 0.29, 1.80)) { okSlice = true; break; }
                    }
                    if (!okSlice) { cutClean = false; break; }
                }
                if (!cutClean) extBad.add(d.id() + " blocked_cutout");

                boolean landingOk = false;
                double minDist = Math.max(0.55, halfThick + 0.32);
                for (double dist = minDist; dist <= halfThick + 1.05 && !landingOk; dist += 0.10) {
                    for (double lat : new double[]{0.0, 0.15, -0.15, 0.25, -0.25}) {
                        double px = cx + nx * dist + nz * lat, pz = cz + nz * dist + nx * lat;
                        for (double dy : new double[]{0.02, 0.20, -0.18, -0.35}) {
                            double py = h[1] + dy;
                            if (InsideSolids.free(near, px, py, pz, 0.30, 1.80)
                                    && !InsideSolids.free(near, px, py - 0.90, pz, 0.20, 0.90)) {
                                landingOk = true;
                                break;
                            }
                        }
                        if (landingOk) break;
                    }
                }
                if (!landingOk) extBad.add(d.id() + " no_landing");
            }
        }
        r.check(id + " [Phase A]: doors width >= 0.72m, height >= 1.85m, sill <= 0.48m", doorDimBad.isEmpty(), head(doorDimBad));
        r.check(id + " [Phase A]: exterior doors cut cleanly with walkable outside landing", extBad.isEmpty(), head(extBad));

        int maxNear = 0;
        for (float z = -geo.halfLen; z <= geo.halfLen; z += 1.0f) {
            maxNear = Math.max(maxNear, geo.near(all, z).length);
        }
        r.check(id + " [Phase A]: near boxes < 700", maxNear < 700, "maxNear=" + maxNear + " total=" + all.length);
    }

    private static float nearestFloor(InsidePlan plan, InsidePlan.Room rm, float doorY) {
        float best = rm.box[1];
        for (float[] p : rm.platforms) {
            if (p[4] <= doorY + 0.05f && p[4] > best) best = p[4];
        }
        for (InsidePlan.Ladder l : plan.ladders) {
            if ((l.a() == rm.index || l.b() == rm.index) && l.y1() <= doorY + 0.05f && l.y1() > best) best = l.y1();
        }
        return best;
    }

    // ================================================================ Phase B: Real 0.6x1.8 Walk & Full-Ship BFS
    private static final class Trial {
        final ShipBase s;
        final Mob b;
        double vy;

        Trial(ShipBase s, Mob b) { this.s = s; this.b = b; }
        Vec3 at() { return DeckPhysics.local(s, b.position()); }

        void put(double x, double y, double z) {
            s.deck.forget(b.getId());
            s.inside().forget(b);
            Vec3 w = DeckPhysics.world(s, x, y, z);
            b.setPos(w.x, w.y, w.z);
            vy = 0;
            settle();
            settle();
        }

        private void settle() {
            Vec3 l = at();
            vy = b.onGround() ? -0.08 : Math.max(-1, vy - 0.08);
            Vec3 w = DeckPhysics.world(s, l.x, l.y + vy, l.z);
            b.setPos(w.x, w.y, w.z);
            b.setDeltaMovement(0, vy, 0);
            b.setOnGround(false);
            s.tickCount++;
            DeckPhysics.tick(s);
        }

        void step(double dx, double dz) {
            Vec3 l = at();
            vy = b.onGround() ? -0.08 : Math.max(-1, vy - 0.08);
            Vec3 w = DeckPhysics.world(s, l.x + dx, l.y + vy, l.z + dz);
            b.setPos(w.x, w.y, w.z);
            b.setDeltaMovement(0, vy, 0);
            b.setOnGround(false);
            s.tickCount++;
            DeckPhysics.tick(s);
        }

        boolean walk(double tx, double tz, int ticks) {
            for (int i = 0; i < ticks; i++) {
                Vec3 l = at();
                double dx = tx - l.x, dz = tz - l.z, d = Math.hypot(dx, dz);
                if (d < 0.1) return true;
                double k = Math.min(1.0, 0.2 / d);
                step(dx * k, dz * k);
            }
            Vec3 l = at();
            return Math.hypot(tx - l.x, tz - l.z) < 0.22;
        }
    }

    private static void auditPhaseB(Checks.Report r, String id, ShipBase s, Mob walker) {
        Inside in = s.inside();
        if (in == null || in.solids() == null) return;
        InsideSolids sol = in.solids();
        InsidePlan plan = sol.plan;
        openAllRollers(s);

        Trial t = new Trial(s, walker);
        List<String> doorBad = new ArrayList<>(), shutBad = new ArrayList<>(), ladderBad = new ArrayList<>();
        int walks = 0;

        for (InsidePlan.Door d : plan.doors) {
            if (d.type().equals("hatch") || d.id().isEmpty()) continue;
            float[] h = d.hole();
            double cx = (h[0] + h[3]) * 0.5, cz = (h[2] + h[5]) * 0.5;
            double nx = d.alongX() ? d.side() : 0, nz = d.alongX() ? 0 : d.side();
            double halfThick = d.alongX() ? (h[3] - h[0]) * 0.5 : (h[5] - h[2]) * 0.5;
            double floor = h[1] + 0.04;

            for (int dir = 1; dir >= -1; dir -= 2) {
                int fromRoom = dir > 0 ? d.a() : d.b();
                int toRoom = dir > 0 ? d.b() : d.a();
                // Strict standing points clear of door leaf (NO narrow-wing cheat stepping back into doorway!)
                double[] from = findStand(s, sol, cx, floor, cz, -nx * dir, -nz * dir, halfThick, fromRoom);
                double[] to = findStand(s, sol, cx, floor, cz, nx * dir, nz * dir, halfThick, toRoom);
                if (from == null || to == null) {
                    doorBad.add(d.id() + (dir > 0 ? ">" : "<") + " no_stand(" + (from == null ? "from" : "to") + ")");
                    continue;
                }
                long allOpen = -1L >>> (64 - InsidePlan.CREW);
                if (d.closes()) {
                    s.inDoors(allOpen & ~(1L << d.bit()));
                    t.put(from[0], from[1], from[2]);
                    t.walk(to[0], to[2], 25);
                    Vec3 l = t.at();
                    if (((l.x - cx) * nx + (l.z - cz) * nz) * dir > 0.05) shutBad.add(d.id() + (dir > 0 ? ">" : "<"));
                }
                s.inDoors(allOpen);
                t.put(from[0], from[1], from[2]);
                walks++;
                double y0 = t.at().y;
                if (!t.walk(cx, cz, 40) || !t.walk(to[0], to[2], 40)) {
                    Vec3 l = t.at();
                    doorBad.add(d.id() + (dir > 0 ? ">" : "<") + String.format(Locale.ROOT, "@(%.2f,%.2f,%.2f)->(%.2f,%.2f)", l.x, l.y, l.z, to[0], to[2]));
                } else if (Math.abs(t.at().y - y0) > 1.35) {
                    doorBad.add(d.id() + " dy=" + f2(t.at().y - y0));
                }
            }
        }
        r.check(id + " [Phase B]: 0.6x1.8 walks every door both ways (no narrow-wing cheat)", doorBad.isEmpty() && walks > 0, walks + " walks, failed=" + doorBad.size() + " " + head(doorBad));
        r.check(id + " [Phase B]: closed doors block 0.6x1.8 walker", shutBad.isEmpty(), head(shutBad));

        // Open all doors & hatches for ladder + BFS audit
        s.inDoors(-1L >>> (64 - InsidePlan.CREW));
        for (InsidePlan.Ladder l : plan.ladders) {
            if (l.hatch()) {
                double zMid = (l.well()[1] + l.well()[3]) * 0.5;
                t.put(l.x(), l.y0() + 0.02, zMid);
                double topY = climbHatch(t, sol, true, l);
                if (Math.abs(topY - l.y1()) > 0.35) ladderBad.add(l.id() + " up=" + f2(topY) + "/" + f2(l.y1()));
                t.put(l.x(), l.y1() - 0.02, zMid);
                double botY = climbHatch(t, sol, false, l);
                if (botY > l.y0() + 0.35) ladderBad.add(l.id() + " down=" + f2(botY) + "/" + f2(l.y0()));
            } else {
                int k = l.z1() > l.z0() ? 1 : -1;
                t.put(l.x(), l.y0() + 0.02, l.z0() - k * 0.45);
                boolean upOk = t.walk(l.x(), l.z1() + k * 0.45, 65) && Math.abs(t.at().y - l.y1()) < 0.25;
                if (!upOk) ladderBad.add(l.id() + " up@" + f2(t.at().y) + "/" + f2(l.y1()));

                t.put(l.x(), l.y1() + 0.02, l.z1() + k * 0.45);
                double maxDrop = 0, prevY = t.at().y;
                boolean reached = false;
                for (int i = 0; i < 45 && !reached; i++) {
                    reached = t.walk(l.x(), l.z0() - k * 0.45, 1);
                    maxDrop = Math.max(maxDrop, prevY - t.at().y);
                    prevY = t.at().y;
                }
                for (int i = 0; i < 12 && !t.b.onGround(); i++) {
                    t.step(0, 0);
                    maxDrop = Math.max(maxDrop, prevY - t.at().y);
                    prevY = t.at().y;
                }
                boolean downOk = reached && Math.abs(t.at().y - l.y0()) < 0.15 && maxDrop <= 0.75;
                if (!downOk) ladderBad.add(l.id() + " down@" + f2(t.at().y) + "/" + f2(l.y0()) + " drop=" + f2(maxDrop));
            }
        }
        r.check(id + " [Phase B]: every ladder & hatch climbs up and down", ladderBad.isEmpty(), plan.ladders.size() + " ladders " + head(ladderBad));

        // 3D 0.6x1.8 Full-Ship BFS from bridge
        auditBfs(r, id, s, sol);
    }

    private static double climbHatch(Trial t, InsideSolids sol, boolean up, InsidePlan.Ladder l) {
        double zMid = (l.well()[1] + l.well()[3]) * 0.5;
        for (int i = 0; i < 100; i++) {
            Vec3 w = t.at();
            double[] p = {w.x, w.y, up ? w.z : zMid};
            if (!t.s.inside().climb(sol, p, up, !up)) break;
            t.s.tickCount++;
            Vec3 q = DeckPhysics.world(t.s, p[0], p[1], p[2]);
            t.b.setPos(q.x, q.y, q.z);
            t.s.inside().put(t.b, p, true);
        }
        t.step(0, 0);
        t.step(0, 0);
        return t.at().y;
    }

    /** Strict standing position strictly outside the door leaf (dist >= max(0.55, halfThick + 0.32)). */
    private static double[] findStand(ShipBase s, InsideSolids sol, double cx, double y, double cz,
                                      double dx, double dz, double halfThick, int wantRoom) {
        ShipGeo geo = s.geo();
        float[][] near = geo.near(geo.solidsFor(0, 0, 0), cz);
        double minDist = Math.max(0.55, halfThick + 0.32);
        double maxDist = halfThick + 1.05;
        for (int pass = 0; pass < 2; pass++) {
            for (double dy : new double[]{0.0, 0.22, -0.22}) {
                for (double dist = minDist; dist <= maxDist; dist += 0.10) {
                    for (double lat = 0.0; lat <= 0.40; lat += 0.10) {
                        for (int sign = -1; sign <= 1; sign += 2) {
                            if (lat == 0.0 && sign == 1) continue;
                            double px = cx + dx * dist + dz * lat * sign;
                            double pz = cz + dz * dist + dx * lat * sign;
                            double py = y + dy;
                            if (pass == 0 && wantRoom >= 0 && sol.plan.roomAt(px, py + 0.1, pz) != wantRoom) continue;
                            if (InsideSolids.free(near, px, py, pz, 0.30, 1.80)
                                    && !InsideSolids.free(near, px, py - 1.15, pz, 0.20, 1.15)) {
                                return new double[]{px, py, pz};
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private static void auditBfs(Checks.Report r, String id, ShipBase s, InsideSolids sol) {
        InsidePlan plan = sol.plan;
        ShipGeo geo = s.geo();
        float[][] all = geo.solidsFor(0, 0, 0);

        int bridgeIdx = plan.room("bridge");
        if (bridgeIdx < 0) bridgeIdx = 0;
        InsidePlan.Room startRoom = plan.rooms.get(bridgeIdx);
        double sx = (startRoom.box[0] + startRoom.box[3]) * 0.5, sz = (startRoom.box[2] + startRoom.box[5]) * 0.5;
        for (InsidePlan.Fit f : startRoom.fits) {
            if (f.name().equals("helm")) { sx = (f.box()[0] + f.box()[3]) * 0.5; sz = f.box()[2] - 0.5; break; }
        }
        double[] clearStart = sol.clearest(startRoom, sx, startRoom.box[1] + 0.02, sz);
        double[] p0 = fall(sol, geo, all, clearStart);

        Map<Long, Integer> idMap = new HashMap<>();
        List<double[]> nodes = new ArrayList<>();
        List<List<Integer>> rev = new ArrayList<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        addNode(idMap, nodes, rev, queue, p0);

        double[] stepX = {0.25, -0.25, 0, 0};
        double[] stepZ = {0, 0, 0.25, -0.25};

        while (!queue.isEmpty() && nodes.size() < 95000) {
            int cur = queue.poll();
            double[] p = nodes.get(cur);
            if (!nearAnyRoom(sol, p)) continue;
            List<double[]> next = new ArrayList<>(6);
            for (int k = 0; k < 4; k++) {
                double[] t = {p[0] + stepX[k], p[1] - 0.05, p[2] + stepZ[k]};
                float[][] near = geo.near(all, t[2]);
                sol.move(near, near.length, t, p, true, 0.30, 1.80, -0.05);
                next.add(fall(sol, geo, all, t));
            }
            for (InsidePlan.Ladder l : plan.ladders) {
                if (!l.hatch() || l.well().length != 4) continue;
                float[] w = l.well();
                double zMid = (w[1] + w[3]) * 0.5;
                // Climb UP from lower deck through open hatch
                if (p[0] > w[0] - 0.15 && p[0] < w[2] + 0.15 && p[2] > w[1] - 0.15 && p[2] < w[3] + 0.15 && p[1] < l.y0() + 0.25) {
                    next.add(fall(sol, geo, all, new double[]{l.x(), l.y1() + 0.02, l.dir() < 0 ? w[1] - 0.35 : w[3] + 0.35}));
                }
                // Climb DOWN from upper deck into open hatch shaft
                if (Math.hypot(p[0] - l.x(), p[2] - zMid) < 0.85 && Math.abs(p[1] - l.y1()) < 0.30) {
                    next.add(fall(sol, geo, all, new double[]{l.x(), l.y0() + 0.02, zMid}));
                }
            }
            for (double[] nxt : next) {
                int toIdx = addNode(idMap, nodes, rev, queue, nxt);
                rev.get(toIdx).add(cur);
            }
        }

        boolean[] canReturn = new boolean[nodes.size()];
        ArrayDeque<Integer> backQ = new ArrayDeque<>();
        canReturn[0] = true;
        backQ.add(0);
        while (!backQ.isEmpty()) {
            for (int prev : rev.get(backQ.poll())) {
                if (!canReturn[prev]) { canReturn[prev] = true; backQ.add(prev); }
            }
        }

        boolean[] seenRoom = new boolean[plan.rooms.size()];
        List<String> stuck = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            double[] p = nodes.get(i);
            int rm = plan.roomAt(p[0], p[1] + 0.05, p[2]);
            if (rm >= 0) {
                seenRoom[rm] = true;
                if (!canReturn[i]) stuck.add(String.format(Locale.ROOT, "%s@(%.2f,%.2f,%.2f)", plan.rooms.get(rm).id, p[0], p[1], p[2]));
            }
        }
        List<String> missedRooms = new ArrayList<>();
        for (InsidePlan.Room rm : plan.rooms) if (!seenRoom[rm.index]) missedRooms.add(rm.id);

        List<String> missedStations = new ArrayList<>();
        for (InsidePlan.Station st : plan.stations) {
            if (st.room() < 0) continue;
            boolean ok = false;
            for (double[] p : nodes) {
                if (Math.abs(p[0] - st.x()) > 2.8 || Math.abs(p[2] - st.z()) > 2.8 || Math.abs(p[1] - st.y()) > 3.0) continue;
                if (plan.roomAt(p[0], p[1] + 0.05, p[2]) != st.room()) continue;
                double[] eye = {p[0], p[1] + 1.62, p[2]}, tgt = {st.x(), st.y(), st.z()};
                double dist = Math.sqrt((eye[0] - tgt[0]) * (eye[0] - tgt[0]) + (eye[1] - tgt[1]) * (eye[1] - tgt[1]) + (eye[2] - tgt[2]) * (eye[2] - tgt[2]));
                if (dist < 3.5 && InsideSolids.ray(geo.near(all, eye[2]), eye, tgt) * dist > dist - 0.45) { ok = true; break; }
            }
            if (!ok) missedStations.add(st.use() + "@" + plan.rooms.get(st.room()).id);
        }

        r.check(id + " [Phase B BFS]: 100% of rooms reachable", missedRooms.isEmpty(), plan.rooms.size() + " rooms, missed=" + head(missedRooms));
        r.check(id + " [Phase B BFS]: 100% of stations reachable", missedStations.isEmpty(), plan.stations.size() + " stations, missed=" + head(missedStations));
        r.check(id + " [Phase B BFS]: 0 one-way stuck traps", stuck.isEmpty(), stuck.size() + " " + head(stuck));
    }

    private static boolean nearAnyRoom(InsideSolids sol, double[] p) {
        for (double dx = -0.8; dx < 1.0; dx += 0.8) {
            for (double dz = -0.8; dz < 1.0; dz += 0.8) {
                if (sol.plan.roomAt(p[0] + dx, p[1] + 0.3, p[2] + dz) >= 0) return true;
            }
        }
        return false;
    }

    private static double[] fall(InsideSolids sol, ShipGeo geo, float[][] all, double[] p) {
        float[][] near = geo.near(all, p[2]);
        for (int i = 0; i < 60; i++) {
            double[] t = {p[0], p[1] - 0.3, p[2]};
            int res = sol.move(near, near.length, t, p, false, 0.30, 1.80, -0.3);
            p = t;
            if ((res & InsideSolids.STAND) != 0) break;
        }
        return p;
    }

    private static int addNode(Map<Long, Integer> idMap, List<double[]> nodes, List<List<Integer>> rev, ArrayDeque<Integer> q, double[] p) {
        long key = (Math.round(p[0] * 8) + 4096) << 40 | (Math.round(p[1] * 8) + 4096) << 20 | (Math.round(p[2] * 8) + 4096);
        Integer existing = idMap.get(key);
        if (existing != null) return existing;
        int idx = nodes.size();
        idMap.put(key, idx);
        nodes.add(p);
        rev.add(new ArrayList<>());
        q.add(idx);
        return idx;
    }

    private static void openAllRollers(ShipBase s) {
        if (s instanceof FleetShip fs) {
            for (int i = 0; i < fs.fleet().doors.size(); i++) InsideHook.setDoor(fs, i, 9);
        }
    }

    private static final class BasinBackup {
        final int x0, y0, z0, sx, sy, sz;
        final BlockState[] saved;

        BasinBackup(int x0, int y0, int z0, int sx, int sy, int sz) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0;
            this.sx = sx; this.sy = sy; this.sz = sz;
            this.saved = new BlockState[sx * sy * sz];
        }

        void build(ServerLevel lv) {
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            BlockState stone = Blocks.STONE.defaultBlockState();
            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState kelpPlant = Blocks.KELP_PLANT.defaultBlockState();
            BlockState kelpTop = Blocks.KELP.defaultBlockState();

            int idx = 0;
            for (int dy = 0; dy < sy; dy++) {
                int y = y0 + dy;
                for (int dx = 0; dx < sx; dx++) {
                    int x = x0 + dx;
                    boolean wallX = dx == 0 || dx == sx - 1;
                    for (int dz = 0; dz < sz; dz++) {
                        int z = z0 + dz;
                        boolean wallZ = dz == 0 || dz == sz - 1;
                        mp.set(x, y, z);
                        saved[idx++] = lv.getBlockState(mp);

                        BlockState want;
                        if (y == 60) {
                            want = stone;
                        } else if (y >= 61 && y <= 100) {
                            want = (wallX || wallZ) ? stone : water;
                        } else {
                            // Y = 101..118: clear open air above water surface, retaining rim at Y = 101
                            want = (y == 101 && (wallX || wallZ)) ? stone : air;
                        }
                        if (saved[idx - 1] != want) lv.setBlock(mp, want, FAST_SET_FLAGS);
                    }
                }
            }

            // Plant underwater kelp columns inside the basin along the submarine hull footprint
            int cx = x0 + sx / 2, cz = z0 + sz / 2;
            for (int kx = cx - 4; kx <= cx + 4; kx += 2) {
                for (int kz = cz - 32; kz <= cz + 32; kz += 4) {
                    for (int ky = 61; ky <= 91; ky++) {
                        mp.set(kx, ky, kz);
                        lv.setBlock(mp, ky == 91 ? kelpTop : kelpPlant, FAST_SET_FLAGS);
                    }
                }
            }
        }

        void restore(ServerLevel lv) {
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            int idx = 0;
            for (int dy = 0; dy < sy; dy++) {
                int y = y0 + dy;
                for (int dx = 0; dx < sx; dx++) {
                    int x = x0 + dx;
                    for (int dz = 0; dz < sz; dz++) {
                        int z = z0 + dz;
                        BlockState old = saved[idx++];
                        if (old != null) {
                            mp.set(x, y, z);
                            if (lv.getBlockState(mp) != old) lv.setBlock(mp, old, FAST_SET_FLAGS);
                        }
                    }
                }
            }
            // Clear any stray dropped kelp/items in basin volume
            AABB box = new AABB(x0 - 2, y0 - 2, z0 - 2, x0 + sx + 2, y0 + sy + 4, z0 + sz + 2);
            for (ItemEntity item : lv.getEntitiesOfClass(ItemEntity.class, box)) item.discard();
        }
    }

    private static void runPhaseC(Checks.Report r, ServerLevel lv, int centerX, int centerZ,
                                  List<ChunkPos> forced, List<WarClass> subs) {
        // Interior 56m (X) x 40m water + floor + rim (42m basin, air cleared to Y=118) x 130m (Z)
        // Outer walls add +2 on X and Z => 58 x 59 (Y=60..118) x 132
        BasinBackup basin = new BasinBackup(centerX - 29, 60, centerZ - 66, 58, 59, 132);
        try {
            basin.build(lv);
            BlockPos probeWater = new BlockPos(centerX, 80, centerZ);
            BlockPos probeFloor = new BlockPos(centerX, 60, centerZ);
            r.check("[Phase C]: 56x42x130 water basin built with stone floor and kelp",
                    lv.getFluidState(probeWater).is(FluidTags.WATER) && lv.getBlockState(probeFloor).is(Blocks.STONE),
                    "water=" + lv.getBlockState(probeWater) + " floor=" + lv.getBlockState(probeFloor));
        } catch (Throwable t) {
            IndComplex.LOG.error("fleet_audit_e2e Phase C basin build failed", t);
            r.check("[Phase C]: water basin built without error", false, t);
            safeRestoreBasin(lv, basin, forced, r);
            return;
        }
        r.after(1, () -> stepSub(r, lv, centerX, centerZ, basin, forced, subs, 0));
    }

    private static void stepSub(Checks.Report r, ServerLevel lv, int centerX, int centerZ,
                                BasinBackup basin, List<ChunkPos> forced, List<WarClass> subs, int idx) {
        if (idx >= subs.size()) {
            safeRestoreBasin(lv, basin, forced, r);
            return;
        }
        WarClass c = subs.get(idx);
        FleetShip sub = null;
        Mob tester = null;
        try {
            sub = (FleetShip) WarShip.forPlayer(lv, c, OWNER, "");
            double surfY = 100.88;
            sub.moveTo(centerX + 0.5, surfY - c.draft, centerZ + 0.5, 0f, 0f);
            lv.addFreshEntity(sub);

            tester = EntityType.BLAZE.create(lv);
            if (tester == null) {
                r.check(c.id + " [Phase C]: created dryness test entity", false);
            } else {
                tester.setNoAi(true);
                tester.setSilent(true);
                tester.setInvulnerable(true);
                tester.moveTo(centerX + 0.5, surfY + 2.0, centerZ + 0.5);
                lv.addFreshEntity(tester);

                // 1) Surfaced stability + below-waterline dryness
                for (int i = 0; i < 30; i++) { sub.tickCount++; sub.tick(); }
                List<String> surfDryBad = checkSubDryness(sub, tester, "surfaced");
                r.check(c.id + " [Phase C]: surfaced interior dryness across all rooms & ladders",
                        sub.subDepth() < 0.5f && surfDryBad.isEmpty(),
                        "depth=" + f2(sub.subDepth()) + " bad=" + head(surfDryBad));

                sub.setTargetDepth(c.maxDiveDepth(), false);
                double lastY = sub.getY();
                float lastD = sub.subDepth();
                int stableTicks = 0;
                for (int i = 0; i < 360; i++) {
                    sub.tickCount++;
                    sub.tick();
                    if (sub.subDepth() >= 15.0f && Math.abs(sub.getY() - lastY) < 0.015 && Math.abs(sub.subDepth() - lastD) < 0.015) {
                        if (++stableTicks >= 10) break;
                    } else {
                        stableTicks = 0;
                    }
                    lastY = sub.getY();
                    lastD = sub.subDepth();
                }

                boolean deepOk = sub.subDepth() >= 15.0f && sub.submerged();
                boolean seabedOk = sub.getY() > 61.0 && sub.seabedClearance() >= 1.0f;
                if (c.maxDiveDepth() > 33) seabedOk &= sub.subDepth() < c.maxDiveDepth() - 1.0f;
                r.check(c.id + " [Phase C]: deep dive >= 15m with seabed protection holding",
                        deepOk && seabedOk,
                        String.format(Locale.ROOT, "depth=%.2f/%.0f y=%.2f clearance=%.2f", sub.subDepth(), (float) c.maxDiveDepth(), sub.getY(), sub.seabedClearance()));

                List<String> divDryBad = checkSubDryness(sub, tester, "submerged@" + f2(sub.subDepth()));
                r.check(c.id + " [Phase C]: deep-dived dryness across every room & ladder (real water tick)",
                        divDryBad.isEmpty(), head(divDryBad));

                // 3) Emergency Blow surfacing + dryness maintained during ascent
                InsidePlan plan = sub.inside.plan();
                InsidePlan.Room br = plan.rooms.get(Math.max(0, plan.room("bridge")));
                double[] brSpot = sub.inside.solids().clearest(br, (br.box[0] + br.box[3]) * 0.5, br.box[1] + 0.02, (br.box[2] + br.box[5]) * 0.5);
                sub.setTargetDepth(0f, true);
                boolean ascentDry = true;
                String ascentErr = "";
                alignForAirMark(sub, tester);
                for (int i = 0; i < 180; i++) {
                    Vec3 wp = DeckPhysics.world(sub, brSpot[0], brSpot[1], brSpot[2]);
                    tester.setPos(wp.x, wp.y, wp.z);
                    tester.setDeltaMovement(Vec3.ZERO);
                    sub.tickCount++;
                    sub.tick();
                    tester.tickCount++;
                    tester.baseTick();
                    if (ascentDry && !isDryNow(tester)) {
                        ascentDry = false;
                        ascentErr = "tick=" + i + " depth=" + f2(sub.subDepth()) + " " + dryDiag(tester);
                    }
                    if (sub.subDepth() < 0.3f && !sub.submerged() && i > 20) break;
                }
                r.check(c.id + " [Phase C]: Emergency Blow surfaces cleanly and stays dry",
                        sub.subDepth() < 0.5f && !sub.submerged() && ascentDry,
                        "depth=" + f2(sub.subDepth()) + (ascentErr.isEmpty() ? "" : " " + ascentErr));
            }
        } catch (Throwable t) {
            IndComplex.LOG.error("fleet_audit_e2e Phase C sub {} threw", c.id, t);
            r.check(c.id + " [Phase C]: completed without error", false, t);
        } finally {
            if (tester != null && !tester.isRemoved()) tester.discard();
            if (sub != null && !sub.isRemoved()) sub.discard();
        }
        r.after(1, () -> stepSub(r, lv, centerX, centerZ, basin, forced, subs, idx + 1));
    }

    private static List<String> checkSubDryness(FleetShip sub, Mob tester, String tag) {
        List<String> bad = new ArrayList<>();
        InsideSolids sol = sub.inside.solids();
        InsidePlan plan = sol.plan;

        // Check every room (floor + upper platform if any)
        for (InsidePlan.Room rm : plan.rooms) {
            double cx = (rm.box[0] + rm.box[3]) * 0.5, cz = (rm.box[2] + rm.box[5]) * 0.5;
            double[] spot = sol.clearest(rm, cx, rm.box[1] + 0.02, cz);
            verifyDrySpot(sub, tester, tag + ":" + rm.id, spot[0], spot[1], spot[2], bad);
            if (!rm.platforms.isEmpty()) {
                float[] plat = rm.platforms.get(0);
                double px = (plat[0] + plat[3]) * 0.5, pz = (plat[2] + plat[5]) * 0.5;
                double[] pSpot = sol.clearest(rm, px, plat[4] + 0.02, pz);
                verifyDrySpot(sub, tester, tag + ":" + rm.id + "_plat", pSpot[0], pSpot[1], pSpot[2], bad);
            }
        }
        // Check every ladder (steep midpoint + hatch shaft midpoint & upper trunk below closed lid)
        for (InsidePlan.Ladder l : plan.ladders) {
            if (l.hatch() && l.well().length == 4) {
                double zMid = (l.well()[1] + l.well()[3]) * 0.5;
                double yMid = (l.y0() + l.y1()) * 0.5;
                double yTop = Math.max(l.y0() + 0.05, l.y1() - 1.95);
                verifyDrySpot(sub, tester, tag + ":" + l.id() + "_mid", l.x(), yMid, zMid, bad);
                verifyDrySpot(sub, tester, tag + ":" + l.id() + "_top", l.x(), yTop, zMid, bad);
            } else {
                double yMid = (l.y0() + l.y1()) * 0.5;
                double zMid = (l.z0() + l.z1()) * 0.5;
                verifyDrySpot(sub, tester, tag + ":" + l.id() + "_mid", l.x(), yMid, zMid, bad);
            }
        }
        return bad;
    }

    private static void verifyDrySpot(FleetShip sub, Mob tester, String label, double lx, double ly, double lz, List<String> bad) {
        sub.deck.forget(tester.getId());
        sub.inside.forget(tester);
        // Expire any stale InsideAir cache entry from previous room and align sub.tickCount to trigger mark() on tick 0
        alignForAirMark(sub, tester);
        for (int tk = 0; tk < 10; tk++) {
            Vec3 wp = DeckPhysics.world(sub, lx, ly, lz);
            tester.setPos(wp.x, wp.y, wp.z);
            tester.setDeltaMovement(Vec3.ZERO);
            sub.tickCount++;
            sub.tick();
            tester.tickCount++;
            tester.baseTick();
            if (!isDryNow(tester)) {
                bad.add(label + "@tk" + tk + "(" + dryDiag(tester) + ")");
                return;
            }
        }
    }

    private static void alignForAirMark(FleetShip sub, Mob tester) {
        tester.tickCount += 12;
        int rem = sub.tickCount % 5;
        if (rem != 4) sub.tickCount += (4 - rem + 5) % 5;
    }

    private static boolean isDryNow(Mob e) {
        return InsideAir.in(e)
                && !e.isInWater()
                && !e.isUnderWater()
                && !e.isEyeInFluid(FluidTags.WATER)
                && e.getEyeInFluidType().isAir();
    }

    private static String dryDiag(Mob e) {
        return "air=" + InsideAir.in(e)
                + " wet=" + e.isInWater()
                + " under=" + e.isUnderWater()
                + " eyeWater=" + e.isEyeInFluid(FluidTags.WATER)
                + " eyeAir=" + e.getEyeInFluidType().isAir();
    }

    private static void safeRestoreBasin(ServerLevel lv, BasinBackup basin, List<ChunkPos> forced, Checks.Report r) {
        try {
            basin.restore(lv);
        } catch (Throwable t) {
            IndComplex.LOG.error("fleet_audit_e2e basin restore failed", t);
            r.check("[Phase C]: water basin cleaned up cleanly", false, t);
        } finally {
            unforce(lv, forced);
            r.done();
        }
    }

    private static void unforce(ServerLevel lv, List<ChunkPos> forced) {
        for (ChunkPos cp : forced) lv.setChunkForced(cp.x, cp.z, false);
    }

    private static String f2(double v) { return String.format(Locale.ROOT, "%.2f", v); }
    private static String head(List<String> l) { return String.join(" | ", l.subList(0, Math.min(8, l.size()))); }
}
