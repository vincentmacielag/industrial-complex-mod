/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.ListPaid;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.brand.Brand;
import net.indcomplex.machine.brand.Brands;
import net.indcomplex.oil.Oil;
import net.indcomplex.oil.PumpjackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PriceRulesCheck {
    private PriceRulesCheck() {}

    static void init() {
        Checks.add("prices", r -> {
            var server = r.server;
            long day = Bank.day(server);

            // 1 counters
            for (String p : new String[]{"composite_layup_cell", "civil_plane", "refinery"}) {
                String id = Prices.ind(p);
                long pays = PriceRules.counterPays(stack(id), Prices.base(id) * 125 / 100);
                r.check("1 a counter pays at most 85% of list for " + p, PriceRules.shopSells(id) && pays > 0 && pays <= Prices.base(id) * 85 / 100, pays + " of " + Prices.base(id));
            }
            String jet = Prices.ind("fighter_jet");
            r.check("1 a thing no shop sells keeps its listed counter price", !PriceRules.shopSells(jet) && PriceRules.counterPays(stack(jet), 1234) == 1234, PriceRules.counterPays(stack(jet), 1234));
            for (MachineType t : new MachineType[]{MachineType.AUTOCLAVE, MachineType.ROBOTIC_LINE, MachineType.LAYUP_CELL}) {
                ItemStack cheap = Brands.stack(t, Brand.GRINDLOW);
                long ask = Brands.price(t, Brand.GRINDLOW), pays = PriceRules.counterPays(cheap, t.price * 125L / 100);
                r.check("1 a budget brand " + t.id + " sells for less than its dealer asks", pays > 0 && pays < ask && PriceRules.value(cheap) <= ask, pays + " against " + ask);
            }

            // 13 the chip and electronics machines: new list price, and one bought before the rise is never worth more than it cost then
            MachineType[] dear = {MachineType.CRYSTAL_PULLER, MachineType.WAFER_LINE, MachineType.WAFER_SAW, MachineType.LITHOGRAPHY_CELL,
                    MachineType.PROCESS_CLUSTER, MachineType.ASSEMBLY_TEST_LINE, MachineType.EUV_SCANNER, MachineType.SMT_LINE,
                    MachineType.COMPUTER_LINE, MachineType.BURN_IN_RACK};
            long[] now = {180_000, 150_000, 180_000, 1_200_000, 650_000, 320_000, 6_000_000, 120_000, 180_000, 140_000};
            for (int i = 0; i < dear.length; i++) {
                MachineType t = dear[i];
                String id = Prices.ind(t.id);
                long was = ListPaid.old(t);
                ItemStack owned = stack(id), bought = ListPaid.stamp(stack(id));
                r.check("13 " + t.id + " lists at " + now[i], Prices.base(id) == now[i] && was < now[i], Prices.base(id));
                r.check("13 " + t.id + " owned from before counts at the old price", PriceRules.value(owned) == was && PriceRules.value(bought) == now[i],
                        PriceRules.value(owned) + " / " + PriceRules.value(bought));
                long most = PriceRules.counterPays(owned, 1_000_000_000L);
                for (var b : Prices.bids(id, day, owned, "")) most = Math.max(most, b.unit());
                for (var b : Prices.bids(id, day, owned, "hartmann_machine_tools")) most = Math.max(most, b.unit());
                r.check("13 " + t.id + " owned from before never sells for more than it cost", most < was, most + " against " + was);
                var be = new ProductionMachineBlockEntity(net.minecraft.core.BlockPos.ZERO,
                        ((net.minecraft.world.item.BlockItem) bought.getItem()).getBlock().defaultBlockState());
                be.setListPaid(now[i]);
                Long kept = be.collectComponents().get(ListPaid.LIST_PAID.get());
                r.check("13 " + t.id + " keeps its bought price when placed and broken", kept != null && kept == now[i], kept);
                be.setBrand("grindlow");
                var drops = net.minecraft.world.level.block.Block.getDrops(be.getBlockState(), server.overworld(), net.minecraft.core.BlockPos.ZERO, be);
                ItemStack drop = drops.isEmpty() ? ItemStack.EMPTY : drops.get(0);
                r.check("13 " + t.id + " broken keeps its brand and bought price", Brands.of(drop) == Brand.GRINDLOW && drop.getOrDefault(ListPaid.LIST_PAID.get(), 0L) == now[i],
                        Brands.of(drop) + " " + drop.get(ListPaid.LIST_PAID.get()));
                r.check("13 " + t.id + " bought on a discount day counts what was paid", PriceRules.value(ListPaid.stamp(stack(id), was + 1)) == was + 1, was + 1);
            }

            // 13 the same for the pumpjack and the refinery
            MachineType[] wells = {MachineType.PUMPJACK, MachineType.REFINERY};
            long[] wellWas = {900, 1_400}, wellNow = {18_000, 160_000};
            for (int i = 0; i < wells.length; i++) {
                String id = Prices.ind(wells[i].id);
                ItemStack owned = stack(id), bought = ListPaid.stamp(stack(id));
                r.check("13 " + wells[i].id + " owned from before counts at the old price", PriceRules.value(owned) == wellWas[i] && PriceRules.value(bought) == wellNow[i],
                        PriceRules.value(owned) + " / " + PriceRules.value(bought));
                long most = PriceRules.counterPays(owned, 1_000_000_000L);
                for (var b : Prices.bids(id, day, owned, "")) most = Math.max(most, b.unit());
                for (var b : Prices.bids(id, day, owned, "pioneer_petroleum")) most = Math.max(most, b.unit());
                r.check("13 " + wells[i].id + " owned from before never sells for more than it cost", most < wellWas[i], most + " against " + wellWas[i]);
                var block = (net.indcomplex.machine.MultiblockControllerBlock) ((net.minecraft.world.item.BlockItem) bought.getItem()).getBlock();
                var be = (net.indcomplex.machine.MultiblockBlockEntity) block.newBlockEntity(net.minecraft.core.BlockPos.ZERO, block.defaultBlockState());
                be.setListPaid(wellNow[i]);
                var drops = net.minecraft.world.level.block.Block.getDrops(be.getBlockState(), server.overworld(), net.minecraft.core.BlockPos.ZERO, be);
                ItemStack drop = drops.isEmpty() ? ItemStack.EMPTY : drops.get(0);
                r.check("13 " + wells[i].id + " broken keeps its bought price", drop.getOrDefault(ListPaid.LIST_PAID.get(), 0L) == wellNow[i], drop.get(ListPaid.LIST_PAID.get()));
            }

            // 2 counter sales per owner
            r.check("2 the owner's daily sales limit", net.indcomplex.business.PriceRulesCounterProbe.run(), "24 a day, company counters count for the company owner");

            // 3 cancel refund
            long none = net.indcomplex.construct.Catalogue.refund(100_000, 0, 10), half = net.indcomplex.construct.Catalogue.refund(100_000, 5, 10),
                    all = net.indcomplex.construct.Catalogue.refund(100_000, 10, 10);
            r.check("3 cancelling refunds the unbuilt part only", none == 90_000 && half == 45_000 && all == 0, none + " " + half + " " + all);
            long kept = net.indcomplex.construct.Catalogue.refund(217_000, 6, 18, 140_000), some = net.indcomplex.construct.Catalogue.refund(100_000, 5, 10, 5_000);
            r.check("3 sold pieces that stay come off the refund", kept == 0 && some == 40_000, kept + " " + some);

            // 4 5 6 asking prices
            PriceRules.ASKS.forEach((id, ask) -> {
                String n = (id.contains("jet") || id.contains("plane") || id.contains("airliner") ? "4 " : id.endsWith(":tank") ? "6 " : "5 ") + Prices.path(id);
                List<String> wrong = new ArrayList<>();
                int sellers = 0;
                for (String s : OrderPay.soldBy(id)) {
                    if (s.startsWith("test_") || !Catalog.sells(s, id, day)) continue;
                    sellers++;
                    long u = Catalog.unit(s, id, day, 1);
                    if (u != ask) wrong.add(s + " asks " + u);
                }
                r.check(n + (sellers == 0 ? " is sold by no shop today, nothing asks another price" : " is asked at $" + ask + " by its " + sellers + " seller(s)"), wrong.isEmpty(), wrong);
                r.check(n + " keeps its value for orders and counters", Prices.base(id) != ask, Prices.base(id));
            });
            String small = Prices.ind("civil_plane");
            r.check("4 no counter pays more for the small plane than the dealer asks", PriceRules.counterPays(stack(small), 1_000_000) < PriceRules.ASKS.get(small), PriceRules.counterPays(stack(small), 1_000_000));

            // 7 refinery and pumpjack
            String[] oil = {"refinery", "oil_pumpjack"};
            long[] list = {160_000, 18_000};
            for (int i = 0; i < 2; i++) {
                String id = Prices.ind(oil[i]);
                r.check("7 " + oil[i] + " is listed at $" + list[i], Prices.base(id) == list[i], Prices.base(id));
                List<String> recipes = new ArrayList<>();
                for (RecipeHolder<?> h : server.getRecipeManager().getRecipes())
                    if (!h.value().isSpecial() && Prices.idOf(h.value().getResultItem(server.registryAccess()).getItem()).equals(id)) recipes.add(h.id().toString());
                r.check("7 " + oil[i] + " has no recipe", recipes.isEmpty(), recipes);
                r.check("7 " + oil[i] + " can still be bought", Catalog.unit("hartmann_machine_tools", id, day, 1) > 0, Catalog.unit("hartmann_machine_tools", id, day, 1));
            }

            // a field operator's well drops nothing, a player's pumpjack still does
            var well = new PumpjackBlockEntity(BlockPos.ZERO, Oil.PUMPJACK.get().defaultBlockState());
            int own = Block.getDrops(Oil.PUMPJACK.get().defaultBlockState(), server.overworld(), BlockPos.ZERO, well).size();
            well.npc = true;
            int npc = Block.getDrops(Oil.PUMPJACK.get().defaultBlockState(), server.overworld(), BlockPos.ZERO, well).size();
            r.check("7 an oil field operator's pumpjack drops nothing, a player's drops itself", own == 1 && npc == 0, "player " + own + ", field " + npc);

            // 8 9 fees
            r.check("8 quick order fee $800", Contracts.QUICK_FEE == 800, Contracts.QUICK_FEE);
            r.check("9 bid fees $2,000 and $5,000", Contracts.FEE[0] == 2000 && Contracts.FEE[1] == 5000, Contracts.FEE[0] + " " + Contracts.FEE[1]);

            // 10 Assembly Bay machines
            for (String p : new String[]{"composite_layup_cell", "tbc_coating_booth", "dsx_casting_cell", "power_plant_kit"}) {
                String who = p.equals("power_plant_kit") ? "meridian_motors" : "atlas_aerospace";
                var f = Shops.BUYERS.get(who);
                double share = f == null ? 0 : f.of(Prices.ind(p), day);
                r.check("10 " + who + " pays 50% of list for " + p, share == 0.5, share);
            }

            // 11 cheap vanilla goods
            r.check("11 cheap goods are protected, metals are not", Prices.protect("minecraft:leather", 8) && Prices.protect("minecraft:gunpowder", 8)
                    && !Prices.protect("minecraft:iron_nugget", 1) && !Prices.protect("minecraft:raw_copper", 7), "");
            List<String> loops = new ArrayList<>();
            for (String id : Prices.allIds()) {
                if (!id.startsWith("minecraft:") || !Prices.protect(id, 0)) continue;
                double top = 0;
                for (var b : Prices.bids(id, day, ItemStack.EMPTY, "")) top = Math.max(top, b.exact());
                if (top <= 0) continue;
                for (String s : Catalog.suppliers()) {
                    long u = Catalog.unit(s, id, day, 64);
                    if (u > 0 && u < top) loops.add(id + " " + s + " " + u + " < " + top);
                }
            }
            r.check("11 no vanilla shop good (metals aside) sells to a buyer for more than it costs", loops.isEmpty(), loops.size() > 10 ? loops.subList(0, 10) + " of " + loops.size() : loops);
            // 12 nobody pays more than 85% of today's cheapest shop price
            var people = new java.util.LinkedHashSet<String>(); people.add(""); people.addAll(Shops.IN_PERSON_ONLY);
            List<String> over = new ArrayList<>(), counter = new ArrayList<>(), trimmed = new ArrayList<>();
            int sold = 0;
            for (String id : Prices.allIds()) {
                long cheap = PriceRules.cheapest(id, day);
                if (cheap <= 0) continue;
                sold++;
                double cap = PriceRules.cap(id, day);
                ItemStack best = stack(id);
                best.set(net.indcomplex.machine.Machines.GRADE.get(), 0);
                best.set(net.indcomplex.machine.Machines.INSPECTED.get(), true);
                for (ItemStack s : new ItemStack[]{ItemStack.EMPTY, best})
                    for (String who : people) for (var b : Prices.bids(id, day, s, who))
                        if (b.exact() > cap + 1e-6 || b.unit() > Math.max(1, (long) Math.floor(cap + 1e-6))) over.add(id + " " + b.company() + " " + b.exact() + " > " + cap);
                long pays = PriceRules.counterPays(stack(id), 1_000_000_000L);
                if (pays > Math.max(1, (long) Math.floor(cap + 1e-6))) counter.add(id + " " + pays + " > " + cap);
                if (!id.startsWith("minecraft:") && Prices.topBid(id, day) > cap) trimmed.add(id);
            }
            r.check("12 no shop buyer pays more than 85% of today's cheapest shop price, grade A included (" + sold + " shop goods)", sold > 50 && over.isEmpty(), over.size() > 10 ? over.subList(0, 10) + " of " + over.size() : over);
            r.check("12 no counter customer pays more than that", counter.isEmpty(), counter.size() > 10 ? counter.subList(0, 10) + " of " + counter.size() : counter);
            net.indcomplex.IndComplex.LOG.info("prices: day {}, the shop-price cap lowers the best everyday pay for {} mod items: {}", day, trimmed.size(), trimmed);
            String kit = Prices.ind("oil_field_kit");
            long buy = PriceRules.cheapest(kit, day), suggest = PriceRules.suggested(kit, Math.round(Prices.base(kit) * 1.1), day), kitPays = PriceRules.counterPays(stack(kit), 1_000_000);
            String engine = Prices.ind("vehicle_engine");
            var shelf = Shops.SELLERS.get("dust_garage");
            long on = -1;
            Shops.FULL_SHELF.set(true);
            for (long d = day; d < day + 60 && on < 0; d++) if (shelf.of(engine, d) > 0) on = d;
            Shops.FULL_SHELF.set(false);
            var desert = net.indcomplex.desert.DesertData.get(server);
            long soldDay = desert.soldDay;
            var sold0 = new java.util.LinkedHashMap<>(desert.sold);
            desert.soldDay = on; desert.sold.clear();
            PriceRules.forget();
            long before = PriceRules.cheapest(engine, on);
            desert.sold.put("dust_garage|" + engine, 999);
            PriceRules.forget();
            long after = PriceRules.cheapest(engine, on);
            boolean out = shelf.of(engine, on) == 0;
            desert.soldDay = soldDay; desert.sold.clear(); desert.sold.putAll(sold0); desert.setDirty();
            PriceRules.forget();
            r.check("12 buying out a Desert shelf does not move the price cap", on >= 0 && out && before > 0 && before == after, before + " then " + after + ", sold out " + out);
            r.check("12 the oil kit is never suggested or paid above what it costs to buy", buy > 0 && suggest <= buy && kitPays <= buy, "costs " + buy + ", suggested " + suggest + ", counter pays " + kitPays);

            // 13 mining tools have a seller
            String[][] tools = {{"drill_rig", "hartmann_machine_tools"}, {"jackhammer", "sparrow_tooling"}, {"ore_scanner", "sparrow_tooling"}};
            for (String[] t : tools) {
                String id = Prices.ind(t[0]);
                long u = Catalog.unit(t[1], id, day, 1);
                r.check("13 " + t[1] + " sells the " + t[0] + " and it is on the Market list", u == PriceRules.ASKS.get(id) && Catalog.catalog(day).contains(id), u);
            }

            // space refunds: facility pieces that are up stay with the player and are not paid back a second time
            for (String site : new String[]{"hop_site", "orbit_site"}) {
                java.util.Map<BlockPos, String> spec = new java.util.LinkedHashMap<>();
                net.indcomplex.space.civil.SpacePlans.build(site, (x, y, z, b) -> spec.put(new BlockPos(x, y, z), b));
                List<net.minecraft.world.level.block.state.BlockState> state = new ArrayList<>();
                for (String b : spec.values()) state.add(net.indcomplex.space.civil.SpaceStates.of(b));
                int n = state.size();
                long pieces = net.indcomplex.construct.Jobs.keptList(state, n), paid = pieces * 2 + 10_000;
                long early = net.indcomplex.construct.Catalogue.refund(paid, 0, n, net.indcomplex.construct.Jobs.keptList(state, 0));
                long halfKept = net.indcomplex.construct.Jobs.keptList(state, n / 2), back = net.indcomplex.construct.Catalogue.refund(paid, n / 2, n, halfKept);
                long done = net.indcomplex.construct.Catalogue.refund(paid, n, n, pieces);
                r.check("space refund of " + site + ": pieces already up come off it", pieces > 0 && early == net.indcomplex.construct.Catalogue.refund(paid)
                        && back + halfKept <= Math.max(halfKept, net.indcomplex.construct.Catalogue.refund(paid, n / 2, n)) && done == 0,
                        "pieces " + pieces + ", cancel at start " + early + ", half " + back + " with " + halfKept + " kept, done " + done);
            }
            EconomyCheck.run(r);
            r.done();
        });
    }

    private static ItemStack stack(String id) {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)));
    }
}
