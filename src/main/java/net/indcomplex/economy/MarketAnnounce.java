/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/** Chat broadcasts for market events. */
public final class MarketAnnounce {
    private MarketAnnounce() {}
    public static void all(MinecraftServer s, String text) {
        s.getPlayerList().broadcastSystemMessage(Component.literal("[Market] " + text).withStyle(ChatFormatting.GOLD), false);
    }
    public static void event(MinecraftServer s, MarketEvents.Event e) { all(s, e.title() + " (" + MarketEvents.LENGTH + " days)"); }
    public static void rushBroadcast(MinecraftServer s, java.util.List<ContractBoard.Contract> list) {
        if (list.size() < 2 || !net.indcomplex.core.Lanes.on("menus")) { list.forEach(c -> rushBroadcast(s, c)); return; }
        var best = list.stream().max(java.util.Comparator.comparingLong(c -> c.budget)).get();
        all(s, list.size() + " RUSH ORDERS, best: " + best.qty + "x " + Prices.nice(best.item) + " pays " + Money.fmt(best.budget) + ". 8 minutes; see the Market.");
    }
    public static void rushBroadcast(MinecraftServer s, ContractBoard.Contract c) {
        all(s, "RUSH ORDER: " + c.qty + "x " + Prices.nice(c.item) + " pays " + Money.fmt(c.budget) + ", first to deliver within 8 minutes.");
    }
}
