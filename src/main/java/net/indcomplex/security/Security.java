/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.core.Hooks;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class Security {
    private Security() {}

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, SecConfig.SPEC, "indcomplex-security.toml");
        SecEntities.GUARD.getId();
        SecItems.init();
        SecBlocks.items();
        SecItems.initEgg();
        Restock.init(); HeistUpgrade.init();
        net.indcomplex.core.Checks.add("wanted", WantedCheck::run);

        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(SecEntities.GUARD.get(), SecurityGuard.attributes().build()));
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional().playToClient(Wanted.Sync.TYPE, Wanted.Sync.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.security.ClientWanted.set(payload.level(), payload.fadeSecs(), payload.alarmSecs()))));

        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> Wanted.tick(e));
        NeoForge.EVENT_BUS.addListener(Wanted::onDeath);
        NeoForge.EVENT_BUS.addListener(Wanted::onLogin);
        NeoForge.EVENT_BUS.addListener(Alarms::tick);
        NeoForge.EVENT_BUS.addListener(Security::onDamage);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> HeistCommands.register(e.getDispatcher()));

        Hooks.spawnGuard = SecurityGuard::create;
        Hooks.alarm = Alarms::raise;
        Hooks.isWanted = p -> Wanted.level(p) > 0;
        Hooks.clearWanted = Wanted::clear;
        Hooks.services.put("ironclad_security", Security::openIronclad);
    }

    /** Ironclad's counter: sells a guard contract. */
    static void openIronclad(ServerPlayer p) {
        if (Hooks.charge.charge(p, GuardContractItem.PRICE, "Ironclad guard contract")) {
            ItemStack c = new ItemStack(SecItems.GUARD_CONTRACT.get());
            if (!p.getInventory().add(c)) p.drop(c, false);
            ItemStack r = new ItemStack(SecItems.GUARD_RADIO.get());
            if (!p.getInventory().contains(r) && !p.getInventory().add(r)) p.drop(r, false);
            p.displayClientMessage(Component.literal("Ironclad: contract signed. Use it on a block to post your guard. (Radio included.)"), false);
        } else p.displayClientMessage(Component.literal("Ironclad Security: a guard contract is $" + String.format("%,d", GuardContractItem.PRICE) + "."), false);
    }

    /** True for company NPCs (anything of ours that is a friendly Mob but not a guard / hostile). */
    static boolean isCompanyNpc(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof Mob) || e instanceof SecurityGuard || e instanceof Enemy) return false;
        if (e.getTags().contains("indc_npc")) return true;
        var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        String path = id.getPath();
        return id.getNamespace().equals("indcomplex") && (path.contains("npc") || path.contains("clerk") || path.contains("worker") || path.contains("harbor"));
    }

    static void onDamage(LivingIncomingDamageEvent e) {
        LivingEntity v = e.getEntity();
        if (!(v.level() instanceof ServerLevel sl)) return;
        var src = e.getSource().getEntity();
        if (src instanceof ServerPlayer p && isCompanyNpc(v) && CrimeVictim.is(v, p)) {
            Wanted.because(p, "you hit a civilian");
            Alarms.raise(sl, v.blockPosition(), p, 30, false, 1);
            Wanted.raise(p, 1, 0);
        }
        if (v instanceof ServerPlayer owner && src instanceof LivingEntity att && (!(att instanceof SecurityGuard) || net.indcomplex.underworld.Gang.is(att)) && att != owner) {
            for (SecurityGuard g : sl.getEntitiesOfClass(SecurityGuard.class, owner.getBoundingBox().inflate(32)))
                if (owner.getUUID().equals(g.getOwnerId())) g.defend(att);
        }
    }
}
