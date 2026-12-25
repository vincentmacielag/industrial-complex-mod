/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** One hit/click segment along the length of a long vehicle; forwards everything to the parent. */
public class VehiclePart extends PartEntity<VehicleBase> {
    public final float off;
    private final EntityDimensions size;
    public VehiclePart(VehicleBase parent, float off, float w, float h) {
        super(parent);
        this.off = off; this.size = EntityDimensions.scalable(w, h); refreshDimensions();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean isPickable() { return !getParent().isRemoved(); }
    @Override public boolean hurt(DamageSource s, float a) { return !isInvulnerableTo(s) && getParent().hurt(s, a); }
    @Override public InteractionResult interact(Player p, InteractionHand h) { return getParent().interact(p, h); }
    @Override public InteractionResult interactAt(Player p, Vec3 v, InteractionHand h) { return getParent().interactAt(p, v, h); }
    @Override public boolean is(Entity e) { return this == e || getParent() == e; }
    @Override public ItemStack getPickResult() { return getParent().getPickResult(); }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public EntityDimensions getDimensions(Pose p) { return size; }
    @Override public boolean shouldBeSaved() { return false; }
}
