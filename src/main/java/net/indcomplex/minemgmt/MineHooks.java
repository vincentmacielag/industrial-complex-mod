/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.IndComplex;
import net.indcomplex.cargo.Env;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreData;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class MineHooks {
    private MineHooks() {}

    public static void before(Env env, OreData d, OreData.Plot p, MineSites.Site site) {
        if (!MineMgmt.on() || d != OreData.get(env.server)) return;
        try {
            MineBook b = MineBook.get(env.server);
            Supply.before(env, b.cfg(p.pad, p.account), p, site);
            b.setDirty();
        } catch (Exception e) { IndComplex.LOG.warn("minemgmt: supply failed", e); }
    }

    public static void after(Env env, OreData d, OreData.Plot p, MineSites.Site site, List<ItemStack> load) {
        if (!MineMgmt.on() || d != OreData.get(env.server)) return;
        try {
            MineBook b = MineBook.get(env.server);
            MineBook.Cfg c = b.cfg(p.pad, p.account);
            var ow = env.server.overworld();
            String before = c.note;
            Ship.load(env, ow, c, p.account, env.person(p.account, p.payer), site, load, Ship.claims(ow), true);
            // a mine never stops silently: one line when it stops (or its goods start waiting), with what to do
            String now = !p.status.isEmpty() ? p.status : c.note.contains("wait") || c.note.contains("not paid") ? "delivery waits" : "";
            if (!now.isEmpty() && !now.equals(c.told))
                d.notes.computeIfAbsent(p.account, a -> new java.util.ArrayList<>()).add(line(site, p.status.isEmpty() ? c.note : "stopped: " + p.status, p.status));
            c.told = now;
            b.setDirty();
        } catch (Exception e) { IndComplex.LOG.warn("minemgmt: after-load step failed", e); }
    }

    public static void released(net.minecraft.server.MinecraftServer s, String pad) {
        MineBook b = MineBook.get(s);
        if (b.plots.remove(pad) != null) b.setDirty();
    }

    static String line(MineSites.Site site, String what, String status) {
        String todo = MineBridge.FULL.equals(status) ? "Sell or deliver the stock"
                : MineBridge.BATTERY.equals(status) ? "Buy battery packs or switch on Keep it supplied"
                : MineBridge.UNPAID.equals(status) ? "Put money in the account"
                : MineBridge.LIMIT.equals(status) ? "It starts again in the next real hour; nothing to do" : "Check what happens with the ore";
        return "[Mine] " + site.name + " " + what + (what.endsWith(".") ? " " : ". ") + todo + " (claim desk or My Businesses).";
    }
}
