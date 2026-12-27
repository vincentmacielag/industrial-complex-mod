/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.managerbuy;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.chips.ChipJobs;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.datacenter.DataCenter;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.Smelters;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** "/indc check partsbuy": what Buy missing parts may buy, its reasons, and for every product the whole tree of inputs: where does each one come from? */
final class PartsCheck {
    private PartsCheck() {}

    /** One way to make something: any item of each input will do. */
    private record Way(String name, Item out, List<List<Item>> in) {}

    private static List<Item> items(Ingredient i) { return Arrays.stream(i.getItems()).map(ItemStack::getItem).toList(); }
    private static String id(Item i) { return Prices.idOf(i); }

    static void run(Checks.Report r) {
        var s = r.server;
        ServerPlayer p = FakePlayerFactory.get(s.overworld(), new GameProfile(UUID.nameUUIDFromBytes("partsbuy".getBytes()), "partsbuy"));   // has met nobody
        EconData e = EconData.get(s);
        long today = Bank.day(s);
        try {
            // ---- what the button may buy
            StringBuilder none = new StringBuilder(), loop = new StringBuilder(), bought = new StringBuilder(), bad = new StringBuilder();
            for (String x : ChipJobs.SUPPLIES) if (Supplies.offer(p, p.getUUID(), Prices.item(x), 1) == null) none.append(' ').append(x);
            r.check("every chip fab supply can be bought by somebody who met no shop", none.isEmpty() && ChipJobs.SUPPLIES.size() == 7, none);
            for (Item i : BuiltInRegistries.ITEM) {
                String x = id(i);
                if (!Prices.cat(x).equals(Prices.BOUGHT)) continue;
                if (!Supplies.allowed(i)) continue;
                bought.append(' ').append(Prices.path(x));
                if (Prices.path(x).matches(".*(robot|drone|plane|jet|airliner|arm|computer|dock|pad|desk).*")) bad.append(' ').append(x);
                for (long d = today; d < today + 60; d++) for (int n : new int[]{1, 64}) {
                    Supplies.testDay = d;
                    Supplies.Offer f = Supplies.offer(p, p.getUUID(), i, n);
                    if (f != null && f.price() <= Prices.topAny(x, d) * n) { loop.append(' ').append(x).append(" day ").append(d); break; }
                }
            }
            Supplies.testDay = -1;
            r.check("bought components it may buy:" + bought + "; no robot, plane or machine among them", bad.isEmpty(), bad);
            r.check("over 60 days nobody pays as much for one as it costs here", loop.isEmpty(), loop);
            StringBuilder open = new StringBuilder();
            for (String x : new String[]{"welding_robot", "aircraft_assembly_robot", "civil_plane", "shop_robot", "cargo_drone", "robot_arm", "cnc_mill", "electric_arc_furnace", "car_sedan", "carbine", "warhead", "shop_computer"}) {
                Item i = Prices.item("indcomplex:" + x);
                if (i == null || Supplies.offer(p, p.getUUID(), i, 1) != null) open.append(' ').append(x);
            }
            r.check("robots, planes, machines, cars and weapons stay refused", open.isEmpty(), open);

            // ---- the reasons
            var epoxy = Supplies.offer(p, p.getUUID(), Prices.item("indcomplex:epoxy_resin"), 1);
            r.check("epoxy resin has a seller, above what anybody pays for it", epoxy != null && epoxy.price() > Prices.topAny("indcomplex:epoxy_resin", today), epoxy + ", list " + Prices.base("indcomplex:epoxy_resin"));
            IndComplex.LOG.info("PARTSAUDIT epoxy {} list {}", epoxy, Prices.base("indcomplex:epoxy_resin"));
            String si = Supplies.source(s, Prices.item(Supplies.SILICON)), bot = Supplies.source(s, Prices.item("indcomplex:robot_arm"));
            r.check("silicon: he is told to melt it", si.contains("Electric Arc Furnace") && si.contains("Quartz"), si);
            r.check("a robot: he is told the button does not buy it and who sells it", bot.contains("not bought for an order") && bot.contains(" sells it"), bot);

            imports(r, p, today);

            // ---- the tree
            e.rep.put(p.getUUID(), 100_000);
            List<Way> ways = new ArrayList<>();
            Set<Item> jobbed = new HashSet<>(), inputs = new LinkedHashSet<>();
            Map<Item, Set<String>> users = new HashMap<>();
            for (Job j : Jobs.all()) {
                List<List<Item>> in = j.inputs().stream().map(x -> items(x.ingredient())).toList();
                ways.add(new Way(j.id(), j.output().get().asItem(), in));
                jobbed.add(j.output().get().asItem());
            }
            for (SmeltRecipe x : Smelters.ALL) ways.add(new Way(x.id(), x.output().get(), x.inputs().stream().map(SmeltRecipe.In::items).toList()));
            for (Way w : ways) for (List<Item> l : w.in) for (Item i : l) { inputs.add(i); users.computeIfAbsent(i, k -> new TreeSet<>()).add(w.name); }
            for (var x : DataCenter.ITEMS.values()) inputs.add(x.get());
            for (String x : List.of("minecraft:coal", "indcomplex:fuel_barrel", "indcomplex:crude_oil_barrel")) inputs.add(Prices.item(x));
            int made = ways.size();
            for (var h : s.getRecipeManager().getRecipes()) {
                ItemStack out = h.value().getResultItem(s.registryAccess());
                if (!out.isEmpty() && !h.value().getIngredients().isEmpty()) ways.add(new Way("craft " + h.id(), out.getItem(), h.value().getIngredients().stream().filter(x -> !x.isEmpty()).map(PartsCheck::items).toList()));
            }
            Set<Item> have = new HashSet<>();
            for (Item i : inputs) for (long d = today; d < today + 30 && !have.contains(i); d++) { Supplies.testDay = d; if (Supplies.offer(p, p.getUUID(), i, 1) != null) have.add(i); }
            Supplies.testDay = -1;
            int sold = have.size();
            grow(ways, have);
            Map<String, List<String>> rest = new LinkedHashMap<>();   // not from the button, a machine, a furnace or a crafting table alone
            Set<Item> also = new HashSet<>();
            for (Item i : inputs) {
                if (have.contains(i)) continue;
                String x = id(i), path = Prices.path(x), how = null;
                String who = Catalog.suppliers().stream().filter(k -> java.util.stream.LongStream.range(today, today + 30).anyMatch(d -> Catalog.sells(k, x, d))).findFirst().orElse(null);
                if (path.matches("raw_.*|.*_ore|.*debris") || path.equals("crude_oil_barrel")) how = "mine or well";
                else if (who != null) how = Shops.IN_PERSON_ONLY.contains(who) ? "in person" : "trader or big item";
                else if (x.startsWith("minecraft:") && Prices.vanillaValue(x) > 0) how = "gathered";
                if (how == null) continue;
                also.add(i);
                rest.computeIfAbsent(how, k -> new ArrayList<>()).add(path);
            }
            Set<Item> all = new HashSet<>(have);
            all.addAll(also);
            grow(ways, all);
            // inconel_blend: an old item, only what is left of it in old worlds is melted
            List<String> gaps = new ArrayList<>();
            for (Item i : inputs) if (!all.contains(i) && !id(i).equals("indcomplex:inconel_blend")) gaps.add(id(i) + " for " + users.getOrDefault(i, Set.of("the data center")).stream().limit(3).toList());
            IndComplex.LOG.info("PARTSAUDIT {} ways, {} inputs, {} sold to the button, {} more makeable from those", made, inputs.size(), sold, inputs.stream().filter(have::contains).count() - sold);
            rest.forEach((k, v) -> IndComplex.LOG.info("PARTSAUDIT {}: {}", k, v));
            gaps.forEach(g -> IndComplex.LOG.info("PARTSAUDIT GAP {}", g));
            List<String> stuck = ways.stream().limit(made).filter(w -> !have.contains(w.out)).map(Way::name).toList();
            IndComplex.LOG.info("PARTSAUDIT not makeable from the button alone ({}): {}", stuck.size(), stuck);
            // what an order lacks and the button cannot bring: an input no job makes and no shop sells
            for (Item i : inputs) if (!jobbed.contains(i) && users.containsKey(i) && Supplies.offer(p, p.getUUID(), i, 1) == null)
                IndComplex.LOG.info("PARTSAUDIT leaf {} for {}: {}", id(i), users.get(i).stream().limit(3).toList(), Supplies.source(s, i));
            r.check("every input of every job and furnace comes from somewhere", gaps.isEmpty(), gaps);
            // the chip fab with nothing but what its own crew runs
            Set<Item> fab = new HashSet<>();
            for (Item i : inputs) if (Supplies.offer(p, p.getUUID(), i, 1) != null) fab.add(i);
            List<Way> crew = new ArrayList<>();
            for (Way w : ways.subList(0, made)) {
                Job j = Jobs.get(w.name);
                if (j == null ? w.out == Prices.item(Supplies.SILICON) : FabRole.Plant.CHIP.roles().stream().anyMatch(x -> x.kinds.contains(j.kind()) || x.extra.contains(j.id()))) crew.add(w);
            }
            grow(crew, fab);
            List<String> fail = ChipJobs.FAMILIES.stream().map(f -> ChipJobs.chipId(f.id())).filter(x -> !fab.contains(Prices.item("indcomplex:" + x))).toList();
            r.check("Chip Fab: its own crew makes every chip from what the button buys", fail.isEmpty(), fail);
            for (FabRole.Plant k : FabRole.Plant.values()) {
                List<String> not = new ArrayList<>();
                List<String> products = k == FabRole.Plant.CHIP ? ChipJobs.FAMILIES.stream().map(f -> ChipJobs.chipId(f.id())).toList() : k.products;
                for (String x : products) { Item i = Prices.item("indcomplex:" + x); if (i != null && !have.contains(i)) not.add(x); }
                r.check(k.title + ": every product can be made from what the button buys", not.isEmpty(), not);
            }
        } finally {
            Supplies.testDay = -1;
            e.rep.remove(p.getUUID());
        }
        r.done();
    }

