/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirMake;
import net.indcomplex.arms.DefCo;
import net.indcomplex.arms.Trade;
import net.indcomplex.core.Checks;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MakesIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

public final class AirMakeCheck {
    private AirMakeCheck() {}
    public static void init() { Checks.add("airmake", AirMakeCheck::run); }

    private static List<String> all() { List<String> l = new ArrayList<>(AirMake.UNITS); l.addAll(AirMake.ROOM); return l; }

    private static void run(Checks.Report r) {
        long day = Bank.day(r.server);
        // ---- making
        Map<String, MachineType.Kind> on = Map.ofEntries(Map.entry(AirMake.CHASSIS, MachineType.Kind.VEHICLE), Map.entry(AirMake.ANTENNA, MachineType.Kind.ELECTRONICS), Map.entry(AirMake.PROCESSOR, MachineType.Kind.ELECTRONICS),
                Map.entry(AirMake.CANISTER, MachineType.Kind.WELD), Map.entry(AirMake.TURNTABLE, MachineType.Kind.TURNING), Map.entry("radar_dish", MachineType.Kind.ASSEMBLY), Map.entry("sam_launcher", MachineType.Kind.MUNITIONS),
                Map.entry(AirDef.BATTERY, MachineType.Kind.VEHICLE), Map.entry(AirDef.ARRAY_RADAR, MachineType.Kind.VEHICLE), Map.entry(AirDef.INTERCEPTOR, MachineType.Kind.MUNITIONS));
        List<String> bad = new ArrayList<>();
        on.forEach((id, kind) -> {
            Job j = Jobs.get(id);
            if (j == null || j.kind() != kind) { bad.add(id + " is made on " + (j == null ? "nothing" : j.kind())); return; }
            if (MakesIndex.machinesFor(j.output().get()).isEmpty()) bad.add(id + ": no machine can run it");
            double in = 0;
            for (Job.Input i : j.inputs()) {
                ItemStack[] alt = i.ingredient().getItems();
                if (alt.length == 0 || alt[0].is(Items.BARRIER) || alt[0].isEmpty()) { bad.add(id + ": an input that does not exist"); continue; }
                String n = Prices.idOf(alt[0].getItem()); long p = n.startsWith("minecraft:") ? 1 : Prices.base(n);
                if (p <= 0) bad.add(id + ": " + n + " has no price");
                in += p * (double) i.count();
            }
            if (!net.indcomplex.defense.industry.DefenseBase.listed(Prices.ind(id)) && Prices.base(Prices.ind(id)) < in * 1.1 / j.outCount()) bad.add(id + " lists at " + Prices.base(Prices.ind(id)) + ", its parts at " + Math.round(in));
            if (Prices.bids(Prices.ind(id), day, ItemStack.EMPTY, "").isEmpty()) bad.add(id + ": nobody buys it");
        });
        r.check("every part and unit is made on its own kind of machine out of things that exist, and has a buyer", bad.isEmpty(), bad);

        List<String> steps = new ArrayList<>(), rich = new ArrayList<>();
        for (String id : all()) {
            Map<MachineType.Kind, Double> secs = new EnumMap<>(MachineType.Kind.class);
            double cost = OrderPay.cost(Prices.item(Prices.ind(id)), 1, day, secs, 0), t = secs.values().stream().mapToDouble(x -> x).sum();
            long ask = AirMake.readyMade(Prices.ind(id)), offer = AirMake.budget(Prices.ind(id), 1, 0.5, 1);
            double won = offer * 0.8, hour = (won - cost) / t * 3600;
            net.indcomplex.IndComplex.LOG.info("AIRMAKE {} | list {} | cost {} | {} s on {} | ready-made {} | order {} (won about {}) | per machine hour {}", id, Prices.base(Prices.ind(id)), Math.round(cost), Math.round(t),
                    secs.entrySet().stream().map(e -> e.getKey() + " " + Math.round(e.getValue())).toList(), ask, offer, Math.round(won), Math.round(hour));
            int want = id.equals(AirDef.INTERCEPTOR) ? 3 : AirMake.ROOM.contains(id) ? 1 : 5;
            if (secs.size() < want) steps.add(id + " only needs " + secs.keySet());
            double minMult = net.indcomplex.defense.industry.DefenseBase.listed(Prices.ind(id)) ? 1.1 : 2.0;
            if (won < cost * minMult || hour > 1_200_000) rich.add(id + ": cost " + Math.round(cost) + ", won " + Math.round(won) + ", per hour " + Math.round(hour));
        }
        // the same measure for what a big factory makes today: orders at the middle roll, won at 80%
        for (String id : List.of("tactical_missile", "anti_ship_missile", "aa_gun", "helicopter", "fighter_jet", "stealth_jet", "rocket_engine", "heavy_rocket_engine", "vacuum_rocket_engine", "turbofan_ti_engine", "turbofan_cf_engine", "business_jet", "airliner", "transport_aircraft")) {
            Map<MachineType.Kind, Double> secs = new EnumMap<>(MachineType.Kind.class);
            double cost = OrderPay.cost(Prices.item(Prices.ind(id)), 1, day, secs, 0), t = secs.values().stream().mapToDouble(x -> x).sum(), won = Contracts.freshBudget(Prices.ind(id), 1, 3, Bank.now(r.server)) * 0.8;
            net.indcomplex.IndComplex.LOG.info("AIRMAKE compare {} | cost {} | {} s | order won about {} | per machine hour {}", id, Math.round(cost), Math.round(t), Math.round(won), Math.round((won - cost) / t * 3600));
        }
        for (String id : AirMake.PARTS) { Job j = Jobs.get(id); net.indcomplex.IndComplex.LOG.info("AIRMAKE part {} | list {} | {} s on {}", id, Prices.base(Prices.ind(id)), j.ticks() / 20, MakesIndex.machinesFor(j.output().get()).stream().map(m -> m.display).toList()); }
        for (String id : AirMake.ROOM) { Job j = Jobs.get(id); double in = 0; for (Job.Input i : j.inputs()) in += Prices.base(Prices.idOf(i.ingredient().getItems()[0].getItem())) * (double) i.count(); if (Prices.base(Prices.ind(id)) < in * 1.1) steps.add(id + " lists under its parts: " + Prices.base(Prices.ind(id)) + " / " + in); }
        r.check("the big ones pass through at least 5 kinds of machines, the missile through 3; room things list above their parts", steps.isEmpty(), steps);
        r.check("making one for an order is well worth it, and no machine hour earns over $1.2M", rich.isEmpty(), rich);

        // ---- no money hole
        List<String> hole = new ArrayList<>(), shop = new ArrayList<>();
        double dearest = DefCo.ALL.values().stream().mapToDouble(c -> Trade.priceFactor(c, 100, true, true)).max().orElse(0);
        for (String id : all()) {
            String full = Prices.ind(id); long ask = AirMake.readyMade(full), list = Prices.base(full); double top = 0;
            for (long d = day; d < day + 60; d++) top = Math.max(top, Prices.topAny(full, d));
            if (top >= ask) hole.add(id + ": a buyer pays " + top + " of " + ask);
            if (list * dearest >= ask) hole.add(id + ": a defense company pays " + Math.round(list * dearest) + " of " + ask);
            for (int q : new int[]{1, 4, 12}) for (double roll : new double[]{0, 0.5, 1}) for (double more : new double[]{1, 1.25, 2}) {
                double most = AirMake.budget(full, q, roll, more) * (1 + 0.08 + Math.max(0.10, net.indcomplex.ship.Ship.BEST_BONUS));   // best standing: 8% trust, and the express bonus or 10% at the end of a standing deal
                if (most >= ask * q) hole.add(id + " x" + q + ": an order pays up to " + most + " of " + ask * q);
            }
            if (!OrderPay.soldBy(full).isEmpty()) shop.add(id + " at " + OrderPay.soldBy(full));
        }
        for (String id : AirMake.PARTS) if (!OrderPay.soldBy(Prices.ind(id)).isEmpty()) shop.add(id + " at " + OrderPay.soldBy(Prices.ind(id)));
        r.check("bought ready-made and sold or handed in again: always a loss, on 60 days, in any event, war and standing", hole.isEmpty(), hole);
        r.check("no shop sells them or their parts", shop.isEmpty(), shop);

        // ---- the order board
        Map<String, double[]> seen = new TreeMap<>(); List<String> odd = new ArrayList<>(); int most = 0;
        for (int i = 0; i < 40; i++) {
            ContractBoard b = Contracts.scratch(r.server, day + i, i * 200 + 1); int big = 0;
            for (var c : b.contracts) {
                long ask = AirMake.readyMade(c.item);
                if (ask <= 0) continue;
                double share = c.budget / (double) (ask * c.qty); double[] v = seen.computeIfAbsent(Prices.path(c.item), k -> new double[]{0, 9, 0});
                v[0]++; v[1] = Math.min(v[1], share); v[2] = Math.max(v[2], share);
                if (share < 0.66 || share > 0.821 || c.kind != ContractBoard.BID) odd.add(c.item + " x" + c.qty + " pays " + c.budget + ", kind " + c.kind);
                if (AirMake.UNITS.contains(Prices.path(c.item))) big++;
            }
            most = Math.max(most, big);
        }
        List<String> line = new ArrayList<>(); seen.forEach((k, v) -> line.add(k + " " + (int) v[0] + "x " + Math.round(v[1] * 100) + "-" + Math.round(v[2] * 100) + "%"));
        r.check("orders offer 66 to 82% of the ready-made price, all handed in", odd.isEmpty(), odd.isEmpty() ? line : odd);
        r.check("every big one is ordered on a day's board, at most 5 of them open", List.of(AirDef.BATTERY, AirDef.ARRAY_RADAR, AirDef.INTERCEPTOR).stream().allMatch(seen::containsKey) && most > 0 && most <= 5, most + " " + seen.keySet());
        List<String> regular = new ArrayList<>();
        for (String id : AirMake.ROOM) if (!Contracts.plainOrder(Prices.ind(id)) || ContractSections.of(Prices.ind(id)).equals("defense") || !seen.containsKey(id)) regular.add(id);
        r.check("control room things are ordinary orders that customers may repeat", regular.isEmpty(), regular);

        // ---- who may take one
        List<String> open = new ArrayList<>();
        for (String id : all()) net.indcomplex.IndComplex.LOG.info("AIRMAKE steps {}: {}", id, OrderPay.steps(r.server, Prices.ind(id)).stream().map(x -> Prices.path(x.item()) + " on " + x.on().stream().map(m -> m.id).toList()).toList());
        var nobody = FakePlayerFactory.get(r.server.overworld(), new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("airmake-nobody".getBytes()), "airmake-nobody"));
        for (String id : AirMake.UNITS) {
            String full = Prices.ind(id); int rep = JobGate.repFor(id);
            List<MachineType> none = OrderPay.unmade(r.server, full, Set.of());
            Set<String> last = new HashSet<>(), have = new HashSet<>();
            MakesIndex.machinesFor(Prices.item(full)).forEach(m -> last.add(m.id)); none.forEach(m -> have.add(m.id));
            boolean deep = !id.equals(AirDef.INTERCEPTOR);   // a missile needs no electronics line and no turntable
            if (deep && OrderPay.unmade(r.server, full, last).stream().noneMatch(m -> m.kind == MachineType.Kind.ELECTRONICS)) open.add(id + " opens with only the last machine");
            if (none.isEmpty() || !OrderPay.unmade(r.server, full, have).isEmpty()) open.add(id + " stays locked with " + have);
            if (deep) { have.removeIf(m -> OrderPay.steps(r.server, full).stream().anyMatch(x -> x.item().endsWith(AirMake.TURNTABLE) && x.on().stream().anyMatch(t -> t.id.equals(m)))); have.add(MachineType.CNC_LATHE.id);
                if (OrderPay.unmade(r.server, full, have).stream().noneMatch(m -> m == MachineType.LATHE_15)) open.add(id + ": a small lathe counts for the turntable"); }
            if (rep > 0 != !OrderSlots.airText(List.of(), "", rep, Math.max(0, rep - 1)).isEmpty() || !OrderSlots.airText(List.of(), "", rep, rep).isEmpty()) open.add(id + ": reputation text");
            var c = new ContractBoard.Contract(); c.item = full; c.issuer = "fdpa"; c.qty = 1; c.state = ContractBoard.S_BIDDING;
            String need = OrderSlots.need(r.server, nobody, c);
            net.indcomplex.IndComplex.LOG.info("AIRMAKE need {}: {}", id, need);
            if (!need.startsWith("Needs ") || rep > 0 && !need.contains("reputation " + rep) || deep && !need.contains("Electronics Assembly Line")) open.add(id + " says: " + need);
            for (DefCo.Cat k : DefCo.Cat.values()) if (k.items.contains(full)) open.add(id + " is ordered on the Arms page at list price");
        }
        r.check("an order is locked until every machine on the way and the reputation are there, and says which", open.isEmpty(), open);

