/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.manage.Crew;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.managerbuy.SupplyData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/**
 * 043 defense_industry: Contract-scoped Parts Desk (Section 1d).
 *  - Available ONLY to the holder of a signed country defense contract (DefenseContracts.ours(c)).
 *  - Fixed list: the 15 components + both interceptors (at exact list/P price), plus every sub-part
 *    used in Section 1a and 2a-2d (at 115% of base, no daily swing).
 *  - Strictly capped per contract to what the contract still lacks, saved in SupplyData so restarts
 *    never double-order and over-ordering is refused.
 *  - Delivered items ALWAYS carry the indc_import mark (refused by order boards, arms companies,
 *    shop buyers and counters; usable ONLY as machine inputs).
 */
public final class PartsDesk {
    private PartsDesk() {}

    public static final String SHOP_NAME = "Defense Parts Desk";
    private static volatile Set<String> deskSubParts;

    /** Fixed list prices for components and interceptors (Section 1d). */
    public static boolean isComponentOrInterceptor(String path) {
        return DefenseItems.COMPONENT_IDS.contains(path) || "interceptor_missile".equals(path) || "interceptor_e".equals(path);
    }

    /** Lazily computes the fixed set of sub-parts used by the 15 components and defense end products. */
    public static Set<String> subParts() {
        Set<String> s = deskSubParts;
        if (s != null) return s;
        Set<String> out = new LinkedHashSet<>();
        Set<String> roots = new LinkedHashSet<>(DefenseItems.COMPONENT_IDS);
        roots.addAll(DefenseBase.ASK_P.keySet());
        Deque<String> q = new ArrayDeque<>(roots);
        Set<String> seen = new HashSet<>();
        while (!q.isEmpty()) {
            String path = q.pop();
            if (!seen.add(path)) continue;
            Item it = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", path)).orElse(Items.AIR);
            if (it == Items.AIR) continue;
            Job j = Jobs.producing(it).orElse(null);
            if (j == null) continue;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alts = in.ingredient().getItems();
                if (alts.length == 0) continue;
                String id = Prices.idOf(alts[0].getItem());
                if (!id.startsWith("indcomplex:")) continue;
                String p = id.substring(11);
                if (!isComponentOrInterceptor(p) && !DefenseBase.hasP(p)) {
                    out.add(p);
                }
                if (isComponentOrInterceptor(p) || p.equals("heavy_truck_chassis") || p.equals("antenna_panel")
                        || p.equals("radar_processor") || p.equals("launch_canister") || p.equals("launcher_turntable")
                        || p.equals("airframe_structure") || p.equals("landing_gear_assembly") || p.equals("avionics_suite")
                        || p.equals("turbojet_engine") || p.equals("jet_engine") || p.equals("solid_rocket_motor")
                        || p.equals("guidance_unit") || p.equals("warhead")) {
                    q.add(p);
                }
            }
        }
        // Explicit sub-parts from Section 1d (guaranteed included)
        out.addAll(List.of("heavy_truck_chassis", "antenna_panel", "radar_processor", "launch_canister",
                "launcher_turntable", "jet_engine", "turbojet_engine", "processor_chip", "ai_chip", "memory_chip",
                "power_chip", "logic_chip", "warhead", "solid_rocket_motor", "guidance_unit", "fin_set",
                "inertial_nav_unit", "encrypted_radio", "engine_control_unit", "datalink_radio",
                "sensor_suite", "camera_module", "laser_module", "servo_pack", "circuit_board",
                "wiring_harness", "battery_pack", "cooling_fin_stack", "vehicle_engine", "transmission_gearset",
                "gearbox_housing", "track_drive_kit", "bearing_ring", "hydraulic_ram_rod", "gear", "shaft",
                "frame_rail", "helical_gear", "hull_plate", "steel_plate", "titanium_plate", "aluminum_plate",
                "welded_hull_section", "composite_armor_plate", "composite_panel", "composite_rotor_blade",
                "hardened_barrel", "receiver", "motor_casing", "body_panel", "heavy_mg_50cal", "heavy_mg_e",
                "airframe_structure", "landing_gear_assembly", "avionics_suite", "stealth_skin_panel",
                "stealth_inlet_duct", "gen_diesel"));
        deskSubParts = Set.copyOf(out);
        return deskSubParts;
    }

    /** True if the Parts Desk carries this item id. */
    public static boolean isDeskItem(String namespacedId) {
        if (namespacedId == null || !namespacedId.startsWith("indcomplex:")) return false;
        String p = namespacedId.substring(11);
        return isComponentOrInterceptor(p) || subParts().contains(p);
    }

    /** Unit price at the Parts Desk (0 if not carried): components & interceptors at exact list/P; sub-parts at 115% of base. */
    public static long unitPrice(String namespacedId) {
        if (!isDeskItem(namespacedId)) return 0;
        String p = namespacedId.substring(11);
        if (DefenseItems.COMPONENT_IDS.contains(p)) return DefenseBase.BASE.getOrDefault(p, 0L);
        if ("interceptor_missile".equals(p)) return DefenseBase.askP(p);
        if ("interceptor_e".equals(p)) return DefenseBase.askP(p);
        long base = Prices.base(namespacedId);
        return base <= 0 ? 0 : Math.max(1, Math.round(base * 1.15));
    }

    /** Total quantity of {@code wantId} required by the contract's remaining units (direct or recursive sub-part). */
    public static int contractNeed(ContractBoard.Contract c, String wantId) {
        if (c == null || !DefenseContracts.ours(c) || c.state != ContractBoard.S_AWARDED) return 0;
        int remUnits = Math.max(0, c.qty - c.delivered);
        if (remUnits <= 0) return 0;
        if (c.item.equals(wantId)) return 0;   // never sells the finished contracted end-product itself
        return countInTree(Prices.item(c.item), wantId, remUnits, new HashSet<>());
    }

    private static int countInTree(Item root, String wantId, int count, Set<Item> visiting) {
        if (root == Items.AIR || count <= 0 || !visiting.add(root)) return 0;
        try {
            Job j = Jobs.producing(root).orElse(null);
            if (j == null) return 0;
            int sets = (count + j.outCount() - 1) / j.outCount();
            int total = 0;
            for (Job.Input in : j.inputs()) {
                ItemStack[] alts = in.ingredient().getItems();
                if (alts.length == 0) continue;
                Item child = alts[0].getItem();
                String cid = Prices.idOf(child);
                int need = in.count() * sets;
                if (cid.equals(wantId)) total += need;
                else total += countInTree(child, wantId, need, visiting);
            }
            return total;
        } finally {
            visiting.remove(root);
        }
    }

    /** How many more pieces of {@code itemId} the Parts Desk will still sell for contract {@code c}. */
    public static int remaining(MinecraftServer s, ContractBoard.Contract c, String itemId) {
        if (s == null || c == null || !isDeskItem(itemId)) return 0;
        int max = contractNeed(c, itemId);
        if (max <= 0) return 0;
        int already = SupplyData.deskBought(s, c.id, itemId);
        return Math.max(0, max - already);
    }

    /** Quote for ChainRun / Supplies when fulfilling a signed country defense contract. null = not available or over cap. */
    public static Supplies.Quote quote(MinecraftServer s, ContractBoard.Contract c, Item item, int qty) {
        if (s == null || c == null || item == null || qty <= 0 || !DefenseContracts.ours(c)) return null;
        String id = Prices.idOf(item);
        long unit = unitPrice(id);
        if (unit <= 0) return null;
        if (remaining(s, c, id) < qty) return null;
        return new Supplies.Quote(Math.multiplyExact(unit, qty), SHOP_NAME);
    }

    /** Records a Parts Desk purchase against a contract's saved quota (called by ChainRun or buy()). */
    public static boolean consume(MinecraftServer s, ContractBoard.Contract c, String itemId, int qty) {
        if (s == null || c == null || qty <= 0) return false;
        if (remaining(s, c, itemId) < qty) return false;
        SupplyData.recordDesk(s, c.id, itemId, qty);
        return true;
    }

    /** Result of a direct Parts Desk purchase. */
    public record Purchase(boolean ok, String message, long cost, List<ItemStack> stacks) {}

    /**
     * Buys {@code qty} of {@code itemId} from the Parts Desk for a signed country defense contract.
     * Charges the contract account, records quota in SupplyData, and returns indc_import-marked stacks.
     */
    public static Purchase buy(ServerPlayer p, int contractId, String itemId, int qty) {
        if (p == null || qty <= 0) return new Purchase(false, "Invalid quantity.", 0, List.of());
        MinecraftServer s = p.server;
        String id = itemId.contains(":") ? itemId : Prices.ind(itemId);
        ContractBoard.Contract c = ContractBoard.get(s).find(contractId);
        if (c == null || !DefenseContracts.ours(c) || c.state != ContractBoard.S_AWARDED) {
            return new Purchase(false, "Parts Desk requires an active signed country defense contract.", 0, List.of());
        }
        String acc = DefenseContracts.accountOf(s, c);
        boolean canBuy = p.getUUID().equals(c.winner)
                || net.indcomplex.business.Business.canUse(p.getUUID(), c.winner)
                || Crew.role(s, acc, p.getUUID()) >= 0;
        if (!canBuy) {
            return new Purchase(false, "Only the holder of contract #" + contractId + " may use its Parts Desk.", 0, List.of());
        }
        if (!isDeskItem(id)) {
            return new Purchase(false, Prices.nice(id) + " is not carried by the Defense Parts Desk.", 0, List.of());
        }
        int rem = remaining(s, c, id);
        if (qty > rem) {
            return new Purchase(false, "Over contract need: at most " + rem + " more " + Prices.nice(id) + " allowed for contract #" + contractId + ".", 0, List.of());
        }
        long unit = unitPrice(id);
        long cost = Math.multiplyExact(unit, qty);
        String account = DefenseContracts.accountOf(s, c);
        if (!Crew.debit(s, account, cost, "Parts Desk: " + qty + "x " + Prices.nice(id) + " (contract #" + c.id + ")")) {
            return new Purchase(false, "Not enough funds: need $" + cost + ".", 0, List.of());
        }
        SupplyData.recordDesk(s, c.id, id, qty);
        Item it = Prices.item(id);
        List<ItemStack> stacks = new ArrayList<>();
        int left = qty, max = Math.max(1, new ItemStack(it).getMaxStackSize());
        while (left > 0) {
            int n = Math.min(left, max);
            ItemStack st = new ItemStack(it, n);
            Supplies.mark(st, true);
            stacks.add(st);
            left -= n;
        }
        return new Purchase(true, "Ordered " + qty + "x " + Prices.nice(id) + " from Parts Desk for $" + cost + ".", cost, stacks);
    }

    /** Clears cached sub-part set (e.g. if jobs reload). */
    static void resetCache() { deskSubParts = null; }
}
