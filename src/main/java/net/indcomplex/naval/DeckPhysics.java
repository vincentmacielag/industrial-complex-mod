/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Walking on ships. Everything is solved in the ship's own frame (x left, y up from the keel, z bow) so a deck stays solid and flat
 * while the ship sails and turns: standing on boxes, step-ups, walls (rails, containers, deckhouses), hull sides pushing swimmers
 * away, ladders on both flanks and the dock gangway. The LOCAL player is moved on the client (the server trusts the client's
 * position, so there is nothing to rubber-band); mobs, items and orbs are moved on the server. One entity is never moved on both sides.
 * Ships carry what stands on them: the entity keeps its place in the ship frame and turns with it.
 */
public final class DeckPhysics {
    private DeckPhysics() {}
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("DeckPhysics");

    public static final class State {
        boolean init;
        double px, py, pz;
        float yaw;
        final Map<Integer, Double> aboard = new HashMap<>();
        final Set<UUID> noGrav = new HashSet<>();
        public int aboardCount() { return aboard.size(); }
        public void forget(int id) { aboard.remove(id); }
    }

    // ---------------------------------------------------------------- frame maths
    static void toLocal(double[] o, double sx, double sy, double sz, float yaw, double x, double y, double z) {
        double r = yaw * Mth.DEG_TO_RAD, c = Math.cos(r), s = Math.sin(r), dx = x - sx, dz = z - sz;
        o[0] = dx * c + dz * s; o[1] = y - sy; o[2] = -dx * s + dz * c;
    }
    static void toWorld(double[] o, double sx, double sy, double sz, float yaw, double lx, double ly, double lz) {
        double r = yaw * Mth.DEG_TO_RAD, c = Math.cos(r), s = Math.sin(r);
        o[0] = sx + lx * c - lz * s; o[1] = sy + ly; o[2] = sz + lx * s + lz * c;
    }
    public static Vec3 local(ShipBase s, Vec3 w) { double[] o = new double[3]; toLocal(o, s.getX(), s.getY(), s.getZ(), s.getYRot(), w.x, w.y, w.z); return new Vec3(o[0], o[1], o[2]); }
    public static Vec3 world(ShipBase s, double lx, double ly, double lz) { double[] o = new double[3]; toWorld(o, s.getX(), s.getY(), s.getZ(), s.getYRot(), lx, ly, lz); return new Vec3(o[0], o[1], o[2]); }

    // ---------------------------------------------------------------- parts follow the ship
    static void updateParts(ShipBase s, ShipGeo g) {
        ShipPart[] parts = s.parts;
        double r = s.getYRot() * Mth.DEG_TO_RAD, c = Math.cos(r), sn = Math.sin(r);
        int n = g == null ? 0 : Math.min(parts.length, g.hits.size());
        for (int i = 0; i < parts.length; i++) {
            if (i >= n) { parts[i].disable(); continue; }
            float[] b = g.hits.get(i);
            double minX = 1e18, minZ = 1e18, maxX = -1e18, maxZ = -1e18;
            for (int k = 0; k < 4; k++) {
                double lx = (k & 1) == 0 ? b[0] : b[3], lz = (k & 2) == 0 ? b[2] : b[5];
                double wx = s.getX() + lx * c - lz * sn, wz = s.getZ() + lx * sn + lz * c;
                minX = Math.min(minX, wx); maxX = Math.max(maxX, wx); minZ = Math.min(minZ, wz); maxZ = Math.max(maxZ, wz);
            }
            parts[i].place(new AABB(minX, s.getY() + b[1], minZ, maxX, s.getY() + b[4], maxZ));
        }
    }

    // ---------------------------------------------------------------- the per-tick solve
    /** entity id -> id of the ship that carries it (per side) so two overlapping ships never both claim one entity */
    private static final java.util.Map<Integer, Integer> OWN_C = new java.util.HashMap<>(), OWN_S = new java.util.HashMap<>();

