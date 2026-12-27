/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Slow bulk freighter: bridge seats, 54-slot cargo hold, deck containers that show when the hold has cargo. */
public class CargoFreighter extends ShipBase {
    private static final EntityDataAccessor<Integer> STACKS = SynchedEntityData.defineId(CargoFreighter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> IN_DOORS = SynchedEntityData.defineId(CargoFreighter.class, EntityDataSerializers.LONG);
    public final net.indcomplex.naval.inside.Inside inside = new net.indcomplex.naval.inside.Inside(this);
    @Override public net.indcomplex.naval.inside.Inside inside() { return inside; }
    @Override public long inDoors() { return entityData.get(IN_DOORS); }
    @Override public void inDoors(long bits) { entityData.set(IN_DOORS, bits); }
    public final HoldContainer hold = new HoldContainer(this);
    /** client: crane/anchor idle animation phase */
    public float prevX, prevZ;

    public static final class HoldContainer extends SimpleContainer {
        private final CargoFreighter ship;
        HoldContainer(CargoFreighter s) { super(54); ship = s; addListener(c -> ship.updateStacks()); }
        @Override public boolean stillValid(Player p) { return !ship.isRemoved() && p.distanceToSqr(ship) < 14 * 14 * 1.0; }
        public int countItem(Item item) { int n = 0; for (int i = 0; i < getContainerSize(); i++) if (getItem(i).is(item)) n += getItem(i).getCount(); return n; }
        public int removeItem(Item item, int count) {
            int left = count;
            for (int i = 0; i < getContainerSize() && left > 0; i++) {
                ItemStack s = getItem(i);
                if (s.is(item)) { int t = Math.min(left, s.getCount()); s.shrink(t); left -= t; }
            }
            setChanged();
            return count - left;
        }
    }

    public CargoFreighter(EntityType<? extends CargoFreighter> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(STACKS, 0).define(IN_DOORS, 0L); }
    public int stacks() { return entityData.get(STACKS); }
    void updateStacks() {
        if (level().isClientSide) return;
        int used = 0;
        for (int i = 0; i < hold.getContainerSize(); i++) if (!hold.getItem(i).isEmpty()) used++;
        int s = used == 0 ? 0 : Math.min(4, 1 + (used - 1) / 6);
        if (s != stacks()) entityData.set(STACKS, s);
    }

    @Override public float maxHealth() { return 260; }
    @Override public double maxSpeed() { return 0.27; }
    @Override public double accel() { return 0.0055; }
    @Override public double turnRate() { return 1.25; }
    public static final double K = 1.0;
    @Override protected double draft() { return 2.8; }
    @Override public int maxSeats() { return 2; }
    @Override protected double halfLength() { return 25.0; }
    @Override public float hornPitch() { return 0.6f; }
    @Override public Item shipItem() { return Naval.CARGO_FREIGHTER_ITEM.get(); }
    @Override protected int wreckPlates() { return 12; }

    @Override protected Vec3 seatOffset(int i) { return new Vec3(i == 0 ? -1.2 : 1.2, 12.15, -13.0); }

    @Override public void tick() {
        super.tick();
        inside.tick();
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()) {
            int at = inside.looks(player);
            if (at <= net.indcomplex.naval.inside.Inside.NOTHING) return inside.use(player, hand, at);
        }
        return super.interact(player, hand);
    }

    @Override protected void onWreck(ServerLevel sl) { Containers.dropContents(sl, blockPosition(), hold); }

    @Override protected InteractionResult interactBoard(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive()) {
            // sneak + use = open the cargo hold (hatch)
            if (visSpeedServerSafe() > 0.06) {
                if (!level().isClientSide) player.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.hold_underway", "Slow down to open the hold"), true);
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
            if (!level().isClientSide && NavyRules.allowed(this, player)) {
                player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(MenuType.GENERIC_9x6, id, inv, hold, 6),
                        Component.translatableWithFallback("entity.indcomplex.cargo_freighter.hold", "Freighter Hold")));
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 0.8f, 0.7f);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.interactBoard(player, hand);
    }
    private double visSpeedServerSafe() { Vec3 d = position().subtract(xo, yo, zo); return Math.hypot(d.x, d.z); }

    private ShipGeo geoCache; private int geoKey = -1;
    @Override protected int partPool() { return 40; }
    @Override public ShipGeo geo() {
        int k = Math.min(4, stacks());
        if (geoCache == null || geoKey != k) { geoCache = ShipGeo.freighter(k); geoKey = k; }
        return geoCache;
    }
    @Override public boolean canBeCollidedWith() { return false; }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.put("Hold", hold.createTag(registryAccess()));
        inside.save(t);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Hold", 9)) hold.fromTag(t.getList("Hold", 10), registryAccess());
        updateStacks();
        inside.load(t);
    }
}
