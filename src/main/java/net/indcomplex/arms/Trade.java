/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.arms;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Sides;
import net.indcomplex.machine.Machines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Open sales to the defense companies: orders, prices, and what a sale does to standing (only wars matter). */
public final class Trade {
    private Trade() {}

    /** Test override for the check command: pairs "a|b" counted as at war. null = use the real war state. */
    static volatile Set<String> testWars = null;
    public static boolean warring(String a, String b) {
        Set<String> t = testWars;
        if (t != null) return t.contains(a + "|" + b) || t.contains(b + "|" + a);
        return Hooks.atWar.at(a, b);
    }
    public static List<String> enemiesOf(String nation) {
        List<String> o = new ArrayList<>();
        for (Nation n : Nation.list()) if (!n.id().equals(nation) && warring(nation, n.id())) o.add(n.id());
        return o;
    }
    public static boolean atWar(String nation) { return !enemiesOf(nation).isEmpty(); }

    public record Order(String key, int idx, String item, String name, int qty, int remaining, long unit, boolean premium) {}

    static long fallback(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        if (p.contains("rpg_launcher") || p.contains("missile")) return 1800;
        if (p.contains("tank") && !p.contains("shell")) return 9000;
        if (p.equals("apc") || p.contains("jet") || p.contains("helicopter")) return 7000;
        if (p.contains("sniper") || p.contains("marksman") || p.contains("light_machine") || p.contains("assault") || p.contains("rail_rifle")) return 900;
        if (p.contains("rifle") || p.contains("carbine") || p.contains("shotgun") || p.contains("pistol") || p.contains("smg")) return 480;
        if (p.contains("ammo") || p.contains("shells") || p.contains("rocket") || p.contains("grenade") || p.contains("shell")) return 25;
        if (p.contains("ballistic") || p.contains("tactical")) return 220;
        if (p.contains("plate")) return 70;
        if (p.contains("ingot")) return 30;
        return 120;
    }
    public static long listPrice(String id) { long b = Prices.base(id); return b > 0 ? b : fallback(id); }
    static boolean exists(String id) { return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)); }
    public static String niceName(String id) { return Prices.nice(id); }

    public static int standing(ServerPlayer p, String nation) { return Hooks.standing.get(p, nation); }
    public static double priceFactor(DefCo.Co co, int standing, boolean war, boolean premium) {
        return co.priceMul() * (war ? 1.4 : 1.0) * (1 + Math.max(-100, Math.min(100, standing)) / 250.0) * (premium ? 1.2 : 1.0);
    }

    /** Today's orders from this company. Sizes are bigger in wartime; good standing opens a premium order. */
    public static List<Order> orders(ServerPlayer p, ArmsData d, DefCo.Co co, long day, int standing) {
        return orders(p.server, d, co, day, standing, Sides.stage(p, co.nation()), Sides.friend(p, co.nation()), Sides.pay(p, co.nation()));
    }
    public static List<Order> orders(net.minecraft.server.MinecraftServer s, ArmsData d, DefCo.Co co, long day, int standing, int stage, int friend, double side) {
          // 043 sides: fewer and worse paid orders for who arms the other side, none under sanctions
        if (stage >= Sides.SANCTIONS) return List.of();
        boolean war = atWar(co.nation());
        Random r = new Random(day * 7919L + co.id().hashCode() * 31L + s.overworld().getSeed());
        List<String> pool = new ArrayList<>();
        for (DefCo.Cat c : co.wants()) for (String id : c.items) if (exists(id) && Sides.allowsItem(s, co.nation(), id) && net.indcomplex.defense.industry.Bloc.allows(co.nation(), id) && !pool.contains(id)) pool.add(id);
        Collections.shuffle(pool, r);
        int want = 4 + (standing >= 40 && stage == 0 || friend >= 2 ? 1 : 0) - stage;
        List<Order> out = new ArrayList<>();
        for (int i = 0; i < pool.size() && out.size() < want; i++) {
            String id = pool.get(i);
            boolean prem = out.size() == 4;
            long unit = Math.max(1, Math.round(listPrice(id) * priceFactor(co, standing, war, prem) * side));
            unit = Math.max(1, (long) Math.min(unit, Math.floor(net.indcomplex.economy.PriceRules.cap(id, day) + 1e-6)));
            double target = (2200 + r.nextInt(7000)) * co.bulk() * (war ? 1.8 : 1.0) * (prem ? 1.5 : 1.0);
            int cap = 16 + r.nextInt(49) + Math.max(0, standing) * 4;   // beginners see 16-64 pieces; big lots come with standing
            int qty = (int) Math.max(1, Math.min(Math.min(512, cap), Math.round(target / Math.max(1, listPrice(id)))));
            String key = co.id() + ":" + day + ":" + out.size();
            int rem = Math.max(0, qty - d.delivered.getOrDefault(key, 0));
            out.add(new Order(key, out.size(), id, niceName(id), qty, rem, unit, prem));
        }
        return out;
    }

    /** What the player can hand over for this order right now. */
    public record Offer(int qty, long value, int ungraded) {}
    public static Offer offer(ServerPlayer p, DefCo.Co co, Order o) {
        int n = 0, ung = 0; double v = 0;
        for (int i = 0; i < p.getInventory().getContainerSize() && n < o.remaining(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty() || net.indcomplex.airdef.AirDef.isUsed(st) || net.indcomplex.managerbuy.Supplies.isImport(st) || !Prices.idOf(st.getItem()).equals(o.item())) continue;
            Integer g = st.get(Machines.GRADE.get());
            if (g != null && co.minGrade() >= 0 && g > co.minGrade()) continue;
            double f = g == null ? (co.minGrade() >= 0 ? 0.85 : 1.0) : Machines.qualityMultiplier(st);
            if (Prices.usedMilitary(st)) f *= Prices.usedValue(st, listPrice(o.item())) / listPrice(o.item());
            if (g == null && co.minGrade() >= 0) ung += Math.min(st.getCount(), o.remaining() - n);
            int t = Math.min(st.getCount(), o.remaining() - n);
            n += t; v += t * o.unit() * f;
        }
        return new Offer(n, Math.round(v), ung);
    }
    static void take(ServerPlayer p, DefCo.Co co, String item, int n) {
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty() || net.indcomplex.airdef.AirDef.isUsed(st) || net.indcomplex.managerbuy.Supplies.isImport(st) || !Prices.idOf(st.getItem()).equals(item)) continue;
            Integer g = st.get(Machines.GRADE.get());
            if (g != null && co.minGrade() >= 0 && g > co.minGrade()) continue;
            int t = Math.min(n, st.getCount()); st.shrink(t); n -= t;
        }
    }

    // ------------------------------------------------------------------ standing effects
    public static int gainFor(DefCo.Co co, long v) {
        boolean war = atWar(co.nation());
        return war ? (int) Math.max(1, Math.min(8, Math.round(v / 900.0))) : (int) Math.min(2, Math.round(v / 1500.0));
    }
    /** Penalty with one enemy of the buyer's nation (negative number); 0 when the buyer is not at war. */
    public static int penaltyFor(String enemy, long v) {
        Policy pol = Policy.of(enemy);
        return -(int) Math.max(1, Math.min(16, Math.round(v / 600.0 * (0.6 + pol.aggression() / 100.0))));
    }
    /** Text shown BEFORE a sale: who will be unhappy and by how much. Empty when nobody is. */
    public static String warning(ServerPlayer p, DefCo.Co co, long v) { return Sides.warning(p, co.nation(), v); }   // 043 sides
    static String warning(ServerPlayer p, DefCo.Co co, String item, long v) { return Sides.isArms(item) ? warning(p, co, v) : ""; }
    public static void applyEffects(ServerPlayer p, DefCo.Co co, long v, String why) {
        int gain = gainFor(co, v);
        if (gain > 0) Sides.stand(p.server, Sides.who(p), co.nation(), gain, why);
        Sides.arms(p, co.nation(), v, why);   // 043 sides
    }
    /** 043 sides: metals and plain parts are civil goods, whoever buys them. */
    static void applyEffects(ServerPlayer p, DefCo.Co co, String item, long v, String why) {
        if (Sides.isArms(item)) { applyEffects(p, co, v, why); return; }
        Sides.stand(p.server, Sides.who(p), co.nation(), (int) Math.min(2, Math.round(v / 1500.0)), why);
        Sides.civil(p, co.nation(), v);
    }

    /** Hand over what the player has for one order. Returns a chat line. */
    public static String sell(ServerPlayer p, ArmsData d, String coId, int idx) {
        DefCo.Co co = DefCo.get(coId);
        if (co == null) return "Unknown company.";
        long day = net.indcomplex.core.Days.of(p.serverLevel());
        int st = standing(p, co.nation());
        if (Sides.stage(p, co.nation()) >= Sides.SANCTIONS) return "Sanctions: " + co.name() + " buys nothing from you. See Nations, Sides for the ways back.";   // 043 sides
        if (st < -30) return co.name() + " will not deal with you (standing " + st + ").";
        List<Order> os = orders(p, d, co, day, st);
        if (idx < 0 || idx >= os.size()) return "No such order.";
        Order o = os.get(idx);
        if (o.remaining() <= 0) return "That order is filled.";
        Offer of = offer(p, co, o);
        if (of.qty() <= 0) return "You have none of " + o.name() + (co.minGrade() >= 0 ? " at their grade." : ".");
        take(p, co, o.item(), of.qty());
        d.delivered.merge(o.key(), of.qty(), Integer::sum);
        ArmsData.P pd = d.of(p.getUUID());
        pd.openSold += of.value(); pd.soldTo.merge(co.id(), of.value(), Long::sum);
        Hooks.deposit.deposit(p, of.value(), co.name());
        String w = warning(p, co, o.item(), of.value());
        applyEffects(p, co, o.item(), of.value(), (Sides.isArms(o.item()) ? "Sold arms to " : "Sold goods to ") + co.name());
        d.setDirty();
        return "Sold " + of.qty() + " " + o.name() + " to " + co.name() + " for $" + of.value() + "." + (w.isEmpty() ? "" : " (" + w + ")");
    }
}
