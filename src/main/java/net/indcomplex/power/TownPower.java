/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.UUID;

/** Town electricity for owned property: 3 days free with a new property, then a small daily fee from the bank while subscribed. */
public final class TownPower {
    private TownPower() {}
    public static final long DAY = 24000L, FREE_DAYS = 3;

    public static String key(Claim c) { return c.kind.name() + ":" + c.id; }
    /** The claim changed hands inside a company (no sale): the power account stays as it is. */
    public static void ownerMoved(net.minecraft.server.level.ServerLevel ow, Claim c) {
        TownData d = TownData.get(ow);
        TownData.Acct a = d.accts.get(key(c));
        if (a != null) { a.owner = c.owner; d.setDirty(); }
    }
    public static long fee(Claim c) {
        long parcel = net.indcomplex.landsale.ParcelPower.fee(c); if (parcel >= 0) return parcel;
        int area = (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1);
        return Math.max(10, 10 + area / 25);
    }
    public static String label(Claim c) {
        String base = switch (c.kind) {
            case LOT -> "Lot " + c.id;
            case DEED -> "Land at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
            default -> net.indcomplex.property.PropertyExt.title(c) + (c.region.isEmpty() ? "" : ", " + c.region);
        };
        return c.business != null && !c.business.isEmpty() ? c.business + " (" + base + ")" : base;
    }
    /** Test aid: /indc power skipdays N pretends N more days have passed (not saved). */
    static long SHIFT = 0;
    static long day(ServerLevel ow) { return (ow.getGameTime() + SHIFT) / DAY; }

    /** The account for a claim; made on first sight with 3 free days (and reset when the owner changes). */
    static TownData.Acct acct(ServerLevel ow, TownData d, Claim c) {
        String k = key(c);
        TownData.Acct a = d.accts.get(k);
        if (a == null || !java.util.Objects.equals(a.owner, c.owner)) {
            a = new TownData.Acct(); a.owner = c.owner; a.freeUntil = day(ow) + FREE_DAYS; d.accts.put(k, a); d.setDirty();
        }
        return a;
    }
    static boolean live(ServerLevel ow, TownData.Acct a) { long day = day(ow); return day < Math.max(a.freeUntil, a.paidUntil); }

    public static Runnable cutForCheck(ServerLevel l, BlockPos pos) {
        TownData.Acct a = acct(l, TownData.get(l), PropertyData.get(l).claimAt(pos.getX(), pos.getZ()));
        long free = a.freeUntil, paid = a.paidUntil;
        a.freeUntil = a.paidUntil = 0;
        return () -> { a.freeUntil = free; a.paidUntil = paid; };
    }

    /** Does the property at pos have town power right now? (overworld only) */
    public static boolean powered(ServerLevel l, BlockPos pos) {
        if (l.dimension() != Level.OVERWORLD) return false;
        PropertyData pd = PropertyData.get(l);
        Claim c = pd.claimAt(pos.getX(), pos.getZ());
        if (c == null || c.owner == null) return false;
        TownData d = TownData.get(l);
        return live(l, acct(l, d, c));
    }

    /** Any online member who can keep town power ticking on this claim (owner first, else any active company member). */
    private static ServerPlayer onlineMember(MinecraftServer s, Claim c) {
        ServerPlayer p = s.getPlayerList().getPlayer(c.owner);
        if (p != null) return p;
        if (!c.company()) return null;
        var b = net.indcomplex.business.BizData.get(s).biz.get(c.biz);
        if (b == null) return null;
        ServerPlayer best = null;
        int bestRole = -1;
        for (var m : b.members.entrySet()) {
            ServerPlayer sp = s.getPlayerList().getPlayer(m.getKey());
            if (sp != null && m.getValue() > bestRole) { best = sp; bestRole = m.getValue(); }
        }
        return best;
    }

    /** Bills the claim's company bank directly when company-held, otherwise the personal player account. */
    private static boolean charge(MinecraftServer s, Claim c, ServerPlayer p, long fee, String reason) {
        if (c.company()) {
            var bd = net.indcomplex.business.BizData.get(s);
            var b = bd.biz.get(c.biz);
            if (b == null || b.balance < fee) return false;
            b.balance -= fee;
            long day = net.indcomplex.economy.Bank.day(s);
            b.book(day, "spending", fee);
            b.note("D" + day + "  -" + net.indcomplex.economy.Money.fmt(fee) + "  " + reason);
            bd.setDirty();
            return true;
        }
        return Hooks.charge.charge(p, fee, reason);
    }

