/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.function.Supplier;

public final class Crew implements Roster.Api {
    private static final String[] NAMES = {"Ada", "Bruno", "Carmen", "Dmitri", "Elena", "Femi", "Greta", "Hugo", "Ines", "Jonas", "Kira", "Luca", "Mara", "Nils", "Otto", "Priya"};

    public static boolean on() { return Lanes.on("manage"); }

    // ------------------------------------------------------------------ accounts
    public static String bizId(String account) { return account.startsWith("b:") ? account.substring(2) : ""; }

    public static UUID person(String account) {
        if (!account.startsWith("p:")) return null;
        try { return UUID.fromString(account.substring(2)); } catch (IllegalArgumentException e) { return null; }
    }

    /** The same account as cargo, mines and hauling write it ("biz:id" or the plain uuid). */
    public static String cargoId(String account) { return account.startsWith("b:") ? "biz:" + account.substring(2) : account.substring(2); }

    /** BizData.OWNER / PARTNER / EMPLOYEE, or -1: what this person is to the account. */
    public static int role(MinecraftServer s, String account, UUID u) {
        if (u.equals(person(account))) return BizData.OWNER;
        BizData.Biz b = BizData.get(s).biz.get(bizId(account));
        return b == null ? -1 : b.role(u);
    }

    public static long balance(MinecraftServer s, String account) {
        UUID u = person(account);
        if (u != null) return EconData.get(s).balance(u);
        BizData.Biz b = BizData.get(s).biz.get(bizId(account));
        return b == null ? 0 : b.balance;
    }

    public static boolean debit(MinecraftServer s, String account, long amount, String why) {
        if (amount <= 0) return true;
        if (balance(s, account) < amount || TempManager.refuses(s, account, amount)) return false;
        UUID u = person(account);
        if (u != null) { EconData.get(s).add(u, -amount, why, Bank.day(s)); return true; }
        BizData bd = BizData.get(s);
        BizData.Biz b = bd.biz.get(bizId(account));
        b.balance -= amount;
        b.book(Bank.day(s), "spending", amount);
        b.note("D" + Bank.day(s) + "  -" + Money.fmt(amount) + "  " + why);
        bd.setDirty();
        return true;
    }

    public static void credit(MinecraftServer s, String account, long amount, String why) {
        if (amount <= 0) return;
        UUID u = person(account);
        BizData bd = BizData.get(s);
        BizData.Biz b = bd.biz.get(bizId(account));
        Away.earned(s, account, amount);
        if (u != null) EconData.get(s).add(u, amount, why, Bank.day(s));
        else if (b != null) net.indcomplex.business.BizOps.income(bd, b, null, amount, why, Bank.day(s));
    }

    public static <T> T as(ServerPlayer p, String account, Supplier<T> what) {
        BizData bd = BizData.get(p.server);
        String before = bd.payAs.get(p.getUUID()), biz = bizId(account);
        if (biz.isEmpty()) bd.payAs.remove(p.getUUID()); else bd.payAs.put(p.getUUID(), biz);
        try { return what.get(); }
        finally {
            if (before == null) bd.payAs.remove(p.getUUID()); else bd.payAs.put(p.getUUID(), before);
        }
    }

    /** A truck that a hired driver is out with. */
    public static boolean reserved(MinecraftServer s, int vehicle) {
        if (!on()) return false;
        for (ManageData.Account a : ManageData.get(s).accounts.values()) for (ManageData.Run r : a.runs) if (r.vehicle == vehicle && r.kind.equals("haul")) return true;
        return false;
    }

    public static void contractPaid(ServerPlayer p, int contract, long pay, Runnable payIt) {
        ManageData d = ManageData.get(p.server);
        String account = d.contracts.get(contract);
        if (account == null || role(p.server, account, p.getUUID()) < 0) {
            payIt.run();
            if (p instanceof net.neoforged.neoforge.common.util.FakePlayer && !Away.quiet) AwayCap.count(p.server, "p:" + p.getUUID(), pay);
            return;
        }
        if (account.startsWith("b:") && BizData.get(p.server).biz.containsKey(bizId(account))) {
            // Credit company accounts directly so b.incomeToBiz == false never misroutes company contract payouts to personal.
            credit(p.server, account, pay, "Contract #" + contract);
        } else {
            as(p, account, () -> { payIt.run(); return null; });
            Away.earned(p.server, account, pay);
        }
        d.contracts.remove(contract);
        d.setDirty();
        if (d.own.remove(contract)) return;
        if (Roster.api.count(p.server, account, StaffRole.MANAGER) > 0)
            Roster.api.share(p.server, account, pay / 10, "Manager's part of order #" + contract);
    }

    public static void bidClosed(MinecraftServer s, int contract, String what, boolean won) {
        if (!on()) return;
        ManageData d = ManageData.get(s);
        String account = d.contracts.get(contract);
        if (account != null) d.log(account, (won ? "Won the bid on " : "Lost the bid on ") + what);
    }

    /**
     * The shipping fee of a contract that belongs to an account is paid by that account. Booked by hired work (not by the
     * player himself) it counts against the staff's limit. True = paid.
     */
    public static boolean orderFee(ServerPlayer p, int contract, long fee, String why) {
        ManageData d = on() ? ManageData.get(p.server) : null;
        String account = d == null ? null : d.contracts.get(contract);
        if (account == null || role(p.server, account, p.getUUID()) < 0) return net.indcomplex.core.Hooks.charge.charge(p, fee, why);
        boolean paid = as(p, account, () -> net.indcomplex.core.Hooks.charge.charge(p, fee, why));
        if (paid && !d.own.contains(contract)) used(p.server, account, fee, why);
        return paid;
    }

