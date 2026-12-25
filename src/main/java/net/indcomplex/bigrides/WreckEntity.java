/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** The wreck you see on the sea bed. Scenery only: never saved, nothing to hit. */
public class WreckEntity extends Entity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(WreckEntity.class, EntityDataSerializers.INT);
    int spot;

    public WreckEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }

    public int kind() { return entityData.get(KIND); }
    void setKind(int k) { entityData.set(KIND, k); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(KIND, 0); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldBeSaved() { return false; }
}
