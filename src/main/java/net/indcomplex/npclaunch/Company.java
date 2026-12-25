/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npclaunch;

import net.indcomplex.machine.MachinePartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Equipment that belongs to an NPC company: the same blocks players buy, with "company=true" in the state.
 * It cannot be used, opened, broken, blown up or automated, and yields nothing. Operators in creative may remove it.
 */
public final class Company {
    private Company() {}
    public static final BooleanProperty OWNED = BooleanProperty.create("company");

    public static boolean owned(BlockState s) { return s.hasProperty(OWNED) && s.getValue(OWNED); }

    /** Also true for the filler cells of a company machine. */
    public static boolean at(BlockGetter level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (owned(s)) return true;
        if (!(s.getBlock() instanceof MachinePartBlock)) return false;
        BlockPos c = MachinePartBlock.controllerOf(level, pos);
        return c != null && owned(level.getBlockState(c));
    }

    private static boolean admin(Player p) { return p.isCreative() && p.hasPermissions(2); }

    private static void say(Player p) {
        if (p instanceof ServerPlayer s) s.displayClientMessage(Component.literal("Company property: it is not yours to use or take."), true);
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (at(e.getLevel(), e.getPos())) { e.setCanceled(true); say(e.getEntity()); }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.LeftClickBlock e) -> {
            if (at(e.getLevel(), e.getPos()) && !admin(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (BlockEvent.BreakEvent e) -> {
            if (at(e.getLevel(), e.getPos()) && !admin(e.getPlayer())) { e.setCanceled(true); say(e.getPlayer()); }
        });
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate e) -> e.getAffectedBlocks().removeIf(p -> at(e.getLevel(), p)));
        NeoForge.EVENT_BUS.addListener((LivingDestroyBlockEvent e) -> { if (at(e.getEntity().level(), e.getPos())) e.setCanceled(true); });
    }
}
