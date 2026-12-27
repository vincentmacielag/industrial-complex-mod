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
import net.indcomplex.factions.CrateItem;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.ChatFormatting;

import java.util.*;

public final class Runs {
    private Runs() {}
    public static final int MAX_ACTIVE = 2;
    public static final long BOTH_WINDOW = 72000L;   // 3 game days: arming both sides inside this counts

    public record Offer(String key, String source, String buyer, List<String> goods, long value, int crateReward, int ownReward, boolean night, int x, int z) {}

    private static final String[] SOURCES = {"A syndicate fixer", "A black-market broker", "A quartermaster's runner"};

    /** Today's offers: the same for everyone. In a war both sides get offers. */
    public static List<Offer> offers(ServerLevel lv, long day) {
        Random r = new Random(day * 104729L + lv.getSeed() * 13);
        List<String> sides = new ArrayList<>();
        for (Nation a : Nation.list()) for (Nation b : Nation.list()) if (a.id().compareTo(b.id()) < 0 && Trade.warring(a.id(), b.id())) { sides.add(a.id()); sides.add(b.id()); }
        List<String> all = new ArrayList<>(); for (Nation n : Nation.list()) all.add(n.id());
        FactionData fd = FactionData.get(lv.getServer().overworld());
        List<Offer> out = new ArrayList<>();
        List<String> gunPool = new ArrayList<>(), ammoPool = new ArrayList<>();
        for (String id : DefCo.Cat.SMALL_ARMS.items) if (Trade.exists(id)) (id.contains("ammo") || id.contains("shells") ? ammoPool : gunPool).add(id);
        if (gunPool.isEmpty()) return out;
        for (int i = 0; i < 6; i++) {
            String buyer = !sides.isEmpty() && i < 4 ? sides.get(i % sides.size()) : all.get(r.nextInt(all.size()));
            boolean war = Trade.atWar(buyer);
            List<String> g = new ArrayList<>(); long value = 0;
            String gun = gunPool.get(r.nextInt(gunPool.size())); int gn = 3 + r.nextInt(6);
            g.add(gun + "|" + gn); value += Trade.listPrice(gun) * gn;
            if (!ammoPool.isEmpty()) { String am = ammoPool.get(r.nextInt(ammoPool.size())); int an = 64 * (1 + r.nextInt(3)); g.add(am + "|" + an); value += Trade.listPrice(am) * an; }
            // drop point: outside one of the buyer's sites
            List<FactionData.Site> mine = new ArrayList<>();
            for (var s : fd.sites) if (s.nation().equals(buyer)) mine.add(s);
            int x, z;
            if (mine.isEmpty()) { BlockPos c = Hooks.townCenter.get(lv); double a = r.nextDouble() * 6.283; x = c.getX() + (int) (Math.cos(a) * (250 + r.nextInt(200))); z = c.getZ() + (int) (Math.sin(a) * (250 + r.nextInt(200))); }
            else { var s = mine.get(r.nextInt(mine.size())); double a = r.nextDouble() * 6.283; int d = 70 + r.nextInt(30); x = s.x() + (int) (Math.cos(a) * d); z = s.z() + (int) (Math.sin(a) * d); }
            // pay: a share of the goods plus risk pay that grows with the distance from spawn (no random calls here: the day's goods and places stay the same)
            double wm = war ? 1.5 : 1.0;
            double risk = riskPay(lv, x, z);
            int crate = (int) Math.round((value * 0.40 + risk) * wm / 10) * 10, own = (int) Math.round((value * 1.30 + risk * 1.25) * wm / 10) * 10;
            out.add(new Offer("run:" + day + ":" + i, SOURCES[r.nextInt(SOURCES.length)], buyer, g, value, crate, own, r.nextInt(10) < 6, x, z));
        }
        return out;
    }
    public static final int RISK_BASE = 5000, RISK_PER_BLOCK = 2, RISK_DIST_CAP = 15000;
    /** Blocks on the map from the world spawn to a drop point. */
    public static double dropDistance(ServerLevel lv, int x, int z) {
        BlockPos s = lv.getServer().overworld().getSharedSpawnPos();
        return Math.hypot(x - s.getX(), z - s.getZ());
    }
    static double riskPay(ServerLevel lv, int x, int z) { return RISK_BASE + Math.min(RISK_DIST_CAP, RISK_PER_BLOCK * dropDistance(lv, x, z)); }
    public static Offer find(ServerLevel lv, String key) {
        try { long day = Long.parseLong(key.split(":")[1]); for (Offer o : offers(lv, day)) if (o.key().equals(key)) return o; } catch (Exception ignored) {}
        return null;
    }
    public static String goodsText(List<String> goods) {
        StringBuilder sb = new StringBuilder();
        for (String s : goods) { String[] a = s.split("\\|"); if (sb.length() > 0) sb.append(", "); sb.append(a[1]).append("x ").append(Trade.niceName(a[0])); }
        return sb.toString();
    }