        // ---- orders of an older world
        ContractBoard old = new ContractBoard();
        String[] was = {"sam_launcher", "radar_dish", "manpads_missile"};
        for (int i = 0; i < was.length; i++) {
            var c = new ContractBoard.Contract();
            c.id = 700 + i; c.kind = ContractBoard.ORBITAL; c.item = Prices.ind(was[i]); c.issuer = "fdpa"; c.tier = 4; c.qty = 1; c.budget = 9100; c.winBid = 8300; c.state = ContractBoard.S_AWARDED;
            c.winner = new UUID(1, 2); c.winnerName = "x"; c.deliverBy = Bank.now(r.server) + ContractBoard.DAY; old.contracts.add(c);
        }
        old.airdefWaits.add(System.currentTimeMillis() + 60_000);
        CompoundTag saved = old.save(new CompoundTag(), r.server.registryAccess());
        ContractBoard fresh2 = ContractBoard.load(saved, r.server.registryAccess());
        for (var t : saved.getList("contracts", 10)) ((CompoundTag) t).putInt("ver", 1);
        ContractBoard back = ContractBoard.load(saved, r.server.registryAccess());
        ContractBoard twice = ContractBoard.load(back.save(new CompoundTag(), r.server.registryAccess()), r.server.registryAccess());
        UUID who = new UUID(1, 2);
        r.check("a launcher or dish order taken before the recipe changed costs no reputation when it is late; a new one does", twice.contracts.get(0).excused.contains(who) && twice.contracts.get(1).excused.contains(who)
                && !twice.contracts.get(2).excused.contains(who) && fresh2.contracts.stream().allMatch(c -> c.excused.isEmpty()));
        r.check("a won order of an older world keeps its pay and can be handed in now", back.contracts.size() == 3 && back.contracts.stream().allMatch(c -> c.winBid == 8300 && c.budget == 9100 && c.state == ContractBoard.S_AWARDED)
                && back.contracts.get(0).kind == ContractBoard.BID && back.contracts.get(1).kind == ContractBoard.BID && back.contracts.get(2).kind == ContractBoard.ORBITAL && back.airdefWaits.size() == 1);

