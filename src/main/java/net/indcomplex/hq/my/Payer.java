/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.util.function.Supplier;
import net.indcomplex.business.BizData;
import net.indcomplex.manage.Crew;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class Payer {
    private Payer() {}

    private static final String X = "IcLandX", Z = "IcLandZ", BIZ = "IcLandBiz";
    private static Claim hiringOn;
    private static boolean active;

    /** True while a press on a facility page is paying. */
    public static boolean active() { return active; }

    /** The account that pays for this facility: "b:id" or "p:presser". */
    static String of(ServerPlayer p, String account) {
        String biz = Crew.bizId(account);
        BizData.Biz b = biz.isEmpty() ? null : BizData.get(p.server).biz.get(biz);
        return b != null && b.role(p.getUUID()) >= 0 ? account : "p:" + p.getUUID();
    }

    static String name(MinecraftServer s, String account) {
        String biz = Crew.bizId(account);
        BizData.Biz b = biz.isEmpty() ? null : BizData.get(s).biz.get(biz);
        return b == null ? "your own money" : b.name;
    }

    /** Runs a press on a facility page: paid by this account, and whoever is hired keeps being paid by the land's company. */
    static <T> T on(ServerPlayer p, Places.Place q, String account, Supplier<T> what) {
        Claim before = hiringOn;
        boolean was = active;
        hiringOn = q.claim;
        active = true;
        try { return Crew.as(p, account, what); }
        finally { hiringOn = before; active = was; }
    }

    public static void mark(IndustrialNpc n) {
        if (hiringOn == null) return;
        n.getPersistentData().putInt(X, (hiringOn.x0 + hiringOn.x1) / 2);
        n.getPersistentData().putInt(Z, (hiringOn.z0 + hiringOn.z1) / 2);
        if (hiringOn.company()) n.getPersistentData().putString(BIZ, hiringOn.biz);
        else n.getPersistentData().remove(BIZ);
    }

    /** Hired from a facility page whose land the employer has no right to any more. */
    public static boolean lost(MinecraftServer s, IndustrialNpc n) {
        if (n.owner() == null || !n.getPersistentData().contains(X)) return false;
        Claim c = PropertyData.get(s.overworld()).claimAt(n.getPersistentData().getInt(X), n.getPersistentData().getInt(Z));
        if (c == null) return true;
        if (c.company()) {
            String hiredBiz = n.getPersistentData().getString(BIZ);
            if (hiredBiz.isEmpty() || hiredBiz.equals(c.biz)) return false;
        }
        return !c.isMember(n.owner());
    }

    /** Who pays this worker's daily wage: the company that has the land now, or the employer himself; null = as the employer pays anything. */
    public static String wageAccount(MinecraftServer s, IndustrialNpc n) {
        if (n.owner() == null || !n.getPersistentData().contains(X)) return null;
        Claim c = PropertyData.get(s.overworld()).claimAt(n.getPersistentData().getInt(X), n.getPersistentData().getInt(Z));
        BizData.Biz b = c != null && c.company() ? BizData.get(s).biz.get(c.biz) : null;
        if (b != null) {
            String hiredBiz = n.getPersistentData().getString(BIZ);
            if (b.role(n.owner()) >= 0 || hiredBiz.isEmpty() || hiredBiz.equals(b.id)) return "b:" + b.id;
        }
        return "p:" + n.owner();
    }

    /** May this account pay this much in one go? An employee or partner has a limit per payment. */
    static boolean within(ServerPlayer p, long amount) {
        BizData.Biz b = net.indcomplex.business.Business.active(p);
        if (b == null) return true;
        int role = b.role(p.getUUID());
        if (role == BizData.EMPLOYEE) return amount <= b.empLimit;
        long limit = b.limit.getOrDefault(p.getUUID(), 0L);
        return role != BizData.PARTNER || limit <= 0 || amount <= limit;
    }
}
