/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.parts;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Prices;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantLink.Plant;
import net.indcomplex.energy.PlantType;
import net.indcomplex.factions.Diplo;
import net.indcomplex.factions.Nation;
import net.indcomplex.machine.Machines;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/**
 * Server side of the power plant business: what a plant pays (cost-based value x type x size fit x quality x demand x urgent),
 * demand that falls with every sale and recovers, and the contracts in three scales. Everything is saved with the world.
 */
public final class PlantMarket extends SavedData {
    public static final String[] SCALE_NAME = {"Spare part", "Overhaul", "New unit"};
    static final double[] PREMIUM = {1.25, 1.35, 1.50}, BONUS = {0.0, 0.10, 0.15};
    /** Fixed completion bonus per contract scale. */
    static final long[] FLAT = {1200, 9000, 40000};
    static final int[] DAYS = {2, 4, 8}, MAX_OPEN = {3, 2, 1}, STAND = {1, 3, 8};
    static final double URGENT = 1.5;

    // ---- saved state
    private final Map<String, double[]> demand = new HashMap<>();     // plantKey|item -> {units sold (decayed), game tick of last update}
    public final List<Order> orders = new ArrayList<>();
    private final Map<String, Long> genDay = new HashMap<>();         // plantKey|scale -> last day generated
    private int nextId = 1;

    public static final class Order {
        public int id; public String plant; public int scale; public long created, expires;
        public int extra;
        public final List<String> item = new ArrayList<>(); public final List<Integer> qty = new ArrayList<>(), done = new ArrayList<>(); public final List<Long> unit = new ArrayList<>();
        public final Map<UUID, Integer> contrib = new LinkedHashMap<>();
        public boolean complete() { for (int i = 0; i < qty.size(); i++) if (done.get(i) < qty.get(i)) return false; return true; }
        public int units() { int n = 0; for (int q : qty) n += q; return n; }
        public int unitsDone() { int n = 0; for (int q : done) n += q; return n; }
        public long total() { long t = 0; for (int i = 0; i < qty.size(); i++) t += qty.get(i) * unit.get(i); return t; }
        public long bonus() { return FLAT[scale] + Math.round(total() * BONUS[scale]); }
    }

