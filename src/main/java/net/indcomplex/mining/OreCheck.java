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
import net.indcomplex.core.Checks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** /indc check mines: works on its own copy of the data, the world's records are not touched. */
final class OreCheck {
    private OreCheck() {}

    static void register() {
        Checks.add("mines", r -> {
            var reg = r.server.registryAccess();
            UUID u = new UUID(1, 2);
            OreData d = new OreData();
            d.grant("biz:check", "site_a");
            OreData.Plot p = new OreData.Plot();
            p.pad = "site_a_p1"; p.site = "site_a"; p.account = "biz:check"; p.payer = u; p.rented = true; p.rentUntil = 9; p.lastTime = 48_000;
            p.miners.add(u); p.robots = 3; p.robotDays = 4;
            p.rack.set(12, new ItemStack(Items.IRON_PICKAXE));
            d.plots.put(p.pad, p);
            d.count(u, 72_000, 500);
            OreData e = OreData.load(d.save(new CompoundTag(), reg), reg);
            OreData.Plot q = e.plots.get(p.pad);
            r.check("access survives save and load", e.hasAccess("biz:check", "site_a") && !e.hasAccess("biz:check", "site_b"));
            r.check("plot record survives save and load", q != null && q.rented && q.rentUntil == 9 && q.lastTime == 48_000 && q.miners.size() == 1
                    && q.robots == 3 && q.robotDays == 4 && u.equals(q.payer) && q.rack.get(12).is(Items.IRON_PICKAXE));
            r.check("hourly cap counts and starts again", e.capLeft(u, 72_000) == OreApi.HOUR_CAP - 500 && e.capLeft(u, 144_000) == OreApi.HOUR_CAP);
            e.handOver("biz:check", u);
            r.check("a closed business hands access and plots to the owner", e.hasAccess(u.toString(), "site_a") && !e.hasAccess("biz:check", "site_a")
                    && e.plots.get(p.pad).account.equals(u.toString()));
            boolean sizes = !MineSites.all().isEmpty();
            for (MineSites.Site s : MineSites.all()) sizes &= OreApi.capacity(OreApi.key(s.id)) == (s.quarry() ? 540 : 270) && OreApi.siteOf(OreApi.key(s.id)).equals(s.id);
            r.check("warehouse section size of every site", sizes);

            // one day of work on a private set of books: a fake company, nobody's money moves
            MineSites.Site site = MineSites.all().get(0);
            var books = new CargoData();
            long[] paid = {0}, clock = {144_000};
            Env env = new Env(r.server, books) {
                @Override public long now() { return clock[0]; }
                @Override public boolean anyOnline(String account) { return true; }
                @Override public UUID person(String account, UUID fallback) { return fallback; }
                @Override public String debit(String account, UUID actor, long amount, String why) { paid[0] += amount; return null; }
            };
            OreData w = new OreData();
            OreData.Plot m = new OreData.Plot();
            m.pad = site.id + "_p1"; m.site = site.id; m.account = u.toString(); m.payer = u;
            m.miners.add(u);
            w.plots.put(m.pad, m);
            String key = OreApi.key(site.id);
            Runnable day = () -> { for (int i = 0; i < OreWork.DAY / OreWork.STEP; i++) OreWork.step(m); m.progress = 0; OreWork.period(env, w, m, site); };
            day.run();
            int got = books.used(m.account, key);
            r.check("a day of a miner reaches the warehouse and is paid once", got > 0 && m.lastOut > 0 && paid[0] > 0, m.lastOut + " items");
            var full = books.store(m.account, key);
            full.clear();
            for (int i = 0; i < OreApi.capacity(key); i++) full.add(new ItemStack(Items.STICK, 64));
            long before = paid[0];
            day.run();
            r.check("a full warehouse: no wage, nothing thrown away", paid[0] == before && OreWork.FULL.equals(m.status) && full.size() == OreApi.capacity(key));
            full.clear();
            w.count(u, clock[0], OreApi.HOUR_CAP);
            day.run();
            r.check("over the hourly limit nothing is made or paid", paid[0] == before && full.isEmpty() && OreWork.LIMIT.equals(m.status));
            w.ledger.clear();
            long was = paid[0];
            for (int i = 0; i < OreWork.DAY / OreWork.STEP / 2; i++) OreWork.step(m);
            for (int i = 0; i < 5; i++) m.miners.add(new UUID(9, i));
            OreWork.step(m);
            OreWork.period(env, w, m, site);
            long half = paid[0] - was;
            r.check("miners brought in late are not paid or credited for the whole day", half > 0 && half < net.indcomplex.shop.ShopServer.wage("miner"), half + " paid");
            boolean looks = true;
            for (String look : MineShed.LOOKS) looks &= r.server.getStructureManager().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "mine/shed_" + look)).isPresent();
            r.check("all four warehouse buildings load", looks);
            MineProof.run(r);   // ends the report
        });
    }
}
