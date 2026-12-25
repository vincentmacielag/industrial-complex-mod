/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/** /indc check careers. Works on made-up accounts and puts the save back. */
final class CareerCheck {
    private CareerCheck() {}

    static void register() {
        Checks.add("careers", r -> {
            MinecraftServer s = r.server;
            Careers.Store d = Careers.Store.get(s);
            CompoundTag before = d.root.copy();
            EconData econ = EconData.get(s);
            UUID u = UUID.randomUUID();
            try {
                r.check("switched on", Careers.on());
                // skills
                r.check("level needs 100 x level x level", Skills.levelFor(99) == 0 && Skills.levelFor(100) == 1 && Skills.levelFor(10_000) == 10);
                Skills.add(s, u, 0, 5_000, 4);
                r.check("orders of a low tier stop at their level", Skills.level(s, u, 0) == 4);
                // workers
                r.check("training grades", Workers.gradeFor(0, 0) == 0 && Workers.gradeFor(200, 0) == 1 && Workers.gradeFor(3_000, 0) == 4 && Workers.gradeFor(0, 2) == 2);
                // loans
                r.check("score and fee", Loans.score(0, 0, 0, 0) == 550 && Loans.fee(550) == 12 && Loans.fee(449) == -1 && Loans.limit(0, 850) == 5_000 && Loans.limit(4, 400) == 0);
                Loans.take(s, u, 1_000, 120);
                long left = Loans.income(s, u, 1_000, "Contract #1 Gear");
                r.check("a fifth of pay goes to the loan", left == 800 && Loans.owed(s, u) == 920);
                r.check("a transfer is not touched", Loans.income(s, u, 500, "From a friend") == 500 && Loans.owed(s, u) == 920);
                r.check("a property refund goes all to the loan", Loans.income(s, u, 2_000, "Property sale") == 1_080 && Loans.owed(s, u) == 0 && Loans.rec(s, u).getInt("repaid") == 1);
                r.check("credit never buys shares or exchange goods", !Loans.buys("Exchange: 1x Gear") && !Loans.buys("Buyout: x") && !Loans.buys("Permit: Power Grid") && Loans.buys("Bought 1x Steel"));
                // rivals: same money, other names
                boolean same = true, leans = true, kept = true;
                int match = 0, total = 0;
                for (int i = 0; i < 2_000; i++) {
                    ContractBoard.Contract c = new ContractBoard.Contract();
                    c.id = i; c.item = "indcomplex:circuit_board"; c.budget = 10_000 + i; c.qty = 4;
                    var bids = ContractBoard.rivalBids(c);
                    Random old = new Random(c.id * 7717L + c.budget);
                    List<String> all = new ArrayList<>();
                    for (var co : net.indcomplex.core.Companies.ALL.values()) if (co.kind() == net.indcomplex.core.Companies.Kind.RIVAL) all.add(co.id());
                    Collections.shuffle(all, old);
                    int n = 2 + old.nextInt(3);
                    List<Long> want = new ArrayList<>();
                    for (int k = 0; k < n; k++) want.add(Math.max(1, Math.round(c.budget * (0.72 + 0.28 * old.nextDouble()))));
                    same &= want.equals(new ArrayList<>(bids.values()));
                    for (int k = 0; k < n; k++) kept &= Rivals.index(all.get(k)) >= 0 || bids.containsKey(all.get(k));
                    Map<String, Long> ownFive = new LinkedHashMap<>();
                    for (int k = 0; k < n; k++) ownFive.put(Rivals.IDS[k], want.get(k));
                    total++;
                    if (Rivals.named(c, ownFive).containsKey("precision_dynamics")) match++;
                }
                r.check("rival bids are the same amounts as before", same);
                r.check("an NPC company's bid keeps its name", kept);
                r.check("the electronics shop bids on electronics more often", match > total * 7 / 10);
                Rivals.acquire(s, u, "kessler_sons", 150_000);
                r.check("a bought shop is replaced and pays", Rivals.owned(s, u).size() == 1 && !Rivals.name(s, "kessler_sons", "").equals("Kessler & Sons") && Rivals.incomePer(Rivals.owned(s, u).get(0)) == 750);
                // passive cap
                UUID cap = UUID.randomUUID();
                r.check("passive income stops at $80k an hour", Careers.capped(s, cap, 70_000) == 70_000 && Careers.capped(s, cap, 70_000) == 10_000 && Careers.capped(s, cap, 1) == 0);
                // projects
                for (int type = 0; type < 3; type++) {
                    List<String> missing = new ArrayList<>();
                    for (int st = 0; st < 4; st++) for (var n : Projects.needs(type, st)) if (n.item() == Items.AIR) missing.add(n.key());
                    r.check(Projects.NAMES[type] + ": every part exists " + missing, missing.isEmpty());
                    for (int st = 1; st <= 4; st++) {
                        var earlier = Designs.plan(type, st - 1).blocks;
                        var later = Designs.plan(type, st).blocks;
                        boolean keeps = earlier.entrySet().stream().allMatch(e -> later.get(e.getKey()) == e.getValue());
                        boolean inside = later.keySet().stream().allMatch(q -> q.getX() >= 0 && q.getZ() >= 0 && q.getX() < 48 && q.getZ() < 48);
                        r.check(Projects.NAMES[type] + " stage " + st + " adds without changing and stays on the site", keeps && inside && later.size() > earlier.size());
                    }
                }
                ServerLevel lv = s.overworld();
                BlockPos test = new BlockPos(0, lv.getMaxBuildHeight() - 3, 0);
                lv.setBlock(test, Blocks.OAK_PLANKS.defaultBlockState(), 2);
                r.check("builders never replace a placed block", !Projects.place(lv, test, Blocks.BRICKS.defaultBlockState()) && lv.getBlockState(test).is(Blocks.OAK_PLANKS));
                lv.removeBlock(test, false);
                CompoundTag pr = Projects.record(s, u, 0, 30_000_000 - 100, 64, 30_000_000 - 100, new BlockPos(30_000_000 - 101, 65, 30_000_000 - 101));
                for (var n : Projects.needs(0, 0)) pr.getCompound("have").putInt(n.key(), n.count());
                CompoundTag contrib = new CompoundTag();
                contrib.putLong(u.toString(), 100);
                pr.put("contrib", contrib);
                int rep = econ.rep(u);
                Projects.advance(s, pr);
                r.check("a full stage advances once and gives reputation", pr.getInt("stage") == 1 && econ.rep(u) == rep + 5 && pr.getCompound("have").isEmpty());
                Projects.advance(s, pr);
                r.check("an empty stage does not advance", pr.getInt("stage") == 1);
                Projects.remove(s, pr.getInt("id"));
                r.check("the trophy items exist", BuiltInRegistries.ITEM.containsKey(net.indcomplex.core.Reg.id("trophy_gold")));
                inWorld(r, s, lv, econ);
            } finally {
                for (String k : List.copyOf(d.root.getAllKeys())) d.root.remove(k);
                d.root.merge(before);
                d.setDirty();
                econ.rep.remove(u);
                econ.bal.remove(u);
                Rivals.load(s);
            }
            r.done();
        });
    }

