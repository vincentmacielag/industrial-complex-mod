/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tank;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** Front/rear hull segment so shots, clicks and the hotwire work along the whole 8 m hull. Forwards everything to the tank. */
public class TankPart extends PartEntity<TankEntity> {
    private final EntityDimensions size = EntityDimensions.fixed(3.0f, 2.2f);

    public TankPart(TankEntity parent) { super(parent); refreshDimensions(); }

    @Override public EntityDimensions getDimensions(Pose pose) { return size; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return !getParent().isRemoved(); }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean hurt(DamageSource s, float amount) { return !isInvulnerableTo(s) && getParent().hurt(s, amount); }
    @Override public InteractionResult interactAt(Player p, Vec3 v, InteractionHand h) { return getParent().interactAt(p, v, h); }
    @Override public InteractionResult interact(Player p, InteractionHand h) { return InteractionResult.PASS; }
    @Override public boolean is(Entity e) { return this == e || getParent() == e; }
    @Override public boolean isInvulnerableTo(DamageSource s) { return false; }
}
