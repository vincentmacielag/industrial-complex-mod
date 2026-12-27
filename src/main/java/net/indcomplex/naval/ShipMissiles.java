/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

public final class ShipMissiles {
    private ShipMissiles() {}
    public static final String LANE = "shipmissile";
    /** never more than this many in the air in one world */
    public static final int MAX_LIVE = 24;
    public static final int RANGE = 220, SHORE_RANGE = 300, MIN = 20;
    public static final int GAP_TICKS = 50, LOAD_TICKS = 80;

    public static boolean on() { return Lanes.on(LANE); }

    // ---------------------------------------------------------------- launchers on the ships
    /** Place in model pixels (as ShipGeo), yaw in degrees (0 = bow, 90 = to the right), rows of two tubes, size. */
    public record Rack(float x, float z, float yaw, int rows, float size) {}
    private static final Rack[] NONE = {}, DESTROYER = {new Rack(0, 131, -90, 2, 1), new Rack(0, 151.5f, 90, 2, 1)},
            FRIGATE = {new Rack(0, 109, -90, 1, 1), new Rack(0, 121, 90, 1, 1)}, CORVETTE = {new Rack(20, 57, -12, 1, 1), new Rack(-20, 57, 12, 1, 1)},
            GUNBOAT = {new Rack(20.5f, -82, -10, 1, 0.8f), new Rack(-20.5f, -82, 10, 1, 0.8f)};
    /** Tube layout in the rack (1 block = 16 px), as in tools/mesh/ship_missile.py. */
    public static final float TILT = 15, PIVOT_Y = 8, PIVOT_Z = -30, TUBE_GAP = 12.5f, TUBE_Y = 14;

    public static Rack[] racks(WarClass c) {
        return switch (c) { case DESTROYER -> DESTROYER; case FRIGATE -> FRIGATE; case CORVETTE -> CORVETTE; case GUNBOAT -> GUNBOAT; default -> c.fleet == null ? NONE : c.fleet.racks; };
    }
    public static int tubes(WarClass c) { int n = 0; for (Rack r : racks(c)) n += r.rows * 2; return n; }
    /** What a nation's ship has on board; it gets no more. */
    static int stock(WarClass c) { return switch (c) { case DESTROYER -> 6; case FRIGATE -> 4; case CORVETTE -> 2; default -> 0; }; }

    /** Tube i: the launchers take turns, so both sides empty evenly. */
    public static int rackOf(WarClass c, int i) { return i % racks(c).length; }
    public static int slotOf(WarClass c, int i) { return i / racks(c).length; }

    /** {middle, direction} of tube i in the world. */
    static Vec3[] tube(WarShip s, int i) {
        WarClass c = s.cls();
        Rack r = racks(c)[rackOf(c, i)];
        int slot = slotOf(c, i);
        double t = TILT * Mth.DEG_TO_RAD, y = TUBE_Y + slot / 2 * TUBE_GAP - PIVOT_Y, z = -PIVOT_Z;
        Vec3 m = new Vec3((slot % 2 * 2 - 1) * TUBE_GAP / 2, PIVOT_Y + y * Math.cos(t) + z * Math.sin(t), PIVOT_Z + z * Math.cos(t) - y * Math.sin(t)).scale(r.size / 16.0);
        float ry = -r.yaw * Mth.DEG_TO_RAD, sy = -s.getYRot() * Mth.DEG_TO_RAD;
        double px = c.k / 16.0;
        Vec3 mid = m.yRot(ry).add(r.x * px, c.fleet == null ? c.deck : c.fleet.rackY, r.z * px).yRot(sy).add(s.position());
        return new Vec3[]{mid, new Vec3(0, Math.sin(t), Math.cos(t)).yRot(ry).yRot(sy)};
    }

    /** Walk-into boxes of the launchers. */
    static void solids(ShipGeo g, WarClass c) {
        for (Rack r : racks(c)) {
            float m = c.k / 16f, len = 2.3f * r.size, w = 0.8f * r.size, h = (r.rows == 2 ? 2.4f : 1.6f) * r.size;
            boolean across = Math.abs(r.yaw) > 45;
            float hx = across ? len : w, hz = across ? w : len;
            g.box(r.x * m - hx, c.deck, r.z * m - hz, r.x * m + hx, c.deck + h, r.z * m + hz);
        }
    }

    // ---------------------------------------------------------------- firing
    private static final Set<ShipMissileEntity> LIVE = Collections.newSetFromMap(new WeakHashMap<>());

