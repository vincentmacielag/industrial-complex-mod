/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tank;

import net.indcomplex.core.Hooks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

public class TankShell extends Entity {
    public static final double GRAVITY = 0.012;
    private UUID tankId, gunnerId;
    private boolean npc;
    private String faction = "";
    private int life;
    public TankShell(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    public void setup(TankEntity tank, Entity gunner, Vec3 dir, double speed) {
        tankId = tank.getUUID(); gunnerId = gunner == null ? null : gunner.getUUID();
        npc = tank.isNpcDriven(); faction = tank.faction();
        setDeltaMovement(dir.normalize().scale(speed));
        orient(getDeltaMovement());
    }
    private void orient(Vec3 v) {
        setYRot((float) (Math.atan2(-v.x, v.z) * 57.2958)); setXRot((float) -(Math.asin(v.normalize().y) * 57.2958));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }

    @Override public void tick() {
        super.tick();
        life++;
        Vec3 v = getDeltaMovement();
        if (!level().isClientSide) {
            v = v.add(0, -GRAVITY, 0);
            setDeltaMovement(v);
            ServerLevel sl = (ServerLevel) level();
            Entity tank = tankId == null ? null : sl.getEntity(tankId);
            HitResult hr = ProjectileUtil.getHitResultOnMoveVector(this, e -> e.isPickable() && !e.isSpectator() && life > 1 && TankEntity.owner(e) != tank
                    && !(tank != null && e.getRootVehicle() == tank)
                    && !(npc && TankEntity.owner(e) instanceof TankEntity o && o.faction().equals(faction)));
            if (hr.getType() != HitResult.Type.MISS) { Vec3 p = net.indcomplex.core.Dmg.off(hr, 0.4); setPos(p.x, p.y, p.z); explode(tank); return; }
            if (life > 140 || !net.indcomplex.core.ChunkGate.has(sl, blockPosition())) { discard(); return; }
            setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
            orient(v);
        } else {
            for (int i = 0; i < 3; i++) level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.33 * i, getY() - v.y * 0.33 * i, getZ() - v.z * 0.33 * i, 0, 0, 0);
            level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.1, getY() - v.y * 0.1, getZ() - v.z * 0.1, 0, 0, 0);
            if (life > 1) orient(v);
        }
    }

    private void explode(Entity tank) {
        if (!(level() instanceof ServerLevel sl)) return;
        Entity gunner = gunnerId == null ? null : sl.getEntity(gunnerId);
        Entity cause = gunner != null ? gunner : tank;
        boolean blocks = !npc && Tank.blockDamage() && !Hooks.protectedArea.is(sl, blockPosition())
                && !(gunner instanceof net.minecraft.world.entity.player.Player pl && !Hooks.canBuild.can(pl, blockPosition()));
        final String fac = faction; final boolean isNpc = npc;
        final net.indcomplex.core.Dmg.Tracker dt = new net.indcomplex.core.Dmg.Tracker(!npc && gunner instanceof net.minecraft.world.entity.player.Player, gunner);
        ExplosionDamageCalculator calc = new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion ex, Entity e) {
                if (e == tank || (tank != null && (e.getRootVehicle() == tank || net.indcomplex.core.Dmg.root(e) == tank))) return false;
                if (isNpc) {
                    if (e instanceof ServerPlayer p) return TankEntity.hostileTo(p, fac, tank);
                    if (e instanceof TankEntity o && o.faction().equals(fac)) return false;
                }
                return dt.once(e);
            }
            @Override public float getEntityDamageAmount(Explosion ex, Entity e) { return dt.amount(ex, e, super.getEntityDamageAmount(ex, e)); }
            @Override public Optional<Float> getBlockExplosionResistance(Explosion ex, net.minecraft.world.level.BlockGetter g, BlockPos pos, BlockState st, FluidState fl) {
                if (g instanceof Level lv && Hooks.protectedArea.is(lv, pos)) return Optional.of(3600000f);
                return super.getBlockExplosionResistance(ex, g, pos, st, fl);
            }
        };
        DamageSource src = sl.damageSources().explosion(this, cause);
        sl.explode(this, src, calc, getX(), getY(), getZ(), 3.6f, false,
                blocks ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.5, getZ(), 18, 1.2, 0.8, 1.2, 0.05);
        discard();
    }
}
