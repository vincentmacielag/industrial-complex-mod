/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.Set;

/** A named resident with a role, a home, and a cheap day schedule. */
public class TownNpc extends PathfinderMob {
    public static final EntityDataAccessor<String> ROLE = SynchedEntityData.defineId(TownNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(TownNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(TownNpc.class, EntityDataSerializers.STRING);
    public static final Set<String> ARMED = Set.of("thug", "enforcer", "lookout");

    BlockPos home = BlockPos.ZERO;
    String group = "";
    String nation = "";
    boolean provoked;
    int warnTicks, lastWarn;
    int sched;
    public String nationId() { return nation; }
    public BlockPos homePos() { return home; }
    public String groupName() { return group; }

    public TownNpc(EntityType<? extends TownNpc> t, Level l) {
        super(t, l);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
    }
    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.FOLLOW_RANGE, 24).add(Attributes.ATTACK_DAMAGE, 4);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(ROLE, "resident"); b.define(NAME, "Resident"); b.define(SKIN, "town_01");
    }
    public String role() { return entityData.get(ROLE); }
    public String npcName() { return entityData.get(NAME); }
    public String skin() { return entityData.get(SKIN); }
    public void setup(String role, String name, String skin, BlockPos home, String group, String nation) {
        entityData.set(ROLE, role); entityData.set(NAME, name); entityData.set(SKIN, skin);
        this.home = home; this.group = group; this.nation = nation == null ? "" : nation;
        setCustomName(Component.literal(name + " \u00b7 " + Dialogue.roleTitle(role)));
        setCustomNameVisible(true);
        if (ARMED.contains(role)) setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
    }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }
    @Override public boolean removeWhenFarAway(double d) { return false; }

    @Override public void aiStep() {
        super.aiStep();
        if (level().isClientSide || !(level() instanceof ServerLevel sl)) return;
        if (++sched % 60 == (getId() % 60)) Residents.schedule(this, sl);
        if (ARMED.contains(role()) && tickCount % 10 == 0) Ledger.guardTick(this, sl);
    }
    @Override public InteractionResult mobInteract(Player p, InteractionHand h) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (p instanceof ServerPlayer sp && h == InteractionHand.MAIN_HAND) Dialogue.start(sp, this);
        return InteractionResult.CONSUME;
    }
    @Override public boolean hurt(DamageSource s, float a) {
        if (s.getEntity() instanceof Player && ARMED.contains(role())) { provoked = true; if (s.getEntity() instanceof ServerPlayer sp) setTarget(sp); }
        return super.hurt(s, a);
    }
    @Override public void die(DamageSource s) {
        super.die(s);
        if (!level().isClientSide && level() instanceof ServerLevel sl) Residents.recordDeath(this, sl);
    }
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("role", role()); t.putString("nm", npcName()); t.putString("skin", skin()); t.putString("group", group); t.putString("nation", nation);
        t.putLong("home", home.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("role")) setup(t.getString("role"), t.getString("nm"), t.getString("skin"), BlockPos.of(t.getLong("home")), t.getString("group"), t.getString("nation"));
        setPersistenceRequired();
    }
}
