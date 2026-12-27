/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.economy;

import net.indcomplex.aero.AeroGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Nation;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.core.Config;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MakesIndex;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.shipyard.DockDef;
import net.indcomplex.shipyard.ShipTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;

public final class OrderSlots {
    private OrderSlots() {}

    enum Group {
        MEDICINE(6), EQUIPMENT(4), SHIPS(6), AIRCRAFT(8), FAB(6), POWER(4), PHARMA_PRODUCT(3), AIRDEF(5);
        final int want;
        Group(int want) { this.want = want; }
    }

    private static final Set<String> SHIPS = Set.of("cargo_freighter", "harbor_tug", "car_ferry", "supply_vessel", "coastal_tanker");
    private static final Set<String> AIRCRAFT = Set.of("helicopter", "attack_helicopter", "transport_helicopter",
            "fighter_jet", "stealth_jet", "jet_light_w", "jet_strike_w", "jet_light_e", "jet_medium_e", "jet_stealth_e",
            "business_jet", "airliner", "transport_aircraft");

    private static final Set<String> FAB = Set.of("silicon_wafer", "logic_chip", "memory_chip", "power_chip", "processor_chip", "ai_chip");
    private static final Set<String> POWER = new java.util.HashSet<>();
    public static void addPower(String namespacedItemId) { POWER.add(namespacedItemId); }

    /** null = an ordinary order. */
    static Group group(String item) {
        if (PharmaOrders.cleanRoom(item)) return PharmaOrders.medicine(item) ? Group.MEDICINE : Group.EQUIPMENT;
        if (!item.startsWith("indcomplex:")) return null;
        String path = item.substring(11);
        if (net.indcomplex.pharmalab.PharmaLab.PRODUCTS.contains(path)) return Group.PHARMA_PRODUCT;
        if (FAB.contains(path)) return Group.FAB;
        if (POWER.contains(item)) return Group.POWER;
        if (net.indcomplex.airdef.AirMake.UNITS.contains(path)) return Group.AIRDEF;   // 042
        return SHIPS.contains(path) ? Group.SHIPS : AIRCRAFT.contains(path) ? Group.AIRCRAFT : null;
    }

    private static java.util.List<Long> waits(ContractBoard b, Group g) {
        return g == Group.PHARMA_PRODUCT ? b.drugWaits : g == Group.SHIPS ? b.shipWaits : g == Group.AIRCRAFT ? b.airWaits : g == Group.FAB ? b.fabWaits : g == Group.AIRDEF ? b.airdefWaits : null;
    }

    /** A player won a ship or aircraft order: its place stays empty for the configured real time. Other groups: nothing. */
    static void hold(ContractBoard b, String item) {
        java.util.List<Long> w = waits(b, group(item));
        if (w != null && Config.winWaitMs() > 0) { w.add(System.currentTimeMillis() + Config.winWaitMs()); b.setDirty(); }
    }

    static int waiting(ContractBoard b, Group g) {
        java.util.List<Long> w = waits(b, g);
        if (w == null) return 0;
        long now = System.currentTimeMillis(), max = now + Config.winWaitMs();
        for (int i = 0; i < w.size(); i++) if (w.get(i) > max) { w.set(i, max); b.setDirty(); }
        if (w.removeIf(t -> t <= now)) b.setDirty();
        return w.size();
    }

    /** Milliseconds until the next held ship (or aircraft) order place opens; 0 = nothing is waiting. */
    public static long msToNextSlot(MinecraftServer s, boolean aircraft) {
        return msToNextSlot(s, aircraft ? Group.AIRCRAFT : Group.SHIPS);
    }
    static long msToNextSlot(MinecraftServer s, Group g) {
        ContractBoard b = ContractBoard.get(s);
        if (waiting(b, g) == 0) return 0;
        long next = Long.MAX_VALUE;
        for (long t : waits(b, g)) next = Math.min(next, t);
        return Math.max(1, next - System.currentTimeMillis());
    }

