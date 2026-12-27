/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.indcomplex.naval.DeckPhysics;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.InsideHook;
import net.indcomplex.naval.ShipGeo;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** "indc check inside_walk", "inside_use", "inside_people": the ships hang in the air over forced chunks and are moved by hand, a body of a player's size (a blaze without a mind) walks. */
final class InsideCheck {
    private InsideCheck() {}
    private static final UUID OWNER = UUID.nameUUIDFromBytes("inside-check-owner".getBytes()), OTHER = UUID.nameUUIDFromBytes("inside-check-other".getBytes());
    private static final String[] MODE = {"standing still", "at full speed", "turning at full rate"};

    private static void at(Checks.Report r, int dx, Consumer<BlockPos> what) {
        ServerLevel lv = r.server.overworld();
        r.limit(3000);
        BlockPos s = lv.getSharedSpawnPos(), at = new BlockPos((s.getX() & ~15) + dx, lv.getMaxBuildHeight() - 60, (s.getZ() & ~15) + 608);
        List<ChunkPos> area = new ArrayList<>();
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) area.add(new ChunkPos((at.getX() >> 4) + x, (at.getZ() >> 4) + z));
        for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, true);
        r.after(120, () -> {
            try { what.accept(at); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("inside check", t); r.check("no error", false, t); }
            for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, false);
            r.done();
        });
    }
    private static FleetShip ship(ServerLevel lv, WarClass c, BlockPos at) {
        FleetShip s = (FleetShip) WarShip.forPlayer(lv, c, OWNER, "");
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        return s;
    }
    private static ServerPlayer player(ServerLevel lv, UUID id, String name) {
        GameProfile who = new GameProfile(id, name);
        ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
        s.connection = FakePlayerFactory.get(lv, who).connection;
        return s;
    }

    // ================================================================ walking
    /** A ship moved by hand with one body aboard. */
    private static final class Trial {
        final FleetShip s; final Mob b; final int mode; double vy;
        Trial(FleetShip s, Mob b, int mode) { this.s = s; this.b = b; this.mode = mode; }
        Vec3 at() { return DeckPhysics.local(s, b.position()); }
        void put(double x, double y, double z) { s.deck.forget(b.getId()); s.inside.forget(b); Vec3 w = DeckPhysics.world(s, x, y, z); b.setPos(w.x, w.y, w.z); vy = 0; settle(); settle(); }
        private void settle() {
            Vec3 l = at();
            vy = b.onGround() ? -0.08 : Math.max(-1, vy - 0.08);
            Vec3 w = DeckPhysics.world(s, l.x, l.y + vy, l.z);
            b.setPos(w.x, w.y, w.z); b.setDeltaMovement(0, vy, 0); b.setOnGround(false);
            s.tickCount++;
            DeckPhysics.tick(s);
        }
        /** One tick: the body walks by (x, z) in the ship frame and falls, then the ship moves on under it. */
        void step(double x, double z) {
            Vec3 l = at();
            vy = b.onGround() ? -0.08 : Math.max(-1, vy - 0.08);
            Vec3 w = DeckPhysics.world(s, l.x + x, l.y + vy, l.z + z);
            b.setPos(w.x, w.y, w.z); b.setDeltaMovement(0, vy, 0); b.setOnGround(false);
            if (mode == 1) { double a = Math.toRadians(s.getYRot()), v = s.cls().speed * (s.tickCount / 60 % 2 == 0 ? 1 : -1); s.setPos(s.getX() - Math.sin(a) * v, s.getY(), s.getZ() + Math.cos(a) * v); }
            if (mode == 2) s.setYRot(s.getYRot() + (float) InsideHook.turnRate(s));
            s.tickCount++;
            DeckPhysics.tick(s);
        }
        /** Walks to a point; true = came within .2 of it. */
        boolean walk(double x, double z, int ticks) {
            for (int i = 0; i < ticks; i++) {
                Vec3 l = at();
                double dx = x - l.x, dz = z - l.z, d = Math.hypot(dx, dz);
                if (d < 0.1) return true;
                double k = Math.min(1, 0.2 / d);
                step(dx * k, dz * k);
            }
            Vec3 l = at();
            return Math.hypot(x - l.x, z - l.z) < 0.2;
        }
    }

    static void walk(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        at(r, 3608, at -> {
            for (WarClass c : new WarClass[]{WarClass.FFG_W, WarClass.DDG_W}) {
                Mob b = EntityType.BLAZE.create(lv);
                b.setNoAi(true); b.setSilent(true); b.moveTo(at.getX(), at.getY(), at.getZ()); lv.addFreshEntity(b);
                try {
                    for (int mode = 0; mode < 3; mode++) doors(r, lv, ship(lv, c, at), b, mode);
                    flood(r, ship(lv, c, at));
                } finally { b.discard(); }
            }
        });
    }

    private static void doors(Checks.Report r, ServerLevel lv, FleetShip s, Mob b, int mode) {
        Inside in = s.inside;
        InsideSolids g = in.solids();
        String who = s.cls().id + " " + MODE[mode] + ": ";
        if (g == null) { r.check(who + "has rooms", false); return; }
        if (mode == 0) { ShipGeo q = s.geo(); int most = 0; for (float z = -50; z < 50; z++) most = Math.max(most, q.near(q.solidsFor(0, 0, 0), z).length); r.check(s.cls().id + ": boxes near any place under 700", most < 700, most + ", all " + q.solids.size()); }
        Trial t = new Trial(s, b, mode);
        List<String> bad = new ArrayList<>(), shut = new ArrayList<>(), stairs = new ArrayList<>();
        int n = 0;
        for (InsidePlan.Door d : g.plan.doors) {
            if (d.type().equals("hatch")) continue;
            if (d.type().equals("big")) { int i = in.roller(d); if (i >= 0) InsideHook.setDoor(s, i, 9); }
            float[] h = d.hole();
            double cx = (h[0] + h[3]) / 2, cz = (h[2] + h[5]) / 2, nx = d.alongX() ? d.side() : 0, nz = d.alongX() ? 0 : d.side();
            if (d.id().isEmpty()) continue;
            double floor = h[1] + 0.05;
            for (int dir = 1; dir >= -1; dir -= 2) {
                double[] from = free(s, g, cx - nx * dir, floor, cz - nz * dir, nx * dir, nz * dir, dir > 0 ? d.a() : d.b());
                double[] to = free(s, g, cx + nx * dir, floor, cz + nz * dir, -nx * dir, -nz * dir, dir > 0 ? d.b() : d.a());
                if (from == null || to == null) { bad.add(d.id() + (dir > 0 ? ">" : "<") + " no room"); continue; }
                if (d.closes()) {
                    s.inDoors(0);
                    t.put(from[0], from[1], from[2]);
                    t.walk(to[0], to[2], 25);
                    Vec3 l = t.at();
                    if (((l.x - cx) * nx + (l.z - cz) * nz) * dir > 0) shut.add(d.id());
                    s.inDoors(1L << d.bit());
                }
                t.put(from[0], from[1], from[2]);
                n++;
                double y0 = t.at().y;
                if (!t.walk(cx, cz, 40) || !t.walk(to[0], to[2], 40)) { Vec3 l = t.at(); bad.add(d.id() + (dir > 0 ? ">" : "<") + String.format(java.util.Locale.ROOT, " %.2f %.2f %.2f of %.2f %.2f", l.x, l.y, l.z, to[0], to[2])); }
                else if (Math.abs(t.at().y - y0) > 1.3) bad.add(d.id() + " height " + y0 + " " + t.at().y);
            }
        }
        r.check(who + "walks through every door both ways", bad.isEmpty() && n > 60, n + " walks, failed " + bad.size() + " " + head(bad));
        r.check(who + "a shut door stops him", shut.isEmpty(), head(shut));
        s.inDoors(-1L >>> 64 - InsidePlan.CREW);
        for (InsidePlan.Ladder l : g.plan.ladders) {
            int k = l.z1() > l.z0() ? 1 : -1;
            if (l.hatch()) {
                t.put(l.x(), l.y0() + 0.02, (l.well()[1] + l.well()[3]) / 2);
                double top = climb(t, g, true, l);
                if (Math.abs(top - l.y1()) > 0.3) stairs.add(l.id() + " up " + top);
                Vec3 e = t.at();
                if (!t.walk(l.x(), (l.well()[1] + l.well()[3]) / 2 - l.dir() * 0.2, 1) && climb(t, g, false, l) > l.y0() + 0.3) stairs.add(l.id() + " down " + t.at() + " from " + e);
                continue;
            }
            t.put(l.x(), l.y0() + 0.02, l.z0() - k * 0.45);
            boolean up = t.walk(l.x(), l.z1() + k * 0.4, 60) && Math.abs(t.at().y - l.y1()) < 0.2;
            if (!up) stairs.add(l.id() + " up " + t.at());
            t.put(l.x(), l.y1() + 0.02, l.z1() + k * 0.4);
            double fall = 0, y = t.at().y;
            boolean down = false;
            for (int i = 0; i < 40 && !down; i++) { down = t.walk(l.x(), l.z0() - k * 0.45, 1); fall = Math.max(fall, y - t.at().y); y = t.at().y; }
            for (int i = 0; i < 12 && !t.b.onGround(); i++) { t.step(0, 0); fall = Math.max(fall, y - t.at().y); y = t.at().y; }
            down = down && Math.abs(t.at().y - l.y0()) < 0.12;
            if (!down || fall > 0.7) stairs.add(l.id() + " down " + t.at() + " fell " + fall);
        }
        r.check(who + "every ladder up and down", stairs.isEmpty(), g.plan.ladders.size() + " ladders " + head(stairs));
    }
    private static double climb(Trial t, InsideSolids g, boolean up, InsidePlan.Ladder l) {
        for (int i = 0; i < 60; i++) {
            Vec3 w = t.at();
            double[] p = {w.x, w.y, up ? w.z : (l.well()[1] + l.well()[3]) / 2};
            if (!t.s.inside.climb(g, p, up, !up)) break;
            t.s.tickCount++;
            Vec3 q = DeckPhysics.world(t.s, p[0], p[1], p[2]);
            t.b.setPos(q.x, q.y, q.z); t.s.inside.put(t.b, p, true);
        }
        t.step(0, 0); t.step(0, 0);
        return t.at().y;
    }
    private static String head(List<String> l) { return String.join(" | ", l.subList(0, Math.min(8, l.size()))); }
    /** The nearest free place to stand at a door, stepping away from it and then aside; returns {x, y, z}. */
    private static double[] free(FleetShip s, InsideSolids g, double x, double y, double z, double nx, double nz, int wantRoom) {
        ShipGeo q = s.geo();
        float[][] all = q.near(q.solidsFor(0, 0, 0), z);
        for (int pass = 0; pass < 2; pass++) {
            for (double dy : new double[]{0.0, 0.22}) for (double d = -0.35; d < 0.5; d += 0.1) for (double k = 0; k < 0.5; k += 0.1) for (int f = -1; f <= 1; f += 2) {
                double px = x + nx * -d + nz * k * f, pz = z + nz * -d + nx * k * f;
                if (pass == 0 && wantRoom >= 0 && g.plan.roomAt(px, y + dy + 0.1, pz) != wantRoom) continue;
                if (InsideSolids.free(all, px, y + dy, pz, 0.3, 1.8) && !InsideSolids.free(all, px, y + dy - 1.15, pz, 0.2, 1.15)) return new double[]{px, y + dy, pz};
            }
        }
        // Fallback for very narrow bridge wings (0.65m wide) where -0.35 lands outside the railing
        for (double d = -0.45; d >= -0.66; d -= 0.1) {
            double px = x + nx * -d, pz = z + nz * -d;
            if (InsideSolids.free(all, px, y, pz, 0.3, 1.8) && !InsideSolids.free(all, px, y - 1.15, pz, 0.2, 1.15)) return new double[]{px, y, pz};
        }
        return null;
    }

    /** Every place a player can get to from the bridge with all doors open: nowhere without a way back, every station within reach. */
    private static void flood(Checks.Report r, FleetShip s) {
        InsideSolids g = s.inside.solids();
        String who = s.cls().id + ": ";
        s.inDoors(-1L >>> 64 - InsidePlan.CREW);
        for (int i = 0; i < s.fleet().doors.size(); i++) InsideHook.setDoor(s, i, 9);
        ShipGeo q = s.geo();
        float[][] all = q.solidsFor(0, 0, 0);
        Map<Long, Integer> no = new HashMap<>();
        List<double[]> at = new ArrayList<>();
        List<List<Integer>> back = new ArrayList<>();
        ArrayDeque<Integer> todo = new ArrayDeque<>();
        Vec3 start = s.inside.seat(EntityType.PIG.create(s.level()), 0);
        double[] p0 = fall(g, q, all, new double[]{start.x, start.y + 0.02, start.z});
        node(no, at, back, todo, p0);
        long t0 = System.nanoTime();
        while (!todo.isEmpty() && at.size() < 90000) {
            int n = todo.poll();
            double[] p = at.get(n);
            if (!near(g, p)) continue;
            List<double[]> next = new ArrayList<>();
            for (int k = 0; k < 4; k++) {
                double[] t = {p[0] + new double[]{0.25, -0.25, 0, 0}[k], p[1] - 0.05, p[2] + new double[]{0, 0, 0.25, -0.25}[k]};
                float[][] b = q.near(all, t[2]);
                g.move(b, b.length, t, p, true, 0.3, 1.8, -0.05);
                next.add(fall(g, q, all, t));
            }
            for (InsidePlan.Ladder l : g.plan.ladders) if (l.hatch() && p[0] > l.well()[0] && p[0] < l.well()[2] && p[2] > l.well()[1] && p[2] < l.well()[3] && p[1] < l.y0() + 0.1) next.add(new double[]{l.x(), l.y1() + 0.02, l.dir() < 0 ? l.well()[1] - 0.35 : l.well()[3] + 0.35});
            for (double[] t : next) back.get(node(no, at, back, todo, t)).add(n);
        }
        boolean[] home = new boolean[at.size()];
        ArrayDeque<Integer> w = new ArrayDeque<>(List.of(0));
        home[0] = true;
        while (!w.isEmpty()) for (int k : back.get(w.poll())) if (!home[k]) { home[k] = true; w.add(k); }
        List<String> stuck = new ArrayList<>(), far = new ArrayList<>(), rooms = new ArrayList<>();
        boolean[] seen = new boolean[g.plan.rooms.size()];
        for (int i = 0; i < home.length; i++) {
            double[] p = at.get(i);
            int room = g.plan.roomAt(p[0], p[1] + 0.05, p[2]);
            if (room >= 0) seen[room] = true;
            if (!home[i] && room >= 0) stuck.add(String.format(java.util.Locale.ROOT, "%s %.2f %.2f %.2f", g.plan.rooms.get(room).id, p[0], p[1], p[2]));
        }
        for (InsidePlan.Room o : g.plan.rooms) if (!seen[o.index]) rooms.add(o.id);
        for (InsidePlan.Station t : g.plan.stations) if (t.room() >= 0) {
            boolean ok = false;
            for (double[] p : at) {
                if (Math.abs(p[0] - t.x()) > 2.5 || Math.abs(p[2] - t.z()) > 2.5 || Math.abs(p[1] - t.y()) > 3 || g.plan.roomAt(p[0], p[1] + 0.05, p[2]) != t.room()) continue;
                double[] a = {p[0], p[1] + 1.62, p[2]}, b = {t.x(), t.y(), t.z()};
                double d = Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
                if (d < 3.5 && InsideSolids.ray(q.near(all, a[2]), a, b) * d > d - 0.42) { ok = true; break; }
            }
            if (!ok) far.add(t.use() + "@" + g.plan.rooms.get(t.room()).id);
        }
        r.check(who + "every room can be walked to from the bridge", rooms.isEmpty(), at.size() + " places, " + (System.nanoTime() - t0) / 1000000 + " ms, not reached " + head(rooms));
        r.check(who + "no place without a way back", stuck.isEmpty(), stuck.size() + " " + head(stuck));
        r.check(who + "every station can be reached and seen", far.isEmpty(), g.plan.stations.size() + " stations, not " + head(far));
        List<String> crew = new ArrayList<>();
        String[] use = {"helm", "combat", "radar", "engine"};
        for (int i = 0; i < 4; i++) if (g.crewPlace(use[i], i) == null) crew.add(use[i]);
        r.check(who + "a place for each of the hired crew", crew.isEmpty(), head(crew));
    }
    private static boolean near(InsideSolids g, double[] p) {
        for (double x = -0.8; x < 1; x += 0.8) for (double z = -0.8; z < 1; z += 0.8) if (g.plan.roomAt(p[0] + x, p[1] + 0.3, p[2] + z) >= 0) return true;
        return false;
    }
    private static double[] fall(InsideSolids g, ShipGeo q, float[][] all, double[] p) {
        float[][] b = q.near(all, p[2]);
        for (int i = 0; i < 60; i++) { double[] t = {p[0], p[1] - 0.3, p[2]}; int r = g.move(b, b.length, t, p, false, 0.3, 1.8, -0.3); p = t; if ((r & InsideSolids.STAND) != 0) break; }
        return p;
    }
    private static int node(Map<Long, Integer> no, List<double[]> at, List<List<Integer>> back, ArrayDeque<Integer> todo, double[] p) {
        long k = (Math.round(p[0] * 8) + 4096) << 40 | (Math.round(p[1] * 8) + 4096) << 20 | Math.round(p[2] * 8) + 4096;
        Integer i = no.get(k);
        if (i != null) return i;
        no.put(k, at.size()); at.add(p); back.add(new ArrayList<>()); todo.add(at.size() - 1);
        return at.size() - 1;
    }

    // ================================================================ doors and stations by hand
    private static void look(FleetShip s, ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        Vec3 w = DeckPhysics.world(s, x, y, z), t = DeckPhysics.world(s, tx, ty, tz);
        p.setPos(w.x, w.y, w.z);
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, t);
        p.xRotO = p.getXRot(); p.yRotO = p.getYRot(); p.yHeadRotO = p.yHeadRot = p.getYRot();
        p.tickCount++;
    }
    private static InsidePlan.Station go(FleetShip s, ServerPlayer p, String use) {
        InsideSolids g = s.inside.solids();
        float[] f = g.crewPlace(use, 9);
        for (InsidePlan.Station q : g.plan.stations) if (q.use().equals(use) && f != null && q.room() == (int) f[4]) { look(s, p, f[0], f[1], f[2], q.x(), q.y(), q.z()); return q; }
        return null;
    }
    private static int count(ServerPlayer p, FleetShip s, net.minecraft.world.item.Item i) {
        int n = p.getInventory().countItem(i) + s.inside.stations.store.countItem(i);
        if (p.containerMenu != p.inventoryMenu && p.containerMenu.getCarried().is(i)) n += p.containerMenu.getCarried().getCount();
        return n;
    }

    static void use(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        at(r, 3908, at -> { for (WarClass c : new WarClass[]{WarClass.FFG_W, WarClass.DDG_W}) use(r, lv, ship(lv, c, at)); });
    }
    private static void tick(FleetShip s, int n) { for (int i = 0; i < n; i++) { s.tickCount++; s.inside.tick(); } }
    private static void use(Checks.Report r, ServerLevel lv, FleetShip s) {
        String who = s.cls().id + ": ";
        Inside in = s.inside;
        InsidePlan plan = in.plan();
        ServerPlayer p = player(lv, OWNER, "InsideCheckA"), q = player(lv, OTHER, "InsideCheckB");
        InsidePlan.Door d = plan.closing[0];
        float[] h = d.hole();
        double cx = (h[0] + h[3]) / 2, cy = h[1] + 1, cz = (h[2] + h[5]) / 2, x = cx - (d.alongX() ? d.side() : 0), z = cz - (d.alongX() ? 0 : d.side());
        // ---- doors and rights
        look(s, q, x, h[1] - 0.14, z, cx, cy, cz);
        s.interact(q, InteractionHand.MAIN_HAND);
        r.check(who + "a stranger cannot open a door", in.looks(q) == Inside.DOOR && !in.open(d), in.looks(q));
        look(s, p, x, h[1] - 0.14, z, cx, cy, cz);
        s.interact(p, InteractionHand.MAIN_HAND);
        r.check(who + "the owner opens it", in.open(d));
        tick(s, 95); boolean still = in.open(d); tick(s, 10);
        r.check(who + "it shuts by itself after 5 seconds", still && !in.open(d), still + " " + in.open(d));
        s.interact(p, InteractionHand.MAIN_HAND);
        Mob b = EntityType.BLAZE.create(lv);
        b.setNoAi(true); Vec3 w = DeckPhysics.world(s, cx, h[1], cz); b.moveTo(w.x, w.y, w.z); lv.addFreshEntity(b);
        tick(s, 160); still = in.open(d);
        s.interact(p, InteractionHand.MAIN_HAND); still &= in.open(d);
        b.discard(); tick(s, 40);
        r.check(who + "it never shuts on somebody, then it does", still && !in.open(d), still + " " + in.open(d));
        // ---- every station answers, a stranger gets nothing
        List<String> none = new ArrayList<>();
        java.util.Set<String> uses = new java.util.TreeSet<>();
        for (InsidePlan.Station t : plan.stations) if (t.room() >= 0) uses.add(t.use());
        for (String u : uses) { InsidePlan.Station t = go(s, p, u); if (t == null || in.looks(p) > Inside.STATION) none.add(u + " " + (t == null ? "no place" : in.looks(p))); }
        r.check(who + "looking at each station finds it", none.isEmpty(), uses.size() + " kinds, not " + head(none));
        // ---- storage
        go(s, q, "storage"); s.interact(q, InteractionHand.MAIN_HAND);
        r.check(who + "a stranger cannot open the storage", q.containerMenu == q.inventoryMenu && !in.stations.store.stillValid(q));
        p.getInventory().clearContent(); in.stations.store.clearContent();
        p.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 40)); p.getInventory().setItem(1, new ItemStack(Items.IRON_INGOT, 64));
        go(s, p, "storage"); in.use(p, InteractionHand.MAIN_HAND, in.looks(p));
        var menu = net.minecraft.world.inventory.ChestMenu.sixRows(7, p.getInventory(), in.stations.store);
        var rnd = new java.util.Random(5);
        boolean same = true;
        for (int i = 0; i < 3000; i++) {
            menu.clicked(rnd.nextInt(90), rnd.nextInt(2), new net.minecraft.world.inventory.ClickType[]{net.minecraft.world.inventory.ClickType.PICKUP, net.minecraft.world.inventory.ClickType.QUICK_MOVE, net.minecraft.world.inventory.ClickType.SWAP, net.minecraft.world.inventory.ClickType.PICKUP_ALL}[rnd.nextInt(4)], p);
            int c = p.getInventory().countItem(Items.DIAMOND) + in.stations.store.countItem(Items.DIAMOND) + (menu.getCarried().is(Items.DIAMOND) ? menu.getCarried().getCount() : 0);
            same &= c == 40;
        }
        menu.removed(p);
        r.check(who + "3000 clicks in the storage neither lose nor double anything", same && count(p, s, Items.DIAMOND) == 40 && count(p, s, Items.IRON_INGOT) == 64, count(p, s, Items.DIAMOND) + " " + count(p, s, Items.IRON_INGOT));
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) p.getInventory().setItem(i, in.stations.store.addItem(p.getInventory().getItem(i)));
        CompoundTag saved = s.saveWithoutId(new CompoundTag());
        FleetShip again = (FleetShip) WarShip.forPlayer(lv, s.cls(), OWNER, "");
        again.load(saved);
        r.check(who + "the storage is saved with the ship", again.inside.stations.store.countItem(Items.DIAMOND) == 40 && again.inside.stations.store.countItem(Items.IRON_INGOT) == 64 && again.inDoors() << 8 == 0, again.inside.stations.store.countItem(Items.DIAMOND));
        look(s, p, 200, 0, 0, 0, 0, 0);
        r.check(who + "the storage shuts for somebody who left", !in.stations.store.stillValid(p));
        // ---- food
        p.getInventory().clearContent(); in.stations.store.clearContent();
        p.getInventory().selected = 0;
        p.getInventory().setItem(0, new ItemStack(Items.BREAD, 5)); go(s, p, "food"); s.interact(p, InteractionHand.MAIN_HAND);
        int stored = in.stations.store.countItem(Items.BREAD);
        p.getFoodData().setFoodLevel(10); s.interact(p, InteractionHand.MAIN_HAND);
        r.check(who + "food: stored from the hand, one eaten, not free", stored == 5 && in.stations.store.countItem(Items.BREAD) == 4 && p.getFoodData().getFoodLevel() == 15 && p.getInventory().countItem(Items.BREAD) == 0, stored + " " + in.stations.store.countItem(Items.BREAD) + " " + p.getFoodData().getFoodLevel());
        // ---- treatment
        p.setHealth(5); go(s, p, "med"); s.interact(p, InteractionHand.MAIN_HAND); tick(s, 185);
        r.check(who + "treatment gives a point each 3 seconds", p.getHealth() == 8, p.getHealth());
        go(s, p, "helm"); tick(s, 200);
        r.check(who + "not to somebody who walked away", p.getHealth() == 8, p.getHealth());
        go(s, p, "med"); p.getInventory().setItem(0, new ItemStack(InsideInit.FIRST_AID_KIT.get(), 2)); s.interact(p, InteractionHand.MAIN_HAND); float one = p.getHealth(); s.interact(p, InteractionHand.MAIN_HAND);
        r.check(who + "a first aid kit gives 8 at once and is used up, the next one waits", one == 16 && p.getHealth() == 16 && p.getInventory().countItem(InsideInit.FIRST_AID_KIT.get()) == 1, one + " " + p.getHealth());
        p.getInventory().clearContent();
        q.setHealth(5); go(s, q, "med"); s.interact(q, InteractionHand.MAIN_HAND); tick(s, 100);
        r.check(who + "no treatment for a stranger", q.getHealth() == 5, q.getHealth());
        go(s, p, "rest"); Vec3 stood = DeckPhysics.local(s, p.position()); s.interact(p, InteractionHand.MAIN_HAND);
        boolean lies = in.stations.lies(p); in.stations.rise(p);
        r.check(who + "a bunk: lies down and gets up where he stood", lies && !in.stations.lies(p) && DeckPhysics.local(s, p.position()).distanceTo(stood) < 0.1, lies + " " + DeckPhysics.local(s, p.position()) + " " + stood);
        // ---- repair
        s.setHealth(s.maxHealth() * 0.5f); go(s, p, "repair"); s.interact(p, InteractionHand.MAIN_HAND);
        float before = s.healthFrac();
        in.stations.store.setItem(0, new ItemStack(net.indcomplex.machine.Parts.get("hull_plate").get(), 2)); s.interact(p, InteractionHand.MAIN_HAND);
        r.check(who + "repair takes one plate of the storage for a quarter of her hull", before == 0.5f && Math.abs(s.healthFrac() - 0.75f) < 0.01 && in.stations.store.getItem(0).getCount() == 1, before + " " + s.healthFrac());
        s.setHealth(s.maxHealth()); s.interact(p, InteractionHand.MAIN_HAND);
        r.check(who + "nothing is used up on a whole ship", in.stations.store.getItem(0).getCount() == 1);
        // ---- damage control
        for (InsidePlan.Door o : plan.closing) in.set(o, true);
        go(s, p, "damage"); s.interact(p, InteractionHand.MAIN_HAND);
        int open = 0; for (InsidePlan.Door o : plan.closing) if (o.watertight() && in.open(o)) open++;
        r.check(who + "damage control shuts the watertight doors", open == 0, open);
        // ---- off switch leaves the solid ship
        ShipGeo solid = s.fleet().shell(0);
        r.check(who + "the ship without rooms is untouched", solid.inside == null && s.geo().inside != null && solid.solids.size() < s.geo().solids.size());
    }

    // ================================================================ people
    static void people(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        at(r, 4208, at -> {
            FleetShip s = ship(lv, WarClass.FFG_W, at);
            lv.addFreshEntity(s);
            try {
                InsidePlan plan = s.inside.plan();
                ServerPlayer p = player(lv, OWNER, "InsideCheckA");
                p.setPos(at.getX() + 60, at.getY() - 100, at.getZ());
                CompoundTag land = InsidePeople.land(p);
                go(s, p, "med");
                Vec3 was = DeckPhysics.local(s, p.position());
                r.check("aboard: his place in the ship is written down", InsidePeople.mark(s.inside, s.geo(), p) && p.getPersistentData().contains("IndcAboard"));
                p.getPersistentData().getCompound("IndcAboard").put("land", land);
                CompoundTag file = p.saveWithoutId(new CompoundTag());
                s.moveTo(s.getX() + 30, s.getY(), s.getZ() - 20, 140, 0);
                ServerPlayer back = player(lv, OWNER, "InsideCheckA");
                back.load(file);
                r.check("back in the game: at the same place in her though she sailed and turned", InsidePeople.home(back, 0) && DeckPhysics.local(s, back.position()).distanceTo(was) < 0.1, DeckPhysics.local(s, back.position()) + " " + was);
                Mob b = EntityType.BLAZE.create(lv), c = EntityType.BLAZE.create(lv);
                InsidePlan.Room e = plan.rooms.get(plan.room("engine"));
                Vec3 w = DeckPhysics.world(s, 0, e.box[1] + 1.5, (e.box[2] + e.box[5]) / 2), v = DeckPhysics.world(s, 0, s.cls().deck + 0.1, -44);
                b.setNoAi(true); b.moveTo(w.x, w.y, w.z); lv.addFreshEntity(b); c.setNoAi(true); c.moveTo(v.x, v.y, v.z); lv.addFreshEntity(c);
                InsidePeople.sinking(s);
                Vec3 l = DeckPhysics.local(s, b.position()), k = DeckPhysics.local(s, c.position());
                float[] x = s.fleet().exit;
                r.check("sinking: who was below stands on the open deck, who was on deck stays", !s.inside.solids().indoors(new double[]{l.x, l.y, l.z}) && Math.hypot(l.x - x[0], l.z - x[2]) < 4 && k.z < -43, l + " " + k);
                b.discard(); c.discard();
                s.discard();
                boolean waited = InsidePeople.home(back, 0) || InsidePeople.home(back, 400);
                r.check("she is gone: back on the last dry land, with gravity", waited && Math.abs(back.getX() - land.getDouble("x")) < 0.1 && !back.isNoGravity() && !back.getPersistentData().contains("IndcAboard"), back.position());
            } finally { s.discard(); }
        });
    }

    // ================================================================ all 14 ship interiors, 7 crew & heli charter
    static void allInteriors(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        at(r, 4808, at -> {
            int bigShips = 0;
            StringBuilder summary = new StringBuilder();
            for (WarClass c : WarClass.values()) {
                if (c.fleet == null) continue;
                bigShips++;
                InsidePlan plan = InsidePlan.of(c.fleet.mesh);
                r.check(c.id + ": InsidePlan loaded", plan != null, c.fleet.mesh);
                if (plan == null) continue;
                InsideSolids sol = InsideSolids.of(c.fleet);
                r.check(c.id + ": InsideSolids + rooms & stations", sol != null && plan.rooms.size() >= 3 && plan.stations.size() >= 6 && sol.geo(0) != null,
                        plan.rooms.size() + " rooms, " + plan.stations.size() + " stations");
                if (sol == null) continue;
                summary.append(c.fleet.mesh).append("=").append(plan.rooms.size()).append(" ");
                // Verify core crew places on every warship (submarines have helm/combat/radio/engine; surface ships also require med), plus Pilot & FlightOps on hangar ships
                String[] core = c.isSub() ? new String[]{"helm", "combat", "radio", "engine"} : new String[]{"helm", "combat", "radar", "engine", "med"};
                int[] coreIdx = c.isSub() ? new int[]{0, 1, 2, 3} : new int[]{0, 1, 2, 3, 5};
                List<String> miss = new ArrayList<>();
                for (int i = 0; i < core.length; i++) if (sol.crewPlace(core[i], coreIdx[i]) == null) miss.add(core[i]);
                if (net.indcomplex.naval.ShipHangar.heliCapacity(c) > 0) {
                    if (sol.crewPlace("pilot", 4) == null) miss.add("pilot");
                    if (sol.crewPlace("flightops", 6) == null) miss.add("flightops");
                }
                r.check(c.id + ": all crew stations placeable", miss.isEmpty(), miss);
            }
            r.check("all 21 big warships checked", bigShips == 21, bigShips + " (" + summary.toString().trim() + ")");

            // Verify all 7 naval uniform PNG assets exist on classpath
            String[] outfits = {"navy_officer", "navy_cic", "navy_radar", "navy_engineer", "navy_medic", "navy_flightops", "navy_pilot"};
            List<String> missingOutfits = new ArrayList<>();
            for (String o : outfits) {
                if (InsideCheck.class.getResource("/assets/indcomplex/textures/entity/people/outfit/" + o + ".png") == null) missingOutfits.add(o);
            }
            r.check("all 7 naval uniform PNGs present", missingOutfits.isEmpty(), missingOutfits);

            // Verify Burke (DDG_W) & Zumwalt (CG_W) stowed helicopter positions sit strictly inside hangar bays
            for (WarClass hc : new WarClass[]{WarClass.DDG_W, WarClass.CG_W}) {
                FleetShip hs = ship(lv, hc, at);
                InsidePlan hp = InsidePlan.of(hc.fleet.mesh);
                boolean ok = hp != null;
                if (ok) {
                    for (int slot = 0; slot < 2; slot++) {
                        float[] p = hs.ops.hangar.stowedPos(slot);
                        int ri = hp.roomAt(p[0], p[1] + 0.3, p[2]);
                        if (ri < 0 || !hp.rooms.get(ri).kind.equals("hangar")) ok = false;
                    }
                }
                r.check(hc.id + ": stowedPos sits inside hangar bay", ok);
                hs.discard();
            }

            // Verify all 7 crew roles sync (CREW_VIS), Medic auto-heals aboard, and Helicopter Charter works
            FleetShip s = ship(lv, WarClass.DDG_W, at);
            lv.addFreshEntity(s);
            net.indcomplex.naval.NavalHeli heli = null;
            try {
                int all7 = (1 << net.indcomplex.naval.ShipOps.ROLE.length) - 1;
                r.check("7 crew roles defined", net.indcomplex.naval.ShipOps.ROLE.length == 7 && all7 == 127, net.indcomplex.naval.ShipOps.ROLE.length);
                InsideHook.hireForTest(s, all7);
                s.tickCount = 20;
                s.inside.tick();
                r.check("CREW_VIS syncs all 7 crew bits", s.crewVis() == 127 && InsideHook.hasMedic(s) && InsideHook.hasFlightOps(s), s.crewVis());

                // Medic auto-heal test in Medbay + accelerated treatment
                ServerPlayer p = player(lv, OWNER, "AllIntCheck");
                var nd = net.indcomplex.naval.NavalData.get(lv);
                BlockPos portPos = at.offset(80, 0, 40);
                boolean addedPort = nd.nearest(portPos, 90) == null;
                try {
                    go(s, p, "med");
                    p.setHealth(6.0f);
                    boolean autoHealed = s.inside.stations.medicHeal(p, 40);
                    r.check("Ship's Corpsman (medic) auto-heals injured player in Medbay", autoHealed && p.getHealth() == 8.0f, p.getHealth());

                    // Helicopter charter destination listing + dispatch + arrival + return order
                    if (addedPort) nd.ensurePort(portPos);
                    var dests = s.ops.hangar.charterDestinations(p);
                    r.check("charter destinations lists friendly ports/airports/bases", !dests.isEmpty(), dests.size());

                    String msg = s.ops.hangar.charter(0, portPos.getX(), portPos.getY(), portPos.getZ(), "Test Naval Base", p);
                    var live = s.ops.hangar.airborneHelis();
                    heli = live.isEmpty() ? null : live.get(0);
                    r.check("charter launches NavalHeli with AI pilot and boards player",
                            heli != null && heli.aiPilot() && heli.order() == net.indcomplex.naval.ShipHangar.ORD_CHARTER && p.getVehicle() == heli, msg);
                    if (heli != null) {
                        for (int i = 0; i < 600 && heli.order() == net.indcomplex.naval.ShipHangar.ORD_CHARTER; i++) heli.tick();
                        r.check("charter reaches destination and lands on pad (ORD_CHARTER_WAIT)",
                                heli.order() == net.indcomplex.naval.ShipHangar.ORD_CHARTER_WAIT && heli.charterPhase() == 3,
                                "order=" + heli.order() + " phase=" + heli.charterPhase() + " pos=" + heli.blockPosition());
                        heli.setMission(net.indcomplex.naval.ShipHangar.ORD_RTB, 0, 0);
                        r.check("charter heli accepts return-to-ship order (ORD_RTB)", heli.order() == net.indcomplex.naval.ShipHangar.ORD_RTB, heli.order());
                    }
                } finally {
                    p.stopRiding();
                    if (addedPort) { nd.ports.remove(portPos.asLong()); nd.setDirty(); }
                }
            } finally {
                if (heli != null && !heli.isRemoved()) heli.discard();
                s.discard();
            }
        });
    }
}
