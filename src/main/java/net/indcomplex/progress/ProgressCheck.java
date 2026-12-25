/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;

import java.util.*;

/** /indc check progress. Works on made-up accounts and removes them again. */
final class ProgressCheck {
    private ProgressCheck() {}

    static void register() {
        Checks.add("progress", r -> {
            MinecraftServer s = r.server;
            ProgressData d = ProgressData.get(s);
            CompoundTag before = d.root.copy();
            UUID u = UUID.randomUUID();
            EconData econ = EconData.get(s);
            ContractBoard board = ContractBoard.get(s);
            int nextId = board.nextId;
            try {
                r.check("switched on", Progress.on());
                // head start
                econ.bal.put(u, 120_000L);
                econ.rep.put(u, 45);
                Backfill.one(s, d, u);
                r.check("head start: reputation 40+ is Known with every company", Regulars.trust(d, Set.of(u), "meridian_motors") == 20);
                r.check("head start: cash goals granted", d.player(u).getCompound("goals").contains("cash_100k"));
                int goals = d.player(u).getCompound("goals").size();
                Backfill.one(s, d, u);
                r.check("head start twice changes nothing", Regulars.trust(d, Set.of(u), "meridian_motors") == 20 && d.player(u).getCompound("goals").size() == goals);
                // levels
                Levels.Shop big = new Levels.Shop(8, 8, 4, false, true, true, true), none = new Levels.Shop(0, 0, -1, false, false, false, false);
                r.check("levels need both money and machines", Levels.met(5_000_000, none) == 1 && Levels.met(0, big) == 1 && Levels.met(3_000_000, big) == 5 && Levels.met(20_000, big) == 2);
                // the feed and the trust bonus
                ContractBoard.Contract c = new ContractBoard.Contract();
                c.id = -7; c.kind = ContractBoard.BID; c.item = "indcomplex:turbine_disk"; c.issuer = "helix_propulsion"; c.qty = 2; c.tier = 2;
                c.budget = 10_000; c.winBid = 8_000; c.winner = u; c.state = ContractBoard.S_DONE;
                r.check("the item is one a customer may repeat", Regulars.repeatable(s, c.item));
                r.check("Known pays 2% of the price", Regulars.extra(s, c, u) == 160, Regulars.extra(s, c, u));
                for (int i = 0; i < 4; i++) Feed.done(s, c, 8_160);
                r.check("four deliveries make a Regular", Regulars.level(Regulars.trust(d, Set.of(u), c.issuer)) == 2, Regulars.trust(d, Set.of(u), c.issuer));
                r.check("delivered money and orders counted once", d.player(u).getLong("orders") >= 4 && d.player(u).getLong("money") >= 4 * 8_160);
                // offers and a standing deal
                String seller = u.toString();
                r.check("a Regular gets an offer", Regulars.offer(s, d, u, seller, new Random(1)));
                CompoundTag o = Regulars.shop(d, seller).getList("offers", 10).getCompound(0);
                long fresh = Contracts.freshBudget(c.item, 2, 2, net.indcomplex.economy.Bank.now(s));
                r.check("repeat order pays 86% of a new order's budget", fresh > 0 && o.getLong("price") == Math.round(0.86 * fresh), o.getLong("price") + " of " + fresh);
                r.check("same item is not offered twice", !Regulars.offer(s, d, u, seller, new Random(2)));
                // unknown keys survive a save and load
                d.root.putString("later_version", "kept");
                CompoundTag saved = d.save(new CompoundTag(), s.registryAccess());
                ProgressData back = ProgressData.load(saved, s.registryAccess());
                r.check("save and load keep everything", back.root.getString("later_version").equals("kept") && back.player(u).getLong("orders") == d.player(u).getLong("orders"));
                r.check("every goal has its own id", Goals.ALL.stream().map(Goals.Goal::id).distinct().count() == Goals.ALL.size());
                for (int t = 0; t < 4; t++) r.check("trophy " + t + " exists", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Trophies.item(t)).getPath().startsWith("trophy_"));
            } finally {
                d.root = before;
                d.setDirty();
                econ.bal.remove(u);
                econ.rep.remove(u);
                econ.hist.remove(u);
                econ.inbox.remove(u);
                econ.setDirty();
                board.nextId = Math.max(board.nextId, nextId);
            }
            r.done();
        });
    }
}
