/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.indcomplex.business.Business;
import net.indcomplex.core.Dmg;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.Helicopter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

public final class AirRules {
    private AirRules() {}
    public static final int LOCK_TICKS = 30;                       // 1.5 s
    public static final double MISS = 0.15, MISS_STEALTH = 0.50;   // even a good shot
    public static final double TURN = 5.5, FUZE = 3.0;             // a missile's tightest turn in degrees a tick; it bursts this close
    public static final float DAMAGE = 150;
    /** Only for checks that count hits: no shot misses by itself. */
    public static boolean sure;

    // ------------------------------------------------------------------ targets
    public static boolean aircraft(Entity e) {
        return (e instanceof Fighter && !(e instanceof net.indcomplex.aviation.CivilPlane)) || e instanceof Helicopter || e instanceof net.indcomplex.drones.DroneEntity
                || e instanceof net.indcomplex.law.PoliceHeli;   // not the delivery drone: nothing can hurt it
    }
    public static boolean flying(Entity e) { return e.isAlive() && !e.onGround() && !(e instanceof Fighter f && f.display()); }
    /** 0 = seen like any other, 1 = full stealth */
    public static double stealth(Entity e) { return e instanceof Fighter f ? f.spec().stealth() : e.getTags().contains("indcomplex_stealth") ? 1 : 0; }
    public static double lockRange(double range, Entity e) { return range * (1 - 0.6 * stealth(e)); }
    public static int lockTicks(int ticks, Entity e) { return (int) Math.round(ticks * (1 + 1.5 * stealth(e))); }
    public static double missChance(Entity e) { return sure || !Lanes.on("jets") || !aircraft(e) ? 0 : MISS + (MISS_STEALTH - MISS) * stealth(e); }

    /** Whose machine it is: a registered helicopter's owner, else who set it down, or null. */
    static UUID owner(Entity r) {
        if (r instanceof net.indcomplex.drones.DroneEntity d) return d.owner;
        var t = r.getPersistentData();
        if (r.getTags().contains("indc_reg") && r.level() instanceof ServerLevel lv) {
            var h = net.indcomplex.ship.heli.FlightData.get(lv.getServer()).helis.get(t.getInt("indc_heli"));
            if (h != null && h.owner != null) return h.owner;
        }
        return t.hasUUID(net.indcomplex.ship.heli.Heli.PLACER) ? t.getUUID(net.indcomplex.ship.heli.Heli.PLACER) : null;
    }
    private static boolean manned(Entity r) { for (Entity in : r.getIndirectPassengers()) if (in instanceof Player) return true; return false; }

    public static boolean friend(Entity who, Entity e) {
        if (!(who instanceof Player p) || e == null) return false;
        Entity r = Dmg.root(e);
        if (r == who || r == who.getRootVehicle()) return true;
        if (r instanceof Player o) return pal(p, o);
        UUID own = manned(r) ? null : owner(r);
        if (own != null && (own.equals(p.getUUID()) || Business.sameBiz(p.getUUID(), own))) return true;
        for (Entity in : r.getIndirectPassengers()) if (in instanceof Player o && pal(p, o)) return true;
        return false;
    }
    private static boolean pal(Player a, Player b) { return a == b || a.isAlliedTo(b) || Business.sameBiz(a.getUUID(), b.getUUID()); }

    /** May this player's seeker take that one? */
    public static boolean mayLock(ServerLevel lv, ServerPlayer p, Entity e) {
        if (friend(p, e) || Hooks.protectedArea.is(lv, e.blockPosition())) return false;
        if (e.getTags().contains("indc_ship") || e.getTags().contains("indc_charter")) return false;   // freight and charter flights
        if (e instanceof net.indcomplex.vehicles.VehicleBase && !manned(e)) { UUID own = owner(e); if (own != null && lv.getServer().getPlayerList().getPlayer(own) == null) return false; }   // its owner is away
        for (Entity in : e.getIndirectPassengers())
            if (in instanceof Player o && (!lv.getServer().isPvpAllowed() || net.indcomplex.rules.Rules.isSpared(o))) return false;
        return true;
    }

