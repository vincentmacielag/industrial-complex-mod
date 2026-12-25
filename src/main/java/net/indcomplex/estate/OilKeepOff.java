/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Set;

final class OilKeepOff {
    private OilKeepOff() {}
    private static final Set<String> BLOCKS = Set.of("indcomplex:refinery", "indcomplex:oil_pumpjack");
    private static final String KIT = "indcomplex:oil_field_kit";

    private static boolean onSite(Level lv, BlockPos pos) {
        return Estate.on() && lv instanceof ServerLevel sl && lv.dimension() == Level.OVERWORLD && Estate.siteOf(sl, net.indcomplex.property.PropertyData.get(sl).claimAt(pos.getX(), pos.getZ())) != null;
    }

    private static void say(Object who) {
        if (who instanceof ServerPlayer p) p.displayClientMessage(Component.literal("Not on a site. " + NotHere.ALL.get(0).why()), false);
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!BLOCKS.contains(BuiltInRegistries.BLOCK.getKey(e.getPlacedBlock().getBlock()).toString())) return;
            if (!(e.getLevel() instanceof Level lv) || !onSite(lv, e.getPos())) return;
            e.setCanceled(true);
            say(e.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            if (!KIT.equals(BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem()).toString()) || !onSite(e.getLevel(), e.getPos())) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.FAIL);
            say(e.getEntity());
        });
    }
}
