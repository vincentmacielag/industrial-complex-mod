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
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.EconNet;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.indcomplex.metals.Smelters;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** /indc check marks. A made-up player walks through marks, a certified order, research and a trophy; everything is removed again. */
final class MarksCheck {
    private MarksCheck() {}

    static void register() {
        Checks.add("marks", r -> {
            MinecraftServer s = r.server;
            ServerLevel lv = s.overworld();
            ProgressData d = ProgressData.get(s);
            CompoundTag before = d.root.copy();
            EconData econ = EconData.get(s);
            ContractBoard board = ContractBoard.get(s);
            Set<Integer> had = new HashSet<>();
            for (var c : board.contracts) had.add(c.id);
            UUID u = UUID.nameUUIDFromBytes("marks-check".getBytes()), other = UUID.nameUUIDFromBytes("marks-other".getBytes());
            ServerPlayer p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(u, "MarksCheck"));
            ServerPlayer q = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(other, "MarksOther"));
            BlockPos base = new BlockPos(8, lv.getMaxBuildHeight() - 20, 8), desk = base.east(2), rig = base.east(4), tester = base.east(6);
            lv.getChunk(base);
            var shop = ShopRegistry.get(s);
            List<String> recs = new ArrayList<>();
            try {
                p.getInventory().clearContent();
                q.getInventory().clearContent();
                p.moveTo(base.getX() + .5, base.getY(), base.getZ() - 1.5);
                econ.bal.put(u, 2_000_000L);
                lv.setBlockAndUpdate(base, Cabinets.CABINET.get().defaultBlockState());
                var cab = (Cabinets.CabinetBE) lv.getBlockEntity(base);
                cab.owner = u;
                d.player(u).putLong("cabinet", base.asLong());
                d.player(u).putString("cabinetDim", lv.dimension().location().toString());
                r.check("cabinet: owner may use it, a stranger may not", cab.mayUse(p) && !cab.mayUse(q));

                // Quality Mark
                r.check("apply is refused before the requirements", Marks.apply(p, "quality").startsWith("Not yet") && econ.bal.get(u) == 2_000_000L);
                cab.setItem(0, item("indcomplex:digital_caliper", 1));
                var rec = new ShopRegistry.Rec();
                rec.dim = lv.dimension().location().toString(); rec.pos = base.north(3); rec.owner = u; rec.snap.putString("typeId", "quality_lab");
                shop.recs.put("indc-marks-check", rec); recs.add("indc-marks-check");
                int[] grades = new int[20]; Arrays.fill(grades, 1);
                d.player(u).put("grades", new IntArrayTag(grades));
                String said = Marks.apply(p, "quality");
                r.check("apply takes the fee once", said.startsWith("Applied") && econ.bal.get(u) == 1_995_000L, said);
                r.check("a second apply takes nothing", Marks.apply(p, "quality").startsWith("Already") && econ.bal.get(u) == 1_995_000L);
                r.check("audit refused without samples", Marks.startAudit(p, "quality").startsWith("The cabinet holds 0"));
                ItemStack part = item("indcomplex:shaft", 3);
                part.set(Machines.GRADE.get(), 1);
                part.set(Machines.INSPECTED.get(), true);
                cab.setItem(1, part.copy());
                r.check("parts inspected before applying do not count", Marks.startAudit(p, "quality").startsWith("The cabinet holds 0"));
                Marks.stamp(s, u, part);
                cab.setItem(1, part);
                String started = Marks.startAudit(p, "quality");
                r.check("audit starts with three stamped samples", started.startsWith("The auditor"), started);
                Marks.pass(s);
                r.check("the audit takes a while", !Marks.has(s, u, "quality"));
                Marks.application(s, Set.of(u), "quality").putLong("ends", Bank.now(s));
                Marks.pass(s);
                boolean cert = false;
                for (int i = 0; i < 9; i++) cert |= cab.getItem(i).is(Cabinets.CERTIFICATE.get());
                r.check("passed: mark held, certificate in a drawer, application gone", Marks.has(s, u, "quality") && cert && Marks.application(s, Set.of(u), "quality") == null);
                r.check("samples are still there and unstamped", cab.getItem(1).getCount() == 3 && cab.getItem(1).get(net.minecraft.core.component.DataComponents.CUSTOM_DATA) == null);

                // level 4 asks for the Flight Mark
                Levels.Shop noMark = new Levels.Shop(8, 8, 4, false, false, true, false), mark = new Levels.Shop(8, 8, 4, false, false, true, true);
                r.check("level 4 needs the Flight Mark", Levels.met(1_000_000, noMark) == 3 && Levels.met(1_000_000, mark) == 4);
                d.player(u).putLong("level", 4);
                Levels.refresh(s, u, true);
                r.check("a level already reached is kept", Levels.level(s, u) == 4);

                // certified orders
                Certified.pass(s);
                List<ContractBoard.Contract> mine = board.contracts.stream().filter(c -> !had.contains(c.id) && c.mark.equals("quality")).toList();
                r.check("two certified places for a held mark", mine.size() == 2, mine.size());
                if (!mine.isEmpty()) {
                    var c = mine.get(0);
                    r.check("certified pay is above the fee part", c.budget >= 18_750 && c.minGrade == 1, c.budget);
                    var back = ContractBoard.load(board.save(new CompoundTag(), s.registryAccess()), s.registryAccess()).find(c.id);
                    r.check("the mark is saved with the order", back != null && back.mark.equals("quality"));
                    String no = EconNet.staffBid(q, c.id, c.budget);
                    r.check("no mark, no bid", no != null && !c.bids.containsKey(other), no);
                    c.state = ContractBoard.S_AWARDED; c.winner = u; c.winBid = c.budget; c.deliverBy = Bank.now(s) + 1000;
                    ItemStack loose = new ItemStack(Prices.item(c.item), c.qty);
                    loose.set(Machines.GRADE.get(), 0);
                    p.getInventory().setItem(0, loose);
                    r.check("uninspected parts are refused", EconNet.checkDeliver(p, c.id) != null && p.getInventory().getItem(0).getCount() == c.qty);
                    p.getInventory().getItem(0).set(Machines.INSPECTED.get(), true);
                    long bal = econ.bal.get(u);
                    String res = EconNet.checkDeliver(p, c.id);
                    r.check("inspected parts deliver and pay the bid only", res == null && p.getInventory().getItem(0).isEmpty() && econ.bal.get(u) - bal == c.winBid, res);
                    Certified.won(s, c);
                    Certified.won(s, c);
                    r.check("two certified wins an hour", !Certified.mayWin(s, u));
                }

                // research
                lv.setBlockAndUpdate(desk, Benches.DESK.get().defaultBlockState());
                d.player(u).putLong("desk", desk.asLong());
                d.player(u).putString("deskDim", lv.dimension().location().toString());
                p.moveTo(desk.getX() + .5, desk.getY(), desk.getZ() - 1.5);
                r.check("locked furnace recipe before research", !Research.mayMelt(s, u, "al_li_ingot") && Research.mayMelt(s, null, "titanium_vacuum"));
                long bal = econ.bal.get(u);
                Research.start(p, "a1");
                r.check("start takes the cash", bal - econ.bal.get(u) == 5_000);
                p.getInventory().clearContent();
                p.getInventory().setItem(0, item("indcomplex:aluminum_plate", 20));
                Research.give(p, "a1");
                r.check("give takes only what is needed", p.getInventory().getItem(0).getCount() == 4, p.getInventory().getItem(0).getCount());
                Research.cancel(p, "a1");
                int plates = 0;
                for (int i = 0; i < 36; i++) if (Prices.idOf(p.getInventory().getItem(i).getItem()).endsWith("aluminum_plate")) plates += p.getInventory().getItem(i).getCount();
                r.check("stop gives back money and parts once", econ.bal.get(u) == bal && plates == 20 && Research.cancel(p, "a1").startsWith("Only"), plates);
                Research.start(p, "a1");
                Research.give(p, "a1");
                ItemStack coupons = item("indcomplex:steel_plate", 5);
                Research.test(p, tester, 0, coupons);
                String busy = Research.test(p, tester, 0, coupons);
                r.check("one test at a time on a block", busy.startsWith("A test is running") && coupons.getCount() == 4, busy);
                ItemStack shaft = item("indcomplex:shaft", 2);
                shaft.set(Machines.GRADE.get(), 2);
                r.check("test coupons by block", Research.coupon(1, shaft) && !Research.coupon(0, shaft) && Research.coupon(0, coupons));
                Research.test(p, rig, 1, shaft);
                for (var x : Research.project(s, Set.of(u), "a1").getList("tests", 10)) ((CompoundTag) x).putLong("end", 0);
                Research.pass(s);
                CompoundTag lab = Research.project(s, Set.of(u), "a1");
                r.check("timer starts after parts and tests", lab != null && lab.contains("ends"));
                if (lab != null) lab.putLong("ends", 1);
                Research.pass(s);
                r.check("research done opens the alloy", Research.has(s, u, "a1") && Research.mayMelt(s, u, "al_li_ingot") && Research.project(s, Set.of(u), "a1") == null);
                ProgressData.sub(d.player(u), "research").putBoolean("m1", true);
                r.check("machining research is 5 percent", Research.bonus(s, u) == 5);
                r.check("six alloy recipes in the vacuum furnace", Smelters.forKind(Smelters.Kind.VACUUM).stream().filter(x -> Benches.ALLOYS.contains(x.id())).count() == 6);
                for (String a : Benches.ALLOYS) r.check(a + " has a price", Prices.priced("indcomplex:" + a), Prices.base("indcomplex:" + a));
                for (String b : List.of("records_cabinet", "research_desk", "materials_tester", "cutting_rig"))
                    r.check(b + " is sold by Hartmann", net.indcomplex.economy.Catalog.sells("hartmann_machine_tools", "indcomplex:" + b, Bank.day(s)));

                // one trophy per goal
                p.getInventory().clearContent();
                String goal = Goals.ALL.get(0).id();
                ProgressData.sub(d.player(u), "goals").putLong(goal, 1);
                String one = Goals.claim(p, goal);
                p.getInventory().clearContent();   // as if placed or stored away
                r.check("a trophy is claimed once", one == null && Goals.claim(p, goal) != null, one);
            } finally {
                lv.removeBlockEntity(base);
                for (BlockPos pos : List.of(base, desk)) lv.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(base).inflate(8), e -> e.getTags().contains("indc_audit"))) e.discard();
                recs.forEach(shop.recs::remove);
                board.contracts.removeIf(c -> !had.contains(c.id));
                board.setDirty();
                d.root = before;
                d.setDirty();
                for (UUID x : List.of(u, other)) { econ.bal.remove(x); econ.rep.remove(x); econ.hist.remove(x); econ.inbox.remove(x); }
                econ.setDirty();
                p.getInventory().clearContent();
            }
            r.done();
        });
    }

    private static ItemStack item(String id, int n) { return new ItemStack(Prices.item(id), n); }
}