    /** Explosion rules of a missile: friends, and anything standing in a protected area, take nothing. skip = already hurt by the direct hit. */
    public static ExplosionDamageCalculator safe(ServerLevel lv, Entity shooter, Entity skip) {
        ExplosionDamageCalculator base = Dmg.calc(shooter, shooter);
        return new ExplosionDamageCalculator() {
            @Override public Optional<Float> getBlockExplosionResistance(Explosion x, BlockGetter g, net.minecraft.core.BlockPos b, BlockState s, FluidState f) { return base.getBlockExplosionResistance(x, g, b, s, f); }
            @Override public boolean shouldBlockExplode(Explosion x, BlockGetter g, net.minecraft.core.BlockPos b, BlockState s, float p) { return base.shouldBlockExplode(x, g, b, s, p); }
            @Override public boolean shouldDamageEntity(Explosion x, Entity e) {
                Entity r = Dmg.root(e);
                return r != skip && !friend(shooter, r) && !Hooks.protectedArea.is(lv, r.blockPosition()) && base.shouldDamageEntity(x, e);
            }
            @Override public float getEntityDamageAmount(Explosion x, Entity e) { return base.getEntityDamageAmount(x, e); }
            @Override public float getKnockbackMultiplier(Entity e) { return base.getKnockbackMultiplier(e); }
        };
    }

