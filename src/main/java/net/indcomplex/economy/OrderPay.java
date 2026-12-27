/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.IndComplex;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.SpecialJobs;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.ShipTypes;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.*;

public final class OrderPay {
    private OrderPay() {}
    /** Machines over this price count; each adds 5 % of its price, at least MIN_PART. */
    static final long BIG = 40_000, MIN_PART = 5_000;
    static final double SHARE = 0.05, SHIP_FLOOR = 1.15;

    private static final Map<String, Long> BONUS = new HashMap<>();

    static final Set<String> NO_BONUS = new HashSet<>(Arrays.asList(new String[] {
        "allergy_tablets", "rehydration_salts", "saline_vials", "vaccine_vials", "injector_pens",
        "circuit_board", "package_substrate", "accelerator_card", "display_panel", "control_deck", "monitor", "keyboard", "mouse",
        "accelerator_card",
        "command_console", "network_key", "video_wall_panel", "lockdown_switch",
        "smt_line", "pc_fan", "fiber_cable", "patch_cable", "heat_sink", "computer_case", "server_chassis", "rack_frame",
        "capacitor_set", "cpu_cooler", "motherboard", "memory_module", "hard_drive", "storage_drive", "power_supply", "network_card",
        "rack_pdu", "router", "network_switch", "desktop_computer", "compute_server", "storage_server", "server_rack", "dc_console",
        "room_cooler", "server_service_kit", "ups_unit", "chiller_plant", "ai_server",
        "boxed_cpu", "ram_kit", "graphics_card", "laptop", "gaming_desktop", "workstation", "loaded_server_rack", "cold_plate", "water_block", "radiator", "rack_rails", "coolant_unit", "computer_line", "burn_in_rack",
        "rad_processor_wafer", "rad_memory_wafer", "signal_wafer", "hightemp_wafer", "inertial_wafer", "crypto_wafer",
        "rad_processor_chip", "rad_memory_chip", "signal_chip", "hightemp_power_chip", "inertial_sensor_chip", "crypto_chip",
        "flight_computer", "engine_control_unit", "inertial_nav_unit", "star_tracker", "satcom_unit", "encrypted_radio",
        // 043 defense_industry: defense components & new defense units (paid through country defense contracts, not equipment bonus)
        "heavy_engine_pack", "track_set", "wheel_drive_set", "rotor_gearbox", "armored_hull", "armored_turret",
        "heavy_gun", "autocannon", "fire_control_set", "seeker_head", "laser_unit", "compact_radar",
        "mission_computer", "weapon_station_set", "cockpit_set",
        "tank_e", "ifv_w", "ifv_e", "carrier_e", "mrap_w", "mrap_e", "shorad_w", "shorad_e", "laser_w",
        "sam_long_e", "sam_radar_e", "radar_dish_e", "aa_gun_e", "interceptor_e", "short_missile_e", "air_missile_e",
        "anti_ship_missile_e", "atgm_missile_e", "manpads_e", "heavy_mg_e", "ammo_30mm_belt", "ammo_130mm_shell",
        "sentry_cram_e", "sentry_light_e", "sentry_heavy_e", "sentry_rifle_e", "sentry_50_e", "sentry_bofors_e", "sentry_5in_e", "sentry_robot_e",
        "jet_light_w", "jet_light_e", "jet_medium_e", "jet_strike_w", "jet_stealth_e", "heli_attack_e", "heli_transport_e",
    }));

    static String path(String item) { return item.substring(item.indexOf(':') + 1); }
    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    static ShipTypes.Type ship(String item) { return ShipTypes.get(path(item)); }

    /** a dock was given up for this world: the bonuses are worked out again */
    public static synchronized void docksChanged() { BONUS.clear(); }

    /** The smallest (cheapest) dry dock that takes this ship and stands, or can still be built, in this world. */
    static DockDef dockFor(ShipTypes.Type t) {
        DockDef best = null;
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        DockData data = s == null ? null : DockData.get(s.overworld());
        for (DockDef d : DockDef.list()) {
            DockData.State st = data == null ? null : data.docks.get(d.id);
            if (st != null && st.skipped && !st.built) continue;
            if (ShipTypes.fits(t, d) && (best == null || d.price < best.price)) best = d;
        }
        return best;
    }