    private static void inWorld(Checks.Report r, MinecraftServer s, ServerLevel lv, EconData econ) {
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("careers-check".getBytes()), "careers_check"));
        UUID u = p.getUUID();
        econ.bal.put(u, 1_000_000L);
        econ.rep.put(u, 100);
        try {
            for (int cx = 120; cx <= 130; cx++) for (int cz = 120; cz <= 130; cz++) { lv.setChunkForced(cx, cz, true); lv.getChunk(cx, cz); }
            // loan: cost shown, then borrowed; credit pays a supplier first
            String ask = Loans.ask(p, 5_000);
            r.check("the loan shows its cost first: " + ask, Loans.owed(s, u) == 0 && ask.contains("pay back"));
            Loans.confirm(p);
            long credit = Loans.credit(s, u), own = econ.balance(u);
            r.check("confirm borrows store credit, not cash", credit == 5_000 && Loans.owed(s, u) > 5_000 && own == 1_000_000L);
            r.check("credit pays a purchase before own money", net.indcomplex.economy.Bank.charge(p, 1_200, "Bought 1x steel") && Loans.credit(s, u) == 3_800 && econ.balance(u) == own);
            r.check("credit does not buy an exchange listing", net.indcomplex.economy.Bank.charge(p, 100, "Exchange: 1x Gear") && Loans.credit(s, u) == 3_800 && econ.balance(u) == own - 100);
            Loans.giveBack(p);
            Loans.repay(p, Long.MAX_VALUE);
            r.check("unused credit returned and the rest paid off", Loans.owed(s, u) == 0 && Loans.credit(s, u) == 0);
            // site and building
            int x0 = 1_950, z0 = 1_950;
            int[] y = new int[1];
            String no = Projects.check(lv, x0, z0, 0, y);
            r.check("open ground is a good site: " + no, no == null);
            if (no == null) {
                CompoundTag pr = Projects.record(s, u, 0, x0, y[0], z0, new BlockPos(x0 - 1, y[0] + 1, z0));
                r.check("the site is protected", Projects.protects(lv, new BlockPos(x0 + 5, y[0] + 1, z0 + 5)) && !Projects.protects(lv, new BlockPos(x0 - 5, y[0] + 1, z0)));
                r.check("a second site may not overlap", Projects.check(lv, x0 + 10, z0 + 10, 0, new int[1]) != null);
                var iron = BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id("steel_plate"));
                p.getInventory().clearContent();
                p.getInventory().add(new net.minecraft.world.item.ItemStack(iron, 64));
                Projects.deliver(p, pr.getInt("id"));
                r.check("hand in takes exactly what is carried", pr.getCompound("have").getInt("steel_plate") == 64 && p.getInventory().countItem(iron) == 0);
                r.check("delivered work cannot be refunded", Projects.cancel(p, pr.getInt("id")).contains("stays"));
                long t0 = System.nanoTime();
                pr.putInt("stage", 4);
                Projects.queue(lv, pr);
                for (int i = 0; i < 2_000 && pr.getInt("built") != 5; i++) Projects.tick(s);
                r.check("the finished grid is built (" + (System.nanoTime() - t0) / 1_000_000 + " ms in all)", pr.getInt("built") == 5);
                int wrong = 0;
                var plan = Designs.plan(0, 4).blocks;
                for (var e : plan.entrySet()) if (e.getValue().getBlock() != lv.getBlockState(e.getKey().offset(x0, y[0], z0)).getBlock()) wrong++;
                r.check("blocks as planned, " + wrong + " of " + plan.size() + " differ", wrong == 0);
                r.check("income is 1% of the value", Projects.income(pr) == Math.round(Projects.value(0) * 0.01) && Projects.value(0) > 5_000);
                for (String tab : Net.TABS) r.check("tab " + tab + " has rows", !Net.snapshot(p, tab).getList("rows", 10).isEmpty());
                Projects.remove(s, pr.getInt("id"));
                for (BlockPos q : BlockPos.betweenClosed(x0, y[0] + 1, z0, x0 + 47, y[0] + 24, z0 + 31)) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            }
            // a worker: trained, carries more, foreman costs and doubles the wage
            var npc = net.indcomplex.world.World.NPC.get().create(lv);
            npc.setup("machinist_union", "loader", "steelworker", "Check Loader", new BlockPos(1_930, -60, 1_930));
            npc.hireWorker(u, lv.getDayTime() / 24000L, new BlockPos(1_930, -60, 1_930));
            r.check("a new loader carries 16", Workers.trip(npc) == 16);
            for (int i = 0; i < 600; i++) Workers.moved(npc);
            r.check("600 trips make him Skilled: carries 32", Workers.grade(npc) == 2 && Workers.trip(npc) == 32);
            int wage = npc.wage();
            Workers.tag(npc).putBoolean("foreman", true);
            r.check("a foreman earns twice", npc.wage() == 2 * wage);
            var saved = new CompoundTag();
            npc.saveWithoutId(saved);
            var again = net.indcomplex.world.World.NPC.get().create(lv);
            again.load(saved);
            r.check("training survives a save", Workers.grade(again) == 2 && Workers.foreman(again));
        } finally {
            for (int cx = 120; cx <= 130; cx++) for (int cz = 120; cz <= 130; cz++) lv.setChunkForced(cx, cz, false);
            p.getInventory().clearContent();
            econ.rep.remove(u);
            econ.bal.remove(u);
        }
    }
}
