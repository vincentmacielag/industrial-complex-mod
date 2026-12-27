/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.core.ModSounds;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** Server-side money helpers (the Hooks providers). */
public final class Bank {
    private Bank() {}

    public static long now(MinecraftServer s) { return s.overworld().getGameTime(); }
    public static long day(MinecraftServer s) { return now(s) / ContractBoard.DAY; }

    public static long balance(ServerPlayer p) {
        EconData d = EconData.get(p.server);
        long bz = net.indcomplex.business.Business.balance(p);
        if (bz >= 0) return bz;
        return d.balance(p.getUUID());
    }
    public static boolean charge(ServerPlayer p, long amount, String reason) {
        if (amount < 0) return false;
        Boolean credit = net.indcomplex.prog3.Loans.charge(p, amount, reason);
        if (credit != null) return credit;
        int bz = net.indcomplex.business.Business.charge(p, amount, reason);
        if (bz != 0) return bz > 0;
        EconData d = EconData.get(p.server);
        if (d.balance(p.getUUID()) < amount) return false;
        if (amount > 0) d.add(p.getUUID(), -amount, reason, day(p.server));
        return true;
    }
    public static void deposit(ServerPlayer p, long amount, String reason) {
        if (amount <= 0) return;
        amount = net.indcomplex.prog3.Loans.income(p.server, p.getUUID(), amount, reason);
        if (amount <= 0) return;
        if (net.indcomplex.business.Business.deposit(p, amount, reason)) return;
        EconData d = EconData.get(p.server);
        d.name(p);
        d.add(p.getUUID(), amount, reason, day(p.server));
    }
    /** Pay someone who may be offline. */
    public static void pay(MinecraftServer s, UUID id, long amount, String reason) {
        amount = net.indcomplex.prog3.Loans.income(s, id, amount, reason);
        EconData.get(s).add(id, amount, reason, day(s));
    }

    public static void give(ServerPlayer p, ItemStack stack) {
        ItemStack s = stack.copy();
        p.getInventory().add(s);
        if (!s.isEmpty()) p.drop(s, false);
    }

    public static void sound(ServerPlayer p, SoundEvent ev) {
        p.level().playSound(null, p.blockPosition(), ev, SoundSource.PLAYERS, 0.7f, 1f);
    }
    public static void cash(ServerPlayer p) { sound(p, ModSounds.CASH_REGISTER.get()); }

    /** An inbox or tell() message with its sender in front. Read from the text, so messages already saved in a world get one too. */
    public static String from(String msg) {
        if (msg.startsWith("[Shipping] ")) return msg;   // says its sender already
        String who = msg.startsWith("Contract ") || msg.startsWith("You WON contract") || msg.startsWith("Lost contract") || msg.startsWith("Export #") || msg.startsWith("Shop floor:") ? "Orders"
                : msg.startsWith("Your uninsured ") ? "Shipping"
                : msg.startsWith("Equipment ") || msg.startsWith("Equipment: ") ? "Builders"   // turnkey/install
                : msg.contains(" of the closed company ") ? "Property"
                : "Market";   // the rest: a market listing that sold
        return "[" + who + "] " + msg;
    }
    /** Tell a player now if online, else leave it in their inbox. */
    public static void tell(MinecraftServer s, UUID id, String msg, boolean win) {
        ServerPlayer p = s.getPlayerList().getPlayer(id);
        if (p != null) {
            p.sendSystemMessage(Component.literal(from(msg)));
            if (win) sound(p, ModSounds.CONTRACT_WIN.get());
        } else EconData.get(s).notice(id, msg);
    }
}
