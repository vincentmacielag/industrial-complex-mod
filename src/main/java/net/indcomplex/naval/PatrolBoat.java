/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Fast patrol boat: driver, bow gunner on a mounted machine gun, two passengers. */
public class PatrolBoat extends ShipBase {
    private int fireCooldown;
    private int shotsSinceAmmo;
    /** client: recoil kick 0..1 for the gun model */
    public float recoil, prevRecoil;
    public float gunYaw, gunPitch, prevGunYaw, prevGunPitch;

    public PatrolBoat(EntityType<? extends PatrolBoat> type, Level level) { super(type, level); }

    @Override public float maxHealth() { return 80; }
    public static final double K = 2.0;
    @Override public double maxSpeed() { return 0.78; }
    @Override public double accel() { return 0.032; }
    @Override public double turnRate() { return 4.6; }
    @Override protected double draft() { return 0.45 * K; }
    @Override public int maxSeats() { return 4; }
    @Override protected double halfLength() { return 3.2 * K; }
    @Override public float hornPitch() { return 1.25f; }
    @Override public Item shipItem() { return Naval.PATROL_BOAT_ITEM.get(); }
    @Override protected int wreckPlates() { return 4; }

    /** seats: 0 driver (cabin, right), 1 gunner (bow), 2 co-pilot (cabin, left), 3 aft bench. Blocks, model space. */
    @Override protected Vec3 seatOffset(int i) {
        return (switch (i) {
            case 0 -> new Vec3(-0.30, 1.05, -0.95);
            case 1 -> new Vec3(0, 1.0, 1.45);
            case 2 -> new Vec3(0.55, 1.05, -0.95);
            default -> new Vec3(0, 1.0, -2.55);
        }).scale(K);
    }

    public boolean isGunner(Entity e) { return getPassengers().indexOf(e) == 1; }

    // ---------------------------------------------------------------- mounted gun
    public Vec3 muzzle() {
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        return position().add(new Vec3(0, 1.75, 2.45).scale(K).yRot((float) yr));
    }

    public void fire(ServerPlayer gunner) {
        if (fireCooldown > 0 || !isGunner(gunner) || !(level() instanceof ServerLevel sl)) return;
        // ammo: indcomplex:rifle_ammo if that item exists; one round per 4 shots; creative is free
        Item ammo = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", "rifle_ammo")).orElse(null);
        if (ammo != null && !gunner.getAbilities().instabuild) {
            if (shotsSinceAmmo <= 0) {
                int slot = -1;
                for (int i = 0; i < gunner.getInventory().getContainerSize(); i++)
                    if (gunner.getInventory().getItem(i).is(ammo)) { slot = i; break; }
                if (slot < 0) {
                    gunner.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_ammo", "Out of rifle ammo"), true);
                    fireCooldown = 10;
                    return;
                }
                gunner.getInventory().getItem(slot).shrink(1);
                shotsSinceAmmo = 4;
            }
            shotsSinceAmmo--;
        }
        fireCooldown = 2;
        Vec3 from = muzzle();
        Vec3 dir = gunner.getLookAngle();
        // recompute muzzle along the aim so tracers start at the barrel tip
        from = from.add(dir.scale(1.6 * K));
        Vec3 to = from.add(dir.scale(120));
        BlockHitResult bh = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? to : bh.getLocation();
        AABB box = new AABB(from, end).inflate(1.0);
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(gunner, from, end, box,
                e -> e.isPickable() && !e.isSpectator() && e != this && !hasPassenger(e) && e != gunner, 8100.0);
        if (eh != null) {
            end = eh.getLocation();
            Entity t = eh.getEntity();
            DamageSource src = sl.damageSources().playerAttack(gunner);
            t.hurt(src, net.indcomplex.core.Dmg.gun(7.0f, true));
            if (t instanceof LivingEntity le) le.invulnerableTime = 0;
            sl.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 4, 0.1, 0.1, 0.1, 0.1);
        } else if (bh.getType() != HitResult.Type.MISS) {
            sl.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.01);
        }
        // tracer: orange dust dots along the path
        double len = end.subtract(from).length();
        Vec3 step = end.subtract(from).normalize();
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.75f, 0.2f), 0.7f);
        for (double d = 1.0; d < len; d += 1.4) {
            Vec3 p = from.add(step.scale(d));
            sl.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        sl.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 2, 0.05, 0.05, 0.05, 0.01);
        sl.playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.2f, 1.1f + random.nextFloat() * 0.15f);
        level().broadcastEntityEvent(this, (byte) 9);
    }

    @Override public void handleEntityEvent(byte id) {
        if (id == 9) recoil = 1f; else super.handleEntityEvent(id);
    }

    @Override public void tick() {
        if (fireCooldown > 0) fireCooldown--;
        super.tick();
    }

    @Override protected void clientTick() {
        super.clientTick();
        prevRecoil = recoil; recoil = Math.max(0, recoil - 0.18f);
        prevGunYaw = gunYaw; prevGunPitch = gunPitch;
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : null;
        if (g != null) {
            gunYaw = Mth.wrapDegrees(g.getYRot() - getYRot());
            gunPitch = Mth.clamp(g.getXRot(), -25f, 45f);
        } else { gunYaw *= 0.9f; gunPitch *= 0.9f; }
        // keep gunYaw continuous for lerping
        float d = gunYaw - prevGunYaw;
        if (d > 180) prevGunYaw += 360; else if (d < -180) prevGunYaw -= 360;
    }
}