    static int live(ServerLevel l) {
        for (ShipMissileEntity e : java.util.List.copyOf(LIVE)) if (!e.isRemoved() && e.level() == l && !l.isPositionEntityTicking(e.blockPosition())) e.discard();   // everybody left: it stands still there and would take a place for good
        LIVE.removeIf(Entity::isRemoved);
        int n = 0;
        for (ShipMissileEntity e : LIVE) if (e.level() == l) n++;
        return n;
    }

    /** Does the world run all the way (a player near enough)? A missile stands still where it does not. */
    static boolean path(ServerLevel l, Vec3 from, Vec3 to) {
        int n = Math.max(1, Mth.ceil(Math.hypot(to.x - from.x, to.z - from.z) / 16));
        for (int i = 0; i <= n; i++) if (!l.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(from.lerp(to, i / (double) n)))) return false;
        return true;
    }
    /** Why fire() would do nothing, as a message key; null = it can. */
    public static String why(ServerLevel l, Vec3 from, ShipBase target) {
        return !on() ? "off" : target == null ? "noship" : !path(l, from, target.position()) ? "path" : live(l) >= MAX_LIVE ? "busy" : null;
    }
    /** Why fireAtEntity() (land-attack / ground targets) would do nothing; null = it can. */
    public static String whyEntity(ServerLevel l, Vec3 from, Entity target) {
        return !on() ? "off" : target == null || !target.isAlive() ? "noship" : !path(l, from, target.position()) ? "path" : live(l) >= MAX_LIVE ? "busy" : null;
    }

    /** One missile on its way, or null (see why()): then nothing was used up. */
    public static ShipMissileEntity fire(ServerLevel l, Vec3 from, Vec3 dir, String faction, java.util.UUID shooter, ShipBase own, ShipBase target) {
        return fire(l, from, dir, faction, shooter, own, target, false);
    }

    /** truck = from the Missile Launcher truck; changes only how it is drawn */
    public static ShipMissileEntity fire(ServerLevel l, Vec3 from, Vec3 dir, String faction, java.util.UUID shooter, ShipBase own, ShipBase target, boolean truck) {
        if (why(l, from, target) != null) return null;
        ShipMissileEntity m = Naval.SHIP_MISSILE.get().create(l);
        if (m == null) return null;
        m.faction = faction; m.shooter = shooter; m.fromShip = own == null ? null : own.getUUID();
        m.launch(from, dir, target, target.position());
        if (truck) m.setFromTruck();
        if (!l.addFreshEntity(m)) return null;
        LIVE.add(m);
        Vec3 b = from.subtract(dir.scale(truck ? 5.8 : 2.6));
        NavalWar.fx(l, ParticleTypes.CAMPFIRE_COSY_SMOKE, b.x, b.y, b.z, 14, 0.5, 0.4, 0.5, 0.05);
        NavalWar.fx(l, ParticleTypes.FLAME, b.x, b.y, b.z, 16, 0.3, 0.3, 0.3, 0.1);
        l.playSound(null, from.x, from.y, from.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 5f, 1.05f);
        return m;
    }

    /** Coastal anti-ship battery launch: spawns a truck-launched missile with doctrine stats and optional stealth tag. */
    public static ShipMissileEntity fireCoastal(ServerLevel l, Vec3 from, Vec3 dir, String faction, java.util.UUID shooter, ShipBase target,
                                                float dmgMul, double speedMul, float evadeMul, boolean stealth, int maxLife) {
        ShipMissileEntity m = fire(l, from, dir, faction, shooter, null, target, true);
        if (m != null) {
            m.setDoctrine(dmgMul, speedMul, evadeMul);
            m.setMaxLife(maxLife);
            if (stealth) m.addTag("indcomplex_stealth");
        }
        return m;
    }

    /** Land-attack / multi-target cruise missile launch against any ground vehicle or hostile entity. */
    public static ShipMissileEntity fireAtEntity(ServerLevel l, Vec3 from, Vec3 dir, String faction, java.util.UUID shooter, ShipBase own, Entity target) {
        if (whyEntity(l, from, target) != null) return null;
        ShipMissileEntity m = Naval.SHIP_MISSILE.get().create(l);
        if (m == null) return null;
        m.faction = faction; m.shooter = shooter; m.fromShip = own == null ? null : own.getUUID();
        m.launchEntity(from, dir, target, target.getBoundingBox().getCenter());
        if (!l.addFreshEntity(m)) return null;
        LIVE.add(m);
        Vec3 b = from.subtract(dir.scale(2.6));
        NavalWar.fx(l, ParticleTypes.CAMPFIRE_COSY_SMOKE, b.x, b.y, b.z, 14, 0.5, 0.4, 0.5, 0.05);
        NavalWar.fx(l, ParticleTypes.FLAME, b.x, b.y, b.z, 16, 0.3, 0.3, 0.3, 0.1);
        l.playSound(null, from.x, from.y, from.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 5f, 1.05f);
        return m;
    }

    static ShipMissileEntity fireAtEntity(WarShip s, Entity target, java.util.UUID shooter) {
        int n = s.missiles();
        if (n <= 0 || !(s.level() instanceof ServerLevel l)) return null;
        Vec3[] t = tube(s, n - 1);
        ShipMissileEntity m = fireAtEntity(l, t[0], t[1], s.faction(), shooter, s, target);
        if (m != null) {
            if (s instanceof FleetShip) m.setDoctrine(s.cls().asmDmgMul(), s.cls().asmSpeedMul(), s.cls().asmEvadeMul());
            s.setMissiles(n - 1);
        }
        return m;
    }

    static ShipMissileEntity fire(WarShip s, ShipBase target, java.util.UUID shooter) {
        int n = s.missiles();
        if (n <= 0 || !(s.level() instanceof ServerLevel l)) return null;
        Vec3[] t = tube(s, n - 1);
        ShipMissileEntity m = fire(l, t[0], t[1], s.faction(), shooter, s, target);
        if (m != null) {
            if (s instanceof FleetShip) m.setDoctrine(s.cls().asmDmgMul(), s.cls().asmSpeedMul(), s.cls().asmEvadeMul());
            s.setMissiles(n - 1);
        }
        return m;
    }

    static boolean afloat(ShipBase s) { return !s.isRemoved() && !(s instanceof WarShip w && w.sinking()); }

    static ShipBase nearest(ServerLevel l, Vec3 at, double r, Predicate<ShipBase> ok) {
        ShipBase best = null; double bd = r * r;
        for (ShipBase s : l.getEntitiesOfClass(ShipBase.class, new AABB(at, at).inflate(r, 40, r), x -> afloat(x) && ok.test(x))) {
            double dx = s.getX() - at.x, dz = s.getZ() - at.z, d = dx * dx + dz * dz;
            if (d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** What a player may fire at: warships of the nations. Never a player's ship, never a freighter. */
    static boolean legal(ShipBase s) { return s instanceof WarShip w && !"player".equals(w.faction()); }

    /** For the Missile Launcher: the warship closest to the X / Z typed in. */
    public static ShipBase near(ServerLevel l, int x, int z) {
        if (!ChunkGate.hasBlock(l, x, z)) return null;
        return nearest(l, new Vec3(x + 0.5, l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z), z + 0.5), 60, ShipMissiles::legal);
    }

    /** The warship nearest to the middle of the view (within 14 degrees, nothing solid between), or null. */
    public static ShipBase inView(ServerLevel l, Entity viewer, Vec3 eye, Vec3 look) {
        ShipBase best = null; double bc = Math.cos(14 * Mth.DEG_TO_RAD);
        for (ShipBase s : l.getEntitiesOfClass(ShipBase.class, new AABB(eye, eye).inflate(RANGE), x -> afloat(x) && legal(x))) {
            Vec3 c = s.position().add(0, ((WarShip) s).cls().deck + 2, 0), d = c.subtract(eye);
            double len = d.length();
            if (len > RANGE || len < 1 || d.dot(look) / len < bc) continue;
            if (l.clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer)).getType() != HitResult.Type.MISS) continue;
            bc = d.dot(look) / len; best = s;
        }
        return best;
    }

    // ---------------------------------------------------------------- a nation's ship
    static void npc(WarShip s, Entity tgt, double dist) {
        if (s.missileCd > 0 || s.missiles() <= 0 || (!(tgt instanceof ShipBase) && !(tgt instanceof net.indcomplex.vehicles.VehicleBase)) || dist < 45 || dist > RANGE || !on()) return;
        s.missileCd = 60;                                        // look again soon if it could not fire
        int coming = 0;
        for (ShipMissileEntity m : LIVE) if (!m.isRemoved() && tgt.getUUID().equals(m.targetId())) coming++;
        if (coming >= 2) return;
        ShipMissileEntity fired = tgt instanceof ShipBase t ? fire(s, t, null) : fireAtEntity(s, tgt, null);
        if (fired != null) s.missileCd = 800 + s.getRandom().nextInt(500);
    }

    static boolean closeInOff;   // only for the check

    /** Close-in guns: every 5 ticks in the last 55 blocks a small chance for each machine gun of the ship. */
    static void closeIn(ServerLevel l, WarShip s, ShipMissileEntity m) {
        if (s instanceof FleetShip) return;
        if (closeInOff || s.distanceToSqr(m) > 55 * 55 || s.playerShip() && s.getPassengers().isEmpty()) return;
        WarClass c = s.cls();
        int guns = 0, one = -1;
        for (int i = 0; i < c.mounts.length; i++) if (c.mounts[i].type() == WarClass.MG) { guns++; if (one < 0 || s.getRandom().nextBoolean()) one = i; }
        if (guns == 0) return;
        Vec3 from = s.muzzleWorld(one), d = m.position().subtract(from);
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.25f), 0.8f);
        for (int k = 1; k <= 5; k++) { Vec3 p = from.add(d.scale(k / 6.0)); NavalWar.fx(l, dust, p.x, p.y, p.z, 1, 0.1, 0.1, 0.1, 0); }
        l.broadcastEntityEvent(s, (byte) (100 + one));
        l.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 1f, 1.35f);
        if (s.getRandom().nextFloat() < (0.01f + 0.03f * guns) * m.evadeMul()) m.shotDown(l);
    }

    // ---------------------------------------------------------------- the gunboat's crew
    static void crewTick(WarShip s) {
        if (s.lockId() < 0 || s.tickCount % 10 != 0) return;
        if (s.getPassengers().isEmpty() || !on() || locked(s) == null) s.setLock(-1);
    }

    static WarShip locked(WarShip s) {
        return s.lockId() >= 0 && s.level().getEntity(s.lockId()) instanceof WarShip t && afloat(t) && legal(t) && t.distanceToSqr(s) < RANGE * RANGE ? t : null;
    }

    public static boolean operator(WarShip s, Entity e) { int i = s.getPassengers().indexOf(e); return s.playerShip() && (i == 0 || i == 1 || i > 0 && s instanceof FleetShip); }

    /** The missile key: empty tubes are loaded from the bag, a ship in view is locked, a second press fires. */
    static void key(WarShip s, ServerPlayer p) {
        if (!operator(s, p) || s.sinking()) return;
        if (s instanceof FleetShip f && f.ops.missileKey(p)) return;   // 043
        if (!on()) { say(p, "off"); return; }
        if (s.missileCd > 0) { if (s.missileCd > 10) say(p, "wait"); return; }
        if (s.missiles() <= 0) { load(s, p); return; }
        ShipBase seen = inView(p.serverLevel(), p, p.getEyePosition(), p.getLookAngle());
        WarShip had = locked(s);
        if (seen != null && seen != had) {
            s.setLock(seen.getId());
            s.missileCd = 8;
            p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.6f);
            return;   // the line on screen shows the ship
        }
        if (had == null) { say(p, "none"); s.missileCd = 8; return; }
        if (had.distanceToSqr(s) < MIN * MIN) { say(p, "close"); s.missileCd = 8; return; }
        if (fire(s, had, p.getUUID()) == null) { String w = why(p.serverLevel(), s.position(), had); say(p, w == null ? "busy" : w); s.missileCd = 10; return; }
        s.missileCd = GAP_TICKS;
    }

    private static void load(WarShip s, ServerPlayer p) {
        int want = tubes(s.cls()) - s.missiles(), got = 0;
        if (p.getAbilities().instabuild) got = want;
        else for (int i = 0; i < p.getInventory().getContainerSize() && got < want; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.is(Naval.ANTI_SHIP_MISSILE.get())) continue;
            int n = Math.min(want - got, st.getCount());
            st.shrink(n); got += n;
        }
        if (got == 0) { say(p, "empty"); s.missileCd = 10; return; }
        s.setMissiles(s.missiles() + got);
        s.missileCd = LOAD_TICKS;
        loaded(s, p);
    }

    /** Right-click on the gunboat with a missile in hand. */
    static boolean loadOne(WarShip s, net.minecraft.world.entity.player.Player p, ItemStack held) {
        if (s.missiles() >= tubes(s.cls())) return false;
        s.setMissiles(s.missiles() + 1);
        if (!p.getAbilities().instabuild) held.shrink(1);
        s.missileCd = Math.max(s.missileCd, 20);
        loaded(s, p);
        return true;
    }
    private static void loaded(WarShip s, net.minecraft.world.entity.player.Player p) {
        s.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.9f, 1.2f);
        p.displayClientMessage(Component.translatable("msg.indcomplex.shipmissile.loaded", s.missiles(), tubes(s.cls())), true);
    }
    /** How far a missile gets from this player with nobody else around: the running part of the world. */
    private static int reach(net.minecraft.world.entity.player.Player p) {
        return p.getServer() == null ? (int) RANGE : (int) Math.min(RANGE, Math.max(1, p.getServer().getPlayerList().getSimulationDistance() - 1) * 16);
    }

    public static void say(net.minecraft.world.entity.player.Player p, String key) { p.displayClientMessage(Component.translatable("msg.indcomplex.shipmissile." + key, reach(p)), true); }
}
