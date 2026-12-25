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
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** /indc check labs. The rocket, energy and moon projects and their effects, with a made-up player; everything is removed again. */
final class LabsCheck {
    private LabsCheck() {}

    static void register() {
        Checks.add("labs", r -> {
            MinecraftServer s = r.server;
            ServerLevel lv = s.overworld();
            ProgressData d = ProgressData.get(s);
            CompoundTag before = d.root.copy();
            EconData econ = EconData.get(s);
            UUID u = UUID.nameUUIDFromBytes("labs-check".getBytes());
            ServerPlayer p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(u, "LabsCheck"));
            BlockPos desk = new BlockPos(8, lv.getMaxBuildHeight() - 20, 24), cell = desk.east(4), gen = desk.east(9);
            lv.getChunk(desk);
            var shop = ShopRegistry.get(s);
            String rec = lv.dimension().location() + "|" + gen.asLong();
            try {
                Set<String> ids = new HashSet<>();
                boolean order = true;
                for (var n : Research.ALL) {
                    order &= ids.containsAll(n.after());
                    ids.add(n.id());
                    for (var part : n.parts()) r.check(n.id() + " part " + part.item() + " exists and has a price", Prices.priced(part.item()));
                }
                r.check("22 projects, each after the ones it needs", ids.size() == 22 && order, ids.size());
                for (String b : List.of("propulsion_cell", "plasma_cell", "vacuum_chamber"))
                    r.check(b + " is sold by Hartmann", net.indcomplex.economy.Catalog.sells("hartmann_machine_tools", "indcomplex:" + b, Bank.day(s)));

                econ.bal.put(u, 2_000_000L);
                p.getInventory().clearContent();
                lv.setBlockAndUpdate(desk, Benches.DESK.get().defaultBlockState());
                d.player(u).putLong("desk", desk.asLong());
                d.player(u).putString("deskDim", lv.dimension().location().toString());
                d.player(u).putLong("level", 5);
                p.moveTo(desk.getX() + .5, desk.getY(), desk.getZ() - 1.5);
                r.check("rocket project waits for the liner alloy", Research.start(p, "r2").startsWith("Not yet"));
                var got = ProgressData.sub(d.player(u), "research");
                got.putBoolean("a1", true); got.putBoolean("a2b", true);
                r.check("no effect before the research", !Effects.of(s, u, "r2"));
                String said = Research.start(p, "r2");
                r.check("rocket project starts and takes $25,000", said.startsWith("Started") && econ.bal.get(u) == 1_975_000L, said);
                p.getInventory().setItem(0, new ItemStack(Prices.item("indcomplex:nozzle"), 6));
                p.getInventory().setItem(1, new ItemStack(Prices.item("indcomplex:combustion_chamber"), 2));
                Research.give(p, "r2");
                ItemStack plates = new ItemStack(Prices.item("indcomplex:steel_plate"), 5);
                for (int i = 0; i < 3; i++) Research.test(p, cell.north(i + 1), 0, plates);
                ItemStack more = plates.copy();
                String last = Research.test(p, cell.north(4), 0, more);
                r.check("the last test must be on the propulsion cell", last.startsWith("No project") && more.getCount() == plates.getCount(), last);
                ItemStack nozzle = p.getInventory().getItem(0);
                r.check("the cell takes a nozzle, not a plate", Research.coupon(2, nozzle) && !Research.coupon(2, plates) && !Research.coupon(3, nozzle));
                for (var x : Research.project(s, Set.of(u), "r2").getList("tests", 10)) ((CompoundTag) x).putLong("end", 0);
                int tests = Research.project(s, Set.of(u), "r2").getList("tests", 10).size();
                Research.test(p, cell, 2, nozzle);
                var lab = Research.project(s, Set.of(u), "r2");
                r.check("three tests, one of them on the cell", lab.getList("tests", 10).size() == tests + 1 && tests + 1 == 3, tests);
                for (var x : lab.getList("tests", 10)) ((CompoundTag) x).putLong("end", 0);
                Research.pass(s);
                lab = Research.project(s, Set.of(u), "r2");
                if (lab != null) lab.putLong("ends", 1);
                Research.pass(s);
                String key = "p:" + u;
                r.check("r2 is done and counts for this owner", Effects.of(s, u, "r2") && Effects.ofKey(s, key, "r2") && !Effects.ofKey(s, key, "r3"));

                var plain = new net.indcomplex.space.flight.Outcome.Odds(true, 2, false, true, false, 0);
                var t1 = new net.indcomplex.space.flight.Outcome.Odds(true, 2, false, true, false, 0, 1);
                var t3 = new net.indcomplex.space.flight.Outcome.Odds(true, 2, false, true, false, 0, 3);
                r.check("throttling halves engine failures", Math.abs(t1.engineFailure() * 2 - plain.engineFailure()) < 1e-9 && t1.landing() > plain.landing());
                r.check("landing legs halve the remaining risk", Math.abs((1 - t3.landing()) * 2 - (1 - t1.landing())) < 1e-9, t3.landing());

                for (String n : List.of("r4a", "r4b", "e3", "e4", "e4b", "l4b")) got.putBoolean(n, true);
                var v = new net.indcomplex.space.Vehicle();
                v.type = net.indcomplex.space.Kits.HERON; v.owner = key;
                r.check("a landed booster needs no service parts and half the time", net.indcomplex.space.site.MountMenu.serviceParts(s, v).isEmpty()
                        && net.indcomplex.space.site.MountMenu.serviceTicks(s, v) == net.indcomplex.space.Kits.SERVICE_TICKS / 2);
                var owned = new ShopRegistry.Rec();
                owned.dim = lv.dimension().location().toString(); owned.pos = gen; owned.owner = u;
                shop.recs.put(rec, owned);
                Effects.forget();
                r.check("your reactor gets its effects", Effects.at(lv, gen, "e3") && Effects.at(lv, gen, "e4") && !Effects.at(lv, gen, "e3b"));
                r.check("fusion gives a site 3000 kW", net.indcomplex.turnkey.power.SiteKw.supply(7, lv, gen) == 3000
                        && net.indcomplex.turnkey.power.SiteKw.supply(7, lv, gen.above(3)) == 2000);
                r.check("moon flight loads a quarter less", net.indcomplex.space.crew.Trip.oxygenNeed(s, u) == 135 && net.indcomplex.space.crew.Trip.methaneNeed(s, u) == 37);
            } finally {
                shop.recs.remove(rec);
                lv.setBlockAndUpdate(desk, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                d.root = before;
                d.setDirty();
                Effects.forget();
                econ.bal.remove(u); econ.rep.remove(u); econ.hist.remove(u); econ.inbox.remove(u); econ.setDirty();
                p.getInventory().clearContent();
            }
            r.done();
        });
    }
}
