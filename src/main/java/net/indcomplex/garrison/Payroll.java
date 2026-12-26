/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Daily wage of one hired person (game days). Unpaid: one warning, then they quit. Offline owners pay at the next login. */
public final class Payroll {
    public long lastDay = -1; public int owed;
    /** Days owed when the owner was told; saved with the person where not being paid stops the work (control center crew). */
    public int warned;
    /** The owner was here and could not pay. */
    public boolean unpaid() { return warned > 0; }

    /** Call about once a second. Returns true when the person should quit. */
    public boolean tick(ServerLevel sl, Staff s) {
        long day = net.indcomplex.core.Days.of(sl);
        if (lastDay < 0 || day < lastDay) lastDay = day;
        if (day > lastDay) { owed += (int) Math.min(30, day - lastDay); lastDay = day; }
        if (owed <= 0) return false;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(s.ownerId());
        return p != null && pay(p, s);
    }

    /** The owner is here: take what is owed. True when the person should quit. */
    public boolean pay(ServerPlayer p, Staff s) {
        if (Hooks.charge.charge(p, (long) owed * s.wage(), "Garrison wages: " + s.rosterName())) { owed = 0; warned = 0; return false; }
        if (GuardSites.on() && s.wage() > 0) {
            int days = (int) Math.min(owed, Hooks.balance.balance(p) / s.wage());
            if (days > 0 && Hooks.charge.charge(p, (long) days * s.wage(), "Garrison wages: " + s.rosterName())) { owed -= days; warned = 0; }
        }
        if (warned == 0) {
            warned = owed;
            p.sendSystemMessage(Component.literal("[Garrison] " + s.rosterName() + " was not paid ($" + s.wage() + "). One more unpaid day and they quit.").withStyle(ChatFormatting.RED));
        }
        return owed > warned && owed >= 2;
    }
}
