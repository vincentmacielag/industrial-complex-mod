/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

public final class OreApi {
    private OreApi() {}

    public static final long ACCESS_MINE = 65_000, ACCESS_QUARRY = 100_000;
    /** renting a plot, per game day (20 minutes of play) */
    public static final long RENT_MINE = 1_500, RENT_QUARRY = 2_700;
    /** list value of ore one person's plots may produce per real hour */
    public static final long HOUR_CAP = 100_000;
    public static final int STACKS_MINE = 270, STACKS_QUARRY = 540;
    private static final String KEY = "mine:";

    public static boolean on() { return Lanes.on("mines"); }

    public static long accessPrice(MineSites.Site s) { return s.quarry() ? ACCESS_QUARRY : ACCESS_MINE; }
    public static long rentPerDay(MineSites.Site s) { return s.quarry() ? RENT_QUARRY : RENT_MINE; }

    /** The account a mine claim belongs to, null while nobody owns it. */
    public static String account(Claim c) {
        if (c == null || c.owner == null) return null;
        return c.company() ? "biz:" + c.biz : c.owner.toString();
    }

    public static boolean hasAccess(MinecraftServer s, String account, String siteId) { return OreData.get(s).hasAccess(account, siteId); }
    /** Ids of the sites this account has a warehouse section at. */
    public static List<String> sites(MinecraftServer s, String account) { return OreData.get(s).sitesOf(account); }

    /** Charges the access price once. null = the account has access now, else why not (one sentence). */
    public static String buyAccess(MinecraftServer s, String account, UUID actor, String siteId) {
        MineSites.Site site = MineSites.byId(siteId);
        if (site == null) return "There is no such mine or quarry.";
        OreData d = OreData.get(s);
        if (d.hasAccess(account, siteId)) return null;
        if (!on()) return "Mines and quarries are switched off on this server.";
        String why = new Env(s, CargoData.get(s)).debit(account, actor, accessPrice(site), "Site access: " + site.name);
        if (why != null) return why;
        d.grant(account, siteId);
        return null;
    }

    // ---- warehouse sections: a section is the shipping store "mine:<siteId>" of the account
    /** Shipping store key and place id of a site's warehouse. */
    public static String key(String siteId) { return KEY + siteId; }
    public static boolean isKey(String key) { return key.startsWith(KEY); }
    public static String siteOf(String key) { return key.substring(KEY.length()); }

    /** Stacks one account's section holds. Takes a store key "mine:&lt;siteId&gt;". */
    public static int capacity(String key) {
        MineSites.Site s = MineSites.byId(siteOf(key));
        return s != null && s.quarry() ? STACKS_QUARRY : STACKS_MINE;
    }

    /** Puts as much as fits into the section, shrinks the stack by that much and returns how many went in. */
    public static int deposit(MinecraftServer s, String account, String siteId, ItemStack stack) {
        int before = stack.getCount();
        CargoData.get(s).insert(account, key(siteId), stack, capacity(key(siteId)));
        return before - stack.getCount();
    }

    /** World {x, z} of the middle of the site's warehouse (the ore counter): mine u=-66, quarry u=a+66, both v=0. */
    public static int[] warehouse(MineSites.Site s) { return s.w(s.quarry() ? s.a + 66 : -66, 0); }
}