    public static PlantMarket get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PlantMarket::new, PlantMarket::load, null), "indc_plant_market");
    }

    // ---- plant facts
    public static int scaleOf(Plant p) {
        List<PlantType> l = PlantType.BY_NATION.get(p.nation());
        int i = l == null ? 1 : l.indexOf(p.type());
        return i == 0 ? 2 : 1;   // main plant = L, second plant = M
    }
    public static boolean buys(Plant p, String family) { return families(p.type().id).contains(family); }
    public static Set<String> families(String type) {
        Set<String> s = new LinkedHashSet<>(PartData.PLANTS.getOrDefault(type, Set.of())); s.addAll(PartData.MORE.getOrDefault(type, Set.of())); return s;
    }
    public static double typeFactor(Plant p) { return PartData.kPay + PartData.paySlope * (p.type().priceFactor - 1.0); }
    public static double fit(int itemSize, int plantScale) { return PartData.fit[Math.min(2, Math.abs(itemSize - plantScale))]; }
    public static boolean certOk(Plant p, ItemStack st) {
        if (!p.type().certifiedOnly) return true;
        Integer g = st.get(Machines.GRADE.get());
        return g != null && Boolean.TRUE.equals(st.get(Machines.INSPECTED.get())) && g <= 1;
    }
    public static String nationName(String id) { Nation n = Nation.get(id); return n == null ? id : n.name(); }
    public static String plantName(Plant p) { return p.type().title + ", " + nationName(p.nation()); }
    public static long baseOf(String path) { return Prices.base(Prices.ind(path)); }

    static String stripSize(String id) { return id.length() > 2 && id.charAt(id.length() - 2) == '_' && "sml".indexOf(id.charAt(id.length() - 1)) >= 0 ? id.substring(0, id.length() - 2) : id; }
    public static boolean urgent(ServerLevel level, Plant p, String family) {
        for (String e : PlantLink.broken(level, p)) { String f = stripSize(e); if (family.equals(f) || family.contains(f) || f.contains(family)) return true; }
        return false;
    }

    // ---- demand
    private double units(String key, long now) {
        double[] d = demand.get(key); if (d == null) return 0;
        double days = Math.max(0, now - d[1]) / (double) ContractBoard.DAY;
        return d[0] * Math.pow(0.5, days / PartData.halfLifeDays);
    }
    static double drop(long base) { return Math.max(0.01, Math.min(0.12, PartData.dropFrac * Math.sqrt(1000.0 / Math.max(100, base)))); }
    /** Demand multiplier for the next unit (1.0 = fresh demand, never below the floor). */
    public double demandMult(Plant p, String path, long now) { return Math.max(PartData.floor, 1.0 - units(p.key() + "|" + path, now) * drop(baseOf(path))); }
    private void record(Plant p, String path, int n, long now) {
        String k = p.key() + "|" + path; demand.put(k, new double[]{units(k, now) + n, now}); setDirty();
    }

    /** Price of one unit now at this plant. quality 1.0 = grade B. */
    public long unitPrice(ServerLevel level, Plant p, String path, double quality, boolean urgent, long now) {
        PartData.Size s = PartData.SIZE.get(path); if (s == null) return 0;
        double v = baseOf(path) * typeFactor(p) * fit(s.size(), scaleOf(p)) * quality * demandMult(p, path, now) * (urgent ? URGENT : 1.0);
        return Math.max(1, Math.round(v));
    }

    // ---- who may trade
    /** null = fine, else a short reason. */
    public static String refuse(ServerPlayer pl, Plant p) {
        try {
            if (Diplo.sanctionedBy(pl, p.nation()) != null) return "Sanctions: " + nationName(p.nation()) + " won't deal with you.";
            if (Hooks.standing.get(pl, p.nation()) < -40) return nationName(p.nation()) + " won't deal with you (standing too low).";
        } catch (Throwable ignored) {}
        return null;
    }
    static void say(ServerPlayer p, String s, ChatFormatting c) { p.sendSystemMessage(Component.literal(s).withStyle(c)); }

    // ---- selling
    /** Sells or delivers a whole stack at a plant. Returns the stack left over (what the plant did not take). */
    public static void sell(ServerPlayer pl, Plant plant, ItemStack st) {
        ServerLevel level = pl.serverLevel();
        String path = Prices.path(Prices.idOf(st.getItem()));
        PartData.Size sz = PartData.SIZE.get(path);
        if (sz == null || st.isEmpty()) return;
        String why = refuse(pl, plant);
        if (why != null) { say(pl, why, ChatFormatting.YELLOW); return; }
        boolean cert = certOk(plant, st);
        if (!cert) { say(pl, plant.type().title + " only takes parts with an inspection grade A or B. Use a Quality Lab.", ChatFormatting.YELLOW); return; }
        PlantMarket m = get(pl.server);
        long now = Bank.now(pl.server);
        int n = st.getCount(), left = n, forOrders = 0;
        long money = 0; int standing = 0;
        // 1. open contracts of this plant first
        for (Order o : new ArrayList<>(m.orders)) {
            if (!o.plant.equals(plant.key())) continue;
            for (int i = 0; i < o.item.size() && left > 0; i++) {
                if (!o.item.get(i).equals(path)) continue;
                int take = Math.min(left, o.qty.get(i) - o.done.get(i));
                if (take <= 0) continue;
                o.done.set(i, o.done.get(i) + take); o.contrib.merge(pl.getUUID(), take, Integer::sum);
                money += take * o.unit.get(i); left -= take; forOrders += take;
                if (o.complete()) { standing += STAND[o.scale]; m.finish(pl.server, o); }
            }
        }
        // 2. the rest at the spot price (only what this plant uses)
        int spot = 0; long spotMoney = 0; boolean urgent = false;
        if (left > 0 && buys(plant, sz.family())) {
            urgent = urgent(level, plant, sz.family());
            double q = Machines.qualityMultiplier(st);
            for (int i = 0; i < left; i++) { spotMoney += m.unitPrice(level, plant, path, q, urgent, now); m.record(plant, path, 1, now); }
            spot = left; left = 0; standing += Math.max(1, (int) (spotMoney / 3000));
        }
        if (forOrders + spot == 0) { say(pl, plantName(plant) + " does not buy that part.", ChatFormatting.YELLOW); return; }
        money += spotMoney;
        st.shrink(forOrders + spot);
        Bank.deposit(pl, money, "Power plant: " + plantName(plant));
        Bank.cash(pl);
        PlantLink.delivered(level, plant, sz.family(), sz.size());
        if (standing > 0) Hooks.addStanding.add(pl, plant.nation(), Math.min(10, standing), "Power plant parts");
        m.setDirty();
        StringBuilder sb = new StringBuilder("Paid $").append(money).append(" for ").append(forOrders + spot).append(" x ").append(PartData.FAMILY.get(sz.family()).title()).append(" (").append(PartData.SIZE_NAME[sz.size()]).append(")");
        if (forOrders > 0) sb.append(", ").append(forOrders).append(" on contracts");
        if (urgent && spot > 0) sb.append(", urgent order");
        say(pl, sb.toString(), ChatFormatting.GREEN);
    }

    // ---- contracts
    void finish(MinecraftServer s, Order o) {
        long bonus = o.bonus(); int tot = Math.max(1, o.unitsDone());
        if (bonus > 0) for (var e : o.contrib.entrySet()) {
            long share = bonus * e.getValue() / tot;
            if (share > 0) { Bank.pay(s, e.getKey(), share, "Contract bonus"); Bank.tell(s, e.getKey(), "Contract done at a power plant: bonus $" + share, true); }
        }
        orders.remove(o); setDirty();
    }

    /** One call per second or so: expire old orders, make new ones once a day per slot. */
    public void tick(MinecraftServer s) {
        ServerLevel level = s.overworld(); long now = Bank.now(s), day = now / ContractBoard.DAY;
        if (orders.removeIf(o -> o.expires < now)) setDirty();
        List<Plant> plants = PlantLink.all(level);
        for (Plant p : plants) for (int sc = 0; sc < 3; sc++) {
            String gk = p.key() + "|" + sc;
            if (genDay.getOrDefault(gk, -9L) >= day) continue;
            if (sc == 1 && (day + Math.abs(p.key().hashCode())) % 2 != 0) continue;
            if (sc == 2 && (day + Math.abs(p.key().hashCode())) % 4 != 0) continue;
            genDay.put(gk, day); setDirty();
            int open = 0; for (Order o : orders) if (o.plant.equals(p.key()) && o.scale == sc && o.extra == 0) open++;
            if (open < MAX_OPEN[sc]) make(level, p, sc, now, new Random(p.key().hashCode() * 31L + day * 7 + sc));
        }
        if (net.indcomplex.core.Lanes.on("power")) for (Plant p : plants) for (int x = 1; x <= 2; x++) {
            String gk = p.key() + "|x" + x;
            if (genDay.getOrDefault(gk, -9L) >= day || (day + Math.abs(p.key().hashCode())) % (2 * x) != 0) continue;
            genDay.put(gk, day); setDirty();
            boolean open = false; for (Order o : orders) open |= o.plant.equals(p.key()) && o.extra == x;
            if (!open) makeNew(p, x, now, new Random(p.key().hashCode() * 31L + day * 11 + x));
        }
    }

    /** Builds one order for a plant (also used by the dev command). */
    public Order make(ServerLevel level, Plant p, int sc, long now, Random r) {
        List<String> fams = new ArrayList<>(PartData.PLANTS.getOrDefault(p.type().id, Set.of()));
        List<String> parts = new ArrayList<>(), sets = new ArrayList<>();
        for (String f : fams) (PartData.FAMILY.get(f).set() ? sets : parts).add(f);
        if (parts.isEmpty()) return null;
        Order o = new Order(); o.id = nextId++; o.plant = p.key(); o.scale = sc; o.created = now; o.expires = now + DAYS[sc] * ContractBoard.DAY;
        int ps = scaleOf(p);
        switch (sc) {
            case 0 -> { add(o, p, parts.get(r.nextInt(parts.size())), Math.max(0, ps - r.nextInt(2)), 1 + r.nextInt(2)); }
            case 1 -> {
                Collections.shuffle(parts, r);
                for (int i = 0; i < Math.min(parts.size(), 3 + r.nextInt(2)); i++) add(o, p, parts.get(i), ps, 1 + r.nextInt(2));
            }
            default -> {
                Collections.shuffle(parts, r);
                for (String sf : sets) add(o, p, sf, ps, 1);
                for (int i = 0; i < Math.min(parts.size(), 4 + r.nextInt(2)); i++) add(o, p, parts.get(i), ps, 2);
            }
        }
        if (o.item.isEmpty()) return null;
        orders.add(o); setDirty(); return o;
    }
    /** An order for the new parts only. x = 1: three or four kinds of spares; x = 2: two or three big parts, sometimes a set. */
    public Order makeNew(Plant p, int x, long now, Random r) {
        List<String> parts = new ArrayList<>(), sets = new ArrayList<>();
        for (String f : PartData.MORE.getOrDefault(p.type().id, Set.of())) {
            PartData.Family fam = PartData.FAMILY.get(f);
            if (fam.set()) sets.add(f); else if (fam.group().equals(x == 1 ? "spares" : "major")) parts.add(f);
        }
        if (parts.isEmpty()) return null;
        int sc = x == 1 ? 0 : 1, ps = scaleOf(p);
        Order o = new Order(); o.id = nextId++; o.plant = p.key(); o.scale = sc; o.extra = x; o.created = now; o.expires = now + 2L * x * ContractBoard.DAY;
        Collections.shuffle(parts, r);
        if (x == 1) for (int i = 0; i < Math.min(parts.size(), 3 + r.nextInt(2)); i++) add(o, p, parts.get(i), ps, 2 + r.nextInt(3));
        else {
            if (!sets.isEmpty() && r.nextBoolean()) add(o, p, sets.get(r.nextInt(sets.size())), ps, 1);
            for (int i = 0; i < Math.min(parts.size(), 2 + r.nextInt(2)); i++) add(o, p, parts.get(i), ps, 1 + r.nextInt(2));
        }
        if (o.item.isEmpty()) return null;
        orders.add(o); setDirty(); return o;
    }
    private void add(Order o, Plant p, String family, int size, int qty) {
        String path = family + "_" + "sml".charAt(Math.max(0, Math.min(2, size)));
        if (o.item.contains(path)) return;
        o.item.add(path); o.qty.add(qty); o.done.add(0);
        o.unit.add(Math.max(1, Math.round(baseOf(path) * typeFactor(p) * PREMIUM[o.scale])));
    }

    // ---- save / load
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag dl = new ListTag();
        for (var e : demand.entrySet()) { CompoundTag c = new CompoundTag(); c.putString("k", e.getKey()); c.putDouble("u", e.getValue()[0]); c.putDouble("t", e.getValue()[1]); dl.add(c); }
        t.put("demand", dl);
        ListTag ol = new ListTag();
        for (Order o : orders) {
            CompoundTag c = new CompoundTag(); c.putInt("id", o.id); c.putString("plant", o.plant); c.putInt("scale", o.scale); c.putLong("cr", o.created); c.putLong("ex", o.expires); if (o.extra != 0) c.putInt("x", o.extra);
            ListTag ll = new ListTag();
            for (int i = 0; i < o.item.size(); i++) { CompoundTag l = new CompoundTag(); l.putString("i", o.item.get(i)); l.putInt("q", o.qty.get(i)); l.putInt("d", o.done.get(i)); l.putLong("u", o.unit.get(i)); ll.add(l); }
            c.put("lines", ll);
            ListTag cl = new ListTag();
            for (var e : o.contrib.entrySet()) { CompoundTag x = new CompoundTag(); x.putUUID("p", e.getKey()); x.putInt("n", e.getValue()); cl.add(x); }
            c.put("contrib", cl); ol.add(c);
        }
        t.put("orders", ol);
        CompoundTag g = new CompoundTag(); for (var e : genDay.entrySet()) g.putLong(e.getKey(), e.getValue()); t.put("gen", g);
        t.putInt("next", nextId); return t;
    }
    public static PlantMarket load(CompoundTag t, HolderLookup.Provider reg) {
        PlantMarket m = new PlantMarket();
        for (Tag x : t.getList("demand", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; m.demand.put(c.getString("k"), new double[]{c.getDouble("u"), c.getDouble("t")}); }
        for (Tag x : t.getList("orders", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; Order o = new Order();
            o.id = c.getInt("id"); o.plant = c.getString("plant"); o.scale = c.getInt("scale"); o.created = c.getLong("cr"); o.expires = c.getLong("ex"); o.extra = c.getInt("x");
            for (Tag y : c.getList("lines", Tag.TAG_COMPOUND)) { CompoundTag l = (CompoundTag) y; o.item.add(l.getString("i")); o.qty.add(l.getInt("q")); o.done.add(l.getInt("d")); o.unit.add(l.getLong("u")); }
            for (Tag y : c.getList("contrib", Tag.TAG_COMPOUND)) { CompoundTag l = (CompoundTag) y; o.contrib.put(l.getUUID("p"), l.getInt("n")); }
            m.orders.add(o);
        }
        CompoundTag g = t.getCompound("gen"); for (String k : g.getAllKeys()) m.genDay.put(k, g.getLong(k));
        m.nextId = Math.max(1, t.getInt("next")); return m;
    }
}
