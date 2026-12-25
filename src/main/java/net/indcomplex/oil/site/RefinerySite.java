/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.minecraft.nbt.CompoundTag;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RefinerySite {
    public static final long MB = 1000;
    public static final int DEPOT_CAP = 2000, FILLER_CAP = 64, TANKS = 8;
    /** what the driver does with depot barrels */
    public enum Shipping { STAFF_SELLS, OWN_COMPANY, KEEP }

    public final String plot;
    public final UUID owner;
    /** company that paid, "" = own money */
    public final String biz;
    public String look = "steelworks";
    public boolean facility;
    public Shipping shipping = Shipping.STAFF_SELLS;
    private final long[] liquid = new long[Product.values().length];
    /** tank number 0..7 bought -> the product it holds */
    public final Map<Integer, Product> tanks = new HashMap<>();
    /** spot id of the layout -> unit standing there */
    public final Map<String, UnitKind> units = new HashMap<>();
    /** filled barrels still at the filler, and in the depot, per Product ordinal */
    public final int[] atFiller = new int[Product.values().length];
    public final int[] depot = new int[Product.values().length];
    /** pumpjack controller positions on the plot (BlockPos.asLong) */
    public final Set<Long> pumpjacks = new LinkedHashSet<>();
    public final EnumSet<Role> staff = EnumSet.noneOf(Role.class);
    /** game time up to which a hand-started unit runs without an operator, per spot id */
    public final Map<String, Long> handRun = new HashMap<>();
    /** share of new diesel the jet units may take, percent */
    public int jetShare = 50;
    /** ready-installed equipment that is paid and not set up yet: OilInstall key -> money paid */
    public final Map<String, Long> due = new java.util.LinkedHashMap<>();

    /** offline share collected towards the next step, percent */
    public int slow;
    /** it stood still for want of a Site Manager since the owner was last told */
    public boolean stood;
    /** since the owner side was last told: sold and earned and paid while it was away, and whether someone ran out of pay */
    public long awaySold, awayMoney, awayWages;
    public boolean awayShort;
    /** away too: barrels the own trucks took, and what those trips cost */
    public long awayShipped, awayTrips;

    public long pipeMb;
    /** barrels the pipeline took in the last step (not saved; for the screens) */
    public int pipeLast;
    /** mb the pumpjacks brought up in the last step, -1 = no step yet (not saved; for the desk's top line) */
    public long pumpedLast = -1;
    /** away too: barrels and money of the pipeline; the money is also part of awayMoney */
    public long awayPiped, awayPipeMoney;

    public int pumpLayout;

    public RefinerySite(String plot, UUID owner, String biz) { this.plot = plot; this.owner = owner; this.biz = biz; }

    public long amount(Product p) { return liquid[p.ordinal()]; }

    public long capacity(Product p) {
        long n = p.buffer;
        for (Product t : tanks.values()) if (t == p) n += UnitKind.TANK_BARRELS;
        return n * MB;
    }

    /** Returns what went in; the caller keeps the rest. */
    public long add(Product p, long mb) {
        long in = Math.max(0, Math.min(mb, capacity(p) - amount(p)));
        liquid[p.ordinal()] += in;
        return in;
    }

    /** Returns what came out. */
    public long take(Product p, long mb) {
        long out = Math.max(0, Math.min(mb, amount(p)));
        liquid[p.ordinal()] -= out;
        return out;
    }

    /** One unit's step: moves at most mb from in to out, never more than fits. */
    public long process(UnitKind k, long mb) {
        long n = Math.max(0, Math.min(mb, Math.min(amount(k.in), capacity(k.out) - amount(k.out))));
        return add(k.out, take(k.in, n));
    }

    /** Tank to barrels at the filler. Returns barrels filled. */
    public int fill(Product p, int barrels) {
        int room = FILLER_CAP - sum(atFiller);
        int n = (int) Math.max(0, Math.min(Math.min(barrels, room), amount(p) / MB));
        take(p, n * MB);
        atFiller[p.ordinal()] += n;
        return n;
    }

    /** Filler to depot. Returns barrels moved. */
    public int toDepot(Product p, int barrels) {
        int n = Math.max(0, Math.min(barrels, Math.min(atFiller[p.ordinal()], DEPOT_CAP - sum(depot))));
        atFiller[p.ordinal()] -= n;
        depot[p.ordinal()] += n;
        return n;
    }

    /** Barrels leaving the depot (sold or handed out). Give or pay for exactly the returned number. */
    public int takeDepot(Product p, int barrels) {
        int n = Math.max(0, Math.min(barrels, depot[p.ordinal()]));
        depot[p.ordinal()] -= n;
        return n;
    }

    private static int sum(int[] a) { int n = 0; for (int x : a) n += x; return n; }

    /** the products in the order they are sold, best paying first */
    static final Product[] SALE_ORDER = {Product.JET, Product.DIESEL, Product.GASOLINE, Product.REFINED, Product.CRUDE};

    /**
     * What one sale of the picked products would take (bit = Product ordinal): best paying first, never more than the depot holds or
     * the day still allows, at most {@code most} barrels together. The desk's preview of OilStaff.sell, same order and limits.
     */
    public static int[] plan(int[] depot, int[] left, int mask, int most) {
        int[] n = new int[Product.values().length];
        int room = most;
        for (Product p : SALE_ORDER) {
            int i = p.ordinal();
            if ((mask & 1 << i) == 0) continue;
            n[i] = Math.max(0, Math.min(room, Math.min(depot[i], left[i])));
            room -= n[i];
        }
        return n;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("plot", plot); t.putUUID("owner", owner); t.putString("biz", biz);
        t.putString("look", look); t.putBoolean("facility", facility); t.putString("shipping", shipping.name()); t.putInt("jetShare", jetShare);
        for (Product p : Product.values()) {
            t.putLong("l_" + p.name(), liquid[p.ordinal()]);
            t.putInt("f_" + p.name(), atFiller[p.ordinal()]);
            t.putInt("d_" + p.name(), depot[p.ordinal()]);
        }
        CompoundTag k = new CompoundTag(); tanks.forEach((i, p) -> k.putString(Integer.toString(i), p.name())); t.put("tanks", k);
        CompoundTag u = new CompoundTag(); units.forEach((s, x) -> u.putString(s, x.name())); t.put("units", u);
        CompoundTag h = new CompoundTag(); handRun.forEach(h::putLong); t.put("handRun", h);
        t.putLongArray("pumpjacks", pumpjacks.stream().mapToLong(Long::longValue).toArray());
        int bits = 0; for (Role r : staff) bits |= 1 << r.ordinal(); t.putInt("staff", bits);
        CompoundTag q = new CompoundTag(); due.forEach(q::putLong); t.put("due", q);
        t.putInt("pumpLayout", pumpLayout); t.putInt("slow", slow); t.putBoolean("stood", stood); t.putLong("awaySold", awaySold); t.putLong("awayMoney", awayMoney);
        t.putLong("awayWages", awayWages); t.putBoolean("awayShort", awayShort);
        t.putLong("awayShipped", awayShipped); t.putLong("awayTrips", awayTrips);
        t.putLong("pipeMb", pipeMb); t.putLong("awayPiped", awayPiped); t.putLong("awayPipeMoney", awayPipeMoney);
        return t;
    }

    public static RefinerySite load(CompoundTag t) {
        RefinerySite s = new RefinerySite(t.getString("plot"), t.getUUID("owner"), t.getString("biz"));
        s.look = t.getString("look"); s.facility = t.getBoolean("facility"); s.jetShare = t.getInt("jetShare");
        for (Shipping v : Shipping.values()) if (v.name().equals(t.getString("shipping"))) s.shipping = v;
        for (Product p : Product.values()) {
            s.liquid[p.ordinal()] = t.getLong("l_" + p.name());
            s.atFiller[p.ordinal()] = t.getInt("f_" + p.name());
            s.depot[p.ordinal()] = t.getInt("d_" + p.name());
        }
        CompoundTag k = t.getCompound("tanks"); for (String i : k.getAllKeys()) s.tanks.put(Integer.parseInt(i), Product.valueOf(k.getString(i)));
        CompoundTag u = t.getCompound("units"); for (String i : u.getAllKeys()) s.units.put(i, UnitKind.valueOf(u.getString(i)));
        CompoundTag h = t.getCompound("handRun"); for (String i : h.getAllKeys()) s.handRun.put(i, h.getLong(i));
        for (long l : t.getLongArray("pumpjacks")) s.pumpjacks.add(l);
        int bits = t.getInt("staff"); for (Role r : Role.values()) if ((bits & 1 << r.ordinal()) != 0) s.staff.add(r);
        CompoundTag q = t.getCompound("due"); for (String i : q.getAllKeys()) s.due.put(i, q.getLong(i));
        s.pumpLayout = t.getInt("pumpLayout"); s.slow = t.getInt("slow"); s.stood = t.getBoolean("stood"); s.awaySold = t.getLong("awaySold"); s.awayMoney = t.getLong("awayMoney");
        s.awayWages = t.getLong("awayWages"); s.awayShort = t.getBoolean("awayShort");
        s.awayShipped = t.getLong("awayShipped"); s.awayTrips = t.getLong("awayTrips");
        s.pipeMb = Math.max(0, t.getLong("pipeMb")); s.awayPiped = t.getLong("awayPiped"); s.awayPipeMoney = t.getLong("awayPipeMoney");
        return s;
    }
}