    /** May an order for this be put on the board at all: something can build it here, and buying it is no way to fill it. */
    static boolean deliverable(String item, Group g) {
        if (g == Group.PHARMA_PRODUCT && !net.indcomplex.pharmalab.PharmaLab.on()) return false;   // off switch: no new pharma orders
        if (g == Group.SHIPS) return OrderPay.ship(item) != null && OrderPay.dockFor(OrderPay.ship(item)) != null;
        // medicine orders only take marked medicine, and ships are only taken from a dock; an aircraft a shop sells would be a money loop
        return g != Group.AIRCRAFT && g != Group.AIRDEF || OrderPay.soldBy(item).isEmpty();
    }

    /** "" = this player may bid on and deliver it; else why it is locked. An order they are already part of never is. */
    public static String need(MinecraftServer s, ServerPlayer p, ContractBoard.Contract c) {
        if (net.indcomplex.clients.Customers.is(c.issuer)) return p.getUUID().equals(c.winner) || c.bids.containsKey(p.getUUID()) ? "" : needFor(s, p, c.item);
        if (net.indcomplex.satellite.SatOrders.is(c.issuer)) return net.indcomplex.satellite.SatOrders.need(s, p, c);   // 043
        if (!p.getUUID().equals(c.winner) && !c.bids.containsKey(p.getUUID())) {
            String cold = net.indcomplex.factions.Sides.frozen(p, c.issuer);
            if (!cold.isEmpty()) return cold;
        }
        Group g = group(c.item);
        if (g == null || g == Group.POWER || p.getUUID().equals(c.winner) || c.bids.containsKey(p.getUUID())) return "";
        if (g == Group.PHARMA_PRODUCT) return net.indcomplex.pharmalab.PharmaLab.need(s, p, OrderPay.chain(c.item));   // every machine of the chain, before equipped()
        if (g == Group.AIRDEF) {   // 042: every machine on the way, and the reputation the machine asks for
            var miss = OrderPay.unmade(s, c.item, OrderPay.usable(s, p));
            return airText(miss, miss.isEmpty() ? "" : lot(s, p, AeroGate.needRank(miss.get(0))), JobGate.repFor(OrderPay.path(c.item)), EconData.get(s).rep(p.getUUID()));
        }
        if (OrderPay.equipped(s, p, c.item)) return "";
        ShipTypes.Type t = OrderPay.ship(c.item);
        if (t != null) return yard(s, p, t);
        if (group(c.item) == Group.FAB) {
            MachineType step = OrderPay.missingStep(s, p, c.item);
            return step == null ? "Cannot be made yet" : "Needs " + a(step.display) + " (" + Money.fmt(step.price) + ")" + lot(s, p, AeroGate.needRank(step));
        }
        MachineType m = null;
        for (MachineType x : MakesIndex.machinesFor(OrderPay.item(c.item))) if (m == null || x.price < m.price) m = x;
        if (m == null) return "Cannot be made yet";
        return "Needs " + a(m.display) + " (" + Money.fmt(m.price) + ")" + lot(s, p, AeroGate.needRank(m));
    }

    /** 042: what is missing for an air defense order, "" = nothing. The list row reads this text too (EconScreen.rowReason). */
    static String airText(java.util.List<MachineType> miss, String lot, int repNeed, int rep) {
        StringBuilder t = new StringBuilder();
        for (int i = 0; i < miss.size(); i++) {
            MachineType m = miss.get(i);
            t.append(i == 0 ? "Needs " : i == 1 ? ". Also needs machines: " : ", ").append(a(m.display)).append(" (").append(Money.fmt(m.price)).append(")");
            if (i == 0) t.append(lot);
        }
        if (rep < repNeed) t.append(t.isEmpty() ? "Needs reputation " : ". Also needs reputation ").append(repNeed).append(" to build it (you have ").append(rep).append(")");
        return t.toString();
    }

