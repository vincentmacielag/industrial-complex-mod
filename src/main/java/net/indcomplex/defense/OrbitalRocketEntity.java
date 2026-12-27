/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** The orbital rocket in flight: short hold-down after ignition, then accelerates straight up and delivers its payload. */
public class OrbitalRocketEntity extends Entity {
    public static final int HOLD = 24;
    private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(OrbitalRocketEntity.class, EntityDataSerializers.INT);
    private ItemStack payload = ItemStack.EMPTY;
    private UUID owner;
    public UUID owner() { return owner; }
    private double startY, ceiling;

    public OrbitalRocketEntity(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(ItemStack payload, UUID owner) {
        this.payload = payload; this.owner = owner;
        startY = getY();
        ceiling = Math.max(400, startY + 340);
    }

    /** Flight age in ticks since ignition. */
    public int flightAge() { return entityData.get(AGE); }
    public double heightAboveStart() { return getY() - startY; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(AGE, 0); }
    @Override public boolean isPickable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 2000 * 2000; }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(6).expandTowards(0, -30, 0); }

    public static double speedAt(int age) { return Math.min(4.2, Math.max(0, age - HOLD) * 0.018); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) { clientEffects(); return; }
        ServerLevel sl = (ServerLevel) level();
        int age = flightAge() + 1;
        entityData.set(AGE, age);
        ChunkPos cp = new ChunkPos(blockPosition());
        sl.getChunkSource().addRegionTicket(TacticalMissileEntity.TICKET, cp, 3, cp);
        if (age > HOLD) setPos(getX(), getY() + speedAt(age), getZ());
        if (age > HOLD && age % 20 == 0) sl.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_BLAST_FAR, SoundSource.AMBIENT, 14f, 0.5f);
        // scorch things right under the engines while it is low
        if (age < HOLD + 40) {
            for (Entity e : sl.getEntities(this, getBoundingBox().inflate(6, 0, 6).setMinY(getY() - 12).setMaxY(getY() + 2), x -> x.isAlive()))
                { e.igniteForSeconds(4); e.hurt(sl.damageSources().inFire(), 4f); }
        }
        if (getY() >= ceiling) orbit(sl);
    }

    private void orbit(ServerLevel sl) {
        ServerPlayer sp = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        String perk = payload.isEmpty() ? null : Perks.perkFor(payload.getItem());
        if (owner != null && perk != null) {
            Perks.get(sl.getServer()).add(owner, perk);
            if (sp != null) Perks.sync(sp);
        }
        if (sp != null) {
            if (payload.isEmpty()) sp.sendSystemMessage(Component.literal("The rocket reached orbit with no payload aboard."));
            else {
                sp.sendSystemMessage(Component.literal("Orbit reached! " + payload.getHoverName().getString() + " deployed."
                        + (perk != null ? " Perk unlocked: " + perk + "." : "")));
                Hooks.payloadOrbited.onOrbit(sp, payload.copy());
            }
            sl.playSound(null, sp.blockPosition(), ModSounds.CONTRACT_WIN.get(), SoundSource.PLAYERS, 1f, 1f);
        }
        sl.sendParticles(ParticleTypes.FIREWORK, getX(), getY(), getZ(), 60, 2, 2, 2, 0.15);
        discard();
    }

    private void clientEffects() {
        int age = flightAge();
        if (age <= 0) return;
        double alt = heightAboveStart();
        double speed = speedAt(age);
        // exhaust plume + smoke column behind the engines (3.6 m wide stage)
        int n = age <= HOLD ? 10 : 16;
        for (int i = 0; i < n; i++) {
            double ox = (random.nextDouble() - .5) * 3.2, oz = (random.nextDouble() - .5) * 3.2;
            level().addParticle(ParticleTypes.FLAME, true, getX() + ox * 0.6, getY() + 0.5 - random.nextDouble() * (3 + speed * 3), getZ() + oz * 0.6,
                    ox * 0.03, -0.35 - speed * 0.3, oz * 0.03);
        }
        for (int i = 0; i < (age <= HOLD ? 12 : 8); i++) {
            double ox = (random.nextDouble() - .5) * 3.0, oz = (random.nextDouble() - .5) * 3.0;
            level().addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, getX() + ox, getY() - 3 - speed * 3, getZ() + oz, ox * 0.02, 0.0, oz * 0.02);
            level().addParticle(ParticleTypes.LARGE_SMOKE, true, getX() + ox, getY() - 1 - speed * 2, getZ() + oz, ox * 0.05, -0.05, oz * 0.05);
        }
        // ground blast: clouds roll outward along the ground while the rocket is low
        if (alt < 90) {
            int c = alt < 15 ? 30 : 12;
            double gy = getY() - alt + 0.6;
            for (int i = 0; i < c; i++) {
                double a = random.nextDouble() * Math.PI * 2, v = 0.4 + random.nextDouble() * 0.8;
                level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, getX() + Math.cos(a) * 3, gy, getZ() + Math.sin(a) * 3, Math.cos(a) * v, 0.01 + random.nextDouble() * 0.06, Math.sin(a) * v);
                if (i % 2 == 0) level().addParticle(ParticleTypes.CLOUD, true, getX() + Math.cos(a) * 3, gy + 0.3, getZ() + Math.sin(a) * 3, Math.cos(a) * v * 1.4, 0.04, Math.sin(a) * v * 1.4);
            }
            if (alt < 20) for (int i = 0; i < 3; i++) level().addParticle(ParticleTypes.LAVA, true, getX() + (random.nextDouble() - .5) * 6, gy, getZ() + (random.nextDouble() - .5) * 6, 0, 0.1, 0);
        }
    }

    @Override protected void readAdditionalSaveData(CompoundTag t) {
        payload = t.contains("payload") ? ItemStack.parseOptional(registryAccess(), t.getCompound("payload")) : ItemStack.EMPTY;
        if (t.hasUUID("owner")) owner = t.getUUID("owner");
        startY = t.getDouble("startY"); ceiling = t.getDouble("ceiling"); entityData.set(AGE, t.getInt("age"));
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        if (!payload.isEmpty()) t.put("payload", payload.save(registryAccess()));
        if (owner != null) t.putUUID("owner", owner);
        t.putDouble("startY", startY); t.putDouble("ceiling", ceiling); t.putInt("age", flightAge());
    }
}
