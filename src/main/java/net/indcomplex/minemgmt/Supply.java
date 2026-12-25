/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minemgmt;

import net.indcomplex.cargo.Env;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.MarketEvents;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.ListPaid;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.Mining;
import net.indcomplex.mining.OreData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class Supply {
    private Supply() {}

    public static final String BATTERY = "indcomplex:battery_pack", TOOL = "indcomplex:jackhammer";

    public static Item battery() { return Prices.item(BATTERY); }
    public static Item tool() { return Prices.item(TOOL); }
    public static Item robot() { return Mining.ROBOT.get(); }

    public static long price(MinecraftServer s, UUID who, Item item) {
        EconData d = EconData.get(s);
        String id = Prices.idOf(item);
        long day = Bank.day(s);
        boolean perk = s.getPlayerList().getPlayer(who) != null && net.indcomplex.core.Hooks.hasPerk.has(s.getPlayerList().getPlayer(who), "comms");
        double closure = MarketEvents.has(day, MarketEvents.Type.PORT_CLOSURE) ? 0.15 : 0, own = (perk ? 1.0 : 1.10) + closure;
        long known = 0, any = 0;
        for (String sup : Catalog.suppliers()) {
            if (Shops.IN_PERSON_ONLY.contains(sup)) continue;
            long u = Catalog.unit(sup, id, day, 1);
            if (u <= 0) continue;
            long a = Math.round(u * (1.10 + closure));
            if (any == 0 || a < any) any = a;
            if (!d.isKnown(who, sup) || d.tier(who) < Catalog.tierReq(sup)) continue;
            long k = Math.round(u * own);
            if (known == 0 || k < known) known = k;
        }
        return Math.max(1, known > 0 ? known : any > 0 ? any : Math.round(Prices.base(id) * 1.25));
    }

    public static int packs(OreData.Plot p) {
        int n = 0;
        for (int i = 9; i < OreData.RACK; i++) if (p.rack.get(i).is(battery())) n += p.rack.get(i).getCount();
        return n;
    }

    /** Game days the packs and the one in use still cover; -1 = no robots. */
    public static int lasts(OreData.Plot p) {
        return p.robots == 0 ? -1 : (Math.max(0, 6 - p.robotDays) + 6 * packs(p)) / p.robots;
    }

    /** Packs the next game day of work uses up. */
    public static int needed(OreData.Plot p) { return p.robots == 0 ? 0 : (p.robotDays + p.robots - 1) / 6; }

    /** Puts one stack's worth into the rack's battery part; false when there is no room. */
    private static boolean shelve(OreData.Plot p, ItemStack s) {
        for (int i = 9; i < OreData.RACK; i++) {
            ItemStack had = p.rack.get(i);
            if (!had.isEmpty() && ItemStack.isSameItemSameComponents(had, s) && had.getCount() + s.getCount() <= had.getMaxStackSize()) { had.grow(s.getCount()); return true; }
        }
        for (int i = 9; i < OreData.RACK; i++) if (p.rack.get(i).isEmpty()) { p.rack.set(i, s); return true; }
        return false;
    }

    /** null = one battery pack bought into the desk, else why not. */
    public static String buyPack(Env env, OreData.Plot p, UUID actor, MineSites.Site site) {
        long price = price(env.server, actor, battery());
        ItemStack s = ListPaid.stamp(new ItemStack(battery()), price);
        boolean room = false;
        for (int i = 9; i < OreData.RACK; i++) {
            ItemStack had = p.rack.get(i);
            room |= had.isEmpty() || ItemStack.isSameItemSameComponents(had, s) && had.getCount() < had.getMaxStackSize();
        }
        if (!room) return "The claim desk has no room for another battery pack.";
        String why = env.debit(p.account, actor, price, "Battery pack: " + site.name);
        if (why != null) return why;
        shelve(p, s);
        return null;
    }

    /** Before a game day is worked out: with "Keep it supplied" on, buys what that day needs, up to the daily limit. */
    public static void before(Env env, MineBook.Cfg c, OreData.Plot p, MineSites.Site site) {
        if (!c.supply && !c.tools) return;
        long day = env.now() / 24_000;
        if (c.day != day) { c.day = day; c.spent = 0; }
        UUID actor = env.person(p.account, p.payer);
        c.problem = "";
        if (c.supply) for (int left = needed(p) - packs(p); left > 0; left--) {
            long price = price(env.server, actor, battery());
            if (c.spent + price > c.limit) { c.problem = "Keep it supplied reached its daily limit of " + Money.fmt(c.limit) + "."; return; }
            String why = buyPack(env, p, actor, site);
            if (why != null) { c.problem = "Keep it supplied could not buy a battery pack: " + why; return; }
            c.spent += price;
        }
        if (c.tools && (!p.miners.isEmpty() || p.robots > 0) && MineBridge.toolMult(p) <= 1.0) {
            int slot = -1;
            for (int i = 0; i < 9 && slot < 0; i++) if (p.rack.get(i).isEmpty()) slot = i;
            long price = price(env.server, actor, tool());
            if (slot < 0) return;
            if (c.spent + price > c.limit) { c.problem = "A jackhammer (" + Money.fmt(price) + ") does not fit the daily limit of " + Money.fmt(c.limit) + "."; return; }
            String why = env.debit(p.account, actor, price, "Jackhammer: " + site.name);
            if (why != null) { c.problem = "Keep it supplied could not buy a jackhammer: " + why; return; }
            p.rack.set(slot, ListPaid.stamp(new ItemStack(tool()), price));
            c.spent += price;
        }
    }
}