        // ---- used ones
        List<String> wash = new ArrayList<>();
        ServerLevel lv = r.server.overworld();
        var p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("airmake-check".getBytes()), "airmake-check"));
        List<String> marked = new ArrayList<>(AirMake.UNITS); marked.add(AirDef.SAM_ROUND_ITEM);
        for (String id : marked) {
            String full = Prices.ind(id); ItemStack fresh = new ItemStack(Prices.item(full)), used = AirDef.used(fresh.copy());
            ItemStack again = ItemStack.parseOptional(r.server.registryAccess(), (CompoundTag) used.save(r.server.registryAccess()));
            if (!AirDef.isUsed(again) || !AirDef.isUsed(again.copyWithCount(1)) || !AirDef.isUsed(again.split(1))) wash.add(id + " loses the mark when saved or split");
            if (ItemStack.isSameItemSameComponents(fresh, used)) wash.add(id + " stacks with a new one");
            if (Contracts.matches(used, full, -1) || !Contracts.matches(fresh, full, -1)) wash.add(id + ": orders");
            if (PriceRules.value(used) > PriceRules.value(fresh) * 0.31 + 1) wash.add(id + " is worth " + PriceRules.value(used) + " used, " + PriceRules.value(fresh) + " new");
            var a = Prices.bids(full, day, used, ""); var n = Prices.bids(full, day, fresh, "");
            if (!a.isEmpty() && a.get(0).unit() > n.get(0).unit() * 0.4 + 1) wash.add(id + ": the market pays " + a.get(0).unit() + " used, " + n.get(0).unit() + " new");
            DefCo.Co co = DefCo.get("cordero_arms"); Trade.Order o = new Trade.Order("check", 0, full, id, 4, 4, 1000, false);
            p.getInventory().clearContent(); p.getInventory().add(used.copy());
            if (Trade.offer(p, co, o).qty() != 0) wash.add(id + ": a defense company takes a used one");
            p.getInventory().add(fresh.copy());
            if (Trade.offer(p, co, o).qty() != 1) wash.add(id + ": a defense company does not take a new one");
            p.getInventory().clearContent();
        }
        for (String id : List.of(AirDef.BATTERY, AirDef.ARRAY_RADAR)) {
            Block b = Block.byItem(Prices.item(Prices.ind(id)));
            var d = Block.getDrops(b.defaultBlockState(), lv, new BlockPos(0, 200, 0), null);
            if (d.size() != 1 || !AirDef.isUsed(d.get(0))) wash.add(id + " comes back as new when taken down");
        }
        r.check("a used one stays used: saved, split, taken down; no order takes it and it is worth a third", wash.isEmpty(), wash);
        r.done();
    }
}