    // ------------------------------------------------------------------ accepting
    public static String accept(ServerPlayer p, ArmsData d, String key, String mode) {
        ServerLevel lv = p.serverLevel();
        String today = "run:" + (net.indcomplex.core.Days.of(lv)) + ":";
        Offer o = key.startsWith(today) ? find(lv, key) : null;
        if (o == null) return "That job is gone.";
        ArmsData.P pd = d.of(p.getUUID());
        pd.done.removeIf(k -> !k.startsWith(today));
        if (pd.done.contains(key)) return "You already took that one.";
        if (pd.active.size() >= MAX_ACTIVE) return "You already carry two jobs.";
        for (var a : pd.active) if (a.key.equals(key)) return "You already took that one.";
        long now = lv.getGameTime();
        ArmsData.Run r = new ArmsData.Run();
        r.key = key; r.side = o.buyer(); r.mode = mode; r.source = o.source(); r.x = o.x(); r.z = o.z(); r.value = o.value();
        r.night = o.night(); r.started = now; r.deadline = now + 20L * 60 * 25; r.goods.addAll(o.goods());
        if (mode.equals("own")) {
            for (String s : o.goods()) { String[] a = s.split("\\|"); if (countItem(p, a[0]) < Integer.parseInt(a[1])) return "You need " + goodsText(o.goods()) + " in your pockets."; }
            r.reward = o.ownReward();
        } else {
            r.reward = o.crateReward();
            ItemStack cr = CrateItem.make("", o.x(), o.z(), r.deadline, r.reward, "arms");
            CompoundTag t = CrateItem.tag(cr); t.putString("armsrun", key); cr.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
            cr.set(DataComponents.CUSTOM_NAME, Component.literal("Unmarked crate").withStyle(ChatFormatting.GRAY));
            if (!p.getInventory().add(cr)) p.drop(cr, false);
        }
        pd.active.add(r);
        pd.addHeat(now, 1);
        d.setDirty();
        return o.source() + " gives you a job: " + (mode.equals("own") ? "your own guns" : "an unmarked crate") + " for " + Nation.get(o.buyer()).name()
                + ". Drop near " + o.x() + ", " + o.z() + (o.night() ? ", after dark" : "") + ", within 25 minutes. Pays $" + r.reward + ".";
    }
    public static String cancel(ServerPlayer p, ArmsData d, String key) {
        ArmsData.P pd = d.of(p.getUUID());
        for (var a : new ArrayList<>(pd.active)) if (a.key.equals(key)) { pd.active.remove(a); dropCrate(p, key); d.setDirty(); return "You walk away from the job."; }
        return "No such job.";
    }
    static int countItem(ServerPlayer p, String id) { int n = 0; for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && Prices.idOf(s.getItem()).equals(id)) n += s.getCount(); return n; }
    static void takeItem(ServerPlayer p, String id, int n) {
        for (ItemStack s : p.getInventory().items) { if (n <= 0) break; if (!s.isEmpty() && Prices.idOf(s.getItem()).equals(id)) { int t = Math.min(n, s.getCount()); s.shrink(t); n -= t; } }
    }
    static boolean dropCrate(ServerPlayer p, String key) {
        for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof CrateItem && key.equals(CrateItem.tag(s).getString("armsrun"))) { s.shrink(1); return true; }
        return false;
    }
    static boolean hasCrate(ServerPlayer p, String key) {
        for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof CrateItem && key.equals(CrateItem.tag(s).getString("armsrun"))) return true;
        return false;
    }

    // ------------------------------------------------------------------ the catch chance
    public static boolean armedBothSides(ArmsData.P pd, String side, long now) {
        for (var h : pd.hist) if (now - h.time() <= BOTH_WINDOW && !h.side().equals(side) && Trade.warring(h.side(), side)) return true;
        return false;
    }
    /** Who would catch this run: the buyer's enemy at war, else the nation whose land the route crossed most, else the buyer's rival. */
    public static String catcher(ArmsData.Run r) {
        List<String> en = Trade.enemiesOf(r.side);
        if (!en.isEmpty()) return en.get(0);
        String best = null; double bw = 0;
        for (var e : r.terr.entrySet()) if (!e.getKey().equals(r.side) && e.getValue() > bw) { bw = e.getValue(); best = e.getKey(); }
        if (best != null) return best;
        Nation n = Nation.get(r.side);
        return n == null ? r.side : n.rival();
    }
    static int patrolsNear(ServerLevel lv, ServerPlayer p) {
        AABB box = p.getBoundingBox().inflate(40);
        int n = 0;
        for (Entity e : lv.getEntities((Entity) null, box, x -> x != p && !(x instanceof Player))) {
            if (e.getTags().contains("indc_police")) { n++; continue; }
            String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
            if (path.contains("soldier") || path.contains("police")) n++;
        }
        return n;
    }
    /** Chance of being caught right now, 0..1, with the reasons in `why` (may be null). */
    public static double catchChance(ServerPlayer p, ArmsData.P pd, ArmsData.Run r, int patrols, List<String> why) {
        long now = p.serverLevel().getGameTime();
        String cn = catcher(r);
        Policy pol = Policy.of(cn);
        double c = 0.05; if (why != null) why.add("base 5%");
        double pr = pol.smugglingRisk() / 100.0 * 0.30 + pol.police() / 100.0 * 0.10;
        c += pr; if (why != null) why.add(String.format("%s's law +%.0f%%", Nation.get(cn) == null ? cn : Nation.get(cn).name().split(" ")[0], pr * 100));
        double h = pd.heat(now) / 100.0 * 0.30; c += h; if (why != null) why.add(String.format("your heat +%.0f%%", h * 100));
        double route = r.samples <= 0 ? 0 : Math.min(1, r.expo / r.samples) * 0.20; c += route; if (why != null) why.add(String.format("route +%.0f%%", route * 100));
        double pa = Math.min(4, Math.max(patrols, r.patrol)) * 0.05; c += pa; if (why != null) why.add(String.format("patrols near +%.0f%%", pa * 100));
        int esc = 0; for (Player o : p.serverLevel().players()) if (o != p && o.distanceToSqr(p) < 24 * 24) esc++;
        double ec = Math.min(2, esc) * 0.05; c -= ec; if (why != null) why.add(String.format("escort -%.0f%%", ec * 100));
        Entity v = p.getVehicle();
        if (v != null) {
            String path = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(v.getType()).getPath();
            double vc = path.contains("apc") || path.contains("tank") || path.contains("armored") ? 0.12 : 0.04;
            c -= vc; if (why != null) why.add(String.format("vehicle -%.0f%%", vc * 100));
        }
        if (Hooks.townNight.test(p.serverLevel())) { c -= 0.08; if (why != null) why.add("night -8%"); }
        if (armedBothSides(pd, r.side, now)) { c += 0.12; if (why != null) why.add("armed both sides lately +12%"); }
        return Math.max(0.03, Math.min(0.85, c));
    }

    static double courierChance(ArmsData.P pd, ArmsData.Run r, long now) {
        String cn = catcher(r);
        Policy pol = Policy.of(cn);
        double c = 0.05 + pol.smugglingRisk() / 100.0 * 0.30 + pol.police() / 100.0 * 0.10 + pd.heat(now) / 100.0 * 0.30;
        c += pol.police() / 100.0 * 0.20 + 2 * 0.05;   // the route as walked through the buyer's police, two patrols on the way
        if (armedBothSides(pd, r.side, now)) c += 0.12;
        return Math.max(0.03, Math.min(0.85, c));
    }

    // ------------------------------------------------------------------ the tick
    /** Test only (op command): forces the roll of the next delivery. null = normal. */
    public static Double forceRoll;
    public static void tick(ServerPlayer p) {
        if (p.tickCount % 20 != 3) return;
        ArmsData d = ArmsData.get(p.server);
        ArmsData.P pd = d.players.get(p.getUUID());
        if (pd == null || pd.active.isEmpty()) return;
        ServerLevel lv = p.serverLevel();
        long now = lv.getGameTime();
        for (var r : new ArrayList<>(pd.active)) {
            if (now > r.deadline) {
                pd.active.remove(r); dropCrate(p, r.key); d.setDirty();
                p.sendSystemMessage(Component.literal("[Underground] The job for " + Nation.get(r.side).name() + " fell through: too slow.").withStyle(ChatFormatting.GRAY));
                continue;
            }
            if (p.tickCount % 100 == 3) {
                String n = Hooks.nationAt.at(lv, p.blockPosition());
                r.samples++;
                if (n != null) { double w = Policy.of(n).police() / 100.0; r.expo += w; r.terr.merge(n, w, Double::sum); }
                r.patrol = Math.max(r.patrol, patrolsNear(lv, p));
            }
            double dx = p.getX() - r.x, dz = p.getZ() - r.z;
            if (dx * dx + dz * dz > 14 * 14) continue;
            if (r.night && !Hooks.townNight.test(lv)) {
                if (now - r.lastNag > 400) { r.lastNag = now; p.sendSystemMessage(Component.literal("[Underground] The buyer only comes after dark. Wait here.").withStyle(ChatFormatting.GRAY)); }
                continue;
            }
            if (r.mode.equals("crate") && !hasCrate(p, r.key)) {
                if (now - r.lastNag > 400) { r.lastNag = now; p.sendSystemMessage(Component.literal("[Underground] Where is the crate?").withStyle(ChatFormatting.GRAY)); }
                continue;
            }
            if (r.mode.equals("own")) {
                boolean ok = true;
                for (String s : r.goods) { String[] a = s.split("\\|"); if (countItem(p, a[0]) < Integer.parseInt(a[1])) ok = false; }
                if (!ok) { if (now - r.lastNag > 400) { r.lastNag = now; p.sendSystemMessage(Component.literal("[Underground] You are missing goods: " + goodsText(r.goods)).withStyle(ChatFormatting.GRAY)); } continue; }
            }
            resolve(p, d, pd, r, forceRoll != null ? forceRoll : new Random(now * 31 + p.getUUID().hashCode()).nextDouble());
        }
    }

    /** Settle one run with a given roll in 0..1 (the check command passes its own). */
    public static String resolve(ServerPlayer p, ArmsData d, ArmsData.P pd, ArmsData.Run r, double roll) {
        ServerLevel lv = p.serverLevel();
        long now = lv.getGameTime();
        List<String> why = new ArrayList<>();
        double chance = catchChance(p, pd, r, patrolsNear(lv, p), why);
        pd.active.remove(r);
        pd.done.add(r.key);   // delivered or caught: the job is used up for you today
        // goods leave your hands either way
        if (r.mode.equals("crate")) dropCrate(p, r.key); else for (String s : r.goods) { String[] a = s.split("\\|"); takeItem(p, a[0], Integer.parseInt(a[1])); }
        String sideName = Nation.get(r.side).name();
        if (roll >= chance) {
            Hooks.deposit.deposit(p, r.reward, "Gun running");
            pd.addHeat(now, Math.max(2, Math.min(20, r.value / 500.0)));
            pd.hist.add(new ArmsData.Hist(r.side, now));
            pd.runsOk++; pd.runEarned += r.reward;
            d.setDirty();
            String m = "Delivered to " + sideName + ". $" + r.reward + ". Nobody saw it, no standing changes. (Catch chance was " + Math.round(chance * 100) + "%.)";
            p.sendSystemMessage(Component.literal("[Underground] " + m).withStyle(ChatFormatting.GREEN));
            return m;
        }
        pd.runsCaught++;
        pd.hist.add(new ArmsData.Hist(r.side, now));
        boolean both = armedBothSides(pd, r.side, now);
        String cn = catcher(r);
        int hit = (int) -(12 + Math.min(18, r.value / 500));
        List<String> hurt = new ArrayList<>();
        Hooks.addStanding.add(p, cn, hit, "Caught gun running");
        hurt.add(cn);
        if (both) {
            for (var h : pd.hist) if (now - h.time() <= BOTH_WINDOW && !h.side().equals(cn) && Trade.warring(h.side(), cn) && !hurt.contains(h.side())) { Hooks.addStanding.add(p, h.side(), hit, "Armed both sides"); hurt.add(h.side()); }
            if (!hurt.contains(r.side) && Trade.warring(r.side, cn)) { Hooks.addStanding.add(p, r.side, hit, "Armed both sides"); hurt.add(r.side); }
        }
        pd.addHeat(now, 25);
        try { net.indcomplex.security.Wanted.raise(p, 2, 1, "you were caught running guns"); } catch (Throwable ignored) {}
        d.setDirty();
        String cname = Nation.get(cn).name();
        Component head = Component.literal(both ? "Arms dealer caught supplying BOTH sides of the war: " + p.getGameProfile().getName() : "Gun runner caught by " + cname + " patrol: " + p.getGameProfile().getName());
        Hooks.postNews.post(lv, "crime", head, p.blockPosition());
        String m = "CAUGHT by " + cname + ". Goods seized, wanted, standing " + hit + (both ? " with both sides" : "") + ". (Chance was " + Math.round(chance * 100) + "%.)";
        p.sendSystemMessage(Component.literal("[Underground] " + m).withStyle(ChatFormatting.RED));
        return m;
    }
}
