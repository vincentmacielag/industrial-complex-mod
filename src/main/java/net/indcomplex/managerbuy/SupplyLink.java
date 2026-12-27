/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.orders.Order;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

public final class SupplyLink {
    private SupplyLink() {}

    /** For the self-check only: today's limit of an account, -1 = forget the account. */
    public static void limitForCheck(MinecraftServer s, String account, long limit) {
        if (limit < 0) SupplyData.get(s).accounts.remove(account); else SupplyData.get(s).of(account).budget = SupplyData.get(s).of(account).spent + limit;
    }

    /** The account that pays this order's haulage. */
    public static String account(MinecraftServer s, Order o) { return Supplies.accountOf(ManageData.get(s), SupplyData.get(s), o); }

    public static boolean plans(MinecraftServer s, Order o) {
        String account = Supplies.accountOf(ManageData.get(s), SupplyData.get(s), o);
        ManageData.Account hired = ManageData.get(s).accounts.get(account);
        return hired != null && hired.auto && Roster.api.count(s, account, StaffRole.MANAGER) > 0;
    }

    /** "" = the order's account can pay the haulage firm today (and has, with pay); else why not. */
    public static String fee(MinecraftServer s, Order o, long fee, boolean pay) {
        SupplyData data = SupplyData.get(s);
        String account = Supplies.accountOf(ManageData.get(s), data, o);
        if (Roster.api.count(s, account, StaffRole.MANAGER) == 0) return "only a Manager sends it: hire one";
        if (!plans(s, o)) return "your Manager is not on automatic";
        SupplyData.Account a = data.of(account);
        long day = Bank.day(s);
        if (a.spentDay != day) { a.spentDay = day; a.spent = 0; data.setDirty(); }
        if (a.budget - a.spent < fee) return "only " + Money.fmt(Math.max(0, a.budget - a.spent)) + " of your Manager's daily limit is left";
        if (Crew.balance(s, account) - a.reserve < fee) return "the account has not enough money";
        if (!pay) return "";
        if (!Crew.debit(s, account, fee, "Haulage between your places, order #" + o.id)) return "the account could not pay";
        a.spent += fee;
        a.paid.merge(o.id, fee, Long::sum);
        data.setDirty();
        return "";
    }
}
