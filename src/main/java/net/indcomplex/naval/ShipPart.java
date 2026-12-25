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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * One hit segment of a real-size ship (a hull slice, a deckhouse, a container stack). It follows the ship's pose every tick on
 * both sides, is what bullets / arrows / clicks touch, and hands damage and interaction to the ship. It does NOT collide:
 * walking on decks is done by {@link DeckPhysics} in the ship's own frame, so the server never rubber-bands players against a
 * lagging copy of the hull.
 */
public class ShipPart extends PartEntity<ShipBase> {
    private boolean active;

    public ShipPart(ShipBase parent) { super(parent); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldBeSaved() { return false; }

    public void place(AABB box) { active = true; setBoundingBox(box); setPosRaw(box.getCenter().x, box.minY, box.getCenter().z); }
    public void disable() {
        if (!active) return;
        active = false;
        ShipBase p = getParent();
        setBoundingBox(new AABB(p.getX(), p.getY() - 500, p.getZ(), p.getX(), p.getY() - 500, p.getZ()));
    }
    public boolean active() { return active; }

    @Override public boolean isPickable() { return active && !getParent().isRemoved(); }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean hurt(DamageSource s, float amount) {
        if (isRemoved()) return false;
        if (!level().isClientSide)
            if (DeckPhysics.DBG) net.indcomplex.IndComplex.LOG.info("SHIPPART hit: {} dmg {} on hull part of ship #{} ({}) -> forwarded to the ship", s.getMsgId() + (s.getEntity() != null ? "/" + s.getEntity().getName().getString() : "") + (s.getDirectEntity() != null ? " via " + s.getDirectEntity().getType().builtInRegistryHolder().key().location().getPath() : ""), amount, getParent().getId(), getParent().getType().builtInRegistryHolder().key().location().getPath());
        return getParent().hurt(s, amount);
    }
    @Override public InteractionResult interact(Player player, InteractionHand hand) { return getParent().interact(player, hand); }
    @Override public ItemStack getPickResult() { return getParent().getPickResult(); }
    @Override public boolean isInvulnerableTo(DamageSource s) { return getParent().isInvulnerableTo(s); }
}
