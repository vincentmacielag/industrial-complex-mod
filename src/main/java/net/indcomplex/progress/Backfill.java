/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.IndComplex;
import net.indcomplex.clients.Customers;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.machine.Machines;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.*;

/** Head start for players who were here before: once, for every account, offline ones too. */
final class Backfill {
    private Backfill() {}

    static void run(MinecraftServer s) {
        if (!Progress.on()) return;
        ProgressData d = ProgressData.get(s);
        if (d.root.getBoolean("backfill")) return;
        d.root.putBoolean("backfill", true);
        d.setDirty();
        Set<UUID> all = new LinkedHashSet<>(EconData.get(s).bal.keySet());
        for (UUID u : all) Feed.safe(() -> one(s, d, u));
        IndComplex.LOG.info("progress: head start given to {} accounts", all.size());
    }

    static void one(MinecraftServer s, ProgressData d, UUID u) {
        Set<UUID> who = ProgressData.members(s, u);
        Levels.Shop sh = Levels.shop(s, who);
        int level = 1;
        if (sh.tier2() >= 1 || sh.lotRank() >= 1) level = 2;
        if (sh.lotRank() >= 3 || sh.tier2() >= 8) level = 3;
        if (sh.lotRank() >= 4 || sh.aerospace()) level = 4;
        if (sh.pad()) level = 5;
        CompoundTag p = d.player(u);
        if (level > 1) p.putLong("level", Math.max(level, p.getLong("level")));
        p.putLong("money", Math.max(Levels.MONEY[level], p.getLong("money")));
        long parts = 0;
        boolean madeA = false;
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            if (r.owner == null || !who.contains(r.owner)) continue;
            parts += r.snap.getInt("parts");
            madeA |= r.snap.getInt("parts") > 0 && r.snap.getInt("grade") == 0;
        }
        p.putLong("parts", Math.max(parts, p.getLong("parts")));
        if (madeA) p.putBoolean("madeA", true);
        // trust: reputation 40 or more starts Known with every company; plus 10 for each finished order still on the board
        Map<String, Integer> done = new HashMap<>();
        int orders = 0;
        for (var c : ContractBoard.get(s).contracts) if (c.state == ContractBoard.S_DONE && c.winner != null && who.contains(c.winner)) {
            orders++;
            if (!Customers.is(c.issuer)) done.merge(c.issuer, 10, Integer::sum);
        }
        p.putLong("orders", Math.max(orders, p.getLong("orders")));
        int rep = 0;
        for (UUID m : who) rep = Math.max(rep, EconData.get(s).rep(m));
        int start = rep >= 40 ? 20 : rep / 2;
        for (String issuer : Regulars.ISSUERS) {
            int t = start + done.getOrDefault(issuer, 0);
            if (t > Regulars.trust(d, Set.of(u), issuer)) Regulars.change(d, Set.of(u), issuer, t - Regulars.trust(d, Set.of(u), issuer));
        }
        Levels.refresh(s, u, true);
        int goals = d.player(u).getCompound("goals").size();
        if (level > 1 || goals > 0)
            d.player(u).putString("welcome", "[Progress] Your shop starts at " + Levels.NAMES[Levels.level(s, u)] + ". " + goals + " goals already done. Open the Progress app on the Tablet.");
    }
}
