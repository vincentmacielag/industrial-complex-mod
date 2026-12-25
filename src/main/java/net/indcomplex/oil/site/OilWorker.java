/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.world.IndustrialNpc;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class OilWorker extends IndustrialNpc {
    String plot = "";
    Role job = Role.MANAGER;

    public OilWorker(EntityType<? extends OilWorker> type, Level level) { super(type, level); }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 6f));
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(DamageSource src) { return !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY); }
    @Override protected void dropEquipment() {}

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp) {
            RefinerySite s = OilSites.get(sp.server).sites.get(plot);
            if (s == null || !OilStaff.member(sp, s)) sp.displayClientMessage(Component.literal(npcName() + " works for someone else."), true);
            else sp.displayClientMessage(Component.literal(npcName() + ": " + OilStaff.status(sp.server, s, job)), false);
        }
        return InteractionResult.CONSUME;
    }
}