    /** Every 5 seconds: charge subscribed accounts that ran out. Offline owners keep their power until they come back. */
    public static void tick(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        PropertyData pd = PropertyData.get(ow);
        TownData d = TownData.get(ow);
        long day = day(ow);
        for (Claim c : owned(pd)) {
            TownData.Acct a = acct(ow, d, c);
            if (day < Math.max(a.freeUntil, a.paidUntil)) continue;
            ServerPlayer p = onlineMember(s, c);
            if (p == null) continue;
            long due = net.indcomplex.turnkey.power.SitePower.bill(ow, c, fee(c));
            if (due == 0) {   // own generators carry the site: nothing to pay and no grid bought
                if (a.notified) { a.notified = false; d.setDirty(); relight(ow, c); }
                continue;
            }
            if (!a.subscribed) {   // free days used up and no order: say so once, lights go off, nothing is damaged
                if (!a.notified) {
                    a.notified = true; d.setDirty();
                    p.sendSystemMessage(Component.literal("Town power is OFF at " + label(c) + ": the free days are over. Open the Town power app on your tablet and order town power. Nothing is damaged."));
                    relight(ow, c);
                }
                continue;
            }
            long fee = due;
            if (charge(s, c, p, fee, "Town power: " + label(c))) {
                a.paidUntil = day + 1; d.setDirty();
                if (a.notified) { a.notified = false; p.sendSystemMessage(Component.literal("Town power is back on at " + label(c) + ".")); relight(ow, c); }
            } else if (!a.notified) {
                a.notified = true; d.setDirty();
                p.sendSystemMessage(Component.literal("Town power is OFF at " + label(c) + ": " + (c.company() ? c.ownerLabel() + "'s bank" : "your bank") + " could not pay " + net.indcomplex.economy.Money.fmt(fee) + ". Lights and machines there lose power. Nothing is damaged. Add money and it comes back by itself."));
                relight(ow, c);
            }
        }
    }

    static java.util.List<Claim> owned(PropertyData pd) {
        java.util.List<Claim> out = new java.util.ArrayList<>();
        for (Claim c : pd.lots.values()) if (c.owner != null) out.add(c);
        for (Claim c : pd.deeds) if (c.owner != null) out.add(c);
        for (Claim c : pd.exts) if (c.owner != null) out.add(c);
        return out;
    }

    public static boolean subscribed(ServerLevel ow, Claim c) { return acct(ow, TownData.get(ow), c).subscribed; }

    public static void relight(ServerLevel ow, Claim c) {
        BlockPos mid = new BlockPos((c.x0 + c.x1) / 2, ow.getSeaLevel(), (c.z0 + c.z1) / 2);
        int r = Math.max(c.x1 - c.x0, c.z1 - c.z0) + 40;
        for (long k : LightData.get(ow).snapshot()) {
            BlockPos p = BlockPos.of(k);
            if (p.getX() >= c.x0 && p.getX() <= c.x1 && p.getZ() >= c.z0 && p.getZ() <= c.z1) PowerGrid.evalLight(ow, p);
        }
    }

    // ------------------------------------------------------------------ Tablet app data
    public static CompoundTag snapshot(ServerPlayer p) {
        ServerLevel ow = p.server.overworld();
        PropertyData pd = PropertyData.get(ow);
        TownData d = TownData.get(ow);
        ListTag list = new ListTag();
        long day = day(ow);
        for (Claim c : pd.accessibleBy(p.getUUID())) {
            TownData.Acct a = acct(ow, d, c);
            CompoundTag t = new CompoundTag();
            t.putString("key", key(c)); t.putString("name", label(c));
            t.putLong("fee", fee(c)); t.putBoolean("sub", a.subscribed);
            t.putInt("size", (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1));
            boolean on = live(ow, a);
            t.putBoolean("on", on);
            if (net.indcomplex.turnkey.power.SitePower.hasGenerators(ow, c)) {
                boolean own = net.indcomplex.turnkey.power.SitePower.covered(ow, c);
                t.putString("site", net.indcomplex.turnkey.power.SitePower.line(p.server, c));
                t.putLong("fee", net.indcomplex.turnkey.power.SitePower.bill(ow, c, fee(c)));
                t.putBoolean("own", own && !on);
                t.putBoolean("on", on || own);
            }
            long freeLeft = Math.max(0, a.freeUntil - day), paidLeft = Math.max(0, a.paidUntil - day);
            t.putInt("free", (int) freeLeft); t.putInt("paid", (int) paidLeft);
            list.add(t);
        }
        CompoundTag out = new CompoundTag();
        out.put("props", list); out.putLong("bal", Hooks.balance.balance(p));
        return out;
    }

    public static void setSubscribed(ServerPlayer p, String key, boolean sub) {
        ServerLevel ow = p.server.overworld();
        PropertyData pd = PropertyData.get(ow); TownData d = TownData.get(ow);
        for (Claim c : pd.accessibleBy(p.getUUID())) {
            if (!key(c).equals(key)) continue;
            TownData.Acct a = acct(ow, d, c);
            a.subscribed = sub; a.notified = false; d.setDirty();
            if (sub) { tick(p.server); }
            long price = net.indcomplex.turnkey.power.SitePower.bill(ow, c, fee(c));
            p.sendSystemMessage(Component.literal(sub ? "Town power ordered for " + label(c) + ": " + net.indcomplex.economy.Money.fmt(price) + " a day from your bank (free days come first)."
                    : "Town power cancelled for " + label(c) + ". It runs until the paid day ends."));
            relight(ow, c);
        }
    }
}
