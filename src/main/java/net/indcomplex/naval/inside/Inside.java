/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.naval.DeckPhysics;
import net.indcomplex.naval.FleetGeo;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.InsideHook;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipGeo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Inside {
    /** Answers of {@link #looks}: not our business / nothing to use here / door bit n = DOOR - n / station n = STATION - n. */
    public static final int PASS = Integer.MIN_VALUE, NOTHING = -99, DOOR = -100, STATION = -200;
    private static final double REACH = 5.0;
    static final int OPEN_TICKS = 100;

    public final ShipBase ship;
    public FleetShip fleetShip() { return ship instanceof FleetShip f ? f : null; }
    public final InsideStations stations = new InsideStations(this);
    private final int[] shutIn = new int[64];
    /** Client: how far each door stands open, 0..1, now and one tick ago. */
    public final float[] swing = new float[64], swingO = new float[64];
    private boolean fresh = true;
    /** /indc ship inside 1: the doors stay open, for pictures. */
    boolean held;

    private static final class Spot { double x, y, z; boolean ground; int tick; }
    private final Map<Integer, Spot> last = new HashMap<>();

    public Inside(ShipBase s) { ship = s; }

    /** The room plan with its boxes, or null when there are no rooms (now). */
    public InsideSolids solids() {
        FleetShip f = fleetShip();
        if (f != null) return InsideSolids.of(f.fleet());
        ShipGeo g = ship.geo();
        return g == null ? null : g.inside;
    }
    public boolean on() { return solids() != null; }
    public InsidePlan plan() { InsideSolids s = solids(); return s == null ? null : s.plan; }

    // ---------------------------------------------------------------- doors
    public boolean open(InsidePlan.Door d) {
        if (d.type().equals("big")) { int i = roller(d); return i < 0 || ship.door(i) > 0; }
        return d.bit() < 0 || (ship.inDoors() >> d.bit() & 1) == 1;
    }
    /** The roller door or bay of the ship's own data that fills this opening, -1 = none. */
    public int roller(InsidePlan.Door d) {
        FleetShip f = fleetShip();
        if (f == null) return -1;
        List<FleetGeo.Door> l = f.fleet().doors;
        for (int i = 0; i < l.size(); i++) if (InsideSolids.meets(d.hole(), l.get(i).box())) return i;
        return -1;
    }
    /** Server. False = somebody stands in it and it stays open. */
    boolean set(InsidePlan.Door d, boolean open) {
        if (open(d) == open) return true;
        if (!open && taken(d)) { shutIn[d.bit()] = 20; return false; }
        ship.inDoors(ship.inDoors() ^ 1L << d.bit());
        shutIn[d.bit()] = open ? OPEN_TICKS : 0;
        float[] h = d.hole();
        Vec3 w = DeckPhysics.world(ship, (h[0] + h[3]) / 2, h[1] + 1, (h[2] + h[5]) / 2);
        boolean light = d.type().equals("joiner");
        ship.level().playSound(null, w.x, w.y, w.z, light ? open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE : open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, light ? 0.5f : 0.8f, light ? 1.1f : 0.75f);
        return true;
    }
    /** Is somebody in the doorway (for a hatch: on its ladder)? */
    private boolean taken(InsidePlan.Door d) {
        float[] h = d.hole();
        double m = 0.2, x0 = h[0] - m, x1 = h[3] + m, z0 = h[2] - m, z1 = h[5] + m, y0 = d.type().equals("hatch") ? h[1] - 2.2 : h[1] - 0.3;
        Vec3 c = DeckPhysics.world(ship, (h[0] + h[3]) / 2, y0, (h[2] + h[5]) / 2);
        for (Entity e : ship.level().getEntities(ship, new AABB(c.x - 3, c.y - 3, c.z - 3, c.x + 3, c.y + 6, c.z + 3), e -> !e.isSpectator() && !e.isPassenger() && e.getBbWidth() < 4 && (e instanceof LivingEntity || e instanceof net.minecraft.world.entity.item.ItemEntity))) {
            Vec3 l = DeckPhysics.local(ship, e.position());
            double hw = e.getBbWidth() / 2;
            if (l.x + hw > x0 && l.x - hw < x1 && l.z + hw > z0 && l.z - hw < z1 && l.y + e.getBbHeight() > y0 && l.y < h[4] + (d.type().equals("hatch") ? 0.3 : 0)) return true;
        }
        return false;
    }
    /** Shuts every watertight door nobody stands in. Returns {shut now, still open}. */
    int[] shutAll() {
        int n = 0, left = 0;
        for (InsidePlan.Door d : plan().closing) if (d.watertight() && open(d)) if (set(d, false)) n++; else left++;
        return new int[]{n, left};
    }

    // ---------------------------------------------------------------- walking
    public boolean move(InsideSolids s, float[][] near, Entity e, double[] p, double hw, double h, double vy) {
        if (stations.lies(e, p)) return true;
        int n = near.length;
        float[][] boxes = withDoors(s, near, p[2]);
        Spot a = last.get(e.getId());
        boolean known = a != null && ship.tickCount - a.tick <= 1 && ship.tickCount >= a.tick;
        int r = s.move(boxes, n, p, known ? new double[]{a.x, a.y, a.z} : null, known && a.ground, hw, h, vy);
        if ((r & InsideSolids.BUMP) != 0) { Vec3 v = e.getDeltaMovement(); if (v.y > 0) e.setDeltaMovement(v.x, 0, v.z); }
        put(e, p, (r & InsideSolids.STAND) != 0);
        return (r & InsideSolids.STAND) != 0;
    }
    /** Clears cached motion history for an entity (used on teleport/test placement). */
    void forget(Entity e) { last.remove(e.getId()); }
    public void put(Entity e, double[] p, boolean ground) {
        Spot a = last.computeIfAbsent(e.getId(), k -> new Spot());
        a.x = p[0]; a.y = p[1]; a.z = p[2]; a.ground = ground; a.tick = ship.tickCount;
    }
    float[][] withDoors(InsideSolids s, float[][] near, double z) {
        int n = near.length, k = 0;
        long open = ship.inDoors();
        InsidePlan.Door[] c = s.plan.closing;
        for (InsidePlan.Door d : c) if ((open >> d.bit() & 1) == 0 && d.hole()[2] - 3 < z && d.hole()[5] + 3 > z) k++;
        if (k == 0) return near;
        float[][] b = java.util.Arrays.copyOf(near, n + k);
        for (InsidePlan.Door d : c) if ((open >> d.bit() & 1) == 0 && d.hole()[2] - 3 < z && d.hole()[5] + 3 > z) b[n++] = d.hole();
        return b;
    }
    public boolean climb(InsideSolids s, Player pl, double[] p) { return climb(s, p, pl.zza > 0.1f, pl.isShiftKeyDown() || pl.zza < -0.1f); }
    boolean climb(InsideSolids s, double[] p, boolean up, boolean down) {
        for (InsidePlan.Ladder l : s.plan.ladders) if (l.hatch()) {
            float[] w = l.well();
            if (p[0] < w[0] - 0.15 || p[0] > w[2] + 0.15 || p[2] < w[1] - 0.15 || p[2] > w[3] + 0.15 || p[1] < l.y0() - 0.1 || p[1] > l.y1() + 0.02) continue;
            InsidePlan.Door lid = null;
            for (InsidePlan.Door d : s.plan.closing) if (d.id().equals(l.id())) lid = d;
            boolean shut = lid != null && !open(lid);
            if (shut && p[1] > l.y1() - 0.2) return false;
            if (p[1] < l.y0() + 0.05 && !up) return false;
            p[0] = Math.max(w[0] + 0.32, Math.min(w[2] - 0.32, p[0])); p[2] = Math.max(w[1] + 0.32, Math.min(w[3] - 0.32, p[2]));
            if (up) p[1] = Math.min(p[1] + 0.2, shut ? l.y1() - 0.12 - pHeight : l.y1() + 0.02); else if (down) p[1] = Math.max(l.y0(), p[1] - 0.18);
            if (up && !shut && p[1] >= l.y1()) { p[1] = l.y1() + 0.02; p[2] = l.dir() < 0 ? w[1] - 0.35 : w[3] + 0.35; }
            return true;
        }
        return false;
    }
    private static final double pHeight = 1.8;

    public int roomOf(Entity e) { InsidePlan p = plan(); if (p == null) return -1; Vec3 l = DeckPhysics.local(ship, e.position()); return p.roomAt(l.x, l.y + 0.05, l.z); }

    // ---------------------------------------------------------------- looking and clicking
    /** What this player looks at, see {@link #PASS}. Both sides. */
    public int looks(Player pl) {
        InsideSolids s = solids();
        if (s == null || ship.sinking()) return PASS;
        Vec3 ea = DeckPhysics.local(ship, pl.getEyePosition()), eb = DeckPhysics.local(ship, pl.getEyePosition().add(pl.getViewVector(1).scale(REACH)));
        double[] a = {ea.x, ea.y, ea.z}, b = {eb.x, eb.y, eb.z};
        boolean in = pl.getVehicle() != ship && s.plan.roomAt(a[0], a[1], a[2]) >= 0;
        if (Math.abs(a[2]) > ship.insideLength() / 2 + 6) return PASS;
        double wall = InsideSolids.ray(near(s, a[2]), a, b), best = 2;
        int hit = in ? NOTHING : PASS;
        for (InsidePlan.Door d : s.plan.closing) {
            double t = InsideSolids.ray(grown(d.hole(), 0.14f), a, b);
            if (t < 0 && open(d)) t = InsideSolids.ray(leaf(s.plan, d), a, b);
            if (t >= 0 && t < best && t <= wall + 0.08) { best = t; hit = DOOR - d.bit(); }
        }
        for (InsidePlan.Station q : s.plan.stations) {
            if (q.room() < 0 == in) continue;
            float r = 0.55f;
            double t = InsideSolids.ray(new float[]{q.x() - r, q.y() - r, q.z() - r, q.x() + r, q.y() + r, q.z() + r}, a, b);
            if (t >= 0 && t < best && t <= wall + 0.22) { best = t; hit = STATION - q.index(); }
        }
        if (in) for (InsidePlan.Door d : s.plan.doors) if (d.type().equals("big") && roller(d) >= 0) {
            double t = InsideSolids.ray(grown(d.hole(), 0.1f), a, b);
            if (t >= 0 && t < best && t <= wall + 0.1) { best = t; hit = roller(d); }
        }
        return hit;
    }
    private float[][] near(InsideSolids s, double z) { ShipGeo g = ship.geo(); return g == null ? new float[0][] : g.near(g.solidsFor(0, 0, 0), z); }
    static float[] grown(float[] b, float r) { return new float[]{b[0] - r, b[1] - r, b[2] - r, b[3] + r, b[4] + r, b[5] + r}; }
    /** The box of the leaf when it stands open. */
    static float[] leaf(InsidePlan p, InsidePlan.Door d) {
        float[] h = d.hole();
        if (d.type().equals("hatch")) { float z = d.hinge() > 0 ? h[5] : h[2]; return new float[]{h[0], h[4], Math.min(z, z + d.hinge() * 0.15f), h[3], h[4] + h[5] - h[2], Math.max(z, z + d.hinge() * 0.15f)}; }
        int s = d.swing() == d.a() ? -d.side() : d.side();
        if (d.alongX()) { float z = d.hinge() < 0 ? h[2] : h[5], x = s < 0 ? h[0] : h[3]; return new float[]{Math.min(x, x + s * d.w()), h[1], z - 0.12f, Math.max(x, x + s * d.w()), h[4], z + 0.12f}; }
        float x = d.hinge() < 0 ? h[0] : h[3], z = s < 0 ? h[2] : h[5];
        return new float[]{x - 0.12f, h[1], Math.min(z, z + s * d.w()), x + 0.12f, h[4], Math.max(z, z + s * d.w())};
    }

    public InteractionResult use(Player p, InteractionHand hand, int at) {
        if (at == NOTHING || at == PASS || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (ship.level().isClientSide) return InteractionResult.SUCCESS;
        if (!(p instanceof ServerPlayer sp) || !InsideHook.allowed(ship, p)) return InteractionResult.CONSUME;
        InsidePlan plan = plan();
        if (at > STATION) {
            InsidePlan.Door d = plan.closing[DOOR - at];
            if (!set(d, !open(d))) InsideStations.say(sp, "door_taken");
        } else stations.use(sp, plan.stations.get(STATION - at));
        return InteractionResult.CONSUME;
    }

    // ---------------------------------------------------------------- places at the stations
    /** Where a passenger stands in the ship frame (feet), or null = the seats of the ship's own data. */
    public Vec3 seat(Entity e, int i) {
        InsidePlan p = plan();
        if (p == null) return null;
        CompoundTag t = ship.inSeats();
        String k = "" + e.getId();
        if (t.contains(k)) { ListTag l = t.getList(k, Tag.TAG_FLOAT); return new Vec3(l.getFloat(0), l.getFloat(1), l.getFloat(2)); }
        int r = p.room("bridge");
        if (r < 0) return null;
        InsidePlan.Room b = p.rooms.get(r);
        float z = b.box[2] + 2, x = 0;
        for (InsidePlan.Fit f : b.fits) if (f.name().equals("helm")) { x = (f.box()[0] + f.box()[3]) / 2; z = f.box()[2] - 0.5f; }
        return new Vec3(x + (i == 0 ? 0 : (i % 2 == 0 ? -1 : 1) * (i < 3 ? 1.1f : i < 5 ? 2.2f : 0.6f)), b.box[1], i < 5 ? z : z - 1);
    }
    void stand(Entity e, Vec3 l) {
        CompoundTag t = ship.inSeats().copy();
        t.getAllKeys().removeIf(k -> { Entity o = ship.level().getEntity(Integer.parseInt(k)); return o == null || o.getVehicle() != ship; });
        ListTag f = new ListTag();
        f.add(FloatTag.valueOf((float) l.x)); f.add(FloatTag.valueOf((float) l.y)); f.add(FloatTag.valueOf((float) l.z));
        t.put("" + e.getId(), f);
        ship.inSeats(t);
    }

    // ---------------------------------------------------------------- tick
    /** After the ship has moved. */
    public void tick() {
        InsideSolids s = solids();
        if (s == null || ship.isRemoved()) return;
        if (ship.tickCount % 200 == 0) last.values().removeIf(a -> ship.tickCount - a.tick > 5);
        if (ship.level().isClientSide) {
            for (InsidePlan.Door d : s.plan.closing) {
                int i = d.bit();
                float want = open(d) ? 1 : 0;
                swingO[i] = fresh ? want : swing[i];
                swing[i] = fresh ? want : swing[i] + Math.max(-0.08f, Math.min(0.08f, want - swing[i]));
            }
            fresh = false;
        } else if (!ship.sinking()) {
            long open = ship.inDoors();
            if (!held) for (InsidePlan.Door d : s.plan.closing) if ((open >> d.bit() & 1) == 1 && --shutIn[d.bit()] <= 0) set(d, false);
            stations.tick();
            if (ship.tickCount % 20 == 0 && fleetShip() != null) {
                FleetShip f = fleetShip();
                int bits = InsideHook.crew(f);
                if (f.crewVis() != bits) f.crewVis(bits);
                long crew = (long) (bits & 15) << InsidePlan.CREW, now = f.inDoors();
                if ((now & 15L << InsidePlan.CREW) != crew) f.inDoors(now & ~(15L << InsidePlan.CREW) | crew);
                InsidePeople.aboard(this);
            }
        }
        if (!ship.sinking()) InsideAir.mark(this, s);
    }

    // ---------------------------------------------------------------- saved with the ship
    public void save(CompoundTag t) {
        CompoundTag c = new CompoundTag();
        stations.save(c);
        t.put("Inside", c);
    }
    public void load(CompoundTag t) { stations.load(t.getCompound("Inside")); }

    ServerLevel level() { return (ServerLevel) ship.level(); }
}
