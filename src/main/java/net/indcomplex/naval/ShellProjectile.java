/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Naval shell / rocket: an arcing projectile with a smoke trail. Hits ships (hull damage), splashes in water, never breaks blocks at sea. */
public class ShellProjectile extends Entity {
    public static final int SHELL = 0, ROCKET = 1;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ShellProjectile.class, EntityDataSerializers.INT);

    public String faction = "";
    public UUID shooter;          // player who fired it (gunboat gunner), may be null
    public UUID fromShip;
    public float damage = 32f;
    public double gravity = 0.03;
    public boolean flak;          // 043: front gun of a big ship, bursts beside aircraft and missiles
    private int life;

    public ShellProjectile(EntityType<? extends ShellProjectile> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public int kind() { return entityData.get(KIND); }
    public void setKind(int k) { entityData.set(KIND, k); gravity = k == ROCKET ? 0.008 : 0.03; damage = k == ROCKET ? 45f : 32f; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(KIND, SHELL); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 300 * 300; }

    @Override public void tick() {
        super.tick();
        life++;
        Vec3 v = getDeltaMovement();
        Vec3 from = position(), to = from.add(v);
        if (!level().isClientSide) {
            if (life > 500 || getY() < -70) { discard(); return; }
            if (resolve(from, to)) return;
        } else {
            net.indcomplex.naval.NavalWar.trail(this);
        }
        setPos(to);
        setDeltaMovement(v.x, v.y - gravity, v.z);
        double h = v.horizontalDistance();
        setYRot((float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Mth.atan2(-v.y, h) * Mth.RAD_TO_DEG));
        yRotO = getYRot(); xRotO = getXRot();
    }

    private double waterTop(double x, double y, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        var fs = level().getFluidState(p);
        if (!fs.is(FluidTags.WATER)) return Double.NaN;
        return p.getY() + fs.getHeight(level(), p);
    }

    /** Collision test over this tick's segment. Returns true if the shell was consumed. */
    private boolean resolve(Vec3 from, Vec3 to) {
        ServerLevel sl = (ServerLevel) level();
        // ships (oriented hull test)
        AABB box = new AABB(from, to).inflate(48, 14, 48);
        List<ShipBase> ships = sl.getEntitiesOfClass(ShipBase.class, box);
        for (int k = 1; k <= 4; k++) {
            Vec3 p = from.lerp(to, k / 4.0);
            for (ShipBase s : ships) {
                if (s instanceof NpcShip || s.isRemoved()) continue;
                if (s.getUUID().equals(fromShip)) continue;
                String f = NavalWar.factionOf(s);
                if (f != null && f.equals(faction)) continue;
                if (s instanceof WarShip w) { if (w.sinking() || !w.shellHit(p)) continue; }
                else if (s.geo() != null ? DeckPhysics.distToHull(s, p) > 0.3 : !s.getBoundingBox().inflate(0.3).contains(p)) continue;
                setPos(p);
                hitShip(sl, s, p);
                return true;
            }
        }
        if (flak) for (Entity e : sl.getEntities(this, new AABB(from, to).inflate(4), x -> (ShipOps.flies(x) || ShipOps.missile(x)) && !x.isRemoved())) {   // 043
            Vec3 c = e.getBoundingBox().getCenter();
            double t = Mth.clamp(c.subtract(from).dot(to.subtract(from)) / Math.max(1e-6, to.distanceToSqr(from)), 0, 1);
            if (from.lerp(to, t).distanceTo(c) > 2.5 + e.getBbWidth() / 2) continue;
            boolean safe = false;
            for (Entity q : e.getIndirectPassengers()) if (q instanceof net.minecraft.world.entity.player.Player w) safe |= !NavyRules.fair(sl.getServer(), shooter, w.getUUID()).isEmpty();
            UUID by = ShipOps.shotBy(e);
            if (safe || by != null && NavyRules.friend(sl.getServer(), shooter, by)) continue;
            setPos(c); blast(sl, c, 1f, false); FleetMissile.kill(sl, e, dmg() * 1.4f, shooter); discard();
            return true;
        }
        // water
        for (int k = 1; k <= 2; k++) {
            Vec3 p = from.lerp(to, k / 2.0);
            double top = waterTop(p.x, p.y, p.z);
            if (!Double.isNaN(top) && p.y <= top + 0.001) { splash(sl, p.x, top, p.z); discard(); return true; }
        }
        // blocks
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (bh.getType() != HitResult.Type.MISS) {
            Vec3 p = bh.getLocation();
            double top = waterTop(p.x, p.y + 0.01, p.z);
            if (!Double.isNaN(top)) { splash(sl, p.x, top, p.z); discard(); return true; }
            land(sl, p);
            discard();
            return true;
        }
        // other entities (players, animals ...)
        var eh = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(sl, this, from, to, new AABB(from, to).inflate(0.5),
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive() && !spared(sl, e) && !(e.getVehicle() instanceof ShipBase sb && faction.equals(NavalWar.factionOf(sb))));
        if (eh != null) { setPos(eh.getLocation()); blast(sl, eh.getLocation(), 1.0f, true); discard(); return true; }
        return false;
    }

    private void hitShip(ServerLevel sl, ShipBase s, Vec3 p) {
        if (s instanceof FleetShip f) f.takeHitAt(dmg(), p, faction, shooter);
        else s.takeShellHit(dmg(), faction, shooter);
        blast(sl, p, 1.0f, true);
        discard();
    }

    private void land(ServerLevel sl, Vec3 p) {
        BlockPos bp = BlockPos.containing(p);
        boolean prot = net.indcomplex.core.Hooks.protectedArea.is(sl, bp);
        boolean grief = !prot && sl.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING);
        blast(sl, p, 1.0f, true);
        if (grief) sl.explode(this, source(sl), new net.minecraft.world.level.ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(net.minecraft.world.level.Explosion x, Entity e) { return !spared(sl, e); }
        }, p.x, p.y, p.z, kind() == ROCKET ? 2.2f : 1.8f, false, Level.ExplosionInteraction.MOB);
    }
    boolean spared(ServerLevel sl, Entity e) { return shooter != null && e instanceof net.minecraft.world.entity.player.Player p && !NavyRules.fair(sl.getServer(), shooter, p.getUUID()).isEmpty(); }
    private net.minecraft.world.damagesource.DamageSource source(ServerLevel sl) {
        Entity by = shooter == null ? null : sl.getPlayerByUUID(shooter);
        return sl.damageSources().explosion(by == null ? null : this, by);
    }

    private float dmg() { return net.indcomplex.core.Dmg.gun(damage, shooter != null); }

    /** Fireball, smoke, sound and splash damage to living things nearby (no block damage). */
    private void blast(ServerLevel sl, Vec3 p, float scale, boolean damageEntities) {
        NavalWar.fx(sl, ParticleTypes.EXPLOSION_EMITTER, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        NavalWar.fx(sl, ParticleTypes.FLAME, p.x, p.y, p.z, 26, 0.9, 0.7, 0.9, 0.12);
        NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.5, p.z, 22, 1.0, 0.8, 1.0, 0.06);
        NavalWar.fx(sl, ParticleTypes.LAVA, p.x, p.y, p.z, 8, 0.6, 0.4, 0.6, 0.2);
        sl.playSound(null, p.x, p.y, p.z, net.indcomplex.core.ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, 3.0f, 1.0f + random.nextFloat() * 0.2f);
        if (!damageEntities) return;
        double r = kind() == ROCKET ? 5.0 : 4.0;
        for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(r))) {
            if (le.getVehicle() instanceof ShipBase sb && faction.equals(NavalWar.factionOf(sb))) continue;
            double d = le.position().add(0, le.getBbHeight() * 0.5, 0).distanceTo(p);
            if (d > r || spared(sl, le)) continue;
            le.hurt(source(sl), (float) (dmg() * 0.7 * (1 - d / r)));
        }
    }

    /** Tall white water column. */
    private void splash(ServerLevel sl, double x, double y, double z) {
        for (int h = 0; h < 9; h++) {
            double w = h < 2 ? 0.9 : 0.5 + (h > 6 ? 0.3 : 0);
            NavalWar.fx(sl, ParticleTypes.SPLASH, x, y + h, z, 14, w, 0.3, w, 0.2);
            NavalWar.fx(sl, ParticleTypes.CLOUD, x, y + h + 0.3, z, h > 5 ? 3 : 2, w * 0.5, 0.2, w * 0.5, 0.02);
        }
        NavalWar.fx(sl, ParticleTypes.FALLING_WATER, x, y + 8, z, 20, 1.0, 0.4, 1.0, 0.0);
        NavalWar.fx(sl, ParticleTypes.BUBBLE_POP, x, y, z, 12, 1.4, 0.1, 1.4, 0.05);
        sl.playSound(null, x, y, z, SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 3.5f, 0.6f);
        sl.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8f, 1.6f);
    }
}