    /** A day on which no shop has anything: what of all the inputs can still be had, and does nobody pay more for it or for what is made of it? */
    private static void imports(Checks.Report r, ServerPlayer p, long today) {
        var s = r.server;
        List<Supplies.Use> ways = new ArrayList<>();
        for (Job j : Jobs.all()) ways.add(new Supplies.Use(j.id(), j.output().get().asItem(), j.outCount(), j.inputs().stream().map(x -> Map.entry(items(x.ingredient()), x.count())).toList()));
        for (SmeltRecipe x : Smelters.ALL) ways.add(new Supplies.Use(x.id(), x.output().get(), x.outCount(), x.inputs().stream().map(x2 -> Map.entry(x2.items(), x2.count)).toList()));
        Set<Item> goods = new LinkedHashSet<>(), inputs = new LinkedHashSet<>();
        for (var f : ChipJobs.FAMILIES) goods.add(Prices.item("indcomplex:" + ChipJobs.chipId(f.id())));
        for (FabRole.Plant k : FabRole.Plant.values()) for (String x : k.products) goods.add(Prices.item("indcomplex:" + x));
        for (SmeltRecipe x : Smelters.ALL) goods.add(x.output().get());
        goods.remove(null);
        int products = goods.size();
        for (boolean more = true; more; ) {   // the parts of the parts too
            more = false;
            for (var w : ways) if (goods.contains(w.out())) for (var in : w.in()) for (Item i : in.getKey()) { inputs.add(i); more |= goods.add(i); }
        }
        // an import may be built in, never handed in
        List<String> pays = new ArrayList<>(), plain = new ArrayList<>();
        int asked = 0;
        for (Item i : BuiltInRegistries.ITEM) {
            String x = id(i);
            boolean ask = net.indcomplex.economy.Contracts.asks(x) || net.indcomplex.company.CompanyTypes.ALL.stream().anyMatch(t -> t.items().contains(Prices.path(x)));
            if (!ask || !Supplies.importable(i)) continue;
            asked++;
            ItemStack in = ItemStack.parseOptional(s.registryAccess(), (net.minecraft.nbt.CompoundTag) Supplies.goods(i, 1, true).save(s.registryAccess()));   // as after a restart
            if (net.indcomplex.economy.Contracts.matches(in, x, -1)) pays.add(x);
            if (Supplies.isImport(new ItemStack(i)) || Jobs.all().stream().anyMatch(j -> j.inputs().stream().anyMatch(k -> k.ingredient().test(new ItemStack(i)) && !k.ingredient().test(in)))) plain.add(x);
        }
        // 0421: whatever is sold, bought or imported, every job that lists it has to take it as it comes: a finished wafer has no Quality Lab stamp
        List<String> useless = new ArrayList<>(), lab = new ArrayList<>();
        int looked = 0;
        for (Item i : BuiltInRegistries.ITEM) for (long d = today; d < today + 30; d++) {
            Supplies.testDay = d;
            Supplies.Offer f = Supplies.offer(p, p.getUUID(), i, 1);
            if (f == null) continue;
            looked++;
            ItemStack got = Supplies.goods(i, 64, f.sup().equals(Supplies.IMPORT));
            for (Job j : Jobs.all()) for (Job.Input in : j.inputs()) if (items(in.ingredient()).contains(i) && !in.ingredient().test(got)) useless.add(id(i) + " for " + j.id());
            break;
        }
        Supplies.testDay = -1;
        for (Item i : BuiltInRegistries.ITEM) if (Jobs.needsLab(i)) { lab.add(Prices.path(id(i))); if (Supplies.sold(s, p.getUUID(), i)) useless.add(id(i) + " is offered at the order"); }
        r.check("whatever is sold (" + looked + " goods) can be used by every job that lists it; never sold, the Quality Lab has to pass them first: " + lab, useless.isEmpty() && looked > 100 && lab.size() >= 13, useless.stream().limit(20).toList());
        r.check("imports: no order board takes one as it is (" + asked + " goods the boards ask for)", pays.isEmpty() && asked > 20, pays);
        r.check("imports: every job that takes the part takes the imported one too", plain.isEmpty(), plain);
        SupplyData box = new SupplyData();
        for (boolean b : new boolean[]{true, false}) {
            SupplyData.Parcel k = new SupplyData.Parcel();
            k.item = "indcomplex:spur_gear_set"; k.count = 3; k.owner = p.getUUID(); k.imported = b;
            box.parcels.add(k);
        }
        var back = SupplyData.load(box.save(new net.minecraft.nbt.CompoundTag(), s.registryAccess()), s.registryAccess()).parcels;
        r.check("imports: a parcel keeps its mark over a restart, one without a mark stays without", back.size() == 2 && back.get(0).imported && !back.get(1).imported && back.get(0).count == 3, back.size());

        List<String> none = new ArrayList<>(), kept = new ArrayList<>(), cheap = new ArrayList<>(), high = new ArrayList<>(), old = new ArrayList<>(), shut = new ArrayList<>();
        Supplies.noShops = true;
        try {
            for (Item i : inputs) for (long d = today; d < today + 60; d++) {
                Supplies.testDay = d;
                Supplies.Offer f = Supplies.offer(p, p.getUUID(), i, 1);
                String cat = Prices.cat(id(i));
                if (f == null && Supplies.worth(i) <= 0) { old.add(Prices.path(id(i))); break; }   // an ore block or an old item without a price: another way to make the same has to be open
                if (f == null) {
                    boolean never = Jobs.needsLab(i) || cat.equals(Prices.MACHINE) || cat.equals("ARMS") || cat.equals(Prices.BOUGHT);
                    (never ? kept : none).add(id(i) + " (" + cat + ") for " + ways.stream().filter(w -> w.in().stream().anyMatch(x -> x.getKey().contains(i))).map(Supplies.Use::name).limit(3).toList());
                    break;
                }
                double each = Supplies.imported(s, i, d);
                if (each <= 0) continue;   // a base metal: the wholesaler
                if (each < Supplies.worth(i) * 1.5 - 1e-6 || each <= Supplies.pays(i, d)) cheap.add(id(i) + " day " + d);
                if (d == today && each > Supplies.worth(i) * 4) high.add(Prices.path(id(i)) + " " + Math.round(each) + " list " + Math.round(Supplies.worth(i)));
            }
            Supplies.testDay = -1;
            for (Item i : goods) {   // each good some job makes has a way with every input on offer
                var of = ways.stream().filter(w -> w.out() == i).toList();
                if (!of.isEmpty() && of.stream().noneMatch(w -> w.in().stream().allMatch(x -> x.getKey().stream().anyMatch(k -> Supplies.offer(p, p.getUUID(), k, 1) != null
                        || Jobs.needsLab(k) && ways.stream().anyMatch(y -> y.out() == k && y.in().stream().allMatch(z -> z.getKey().stream().anyMatch(q -> Supplies.offer(p, p.getUUID(), q, 1) != null)))))))   // a wafer is made here
                    shut.add(id(i));
            }
            r.check("imports: every facility product and part has a way to make it with all inputs on offer; no price, so no offer: " + old, shut.isEmpty(), shut);
            for (var f : ChipJobs.FAMILIES) IndComplex.LOG.info("PARTSAUDIT {} chip: the best buyer pays {} today", f.id(), Math.round(Prices.topAny("indcomplex:" + ChipJobs.chipId(f.id()), today)));
            IndComplex.LOG.info("PARTSAUDIT importable, no facility input: {}", BuiltInRegistries.ITEM.stream().filter(i -> Supplies.importable(i) && !inputs.contains(i) && !id(i).startsWith("minecraft:")).map(i -> Prices.path(id(i))).toList());
            IndComplex.LOG.info("PARTSAUDIT imports: {} facility products, {} inputs: {}", products, inputs.size(), inputs.stream().map(i -> Prices.path(id(i))).sorted().toList());
            IndComplex.LOG.info("PARTSAUDIT imports refused: {}", kept);
            IndComplex.LOG.info("PARTSAUDIT imports over 4x list: {}", high);
            for (String x : List.of("epoxy_resin", "metallurgical_silicon", "package_substrate", "mask_blank", "photoresist", "crude_oil_barrel", "fuel_barrel", "logic_die_tray"))
                IndComplex.LOG.info("PARTSAUDIT import {}: {} list {}", x, Math.round(Supplies.imported(s, Prices.item("indcomplex:" + x), today)), Prices.base("indcomplex:" + x));
            r.check("imports: every one of the " + inputs.size() + " inputs of the " + products + " facility products has an offer on 60 days without any shop, but weapons, machines, robots and wafers the Quality Lab has to pass", none.isEmpty() && inputs.size() > 100, none);
            r.check("imports: always 1.5 times list or more, and above every buyer", cheap.isEmpty(), cheap.stream().limit(10).toList());
            List<String> loop = new ArrayList<>();
            int seen = 0;
            Set<Supplies.Use> all = new LinkedHashSet<>(ways);
            Supplies.uses(s).values().forEach(all::addAll);
            for (long d = today; d < today + 60; d += 3) for (var w : all) {
                double cost = 0;
                for (var in : w.in()) {
                    double low = Double.MAX_VALUE;
                    for (Item i : in.getKey()) { double c = Supplies.imported(s, i, d); if (c > 0) low = Math.min(low, c); }
                    cost += in.getValue() * low;
                }
                if (cost >= Double.MAX_VALUE) continue;   // not all of it is imported
                seen++;
                if (cost <= w.n() * Supplies.pays(w.out(), d)) loop.add(w.name() + " day " + d);
            }
            r.check("imports: nothing made of imported material alone sells for what it cost (" + seen + " looked at)", loop.isEmpty() && seen > 1000, loop.stream().limit(10).toList());
        } finally { Supplies.noShops = false; Supplies.testDay = -1; }
    }

    private static void grow(List<Way> ways, Set<Item> have) {
        for (boolean more = true; more; ) {
            more = false;
            for (Way w : ways) if (!have.contains(w.out) && w.in.stream().allMatch(l -> l.stream().anyMatch(have::contains))) more |= have.add(w.out);
        }
    }
}