    /** The cheapest dry dock this player can really buy for the ship. What the order pays still goes by OrderPay.dockFor. */
    private static String yard(MinecraftServer s, ServerPlayer p, ShipTypes.Type t) {
        if (OrderPay.dockFor(t) == null) return "Needs a shipyard (none can be built in this world)";
        DockData data = DockData.get(s.overworld());
        DockDef best = null;
        Refused no = new Refused();
        for (DockDef d : DockDef.list()) {
            DockData.State st = data.docks.get(d.id);
            if (st != null && st.skipped && !st.built || !ShipTypes.fits(t, d)) continue;
            Claim c = null;
            for (Claim x : PropertyData.get(s.overworld()).exts) if (d.id.equals(x.key)) { c = x; break; }
            if (c != null && c.owner != null) continue;
            if (!no.refuses(p, c != null ? PropertyExt.nationOf(s.overworld(), c) : d.nation) && (best == null || d.price < best.price)) best = d;
        }
        if (best != null) return "Needs a " + (t.minSize().equals("small") ? "" : t.minSize() + " ") + "shipyard (from " + Money.fmt(best.price) + ")";
        return no.nation == null ? "No shipyard is for sale" : no.text() + " for a shipyard";
    }

    /** Of the nations that refuse to sell to this player, the one they are closest to being let in by (same test as PropertyExt.blocked). */
    private static final class Refused {
        String nation;
        int standing = Integer.MIN_VALUE;
        boolean refuses(ServerPlayer p, String n) {
            if (n == null || n.isEmpty()) return false;
            int st = Hooks.standing.get(p, n);
            if (st >= 0) return false;
            if (st > standing) { standing = st; nation = n; }
            return true;
        }
        String text() { return "Needs standing 0 with " + Nation.shortName(nation) + " (you: " + standing + ")"; }
    }

    private static String a(String name) { return ("AEIOU".indexOf(name.charAt(0)) >= 0 ? "an " : "a ") + name; }

    /** A customer's order: "" = this player (null: anybody) can make it, else what is missing. Chips need the whole fab chain. */
    public static String needFor(MinecraftServer s, ServerPlayer p, String item) {
        boolean chip = group(item) == Group.FAB || FabMade.item(item);
        MachineType m = null;
        if (chip) {
            m = OrderPay.missingStep(s, p, item);
            if (m == null) return "";
        } else {
            if (OrderPay.equipped(s, p, item)) return "";
            for (MachineType x : MakesIndex.machinesFor(OrderPay.item(item))) if (x.kind != MachineType.Kind.ROLL && (m == null || x.price < m.price)) m = x;
            if (m == null) return "";   // crafted by hand
        }
        return "Needs " + a(m.display) + " (" + Money.fmt(m.price) + ")" + (p == null ? "" : lot(s, p, AeroGate.needRank(m)));
    }

    /** The lot the machine must stand on, if it needs a big one and the player has none. */
    private static String lot(MinecraftServer s, ServerPlayer p, int rank) {
        if (rank <= 0) return "";
        Claim cheapest = null;
        Refused no = new Refused();
        for (Claim c : PropertyData.get(s.overworld()).exts) {
            if (PropertyExt.rank(c.lotKind) < rank) continue;
            if (c.isMember(p.getUUID())) return "";
            if (c.owner != null || PropertyExt.shut(s.overworld(), c) || no.refuses(p, PropertyExt.nationOf(s.overworld(), c))) continue;
            if (PropertyExt.blocked(s.overworld(), p, c) == null && (cheapest == null || c.price < cheapest.price)) cheapest = c;
        }
        String lot = a(AeroGate.lotName(rank)) + " lot";
        if (cheapest == null && no.nation != null) return ". Also " + lot + ": " + no.text();
        return cheapest == null ? ". Also " + lot + ": " + (rank == 6 ? "no hangar lot is open yet" : "none is open yet")
                : " on " + lot + " (from " + Money.fmt(cheapest.price) + ")";
    }
}