    public static void tick(ShipBase s) {
        ShipGeo g = s.geo();
        State st = s.deck;
        updateParts(s, g);
        if (g == null) { st.init = false; st.aboard.clear(); return; }
        Level lv = s.level();
        boolean client = lv.isClientSide;
        double sx = s.getX(), sy = s.getY(), sz = s.getZ();
        float yaw = s.getYRot();
        if (!st.init) { st.px = sx; st.py = sy; st.pz = sz; st.yaw = yaw; st.init = true; }
        float[][] all = g.solidsFor(s.gangSide(), s.gangTop(), s.quayTop());
        double R = g.halfLen + 8;
        AABB area = new AABB(sx - R, sy - 6, sz - R, sx + R, sy + g.maxY + 16, sz + R);
        List<Entity> list = lv.getEntities(s, area, e -> eligible(s, e, client));
        Set<Integer> seen = new HashSet<>();
        java.util.Map<Integer, Integer> own = client ? OWN_C : OWN_S;
        double[] lp = new double[3], w = new double[3], old = new double[3];
        float dyaw = Mth.wrapDegrees(yaw - st.yaw);
        for (Entity e : list) {
            int id = e.getId();
            seen.add(id);
            Double prev = st.aboard.get(id);
            boolean was = prev != null;
            if (!was) {
                Integer o = own.get(id);
                if (o != null && o != s.getId() && lv.getEntity(o) instanceof ShipBase os && os.isAlive() && os.deck.aboard.containsKey(id)) continue;
            }
            if (was) toLocal(lp, st.px, st.py, st.pz, st.yaw, e.getX(), e.getY(), e.getZ());
            else toLocal(lp, sx, sy, sz, yaw, e.getX(), e.getY(), e.getZ());
            double fx = Math.abs(lp[0]), fz = Math.abs(lp[2]);
            if (!was && (fz > g.halfLen + 3 || fx > g.half.at((float) Mth.clamp(lp[2], -g.halfLen, g.halfLen)) + 3 || lp[1] > g.maxY + 6 || lp[1] < -8)) continue;
            double prevY;
            if (was) prevY = prev;
            else { toLocal(old, sx, sy, sz, yaw, e.xo, e.yo, e.zo); prevY = old[1]; }
            double hw = e.getBbWidth() * 0.5, h = e.getBbHeight();
            double vy = e.getDeltaMovement().y;
            double ox = lp[0], oy = lp[1], oz = lp[2];
            float[][] solids = g.near(all, oz);
            net.indcomplex.naval.inside.Inside rooms = g.inside != null ? s.inside() : null;
            boolean standing = rooms != null ? rooms.move(g.inside, solids, e, lp, hw, h, vy) : resolve(solids, lp, hw, h, prevY, vy);
            boolean in = rooms != null && g.inside.indoors(lp);
            boolean climbing = false;
            if (rooms != null && client && e instanceof Player p && rooms.climb(g.inside, p, lp)) climbing = true;
            if (!climbing && !in && e instanceof Player p && client) {
                int c = ladder(g, p, lp);
                if (DBG && s.tickCount % 10 == 0) for (float zl : g.ladderZ) if (Math.abs(lp[2] - zl) < 1.5 && Math.abs(lp[0]) < g.halfAt(zl) + 5 && lp[1] < g.railTop + 2)
                    LOG.info("LADDERDBG ship #{} local=({}, {}, {}) zza={} inWater={} result={}", s.getId(), f1(lp[0]), f1(lp[1]), f1(lp[2]), f1(p.zza), p.isInWater(), c);
                if (c != 0) {
                    climbing = true;
                    if (c == 1) lp[1] += 0.2; else if (c == -1) lp[1] -= 0.18;
                    float lz = (float) Mth.clamp(lp[2], -g.halfLen, g.halfLen);
                    if (c == 1 && lp[1] >= g.top.at(lz) + ShipGeo.RAIL_H) {
                        lp[0] = Math.signum(lp[0]) * (g.halfAt(lz) - 0.75);
                        lp[1] = g.top.at(lz);
                        if (DBG) LOG.info("LADDERTOP ship #{} stepped over the rail onto the deck at local=({}, {}, {})", s.getId(), f1(lp[0]), f1(lp[1]), f1(lp[2]));
                    }
                    resolve(solids, lp, hw, h, lp[1], 0);
                }
            }
            if (!climbing && !in && e instanceof Player p && client && g.ladders.length > 0 && climb(g, p, lp, yaw)) {
                climbing = true;
                resolve(solids, lp, hw, h, lp[1], 0);
            }
            if (climbing && rooms != null) { rooms.put(e, lp, true); in = g.inside.indoors(lp); }
            boolean inLat = fx <= g.halfAt((float) Mth.clamp(lp[2], -g.halfLen, g.halfLen)) + 0.5 && Math.abs(lp[2]) <= g.halfLen + 0.5;
            float topHere = g.top.at((float) Mth.clamp(lp[2], -g.halfLen, g.halfLen));
            boolean air = was && inLat && lp[1] > topHere - 0.05 && lp[1] < g.maxY + 8 || in;
            boolean nowAboard = climbing || standing || air;
            boolean moved = Math.abs(lp[0] - ox) + Math.abs(lp[1] - oy) + Math.abs(lp[2] - oz) > 1e-6;
            if (DBG && nowAboard != was) {
                LOG.info("DECK {} {} {} ship #{} ({}) local=({}, {}, {}) standing={} climbing={}", client ? "client" : "server", e.getName().getString(),
                        nowAboard ? "BOARDED" : "left", s.getId(), shipName(s), f1(lp[0]), f1(lp[1]), f1(lp[2]), standing, climbing);
            } else if (DBG && nowAboard && client && e instanceof Player && s.tickCount % 20 == 0) {
                LOG.info("DECK client {} aboard ship #{} [" + shipName(s) + "] local=({}, {}, {}) standing={} climbing={} shipYaw={} shipSpeed={}", e.getName().getString(), s.getId(),
                        f1(lp[0]), f1(lp[1]), f1(lp[2]), standing, climbing, f1(yaw), f1(Math.hypot(sx - st.px, sz - st.pz) * 20));
            }
            if (nowAboard) {
                toWorld(w, sx, sy, sz, yaw, lp[0], lp[1], lp[2]);
                if (in || !intoTerrain(lv, e, w)) e.setPos(w[0], w[1], w[2]);
                if (was && Math.abs(dyaw) > 1e-4) turn(e, dyaw);
                Vec3 dm = e.getDeltaMovement();
                if (standing && !climbing) {
                    e.setOnGround(true);
                    e.fallDistance = 0;
                    if (dm.y < 0) e.setDeltaMovement(dm.x, 0, dm.z);
                } else if (climbing) {
                    e.fallDistance = 0;
                    e.setDeltaMovement(dm.x * 0.3, 0, dm.z * 0.3);
                } else if (client && e.isNoGravity() && e instanceof Player) {
                    e.setDeltaMovement(dm.x, (dm.y - 0.0784), dm.z);       // the server switches gravity off for people on deck; we do it here
                }
                st.aboard.put(id, lp[1]);
                own.put(id, s.getId());
            } else {
                st.aboard.remove(id);
                own.remove(id, s.getId());
                if (moved) {
                    toWorld(w, was ? st.px : sx, was ? st.py : sy, was ? st.pz : sz, was ? st.yaw : yaw, lp[0], lp[1], lp[2]);
                    boolean blocked = intoTerrain(lv, e, w);
                    if (DBG && e instanceof Player) LOG.info("DECKPUSH {} ship #{} ({}, {}, {}) -> ({}, {}, {}) local y {} -> {} blocked={}", client ? "client" : "server", s.getId(),
                            f1(e.getX()), f1(e.getY()), f1(e.getZ()), f1(w[0]), f1(w[1]), f1(w[2]), f1(oy), f1(lp[1]), blocked);
                    if (!blocked) e.setPos(w[0], w[1], w[2]);
                }
                if (client && e instanceof Player && e.isNoGravity() && inGravZone(g, lp)) {
                    Vec3 dm = e.getDeltaMovement();
                    e.setDeltaMovement(dm.x, dm.y - 0.0784, dm.z);
                }
            }
        }
        st.aboard.keySet().retainAll(seen);
        if (!client) serverPlayers(s, g, st, sx, sy, sz, yaw);
        st.px = sx; st.py = sy; st.pz = sz; st.yaw = yaw;
    }

