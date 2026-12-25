/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

import java.util.ArrayList;
import java.util.List;

/** Delivery drone: flies in over the pad, lands, drops the crate into the pad's inventory, flies off. */
public class CargoDroneEntity extends Entity {
    static final EntityDataAccessor<Boolean> D_CRATE = SynchedEntityData.defineId(CargoDroneEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Integer> D_PHASE = SynchedEntityData.defineId(CargoDroneEntity.class, EntityDataSerializers.INT);
    public static final int APPROACH = 0, DESCEND = 1, LANDED = 2, ASCEND = 3, DEPART = 4;

    public BlockPos pad;
    public Vec3 home = Vec3.ZERO;
    public final List<ItemStack> cargo = new ArrayList<>();
    private int timer;
    public float speedMul = 1f;
    public boolean pickup;
    private boolean released;
    public void setNoCrate() { entityData.set(D_CRATE, false); }

    public CargoDroneEntity(EntityType<?> type, Level level) { super(type, level); noPhysics = true; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(D_CRATE, true).define(D_PHASE, 0); }
    public boolean hasCrate() { return entityData.get(D_CRATE); }
    public int phase() { return entityData.get(D_PHASE); }
    private void phase(int p) { entityData.set(D_PHASE, p); timer = 0; }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean isNoGravity() { return true; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(2.5); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return; // positions arrive from the server
        if (pad == null) { discard(); return; }
        Vec3 hover = new Vec3(pad.getX() + .5, pad.getY() + 11, pad.getZ() + .5);
        Vec3 land = new Vec3(pad.getX() + .5, pad.getY() + 0.28 + 0.1, pad.getZ() + .5);
        Vec3 target = switch (phase()) {
            case APPROACH -> hover;
            case DESCEND, LANDED -> land;
            case ASCEND -> hover;
            default -> home;
        };
        if (phase() == LANDED) {
            setDeltaMovement(Vec3.ZERO);
            timer++;
            if (timer == 18 && pickup) entityData.set(D_CRATE, true);
            else if (timer == 18 && hasCrate()) deliver();
            if (timer > 45) phase(ASCEND);
            return;
        }
        Vec3 to = target.subtract(position());
        double dist = to.length();
        double max = switch (phase()) { case APPROACH -> 0.75; case DESCEND -> 0.22; case ASCEND -> 0.2; default -> 0.8; };
        max *= speedMul;
        double step = Math.min(max, Math.max(0.04, dist * 0.12));
        Vec3 v = dist < 0.08 ? Vec3.ZERO : to.scale(step / dist);
        setDeltaMovement(getDeltaMovement().scale(0.55).add(v.scale(0.45)));
        setPos(position().add(getDeltaMovement()));
        Vec3 dm = getDeltaMovement();
        if (dm.horizontalDistanceSqr() > 1e-4) setYRot((float) (Math.toDegrees(Math.atan2(-dm.x, dm.z))));
        if (dist < 0.3 || (phase() == APPROACH && dist < 1.2)) {
            switch (phase()) {
                case APPROACH -> phase(DESCEND);
                case DESCEND -> { phase(LANDED); }
                case ASCEND -> phase(DEPART);
                default -> { discard(); }
            }
        }
        if (phase() == DEPART && position().distanceToSqr(home) < 4) discard();
        if (tickCount > 20 * 90) discard();
    }

    private void deliver() {
        ServerLevel sl = (ServerLevel) level();
        entityData.set(D_CRATE, false);
        BlockPos p = pad;
        if (sl.getBlockEntity(p) instanceof DronePadBE be) {
            InvWrapper w = new InvWrapper(be);
            for (ItemStack s : cargo) {
                ItemStack rem = ItemHandlerHelper.insertItem(w, s, false);
                if (!rem.isEmpty()) drop(sl, p, rem);
            }
            be.sync();
        } else for (ItemStack s : cargo) drop(sl, p, s);
        cargo.clear();
        sl.playSound(null, p, ModSounds.MACHINE_DONE.get(), SoundSource.BLOCKS, 0.9f, 1.2f);
        sl.sendParticles(ParticleTypes.POOF, p.getX() + .5, p.getY() + .4, p.getZ() + .5, 8, .3, .1, .3, .02);
        if (sl.getBlockEntity(p) instanceof DronePadBE be && be.owner != null && sl.getPlayerByUUID(be.owner) != null)
            sl.getPlayerByUUID(be.owner).displayClientMessage(net.minecraft.network.chat.Component.translatable("message.indcomplex.drone_arrived"), true);
    }

    /** Cargo on the floor never times out, burns or blows up. */
    private static void drop(ServerLevel sl, BlockPos p, ItemStack s) {
        ItemEntity e = new ItemEntity(sl, p.getX() + .5, p.getY() + 1.0, p.getZ() + .5, s);
        e.setUnlimitedLifetime(); e.setInvulnerable(true);
        sl.addFreshEntity(e);
    }

    @Override public void remove(RemovalReason reason) {
        if (!level().isClientSide && pad != null && !released && level().getBlockEntity(pad) instanceof DronePadBE be) { released = true; be.inbound = Math.max(0, be.inbound - 1); be.sync(); }
        if (!level().isClientSide && reason.shouldDestroy() && !cargo.isEmpty()) {
            for (ItemStack s : cargo) {
                ItemEntity e = s.isEmpty() ? null : spawnAtLocation(s.copy());
                if (e != null) { e.setUnlimitedLifetime(); e.setInvulnerable(true); }
            }
            cargo.clear();
        }
        super.remove(reason);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        pad = tag.contains("pad") ? BlockPos.of(tag.getLong("pad")) : null;
        home = new Vec3(tag.getDouble("hx"), tag.getDouble("hy"), tag.getDouble("hz"));
        pickup = tag.getBoolean("pickup"); entityData.set(D_CRATE, tag.getBoolean("crate")); speedMul = tag.contains("spd") ? tag.getFloat("spd") : 1f;
        entityData.set(D_PHASE, tag.getInt("phase"));
        cargo.clear();
        ListTag l = tag.getList("cargo", 10);
        for (int i = 0; i < l.size(); i++) cargo.add(ItemStack.parse(registryAccess(), l.getCompound(i)).orElse(ItemStack.EMPTY));
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (pad != null) tag.putLong("pad", pad.asLong());
        tag.putDouble("hx", home.x); tag.putDouble("hy", home.y); tag.putDouble("hz", home.z);
        tag.putBoolean("crate", hasCrate()); tag.putFloat("spd", speedMul); tag.putBoolean("pickup", pickup);
        tag.putInt("phase", phase());
        ListTag l = new ListTag();
        for (ItemStack s : cargo) if (!s.isEmpty()) l.add(s.save(registryAccess()));
        tag.put("cargo", l);
    }
}