    /** What the harbour master pays for this ship, x 1.15; 0 if the item is no ship. */
    public static long shipFloor(String item, int qty) {
        ShipTypes.Type t = ship(item);
        return t == null ? 0 : (long) Math.ceil(t.payout() * SHIP_FLOOR) * qty;
    }

    private static MachineType cheapest(Job j) {
        MachineType best = null;
        for (MachineType m : MachineType.values()) if (m.canRun(j) && net.indcomplex.machine.brand.Sizing.fits(m, j) && (best == null || net.indcomplex.machine.ListPaid.old(m) < net.indcomplex.machine.ListPaid.old(best))) best = m;   // a too-big part is refused (TOO_BIG)
        return best;
    }

    /** Walks one item's production chain. Every item is expanded once, so a loop in the recipes ends. */
    private static void walk(Item it, Set<Item> seen, Set<MachineType> used) {
        if (!seen.add(it)) return;
        Job best = null; MachineType bm = null;
        for (Job j : Jobs.all()) {
            if (j.output().get() != it || Jobs.SIDE.contains(j.id()) || Jobs.SITE.contains(j.id()) || j.kind() == MachineType.Kind.ROLL) continue;
            MachineType m = cheapest(j);
            if (m != null && (bm == null || net.indcomplex.machine.ListPaid.old(m) < net.indcomplex.machine.ListPaid.old(bm))) { best = j; bm = m; }
        }
        if (best == null) {   // bought, mined or crafted: no machine, but jet fuel comes only out of a refinery (no shop sells it)
            String id = BuiltInRegistries.ITEM.getKey(it).toString();
            if (id.equals("indcomplex:jet_fuel_barrel") && soldBy(id).isEmpty()) used.add(MachineType.REFINERY);
            return;
        }
        used.add(bm);
        for (Job.Input in : best.inputs()) {
            ItemStack[] alts = in.ingredient().getItems();
            if (alts.length > 0) walk(alts[0].getItem(), seen, used);
        }
    }

    public static Set<MachineType> chainForCheck(String item) { return chain(item); }

    /** Machines of the whole chain (for a ship: of all the parts the dock takes). */
    static Set<MachineType> chain(String item) {
        Set<MachineType> used = EnumSet.noneOf(MachineType.class);
        Set<Item> seen = new HashSet<>();
        ShipTypes.Type t = ship(item);
        if (t == null) walk(item(item), seen, used);
        else for (ShipTypes.Stage s : t.stages()) for (String part : s.need().keySet()) walk(item(part), seen, used);
        return used;
    }

    /** Dev report: export pay of one product against its parts (everything a shop sells is bought, chips too) and the time of the slowest machine kind, one machine of each. */
    private static void computer(net.minecraft.server.MinecraftServer server, String id, long day) {
        long[] v = Contracts.exportSample(server, id);
        if (v[0] == 0) { IndComplex.LOG.info("orderpay computer {}: no export order", path(id)); return; }
        Map<MachineType.Kind, Double> secs = new EnumMap<>(MachineType.Kind.class);
        double cost = cost(item(id), 1, day, secs, 0), qty = (double) v[1] / v[0], pay = (double) v[2] / v[0], slow = 0;
        for (double t : secs.values()) slow = Math.max(slow, t);
        double profit = pay - cost * qty, hours = slow * qty / 3600;
        IndComplex.LOG.info("orderpay computer {}: {} orders in 600 boards, qty {}, pay {} (min {} max {}), parts {} each, profit {} per order, slowest machine {} s each, {} h per order, {} per hour, machine seconds {}",
                path(id), v[0], Math.round(qty), Math.round(pay), v[3], v[4], Math.round(cost), Math.round(profit), Math.round(slow), String.format("%.2f", hours), Math.round(profit / Math.max(hours, 1e-9)), secs);
    }

