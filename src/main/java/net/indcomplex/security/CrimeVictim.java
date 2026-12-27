/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.crime.Insurgent;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Soldier;
import net.indcomplex.garrison.Staff;
import net.indcomplex.law.PoliceOfficer;
import net.indcomplex.property.CompanyLand;
import net.indcomplex.underworld.Gang;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CrimeVictim {
    private CrimeVictim() {}
    private static final int SAME_BURST = 20, MEMORY = 1200;
    private static final Map<UUID, Long> WARNED = new HashMap<>();

    public static boolean is(Entity v, ServerPlayer p) {
        if (!(v instanceof LivingEntity) || v instanceof Player || v instanceof ArmorStand || v instanceof Enemy || v instanceof AutomatonEntity) return false;
        if (Gang.is(v) || v.getTags().contains("indc_raider")) return false;
        if (!BuiltInRegistries.ENTITY_TYPE.getKey(v.getType()).getNamespace().equals("indcomplex")) return v instanceof AbstractVillager;
        if (v instanceof Soldier s) return !Factions.enemy(s, p);
        UUID boss = v instanceof SecurityGuard g ? g.getOwnerId() : v instanceof Staff s ? s.ownerId() : v instanceof IndustrialNpc n ? n.owner() : null;
        return boss == null || !boss.equals(p.getUUID()) && !CompanyLand.shared(v.level(), v.blockPosition(), boss, p.getUUID());
    }

    /** A guard, a police officer or a police car was hit, not destroyed, in the middle of a fight with insurgents: the first burst in a minute is a warning, not a crime. */
    public static boolean stray(Entity g, ServerPlayer p) {
        long now = g.level().getGameTime();
        Long w = WARNED.get(p.getUUID());
        if (w != null && now >= w && now - w < MEMORY) return now - w <= SAME_BURST;
        if (g.level().getEntitiesOfClass(Insurgent.class, g.getBoundingBox().inflate(24), i -> i.isAlive() && i.fighting(p)).isEmpty()) return false;
        WARNED.put(p.getUUID(), now);
        p.sendSystemMessage(Component.literal("Watch your fire! You hit " + (g instanceof SecurityGuard ? "a guard" : g instanceof PoliceOfficer ? "a police officer" : "a police car") + ". Hit guards or police again and you are wanted.").withStyle(ChatFormatting.YELLOW));
        return true;
    }
}
