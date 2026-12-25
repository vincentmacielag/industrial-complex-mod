/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.entity.PartEntity;

/** One ~3 m hit segment of a car. Forwards shots and clicks to the train with the car number. */
public class TrainPart extends PartEntity<TrainEntity> {
    public int car, idx; public boolean active;
    private static final EntityDimensions SIZE = EntityDimensions.scalable(2.8f, 3.6f);
    public TrainPart(TrainEntity parent, int idx) { super(parent); this.idx = idx; refreshDimensions(); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return active && !getParent().isRemoved(); }
    @Override public boolean hurt(DamageSource s, float a) { return active && !isInvulnerableTo(s) && getParent().hurtPart(this, s, a); }
    @Override public InteractionResult interact(Player p, InteractionHand h) { return getParent().interactPart(this, p, h); }
    @Override public boolean is(Entity e) { return this == e || getParent() == e; }
    @Override public ItemStack getPickResult() { return ItemStack.EMPTY; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public EntityDimensions getDimensions(Pose p) { return SIZE; }
    @Override public boolean shouldBeSaved() { return false; }
}
