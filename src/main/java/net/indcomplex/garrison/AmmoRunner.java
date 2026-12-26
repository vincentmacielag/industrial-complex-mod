/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Hired ammo runner: takes ammo from the owner's dump and walks it to the emptiest device within 96 blocks of that dump. */
public class AmmoRunner extends PathfinderMob implements Staff {
    private UUID owner;
    private String rosterName = "";
    private final Payroll payroll = new Payroll();
    private BlockPos home, dumpPos, devPos;
    private ItemStack load = ItemStack.EMPTY;
    private int walk;
    public long delivered;
    private boolean leaving;

    public AmmoRunner(EntityType<? extends AmmoRunner> t, Level l) { super(t, l); setPersistenceRequired(); xpReward = 0; }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 4).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 128);
    }

    public static AmmoRunner create(ServerLevel l, BlockPos p, UUID owner, CompoundTag profile) {
        AmmoRunner r = Garrison.RUNNER.get().create(l);
        if (r == null) return null;
        r.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, l.random.nextFloat() * 360f, 0);
        r.owner = owner; r.home = p;
        if (profile != null && profile.hasUUID("uid")) r.setUUID(profile.getUUID("uid"));   // sitesec
        if (profile != null) r.loadProfile(profile);
        if (r.rosterName.isEmpty()) r.rosterName = HiredGuard.Names.pick(l, owner, p);
        r.setCustomName(Component.literal("Ammo runner " + r.rosterName));
        r.setItemSlot(EquipmentSlot.HEAD, HiredGuard.stack("ballistic_helmet"));
        for (EquipmentSlot s : EquipmentSlot.values()) r.setDropChance(s, 0f);
        l.addFreshEntity(r);
        return r;
    }

    @Override public UUID ownerId() { return owner; }
    @Override public String rosterName() { return rosterName; }
    @Override public String kind() { return "runner"; }
    @Override public int wage() { return Tier.RUNNER_WAGE; }
    @Override public String line() {
        return "Ammo runner " + rosterName + " | $" + wage() + "/day | " + (load.isEmpty() ? "waiting" : "carrying " + load.getCount() + "x " + load.getHoverName().getString()) + " | moved " + delivered;
    }
    @Override public CompoundTag profile() {
        CompoundTag t = new CompoundTag();
        t.putString("name", rosterName); t.putLong("pay", payroll.lastDay); t.putInt("owed", payroll.owed); t.putLong("moved", delivered);
        if (home != null) t.putLong("home", home.asLong());
        if (site != null) t.putLong("site", site.asLong());   // sitesec
        return t;
    }
    private void loadProfile(CompoundTag t) {
        rosterName = t.getString("name"); payroll.lastDay = t.contains("pay") ? t.getLong("pay") : -1; payroll.owed = t.getInt("owed"); delivered = t.getLong("moved");
        if (t.contains("home")) home = BlockPos.of(t.getLong("home"));
        site = t.contains("site") ? BlockPos.of(t.getLong("site")) : null;   // sitesec
    }
    // sitesec: below
    private BlockPos site;
    @Override public BlockPos anchor() {
        if (site == null && level() instanceof ServerLevel sl && owner != null && GuardSites.owns(sl, blockPosition(), owner)) site = blockPosition();
        return site;
    }
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (owner != null) t.putUUID("Owner", owner);
        t.put("Garrison", profile());
        if (!load.isEmpty()) t.put("Load", load.save(registryAccess()));
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        loadProfile(t.getCompound("Garrison"));
        load = t.contains("Load") ? ItemStack.parseOptional(registryAccess(), t.getCompound("Load")) : ItemStack.EMPTY;
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canPickUpLoot() { return false; }

    private AmmoDumpBE dump(ServerLevel sl) {
        if (dumpPos != null && sl.isLoaded(dumpPos) && sl.getBlockEntity(dumpPos) instanceof AmmoDumpBE b) return b;
        return null;
    }

    /** Pick the emptiest device that the nearest stocked dump can feed. */
    private void findJob(ServerLevel sl) {
        CompoundDevice best = null; AmmoDumpBE from = null; float fill = 0.9f;
        for (CompoundDevice d : Compounds.owned(sl, owner)) {
            if (d.ammoTypes().isEmpty() || d.ammoFill() >= fill) continue;
            double bd = 96 * 96;
            AmmoDumpBE use = null;
            for (CompoundDevice x : Compounds.owned(sl, owner)) {
                if (!(x instanceof AmmoDumpBE b)) continue;
                double dd = x.devicePos().distSqr(d.devicePos());
                if (dd > bd) continue;
                for (Item it : d.ammoTypes()) if (b.stock.containsKey(it) && d.ammoSpace(it) > 0) { use = b; bd = dd; break; }
            }
            if (use != null) { best = d; from = use; fill = d.ammoFill(); }
        }
        if (best != null) { devPos = best.devicePos(); dumpPos = from.getBlockPos(); walk = 0; }
    }

    /** Walk toward a block; true once beside it. Unreachable for 20 s: the runner is moved there. */
    private boolean reach(ServerLevel sl, BlockPos p) {
        if (distanceToSqr(p.getX() + .5, p.getY(), p.getZ() + .5) < 7) { getNavigation().stop(); walk = 0; return true; }
        if (walk % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, 1.0);
        walk += 5;
        if (walk > 400) { BlockPos at = Garrison.freeSpot(sl, p); teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5); walk = 0; }
        return false;
    }

    private void work(ServerLevel sl) {
        CompoundDevice dev = devPos == null ? null : Compounds.at(sl, devPos);
        AmmoDumpBE dump = dump(sl);
        if (!load.isEmpty()) {
            if (dev != null && dev.ammoSpace(load.getItem()) > 0) {
                if (reach(sl, devPos)) {
                    int took = dev.addAmmo(load.getItem(), load.getCount());
                    delivered += took; load.shrink(took); devPos = null;
                    swing(InteractionHand.MAIN_HAND);
                }
            } else if (dump != null) {
                if (reach(sl, dumpPos)) { int back = dump.put(load.getItem(), load.getCount()); load.shrink(back); if (!load.isEmpty()) { spawnAtLocation(load); load = ItemStack.EMPTY; } }
            } else { findDumpToReturn(sl); }
        } else if (dev != null && dump != null) {
            if (reach(sl, dumpPos)) {
                for (Item it : dev.ammoTypes()) {
                    int n = Math.min(Math.min(dev.ammoSpace(it), dump.stock.getOrDefault(it, 0)), Math.min(128, it.getDefaultMaxStackSize() == 16 ? 4 : it.getDefaultMaxStackSize()));
                    if (n > 0) { load = new ItemStack(it, dump.take(it, n)); walk = 0; break; }
                }
                if (load.isEmpty()) devPos = null;
            }
        } else {
            devPos = null;
            if (tickCount % 40 < 5) findJob(sl);
            if (devPos == null && home != null && distanceToSqr(home.getX(), home.getY(), home.getZ()) > 64 && getNavigation().isDone())
                getNavigation().moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, 0.8);
        }
        setItemSlot(EquipmentSlot.MAINHAND, load.isEmpty() ? ItemStack.EMPTY : load.copyWithCount(1));
    }
    private void findDumpToReturn(ServerLevel sl) {
        for (CompoundDevice x : Compounds.near(sl, blockPosition(), 128)) if (x instanceof AmmoDumpBE b && owner.equals(x.owner())) { dumpPos = b.getBlockPos(); return; }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl) || owner == null) return;
        if (tickCount % 5 == 0) work(sl);
        if (tickCount % 20 == 7) {
            GarrisonData d = GarrisonData.get(sl);
            if (d.dismissed.remove(getUUID())) { d.setDirty(); dismiss(); return; }
            if (payroll.tick(sl, this)) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
                if (p != null) p.sendSystemMessage(Component.literal("[Garrison] Ammo runner " + rosterName + " quit: two days without pay.").withStyle(ChatFormatting.GOLD));
                dismiss(); return;
            }
            d.note(getUUID(), this);
        }
    }

    @Override public void dismiss() {
        leaving = true;
        if (level() instanceof ServerLevel sl) {
            GarrisonData.get(sl).forget(getUUID());
            if (!load.isEmpty()) { AmmoDumpBE b = dump(sl); if (b != null) load.shrink(b.put(load.getItem(), load.getCount())); if (!load.isEmpty()) spawnAtLocation(load); load = ItemStack.EMPTY; }
        }
        discard();
    }
    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel sl && owner != null && !leaving) { GarrisonData.get(sl).forget(getUUID()); if (!load.isEmpty()) spawnAtLocation(load); load = ItemStack.EMPTY; Respawns.queue(sl, this); }
        super.die(src);
    }
    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (owner == null || !owner.equals(p.getUUID())) return InteractionResult.PASS;
        if (!level().isClientSide) p.displayClientMessage(Component.literal(line()), false);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
}
