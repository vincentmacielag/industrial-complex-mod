/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Visual-only trolley + spreader that works the container ship while it is docked (placed on the port gantry crane's boom). */
public class CraneRig extends Entity {
    public static final int CYCLE = 640;
    public CraneRig(EntityType<?> type, Level level) { super(type, level); this.noPhysics = true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(40, 30, 40); }
    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount % 40 == 0) {
            boolean ship = false;
            for (NpcShip s : level().getEntitiesOfClass(NpcShip.class, getBoundingBox().inflate(60))) if (s.isDocked()) { ship = true; break; }
            if (!ship) discard();
        }
        if (!level().isClientSide) {
            int t = tickCount % CYCLE;
            if (t == (int) (CYCLE * 0.25) || t == (int) (CYCLE * 0.70))
                level().playSound(null, getX(), getY() - 6, getZ(), net.minecraft.sounds.SoundEvents.ANVIL_PLACE, net.minecraft.sounds.SoundSource.NEUTRAL, 0.7f, 0.5f);
        }
    }
}