    static double cost(Item it, double n, long day, Map<MachineType.Kind, Double> secs, int depth) {
        String id = BuiltInRegistries.ITEM.getKey(it).toString();
        Job job = null;
        for (Job j : Jobs.all()) if (j.output().get() == it && !Jobs.SIDE.contains(j.id()) && !Jobs.SITE.contains(j.id()) && j.kind() != MachineType.Kind.ROLL && cheapest(j) != null) { job = j; break; }
        if (depth > 0 && !soldBy(id).isEmpty() || job == null || depth > 8) {
            long best = Long.MAX_VALUE;
            for (String sup : soldBy(id)) for (long d = day; d < day + 60; d++) if (Catalog.sells(sup, id, d)) { best = Math.min(best, Catalog.unit(sup, id, d, 1)); break; }
            return best == Long.MAX_VALUE ? Prices.base(id) : best;
        }
        secs.merge(job.kind(), n / job.outCount() * job.ticks() / 20.0, Double::sum);
        double sum = 0;
        for (Job.Input in : job.inputs()) {
            ItemStack[] alts = in.ingredient().getItems();
            if (alts.length > 0) sum += cost(alts[0].getItem(), n * in.count() / job.outCount(), day, secs, depth + 1) * in.count();
        }
        return sum / job.outCount();
    }

    private static long part(long price) { return price > BIG ? Math.max(MIN_PART, Math.round(price * SHARE)) : 0; }

    /** Equipment bonus per order, before the shop cut. */
    public static synchronized long bonus(String item) {
        Long c = BONUS.get(item);
        if (c != null) return c;
        long sum = 0;
        for (MachineType m : chain(item)) sum += part(net.indcomplex.machine.ListPaid.old(m));
        ShipTypes.Type t = ship(item);
        if (t != null) { DockDef d = dockFor(t); if (d != null) sum += part(d.price); }
        BONUS.put(item, sum);
        return sum;
    }


    /** The equipment bonus an order for this item gets (0 if any shop sells it). */
    public static long orderBonus(String item) { return NO_BONUS.contains(path(item)) || bonus(item) <= 0 || !soldBy(item).isEmpty() && !FabMade.item(item) ? 0 : bonus(item); }   // bought chips cannot fill a chip order


    // ------------------------------------------------------------------ who is offered what

    public static boolean special(String item) { return SpecialJobs.LEFT_BAY.contains(path(item)); }

    private static boolean makes(String typeId, Item it) {
        for (MachineType m : MachineType.values()) if (m.id.equals(typeId)) return net.indcomplex.machine.MakesIndex.itemsFor(m).contains(it);
        return false;
    }

