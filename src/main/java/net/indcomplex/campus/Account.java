/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public record Account(UUID player, String bizId) {
    /** Charges with whatever the player pays with right now; null = not enough money (nothing taken). amount must be above 0. */
    public static Account charge(ServerPlayer p, long amount, String reason) {
        if (amount <= 0 || !Hooks.charge.charge(p, amount, reason)) return null;
        return new Account(p.getUUID(), Business.takePaid(p));
    }
    /** Is the player paying with this very account now? Ask before a top up, else a refund would go to the wrong account. */
    public boolean payingWith(ServerPlayer p) {
        return Business.payerOf(p).equals(bizId) && (!bizId.isEmpty() || p.getUUID().equals(player));
    }
    /** Works for offline players. A company that no longer exists: the money goes to the player. */
    public void refund(MinecraftServer s, long amount, String reason) {
        if (amount <= 0) return;
        BizData bd = BizData.get(s);
        BizData.Biz b = bizId.isEmpty() ? null : bd.biz.get(bizId);
        if (b != null) BizOps.income(bd, b, player, amount, reason, Bank.day(s));
        else Bank.pay(s, player, amount, reason);
    }
    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("player", player); t.putString("biz", bizId);
        return t;
    }
    public static Account load(CompoundTag t) { return new Account(t.getUUID("player"), t.getString("biz")); }
}