    // ------------------------------------------------------------------ sight over loaded land only
    /** The way from a to b as far as every chunk on it is really there (b when all are). Reading a block in a missing one stops the server until it is generated. */
    public static Vec3 loaded(ServerLevel lv, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        double t = 0;
        while (true) {
            Vec3 p = a.add(d.scale(t + 1e-7));
            int cx = (int) Math.floor(p.x) >> 4, cz = (int) Math.floor(p.z) >> 4;
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz)) return a.add(d.scale(Math.max(0, t - 0.1 / Math.max(0.1, d.length()))));
            double tx = Math.abs(d.x) < 1e-9 ? 9 : ((d.x > 0 ? cx + 1 << 4 : cx << 4) - a.x) / d.x, tz = Math.abs(d.z) < 1e-9 ? 9 : ((d.z > 0 ? cz + 1 << 4 : cz << 4) - a.z) / d.z;
            t = Math.max(t + 1e-6, Math.min(tx, tz));
            if (t >= 1) return b;
        }
    }
    /** Nothing in the way, as far as that can be known. */
    public static boolean clear(ServerLevel lv, Vec3 a, Vec3 b, Entity looker) {
        return loaded(lv, a, b) == b && lv.clip(new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, looker)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    // ------------------------------------------------------------------ rounds whose flight is counted without a missile entity
    private static final Map<Object, Guide> ROLLED = new WeakHashMap<>();
    /** Call every tick of the flight. Where this shot, now at pos, really flies: the middle of the target, beside it when it is one of those that miss, or a flare. Warns an aircraft like any other missile. */
    public static Vec3 aim(Object shot, Vec3 pos, double speed, Entity target) { return aim(shot, pos, speed, target, 1.0); }
    /** missMul > 1 increases miss chance (e.g. eastern Stolb battery 1.5x miss/decoy rate). */
    public static Vec3 aim(Object shot, Vec3 pos, double speed, Entity target, double missMul) {
        Guide g = ROLLED.computeIfAbsent(shot, k -> {
            Guide n = new Guide(target.level(), null, target, new Vec3(0, 0, 1), missMul);
            if (aircraft(target)) Threats.launched(target, n);
            return n;
        });
        g.pos = pos; g.speed = speed; g.told = target.level().getGameTime();
        if (g.fooled()) {
            Entity f = target.level().getEntity(g.flare);
            if (f != null) g.last = f.position();
            return g.last == null ? pos : g.last;   // burnt out: it goes on to where the flare was
        }
        return target.getBoundingBox().getCenter().add(g.dud ? g.side : Vec3.ZERO);
    }
    public static boolean misses(Object shot) { Guide g = ROLLED.get(shot); return g != null && (g.dud || g.fooled()); }

    private static Vec3 beside(Entity target, Vec3 dir) {
        RandomSource r = target.level().random;
        Vec3 any = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5), side = any.subtract(dir.scale(any.dot(dir)));
        if (side.lengthSqr() < 1e-4) side = new Vec3(0, 1, 0);
        return side.normalize().scale(8 + target.getBbWidth() / 2);
    }

    // ------------------------------------------------------------------ guidance
    /** Steers one missile at one aircraft. Kept by the missile, on the server. self is null for a round without an entity: then pos, speed and told say where it is. */
    public static final class Guide {
        private final Entity self;
        private final net.minecraft.world.level.Level level;
        private Vec3 pos = Vec3.ZERO; private double speed; private long told;
        public final int target;
        public final boolean dud;   // misses by itself
        private final Vec3 side;
        int flare = -1, decoys;
        private boolean lost;
        private Vec3 last, vel = Vec3.ZERO;

        private Guide(net.minecraft.world.level.Level level, Entity self, Entity target, Vec3 dir) {
            this(level, self, target, dir, 1.0);
        }
        private Guide(net.minecraft.world.level.Level level, Entity self, Entity target, Vec3 dir, double missMul) {
            this.level = level; this.self = self; this.target = target.getId();
            dud = target.level().random.nextDouble() < Math.min(0.95, missChance(target) * Math.max(0.0, missMul));
            side = beside(target, dir);
        }
        public boolean lost() { return lost; }
        public boolean fooled() { return flare >= 0; }
        boolean gone() { return self != null ? self.isRemoved() : level.getGameTime() - told > 3; }
        double distance(Entity e) { return (self != null ? self.position() : pos).distanceTo(e.position()); }
        double speed() { return self != null ? self.getDeltaMovement().length() : speed; }
        Entity prey() { return level.getEntity(target); }

        /** The new flight direction (length 1), at most turn degrees away from dir. */
        public Vec3 steer(Vec3 dir, double speed, double turn) {
            Entity t = level.getEntity(fooled() ? flare : target);
            if (lost || t == null || !t.isAlive()) { lost = true; return dir; }
            Vec3 c = t.getBoundingBox().getCenter();
            if (last != null && c.distanceToSqr(last) < 144) vel = vel.scale(0.5).add(c.subtract(last).scale(0.5));
            last = c;
            Vec3 rel = c.add(dud && !fooled() ? side : Vec3.ZERO).subtract(self.position());
            double d = rel.length();
            if (d < 1e-3) return dir;
            if (d < 45 && rel.dot(dir) < 0) { lost = true; return dir; }   // flown past: it does not come back
            Vec3 want = rel.add(vel.scale(Math.min(12, d / Math.max(0.5, speed)))).normalize();
            double a = Math.acos(Math.max(-1, Math.min(1, want.dot(dir)))), max = Math.toRadians(turn);
            if (a <= max) return want;
            double k = max / a, s = Math.sin(a);
            if (s < 1e-4) return dir;
            return dir.scale(Math.sin((1 - k) * a) / s).add(want.scale(Math.sin(k * a) / s)).normalize();
        }
        /** The aircraft when the step from a to b comes close enough to burst, else null. */
        public Entity caught(Vec3 a, Vec3 b, double fuze) {
            Entity t = prey();
            if (dud || fooled() || t == null || !t.isAlive()) return null;
            Vec3 c = t.getBoundingBox().getCenter(), d = b.subtract(a);
            double k = d.lengthSqr() < 1e-6 ? 0 : Math.max(0, Math.min(1, c.subtract(a).dot(d) / d.lengthSqr()));
            return a.add(d.scale(k)).distanceTo(c) < fuze + t.getBbWidth() / 2 ? t : null;
        }
    }
    /** A guide for a missile that leaves now, or null when that is no aircraft. The one in the target is warned. */
    public static Guide guide(Entity missile, Entity target, Vec3 dir) {
        Entity r = target == null ? null : Dmg.root(target);
        if (r == null || missile.level().isClientSide || !aircraft(r)) return null;
        Guide g = new Guide(missile.level(), missile, r, dir.normalize());
        Threats.launched(r, g);
        return g;
    }

    /** What hit does to an aircraft. */
    public static void strike(ServerLevel lv, Entity missile, UUID owner, Entity target) {
        Player shooter = owner == null ? null : lv.getPlayerByUUID(owner);
        if (friend(shooter, target) || Hooks.protectedArea.is(lv, target.blockPosition())) return;
        target.hurt(lv.damageSources().explosion(missile, shooter), DAMAGE);
    }
}