    /** Does this player (or their business) have the machine or dry dock for it? p == null: does anybody. */
    public static boolean equipped(MinecraftServer s, ServerPlayer p, String item) {
        ShipTypes.Type t = ship(item);
        if (t != null) {
            for (Claim c : PropertyData.get(s.overworld()).exts) {
                if (!"drydock".equals(c.lotKind) || c.owner == null) continue;
                DockDef d = DockDef.get(c.key);
                if (d == null || !ShipTypes.fits(t, d)) continue;   // a small dock gets no freighter orders
                if (p == null || c.isMember(p.getUUID()) || c.ownerShares(p.getUUID())) return true;
            }
            return false;
        }
        if (OrderSlots.group(item) == OrderSlots.Group.FAB) return missingStep(s, p, item) == null;
        if (OrderSlots.group(item) == OrderSlots.Group.AIRDEF) return unmade(s, item, usable(s, p)).isEmpty();   // 042: no shop sells the parts
        Item it = item(item);
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            if (!makes(r.snap.getString("typeId"), it)) continue;
            if (p == null ? r.owner != null : ShopRegistry.mayUse(s, p, r)) return true;
        }
        return false;
    }

    /** 042: one thing on the way that has to be made: no shop sells it and no crafting table makes it. on = every machine that can. */
    record Step(String item, List<MachineType> on) {}
    private static final Map<String, List<Step>> STEPS = new HashMap<>();

    static synchronized List<Step> steps(MinecraftServer s, String item) {
        List<Step> had = STEPS.get(item);
        if (had != null) return had;
        Set<Item> crafted = new HashSet<>();
        for (var h : s.getRecipeManager().getRecipes()) if (h.value().getType() == net.minecraft.world.item.crafting.RecipeType.CRAFTING) crafted.add(h.value().getResultItem(s.registryAccess()).getItem());
        List<Step> out = new ArrayList<>();
        step(item(item), true, crafted, new HashSet<>(), out);
        STEPS.put(item, out);
        return out;
    }
    private static void step(Item it, boolean first, Set<Item> crafted, Set<Item> seen, List<Step> out) {
        String id = BuiltInRegistries.ITEM.getKey(it).toString();
        if (!seen.add(it) || !first && (!id.startsWith("indcomplex:") || crafted.contains(it) || !soldBy(id).isEmpty())) return;
        Job job = null; Set<MachineType> on = EnumSet.noneOf(MachineType.class);
        for (Job j : Jobs.all()) {
            if (j.output().get() != it || Jobs.SIDE.contains(j.id()) || Jobs.SITE.contains(j.id())) continue;
            if (j.kind() == MachineType.Kind.ROLL) return;   // plate can still be crafted
            for (MachineType m : MachineType.values()) if (m.canRun(j) && net.indcomplex.machine.brand.Sizing.fits(m, j) && net.indcomplex.machine.brand.Sizing.allowed(m, j)) { on.add(m); if (job == null) job = j; }
        }
        if (job == null) return;
        out.add(new Step(id, List.copyOf(on)));
        for (Job.Input in : job.inputs()) { ItemStack[] alts = in.ingredient().getItems(); if (alts.length > 0) step(alts[0].getItem(), false, crafted, seen, out); }
    }

    /** Ids of the machine types this player (null: anybody) may use. */
    static Set<String> usable(MinecraftServer s, ServerPlayer p) {
        Set<String> types = new HashSet<>();
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            String t = r.snap.getString("typeId");
            if (!types.contains(t) && (p == null ? r.owner != null : ShopRegistry.mayUse(s, p, r))) types.add(t);
        }
        return types;
    }

    /** 042: the machines still to buy before all of it can be made, each the cheapest that does its steps; big lots first, then the dearest. */
    static List<MachineType> unmade(MinecraftServer s, String item, Set<String> have) {
        List<Step> open = new ArrayList<>(steps(s, item));
        open.removeIf(x -> x.on().stream().anyMatch(m -> have.contains(m.id)));
        open.sort(Comparator.comparingInt(x -> x.on().size()));   // the picky steps first: their machine may do others too
        List<MachineType> out = new ArrayList<>();
        for (Step x : open) if (x.on().stream().noneMatch(out::contains)) out.add(Collections.min(x.on(), Comparator.comparingLong(m -> m.price)));
        out.sort(Comparator.comparingInt((MachineType m) -> -net.indcomplex.aero.AeroGate.needRank(m)).thenComparingLong(m -> -m.price));
        return out;
    }

    static MachineType missingStep(MinecraftServer s, ServerPlayer p, String item) {
        MachineType missing = null;
        for (MachineType need : chain(item)) {
            boolean have = false;
            for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
                if (p == null ? r.owner == null : !ShopRegistry.mayUse(s, p, r)) continue;
                String type = r.snap.getString("typeId");
                for (MachineType m : MachineType.values()) if (m.id.equals(type) && m.kind == need.kind) have = true;
                if (have) break;
            }
            if (!have && need.kind == MachineType.Kind.THINFILM && scannerDoesIt(s, p, item)) continue;
            if (!have && (missing == null || net.indcomplex.machine.ListPaid.old(need) > net.indcomplex.machine.ListPaid.old(missing))) missing = need;
        }
        return missing;
    }

    private static boolean scannerDoesIt(MinecraftServer s, ServerPlayer p, String item) {
        if (!net.indcomplex.chips.FabLane.scannerChip(item)) return false;
        for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values())
            if ((p == null ? r.owner != null : ShopRegistry.mayUse(s, p, r)) && r.snap.getString("typeId").equals(MachineType.EUV_SCANNER.id)) return true;
        return false;
    }

    /** May this order be shown to (and bid on by) this player? Orders they are already part of always are. */
    public static boolean offered(MinecraftServer s, ServerPlayer p, ContractBoard.Contract c) {
        if (net.indcomplex.clients.Customers.is(c.issuer)) return true;   // shown to everyone, locked with the reason
        if (net.indcomplex.satellite.SatOrders.is(c.issuer)) return true;   // 043
        if (OrderSlots.group(c.item) != null) return true;   // on everyone's board, locked without the equipment (OrderSlots.need)
        if (!special(c.item) || p.getUUID().equals(c.winner) || c.bids.containsKey(p.getUUID())) return true;
        return equipped(s, p, c.item);
    }

    /** Is this winner's order one the dock owner delivers: their own, or their company's (both paying as the same business, the winner online). */
    private static boolean holds(MinecraftServer s, UUID owner, UUID winner) {
        if (owner == null || winner == null) return false;
        if (owner.equals(winner)) return true;
        ServerPlayer a = s.getPlayerList().getPlayer(owner), b = s.getPlayerList().getPlayer(winner);
        if (a == null || b == null) return false;
        String biz = net.indcomplex.business.Business.payerOf(b);
        return !biz.isEmpty() && biz.equals(net.indcomplex.business.Business.payerOf(a));
    }

    /** The awarded order a finished ship of this kind goes to (the one due first), or null. A dock delivers one ship: orders for more are not matched. */
    public static ContractBoard.Contract shipOrder(MinecraftServer s, UUID owner, String shipId) {
        ContractBoard.Contract best = null;
        String id = Prices.ind(shipId);
        for (ContractBoard.Contract c : ContractBoard.get(s).contracts)
            if (c.state == ContractBoard.S_AWARDED && c.item.equals(id) && c.qty == 1 && holds(s, owner, c.winner)
                    && !net.indcomplex.ship.Ship.inTransit(s, c.id) && (best == null || c.deliverBy < best.deliverBy)) best = c;
        return best;
    }

    /** A sold ship goes to the order instead of the harbour master; never for less than the plain sale. False = no order, sell as usual. */
    public static boolean launchDelivers(ServerPlayer owner, ShipTypes.Type t) {
        ContractBoard.Contract c = shipOrder(owner.server, owner.getUUID(), t.id());
        if (c == null) return false;
        ServerPlayer holder = owner.getUUID().equals(c.winner) ? owner : owner.server.getPlayerList().getPlayer(c.winner);   // paid to whoever holds the order
        if (holder == null) return false;
        long top = t.payout() - c.winBid;
        Contracts.complete(holder, c);
        ContractBoard.get(owner.server).setDirty();
        if (top > 0) net.indcomplex.core.Hooks.deposit.deposit(holder, top, "Ship sale: " + t.label() + " (harbour master, on top of order #" + c.id + ")");
        if (holder != owner) owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("The " + t.label() + " was delivered on company order #" + c.id + "."));
        IndComplex.LOG.info("ship order {}: {} launched by {}, paid {} {}{}", c.id, t.id(), owner.getGameProfile().getName(), holder.getGameProfile().getName(), c.winBid, top > 0 ? " + " + top : "");
        return true;
    }

    /** Dev (/indc shiporder <ship>): an awarded order for this ship held by the player, to test delivery at the dry dock. */
    public static int testOrder(ServerPlayer p, String shipId) {
        ShipTypes.Type t = ShipTypes.get(shipId);
        if (t == null || !t.keep()) return 0;
        ContractBoard b = ContractBoard.get(p.server);
        long now = Bank.now(p.server);
        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = b.nextId++; c.kind = ContractBoard.BID; c.tier = 3; c.qty = 1; c.issuer = "port_authority"; c.item = Prices.ind(shipId);
        c.budget = c.winBid = Contracts.samplePay(c.item, now)[2];
        c.state = ContractBoard.S_AWARDED; c.winner = p.getUUID(); c.winnerName = p.getGameProfile().getName();
        c.closeAt = now; c.deliverBy = now + 3 * ContractBoard.DAY; c.launchOnly = true;
        b.contracts.add(c); b.setDirty();
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("shiporder #" + c.id + " " + shipId + " " + Money.fmt(c.winBid)));
        IndComplex.LOG.info("shiporder #{} {} {} for {}", c.id, shipId, c.winBid, p.getGameProfile().getName());
        return 1;
    }

    private static final Map<String, List<String>> SOLD = new HashMap<>();

    /** Every shop, catalog, region shop or market that sells the item on any day (60 days looked at, so rotating shelves count). Looked up once per item. */
    public static synchronized List<String> soldBy(String item) {
        List<String> who = SOLD.get(item);
        if (who != null) return who;
        Set<String> sups = new LinkedHashSet<>(Catalog.suppliers());
        sups.addAll(net.indcomplex.core.Shops.SELLERS.keySet());
        who = new ArrayList<>();
        net.indcomplex.core.Shops.FULL_SHELF.set(true);
        try {
            for (String sup : sups) for (long d = 0; d < 60; d++) {
                boolean sells; try { sells = Catalog.sells(sup, item, d); } catch (Exception e) { sells = false; }
                if (sells) { who.add(sup); break; }
            }
        } finally { net.indcomplex.core.Shops.FULL_SHELF.set(false); }
        SOLD.put(item, who);
        return who;
    }

    /** What the bonus adds to one order: once, whatever the quantity; nothing when the goods can be bought (buy and hand over). */
    public static double extra(String item) { return orderBonus(item); }

    // ------------------------------------------------------------------ report

    /** /indc orderpay: old and new budget of one order (smallest quantity, middle roll) for ten samples, and the base price of every moved item. */
    public static int report(net.minecraft.commands.CommandSourceStack src) {
        long day = Bank.now(src.getServer()) / ContractBoard.DAY;
        String[] samples = {"rocket_engine", "jet_engine", "helicopter", "fighter_jet", "patrol_boat", "comms_satellite", "tactical_missile", "apc", "sealed_med_batch", "bracket"};
        samples = java.util.stream.Stream.concat(java.util.Arrays.stream(samples), java.util.stream.Stream.of("digital_caliper", "dial_indicator", "magnetic_base", "micrometer")).toArray(String[]::new);
        for (String s : samples) {
            String id = Prices.ind(s);
            long[] v = Contracts.samplePay(id, Bank.now(src.getServer()));
            StringBuilder m = new StringBuilder();
            for (MachineType t : chain(id)) if (net.indcomplex.machine.ListPaid.old(t) > BIG) m.append(m.isEmpty() ? "" : "+").append(t.id);
            String line = "orderpay " + s + " x" + v[0] + ": old " + Money.fmt(v[1]) + " new " + Money.fmt(v[2]) + " (bonus " + Money.fmt(orderBonus(id))
                    + (soldBy(id).isEmpty() ? "" : ", sold by " + soldBy(id)) + ") [" + m + "]";
            IndComplex.LOG.info(line);
            src.sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
        }
        for (Object[] x : new Object[][]{{"rpg_rocket", 20, 0}, {"composite_armor_plate", 12, 3}}) {   // big quantities: the bonus counts once
            String id = Prices.ind((String) x[0]);
            long[] v = Contracts.samplePay(id, (Integer) x[1], (Integer) x[2], Bank.now(src.getServer()));
            String line = "orderpay " + x[0] + " x" + v[0] + ": old " + Money.fmt(v[1]) + " new " + Money.fmt(v[2]) + " (bonus " + Money.fmt(orderBonus(id)) + " once)";
            IndComplex.LOG.info(line);
            src.sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
        }
        synchronized (OrderPay.class) { SOLD.clear(); }   // time it with nothing looked up yet
        long ms = Contracts.timeGenerate(src.getServer(), day);
        IndComplex.LOG.info("orderpay: one full generate() {} ms", ms);
        src.sendSuccess(() -> net.minecraft.network.chat.Component.literal("orderpay: one full generate() " + ms + " ms"), false);
        for (String s : SpecialJobs.LEFT_BAY) IndComplex.LOG.info("orderpay base {} {}", s, Prices.base(Prices.ind(s)));
        for (String s : SpecialJobs.LEFT_BAY) {   // who gets no bonus because it can be bought
            List<String> who = soldBy(Prices.ind(s));
            if (who.isEmpty()) continue;
            String line = "orderpay sold " + s + ": no bonus, sold by " + who;
            IndComplex.LOG.info(line);
            src.sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
        }
        for (String s : new String[]{"laptop", "gaming_desktop", "workstation", "loaded_server_rack"}) computer(src.getServer(), Prices.ind(s), day);
        src.sendSuccess(() -> net.minecraft.network.chat.Component.literal("orderpay: done"), false);
        return 1;
    }
}
