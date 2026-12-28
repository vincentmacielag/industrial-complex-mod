/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.List;
import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.business.BizData;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.cargo.Env;
import net.indcomplex.cargo.VehicleType;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.Protection;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class Hangars {
    private Hangars() {}

    public enum Kind {
        SMALL("Small hangar", 2, 2_800_000L, 14_000L), MEDIUM("Medium hangar", 4, 5_000_000L, 25_000L), LARGE("Large hangar", 8, 9_000_000L, 45_000L);
        public final String label; public final int spaces; public final long price, rentPerDay;
        Kind(String label, int spaces, long price, long rentPerDay) { this.label = label; this.spaces = spaces; this.price = price; this.rentPerDay = rentPerDay; }
    }

    /** Spaces at each major airport, per airport and per account; rent days owed at most; sell back percent; spaces of an owned hangar lot. */
    public static final int PER_AIRPORT = 40, PER_ACCOUNT = 16, MAX_OWED_DAYS = 7, SELL_BACK = 50, LOT_SPACES = 2;

    /** 0 = not an aircraft, so no hangar is needed. */
    public static int spaces(VehicleType t) { return t == VehicleType.JET ? 2 : t == VehicleType.TURBOPROP ? 1 : 0; }

    public static List<Ap> airports() { return Airports.all().stream().filter(Ap::intl).toList(); }

    /** The screen's list: nearest to x z first. */
    static List<Ap> nearest(int x, int z) {
        return airports().stream().sorted(java.util.Comparator.comparingDouble((Ap a) -> Math.hypot(a.cx() - x, a.cz() - z))).toList();
    }

    private static List<HangarData.Slot> lots(MinecraftServer s, String account) {
        List<HangarData.Slot> l = new ArrayList<>();
        String biz = Env.bizId(account);
        for (Claim c : PropertyData.get(s.overworld()).exts) {
            if (c.owner == null || !"hangar".equals(c.lotKind)) continue;
            if (biz.isEmpty() ? c.company() || !c.owner.toString().equals(account) : !c.company() || !c.biz.equals(biz)) continue;
            Ap a = Airports.ofLot(c);
            if (a != null && a.intl()) l.add(HangarData.lot(c.id, a.id));
        }
        return l;
    }

    private static HangarData tidied(MinecraftServer s) {
        HangarData d = HangarData.get(s);
        CargoData cargo = CargoData.get(s);
        d.tidy(cargo.vehicles, cargo.closed, acc -> lots(s, acc));
        return d;
    }

    /** null = this account has room for one more of these (or needs none). */
    public static String refusal(MinecraftServer s, String account, VehicleType t) {
        int need = spaces(t);
        if (need == 0 || !Estate.on()) return null;
        if (tidied(s).free(account, need, lots(s, account), CargoData.get(s).vehicles, "") != null) return null;
        return "No free hangar space for that aircraft (needs " + need + "). Press Hangars on the Buy tab and rent or buy one at a major airport.";
    }

    /** A new aircraft takes its space and stands at that airport when it is open. */
    public static void park(MinecraftServer s, String account, int vehicleId, VehicleType t, int x, int z) {
        if (spaces(t) == 0 || !Estate.on()) return;
        CargoData cargo = CargoData.get(s);
        Ap near = null;
        for (Ap a : airports()) if (near == null || Math.hypot(a.cx() - x, a.cz() - z) < Math.hypot(near.cx() - x, near.cz() - z)) near = a;
        HangarData d = HangarData.get(s);
        HangarData.Slot slot = d.free(account, spaces(t), lots(s, account), cargo.vehicles, near == null ? "" : near.id);
        CargoData.Vehicle v = cargo.vehicles.get(vehicleId);
        if (slot == null || v == null) return;
        d.park(vehicleId, slot);
        Ap a = Airports.byId(slot.airport());
        if (a != null && Airports.ready(s, a)) { v.place = "air:" + a.id; cargo.setDirty(); }
    }

    /** null = may be dispatched, else the sentence to show. */
    public static String grounded(MinecraftServer s, int vehicleId) {
        CargoData.Vehicle v = CargoData.get(s).vehicles.get(vehicleId);
        if (v == null || spaces(v.type) == 0 || !Estate.on()) return null;
        return tidied(s).grounded(v, lots(s, v.account));
    }

    static void tick(MinecraftServer s) {
        HangarData d = HangarData.get(s);
        if (d.hangars.isEmpty() && d.parked.isEmpty()) return;
        CargoEngine g = Cargo.engine(s);
        if (!Estate.on() || !g.env.on()) { d.skip(Bank.day(s)); return; }
        tidied(s).charge(Bank.day(s), (acc, amount, why) -> g.env.debit(acc, g.env.person(acc, null), amount, why));
    }

    private static String mayPay(CargoEngine g, String account, ServerPlayer p) {
        if (!Estate.on()) return "Hangars are switched off on this server right now.";
        return g.env.role(account, p.getUUID()) < BizData.PARTNER ? "Only the owner or a partner of that account can do this." : null;
    }

    public static Outcome take(ServerPlayer p, String account, String airport, Kind kind, boolean rent) {
        CargoEngine g = Cargo.engine(p.server);
        String why = mayPay(g, account, p);
        if (why != null) return Outcome.no(why);
        Ap a = Airports.byId(airport);
        if (a == null || !a.intl()) return Outcome.no("Hangars are at the major and industrial area airports only.");
        HangarData d = tidied(p.server);
        why = d.takeRefusal(account, airport, kind);
        if (why != null) return Outcome.no(why);
        long price = rent ? kind.rentPerDay : kind.price;
        why = g.env.debit(account, p.getUUID(), price, (rent ? "Hangar rent at " : "Bought a hangar at ") + a.name);
        if (why != null) return Outcome.no(why);
        d.add(account, airport, kind, rent, rent ? 0 : price, Bank.day(p.server));
        return Outcome.yes(kind.label + (rent ? " rented at " : " bought at ") + a.name + " for " + Money.fmt(price)
                + (rent ? " a game day. Today is paid." : "."));
    }

    public static Outcome pay(ServerPlayer p, String account, int id) {
        CargoEngine g = Cargo.engine(p.server);
        String why = mayPay(g, account, p);
        if (why != null) return Outcome.no(why);
        HangarData d = tidied(p.server);
        HangarData.Hangar h = d.hangars.get(id);
        if (h == null || !h.account.equals(account) || h.owed == 0) return Outcome.no("Nothing is owed there.");
        long owed = h.owedMoney();
        why = g.env.debit(account, p.getUUID(), owed, "Hangar rent owed");
        if (why != null) return Outcome.no(why);
        h.owed = 0;
        d.setDirty();
        return Outcome.yes("Paid " + Money.fmt(owed) + " rent. Its aircraft may fly again.");
    }

    /** Sell a bought hangar or stop renting one. Only when no aircraft stands in it. */
    public static Outcome give(ServerPlayer p, String account, int id) {
        CargoEngine g = Cargo.engine(p.server);
        String why = mayPay(g, account, p);
        if (why != null) return Outcome.no(why);
        HangarData d = tidied(p.server);
        HangarData.Hangar h = d.hangars.get(id);
        if (h == null || !h.account.equals(account)) return Outcome.no("That is not your hangar.");
        if (!d.empty(id, CargoData.get(p.server).vehicles)) return Outcome.no("Aircraft stand in it. Sell or take back those first (Fleet tab).");
        if (h.owed > 0) return Outcome.no("Pay the " + Money.fmt(h.owedMoney()) + " rent first.");
        d.remove(id);
        if (h.rented) return Outcome.yes("Rent ended.");
        long back = h.paid * SELL_BACK / 100;
        g.env.credit(account, back, "Sold a hangar");
        return Outcome.yes("Hangar sold for " + Money.fmt(back) + ".");
    }

    /**
     * An aircraft built on a site goes from a container (pos; null = any on the site) into the fleet and its hangar.
     * The item leaves the container only when the shipping company has taken it.
     */
    public static Outcome sendFromSite(ServerPlayer p, int siteId, BlockPos pos) {
        if (!Estate.on()) return Outcome.no("Hangars are switched off on this server right now.");
        ServerLevel lv = p.server.overworld();
        List<BlockPos> look = new ArrayList<>();
        if (pos != null) look.add(pos);
        else {
            EstateData.Site site = EstateData.get(p.server).sites.get(siteId);
            if (site != null) for (Claim c : PropertyData.get(lv).deeds) {
                if (!site.claims.contains(c.id)) continue;
                for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
                    if (!lv.hasChunk(cx, cz)) continue;
                    for (BlockPos b : lv.getChunk(cx, cz).getBlockEntities().keySet()) if (c.contains(b.getX(), b.getZ())) look.add(b);
                }
            }
        }
        for (BlockPos b : look) {
            if (!lv.hasChunk(b.getX() >> 4, b.getZ() >> 4)) continue;
            BlockEntity be = lv.getBlockEntity(b);
            // a chest or other container, or the finished pieces in a machine's output
            net.neoforged.neoforge.items.IItemHandlerModifiable box;
            int from = 0, to;
            if (be instanceof ProductionMachineBlockEntity m) { box = m.inv; from = ProductionMachineBlockEntity.OUT0; to = from + ProductionMachineBlockEntity.OUT_N; }
            else if (be instanceof Container c) { box = new net.neoforged.neoforge.items.wrapper.InvWrapper(c); to = c.getContainerSize(); }
            else continue;
            Claim c = PropertyData.get(lv).claimAt(b.getX(), b.getZ());
            if (c == null || !Protection.allowed(PropertyData.get(lv), p, b)) continue;
            for (int i = from; i < to; i++) {
                ItemStack stack = box.getStackInSlot(i).copy();
                VehicleType t = CargoEngine.typeOfItem(stack);
                if (t == null || spaces(t) == 0) continue;
                // the company of the building it stands in comes first, then the land's
                EstateData.Site here = EstateData.get(p.server).holding(c.id);
                String own = here == null ? "" : Estate.companyAt(lv, here, b.getX(), b.getZ());
                if (own.isEmpty() && c.company()) own = c.biz;
                String account = own.isEmpty() ? p.getUUID().toString() : "biz:" + own;
                String why = refusal(p.server, account, t);
                if (why != null) return Outcome.no(why);
                var r = Cargo.engine(p.server).register(account, p.getUUID(), stack, b.getX(), b.getZ());
                if (!r.ok()) return Outcome.no(r.message());
                box.setStackInSlot(i, stack.isEmpty() ? ItemStack.EMPTY : stack);   // the copy, one short
                be.setChanged();
                return Outcome.yes(r.message());
            }
        }
        return Outcome.no("No finished cargo aircraft found. Leave the Transport Aircraft or Narrowbody Airliner in the machine that built it, or in a chest on your site.");
    }

    /** What the hangar screen shows. */
    static CompoundTag state(ServerPlayer p, String account) {
        MinecraftServer s = p.server;
        CargoEngine g = Cargo.engine(s);
        if (g.env.role(account, p.getUUID()) < 0) account = p.getStringUUID();
        HangarData d = tidied(s);
        CargoData cargo = CargoData.get(s);
        List<HangarData.Slot> lots = lots(s, account);
        CompoundTag t = new CompoundTag();
        t.putString("account", account);
        t.putString("name", g.env.name(account));
        t.putLong("balance", g.env.balance(account));
        t.putBoolean("may", g.env.role(account, p.getUUID()) >= BizData.PARTNER);
        t.putString("note", Estate.on() ? "" : "Hangars are switched off on this server: no rent, and no space is needed.");
        t.putInt("px", p.getBlockX());
        t.putInt("pz", p.getBlockZ());
        ListTag al = new ListTag();
        for (Ap a : nearest(p.getBlockX(), p.getBlockZ())) {
            CompoundTag o = new CompoundTag();
            o.putString("id", a.id); o.putString("name", a.name); o.putInt("x", a.cx()); o.putInt("z", a.cz());
            o.putBoolean("open", Airports.ready(s, a));
            o.putInt("free", PER_AIRPORT - d.held(null, a.id));
            ListTag mine = new ListTag();
            for (HangarData.Slot slot : d.slots(account, lots)) {
                if (!slot.airport().equals(a.id)) continue;
                HangarData.Hangar h = slot.key() <= Integer.MAX_VALUE ? d.hangars.get((int) slot.key()) : null;
                CompoundTag m = new CompoundTag();
                m.putString("label", h == null ? "Your hangar lot" : h.kind.label);
                m.putInt("id", h == null ? 0 : h.id);
                m.putInt("spaces", slot.spaces());
                m.putInt("used", d.used(slot, account, cargo.vehicles));
                m.putBoolean("rented", h != null && h.rented);
                m.putLong("rent", h == null ? 0 : h.kind.rentPerDay);
                m.putLong("owed", h == null ? 0 : h.owedMoney());
                m.putLong("back", h == null ? 0 : h.paid * SELL_BACK / 100);
                List<String> planes = new ArrayList<>();
                for (var e : d.parked.entrySet()) {
                    CargoData.Vehicle v = cargo.vehicles.get(e.getKey());
                    if (e.getValue() == slot.key() && v != null) planes.add(v.type.label + " " + v.id);
                }
                m.putString("planes", String.join(", ", planes));
                mine.add(m);
            }
            o.put("mine", mine);
            al.add(o);
        }
        t.put("airports", al);
        return t;
    }

    static void check(net.indcomplex.core.Checks.Report r) {
        HangarData d = new HangarData();
        java.util.Map<Integer, CargoData.Vehicle> fleet = new java.util.LinkedHashMap<>();
        List<HangarData.Slot> none = List.of();
        String a = "check-account";
        java.util.Set<String> want = new java.util.TreeSet<>();
        for (String n : new String[]{"ostrand", "valemont", "ironhaven", "kaldera", "sunreach", "tarnfell"}) want.add(n + "_intl");
        for (var z : net.indcomplex.area.AreaData.all()) want.add(z.id() + "_air");
        java.util.Set<String> got = airports().stream().map(x -> x.id).collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
        r.check("hangar_six_majors_and_every_area_airport", got.equals(want) && airports().size() == want.size(), got);
        List<Ap> near = nearest(1000, -1000);
        boolean sorted = near.size() == want.size();
        for (int i = 1; i < near.size(); i++)
            sorted &= Math.hypot(near.get(i - 1).cx() - 1000, near.get(i - 1).cz() + 1000) <= Math.hypot(near.get(i).cx() - 1000, near.get(i).cz() + 1000);
        r.check("hangar_list_nearest_first", sorted);
        r.check("hangar_none_free_without", d.free(a, 1, none, fleet, "") == null);
        HangarData.Hangar h = d.add(a, "valemont_intl", Kind.SMALL, true, 0, 10);
        CargoData.Vehicle jet = new CargoData.Vehicle();
        jet.id = 1; jet.account = a; jet.type = VehicleType.JET;
        fleet.put(1, jet);
        r.check("hangar_old_aircraft_never_grounded", d.grounded(jet, none) == null);
        d.park(1, d.free(a, 2, none, fleet, ""));
        r.check("hangar_full_after_jet", d.free(a, 1, none, fleet, "") == null);
        r.check("hangar_not_empty", !d.empty(h.id, fleet));
        long[] paid = {0};
        d.charge(13, (acc, n, why) -> "no money");
        r.check("hangar_unpaid_grounds", h.owed == 3 && d.grounded(jet, none) != null);
        d.charge(400, (acc, n, why) -> "no money");
        r.check("hangar_owed_capped", h.owed == MAX_OWED_DAYS);
        d.charge(401, (acc, n, why) -> { paid[0] += n; return null; });
        r.check("hangar_paid_flies", h.owed == 0 && paid[0] == MAX_OWED_DAYS * Kind.SMALL.rentPerDay && d.grounded(jet, none) == null);
        d.remove(h.id);
        r.check("hangar_gone_grounds_not_lost", d.grounded(jet, none) != null && fleet.size() == 1);
        d.add(a, "kaldera_intl", Kind.MEDIUM, false, Kind.MEDIUM.price, 401);
        d.tidy(fleet, java.util.Map.of(), x -> none);
        r.check("hangar_moved_to_free_space", d.grounded(jet, none) == null);
        java.util.UUID heir = new java.util.UUID(1, 2);
        jet.account = heir.toString();
        d.tidy(fleet, java.util.Map.of(a, heir), x -> none);
        r.check("hangar_follows_closed_business", d.held(heir.toString(), "kaldera_intl") == 4);
        fleet.clear();
        d.tidy(fleet, java.util.Map.of(), x -> none);
        r.check("hangar_sold_plane_frees_space", d.parked.isEmpty());
        d.add("b", "tarnfell_intl", Kind.LARGE, true, 0, 1);
        d.add("b", "tarnfell_intl", Kind.LARGE, true, 0, 1);
        r.check("hangar_account_limit", d.takeRefusal("b", "tarnfell_intl", Kind.SMALL) != null && d.takeRefusal("c", "tarnfell_intl", Kind.LARGE) == null);
        for (Kind k : Kind.values()) r.check("hangar_sell_back_less_" + k.name().toLowerCase(java.util.Locale.ROOT), k.price * SELL_BACK / 100 < k.price);
    }
}