    /** A cargo trip ended: the manager's part comes out only of a trip that was paid. */
    public static void tripOver(MinecraftServer s, int job, boolean paid) {
        if (!on()) return;
        ManageData d = ManageData.get(s);
        String booked = d.trips.remove(job);
        if (booked == null) return;
        d.setDirty();
        String[] v = booked.split("\\|");
        if (paid && Roster.api.count(s, v[0], StaffRole.MANAGER) > 0)
            Roster.api.share(s, v[0], Long.parseLong(v[1]), "Manager's part of a trip");
    }

    // ------------------------------------------------------------------ the staff's spending limit
    public static long room(MinecraftServer s, String account) {
        ManageData.Account a = ManageData.get(s).peek(account);
        long spent = a.spentDay == Bank.day(s) ? a.spent : 0;
        return Math.max(0, a.limit - spent);
    }

    /** Counts money already taken from the account against today's limit. */
    public static void used(MinecraftServer s, String account, long amount, String why) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.of(account);
        if (a.spentDay != Bank.day(s)) { a.spentDay = Bank.day(s); a.spent = 0; }
        a.spent += amount;
        d.log(account, "Spent " + Money.fmt(amount) + ": " + why);
    }

    @Override public boolean spend(MinecraftServer s, String account, long amount, String why) {
        if (!on() || amount < 0 || amount > room(s, account) || !debit(s, account, amount, "Staff: " + why)) return false;
        used(s, account, amount, why);
        return true;
    }

    @Override public void share(MinecraftServer s, String account, long amount, String why) {
        long take = Math.min(amount, balance(s, account));
        if (on() && take > 0 && debit(s, account, take, why)) ManageData.get(s).log(account, why + ": " + Money.fmt(take));
    }

    // ------------------------------------------------------------------ hiring
    public static int max(StaffRole r) {
        return switch (r) { case DRIVER -> 4; case COURIER, TECHNICIAN, PAD_CREW -> 2; default -> 1; };
    }

    @Override public int count(MinecraftServer s, String account, StaffRole role) {
        if (!on()) return 0;
        int n = 0;
        for (ManageData.Hire h : ManageData.get(s).peek(account).staff) if (h.role.equals(role.name())) n++;
        if (n == 0 && role == StaffRole.MANAGER && TempManager.active(s, account) && boss(s, account) == null) n = 1;
        return n;
    }

    @Override public String hire(ServerPlayer p, String account, StaffRole role) {
        if (!on()) return "Staff are switched off on this server.";
        if (role(p.server, account, p.getUUID()) < BizData.PARTNER) return "Only the owner or a partner can hire.";
        if (count(p.server, account, role) >= max(role)) return "You already have " + max(role) + " of this job, which is the most.";
        ManageData d = ManageData.get(p.server);
        if (!debit(p.server, account, role.wage, "First day's wage: " + role.title)) return "You need " + Money.fmt(role.wage) + " for the first day's wage.";
        ManageData.Hire h = new ManageData.Hire();
        h.id = d.nextId++; h.role = role.name(); h.name = NAMES[h.id % NAMES.length];
        h.lastDay = net.indcomplex.core.Days.of(p.serverLevel().getServer().overworld());
        d.of(account).staff.add(h);
        d.setDirty();
        return null;
    }

    @Override public String fire(ServerPlayer p, String account, StaffRole role) {
        if (role(p.server, account, p.getUUID()) < BizData.PARTNER) return "Only the owner or a partner can fire.";
        ManageData d = ManageData.get(p.server);
        ManageData.Account a = d.of(account);
        for (int i = a.staff.size() - 1; i >= 0; i--) if (a.staff.get(i).role.equals(role.name())) {
            a.staff.remove(i);
            d.setDirty();
            return null;
        }
        return "Nobody has that job.";
    }

    @Override public ServerPlayer boss(MinecraftServer s, String account) {
        if (!on()) return null;
        UUID u = person(account);
        if (u != null) return s.getPlayerList().getPlayer(u);
        BizData.Biz b = BizData.get(s).biz.get(bizId(account));
        if (b == null) return null;
        ServerPlayer partner = null;
        for (var m : b.members.entrySet()) {
            ServerPlayer p = s.getPlayerList().getPlayer(m.getKey());
            if (p == null) continue;
            if (m.getValue() == BizData.OWNER) return p;
            if (m.getValue() == BizData.PARTNER) partner = p;
        }
        return partner;
    }

    /** Wages for each game day the staff were at work (the boss online). Unpaid once = warning, twice = they leave. */
    static void wages(MinecraftServer s, String account) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.peek(account);
        long day = net.indcomplex.core.Days.of(s.overworld());
        for (ManageData.Hire h : new java.util.ArrayList<>(a.staff)) {
            if (h.lastDay == day) continue;
            h.lastDay = day;
            h.owed++;
            d.setDirty();
            StaffRole role;
            try { role = StaffRole.valueOf(h.role); } catch (IllegalArgumentException e) { continue; }   // a job of a newer version waits
            if (debit(s, account, (long) h.owed * role.wage, "Wages: " + h.name + ", " + role.title)) { h.owed = 0; h.warned = 0; continue; }
            ServerPlayer boss = Roster.api.boss(s, account);
            if (h.warned == 0) {
                h.warned = h.owed;
                if (boss != null) boss.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Staff] " + h.name + " (" + role.title + ") was not paid. One more unpaid day and they leave."));
            } else if (h.owed > h.warned && h.owed >= 2) {
                a.staff.remove(h);
                d.log(account, h.name + " (" + role.title + ") left: wages not paid.");
                if (boss != null) boss.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Staff] " + h.name + " (" + role.title + ") left because the wages were not paid."));
            }
        }
    }
}