    public static final boolean DBG = System.getProperty("indcomplex.autotest") != null;

    private static boolean intoTerrain(Level lv, Entity e, double[] w) {
        AABB now = e.getBoundingBox();
        AABB next = now.move(w[0] - e.getX(), w[1] - e.getY(), w[2] - e.getZ());
        return lv.getBlockCollisions(e, next).iterator().hasNext() && !lv.getBlockCollisions(e, now).iterator().hasNext();
    }

    private static String shipName(ShipBase s) { return s.getType().builtInRegistryHolder().key().location().getPath() + (s instanceof WarShip w ? ":" + w.cls().id : ""); }

    private static String f1(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    private static void turn(Entity e, float d) {
        e.setYRot(e.getYRot() + d); e.yRotO += d;
        if (e instanceof LivingEntity l) { l.yBodyRot += d; l.yBodyRotO += d; l.yHeadRot += d; l.yHeadRotO += d; }
    }

    private static boolean eligible(ShipBase s, Entity e, boolean client) {
        if (e == s || e instanceof ShipBase || e instanceof net.neoforged.neoforge.entity.PartEntity || e.isRemoved() || e.isPassenger() || e.noPhysics) return false;
        if (e instanceof Player p) return client && p.isLocalPlayer() && !p.isSpectator() && !p.getAbilities().flying && !p.isFallFlying();
        return !client && (e instanceof LivingEntity || e instanceof ItemEntity || e instanceof ExperienceOrb);
    }

    /** The zone where the server switches a player's gravity off (the client then does the gravity itself). */
    static boolean inGravZone(ShipGeo g, double[] lp) {
        if (g.inside != null && g.inside.indoors(lp)) return true;
        float z = (float) Mth.clamp(lp[2], -g.halfLen, g.halfLen);
        return Math.abs(lp[0]) <= g.halfAt(z) + 1.6 && Math.abs(lp[2]) <= g.halfLen + 1.0 && lp[1] >= g.top.at(z) - 0.8 && lp[1] <= g.maxY + 6;
    }

    /** Server: people standing on a deck get gravity switched off for the server's floating check (the client does its own gravity). */
    private static void serverPlayers(ShipBase s, ShipGeo g, State st, double sx, double sy, double sz, float yaw) {
        double[] lp = new double[3];
        Set<UUID> now = new HashSet<>();
        double R = g.halfLen + 4;
        for (Player p : s.level().getEntitiesOfClass(Player.class, new AABB(sx - R, sy - 2, sz - R, sx + R, sy + g.maxY + 12, sz + R))) {
            if (!(p instanceof ServerPlayer sp) || p.isPassenger() || p.isSpectator()) continue;
            toLocal(lp, sx, sy, sz, yaw, p.getX(), p.getY(), p.getZ());
            if (inGravZone(g, lp)) {
                now.add(sp.getUUID());
                if (!sp.isNoGravity()) sp.setNoGravity(true);
            }
        }
        for (Iterator<UUID> it = st.noGrav.iterator(); it.hasNext(); ) {
            UUID u = it.next();
            if (now.contains(u)) continue;
            it.remove();
            Player p = s.level().getPlayerByUUID(u);
            if (p != null && p.isNoGravity()) p.setNoGravity(false);
        }
        st.noGrav.addAll(now);
    }

    // ---------------------------------------------------------------- box collision in the ship frame
    static final double STEP = 0.65;
    /** @return true if the entity ends up standing on something. p = feet position (local), modified in place. */
    static boolean resolve(float[][] boxes, double[] p, double hw, double h, double prevY, double vy) {
        boolean standing = false;
        for (int pass = 0; pass < 3; pass++) {
            boolean any = false;
            for (float[] b : boxes) {
                if (p[0] + hw <= b[0] || p[0] - hw >= b[3] || p[2] + hw <= b[2] || p[2] - hw >= b[5]) continue;
                if (p[1] >= b[4]) { if (p[1] - b[4] < 0.03 && vy <= 0.1) standing = true; continue; }
                if (p[1] + h <= b[1]) continue;
                double top = b[4];
                if (top - p[1] <= STEP && (vy <= 0.3 || prevY >= top - 0.06)) { p[1] = top; standing = true; any = true; continue; }
                double a0 = (p[0] + hw) - b[0], a1 = b[3] - (p[0] - hw), c0 = (p[2] + hw) - b[2], c1 = b[5] - (p[2] - hw);
                double m = Math.min(Math.min(a0, a1), Math.min(c0, c1));
                if (m == a0) p[0] -= a0; else if (m == a1) p[0] += a1; else if (m == c0) p[2] -= c0; else p[2] += c1;
                any = true;
            }
            if (!any) break;
        }
        return standing;
    }

    /** @return 0 not on a ladder; 1 climbing up; -1 climbing down; 3 hanging on */
    static int ladder(ShipGeo g, Player p, double[] lp) {
        if (g.ladderZ.length == 0) return 0;
        for (float zl : g.ladderZ) {
            if (Math.abs(lp[2] - zl) > 0.9) continue;
            double hh = g.halfAt(zl), side = Math.abs(lp[0]);
            if (side < hh - 0.3 || side > hh + 2.5) continue;
            if (lp[1] < (p.isInWater() ? -4.0 : 0.3) || lp[1] > g.top.at(zl) + ShipGeo.RAIL_H + 0.7) continue;
            boolean up = p.zza > 0.1f, down = p.isShiftKeyDown();
            if (up) return 1;
            if (down) return lp[1] > 0.35 ? -1 : 0;
            return p.isInWater() ? 0 : 3;
        }
        return 0;
    }

    static boolean climb(ShipGeo g, Player p, double[] lp, float shipYaw) {
        for (float[] l : g.ladders) {
            double dx = lp[0] - l[0], dz = lp[2] - l[1], out = dx * l[2] + dz * l[3], side = dx * l[3] - dz * l[2];
            if (Math.abs(side) > 0.6 || out < -0.45 || out > l[6] + 0.75 || lp[1] < l[4] - 0.3 || lp[1] > l[5] + 0.3) continue;
            if (out < 0.1 && lp[1] > l[5] - 0.05) continue;   // on the upper deck
            double r = (p.getYRot() - shipYaw) * Mth.DEG_TO_RAD, look = -Math.sin(r) * l[2] + Math.cos(r) * l[3];   // > 0 = away from the wall
            boolean at = look < 0, up = at && p.zza > 0.1f, down = p.isShiftKeyDown() || p.zza < -0.1f || !at && p.zza > 0.1f;
            if (lp[1] < l[4] + 0.1 && !up) continue;
            if (up) lp[1] += 0.2; else if (down) lp[1] = Math.max(l[4], lp[1] - 0.18);
            if (up && lp[1] >= l[5]) { lp[0] = l[0] - l[2] * 0.6; lp[2] = l[1] - l[3] * 0.6; lp[1] = l[5]; }
            return true;
        }
        return false;
    }

    /** distance (m) from a world point to the ship's deck area, for "close enough to the hold" checks */
    public static double distToHull(ShipBase s, Vec3 w) {
        ShipGeo g = s.geo();
        if (g == null) return w.distanceTo(s.position());
        Vec3 l = local(s, w);
        double dy = l.y < 0 ? -l.y : Math.max(0, l.y - g.maxY);
        return Math.hypot(g.distToFootprint(l.x, l.z), dy);
    }
}
