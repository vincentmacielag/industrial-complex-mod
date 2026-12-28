/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Land;
import net.indcomplex.landsale.LandQuote;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.indcomplex.turnkey.install.Install;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class LaunchOrder {
    private LaunchOrder() {}

    private static final String MEASURING = "The builders measure the ground now, for free. Then you get one price.";
    static final String SITE = "launch_site", SITE_ANVIL = "launch_site_anvil";

    /** the spot ids of a piece that a package installs: everything it needs, nothing optional */
    static List<String> needed(String piece, int style) {
        return Spots.of(piece, style).stream().filter(Spot::needed).map(Spot::id).toList();
    }
    private static List<String> yardIds() { return List.of("launch_power/power_2", "launch_power/power_3"); }

    /** a finished power yard on this land, or null */
    private static ConstructData.Site powerYard(ServerPlayer p, Claim c) {
        for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values())
            if (c != null && s.done && s.what.equals("launch_power") && c.contains(s.cx, s.cz)) return s;
        return null;
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String say = "";
        if (!Turnkey.on()) say = Turnkey.OFF;
        else if (action.equals("open") || action.equals("refresh")) say = "";
        else if (p.level() != p.server.overworld()) say = "Builders only work in the overworld. Go there first.";
        else say = act(p, action, d);
        CompoundTag t = state(p, action, d);
        t.putString("say", say);
        LaunchNet.send(p, t);
    }

    static String act(ServerPlayer p, String action, CompoundTag d) {
        return switch (action) {
            case "survey" -> survey(p, d);
            case "pay" -> pay(p, d);
            case "drop" -> {
                Outcome o = Campus.cancel(p, d.getInt("order"));
                if (o.ok()) { LaunchData.get(p.server).plans.remove(d.getInt("order")); LaunchData.get(p.server).setDirty(); LaunchLand.forget(); }
                yield o.say();
            }
            case "rest" -> {
                Order o = order(p, d.getInt("order"));
                yield o == null ? "That order is not open." : d.getLong("shown") != Campus.stillNeeded(o) ? "The price is now " + money(Campus.stillNeeded(o)) + ". Nothing was paid. Look at it and press again."
                        : Campus.topUp(p, o.id, -1).say();
            }
            case "gear" -> gear(p, d);
            case "anvil" -> addAnvil(p, d);
            case "fix" -> fix(p, d);
            default -> "";
        };
    }

    static String money(long v) { return "$" + String.format("%,d", v); }
    static long balance(ServerPlayer p) { long b = Business.balance(p); return b >= 0 ? b : Hooks.balance.balance(p); }

    // ------------------------------------------------------------------ 1. land and survey
    private static String survey(ServerPlayer p, CompoundTag d) {
        LaunchPick pick = new LaunchPick(d);
        String no = pick.problem();
        if (!no.isEmpty()) return no;
        if (!net.indcomplex.core.Lanes.on("hq") || !net.indcomplex.hq.HqConfig.builders()) return net.indcomplex.hq.HqConfig.OFF;
        ServerLevel ow = p.server.overworld();
        Claim land;
        String bought = "";
        String want = d.getString("land");
        if (want.startsWith("own:")) {
            land = LaunchLand.byId(p, number(want));
            if (land == null) return "That is not your land.";
            String why = LaunchLand.why(ow, land);
            if (!why.isEmpty()) return refused(land, why);
            why = LaunchLand.things(ow, land, true);
            if (why.equals(LaunchLand.WAIT)) return "Still looking at the ground. Press again in a few seconds.";
            if (!why.isEmpty()) return why + " Pick other land.";
        } else if (want.equals("here") || want.equals("spot")) {
            int x = d.getInt("lx"), z = d.getInt("lz");
            Area spot = LaunchLand.spotAt(x, z);
            Claim owned = LaunchLand.ownerCovering(p, spot);
            if (owned != null) {
                String whyS = LaunchLand.whySpot(ow, spot);
                if (!whyS.isEmpty()) return whyS + " Click another clear spot on the map.";
                String on = LaunchLand.things(ow, spot, q -> LaunchLand.isClaimSign(ow, q), true);
                if (on.equals(LaunchLand.WAIT)) return "Still looking at the ground. Press again in a few seconds.";
                if (!on.isEmpty()) return on + " Pick another clear spot on your land.";
                Outcome o = Campus.surveyAt(p, owned.id, pick.preset(), pick.firm.id(), pick.front, pick.style, spot.x0(), spot.z0());
                if (!o.ok()) return o.say();
                Order order = CampusData.get(p.server).orders.get(CampusData.get(p.server).nextId - 1);
                order.slots.removeIf(s -> s.piece.startsWith("launch_") && !pick.piece(s.piece));
                order.total = order.slots.stream().mapToLong(s -> s.price).sum();
                CampusData.get(p.server).setDirty();
                LaunchData plans = LaunchData.get(p.server);
                plans.plans.put(order.id, new LaunchData.Plan(pick.ids(), 0, List.of()));
                plans.setDirty();
                return MEASURING;
            }
            LandQuote q = Land.quote(p, LandSize.M, x, z);
            if (!q.ok()) return q.refusals().get(0).say();
            if (d.getLong("shown") != q.price()) return "This land now costs " + money(q.price()) + ". Nothing was paid. Look at the price and press again.";
            Area a = q.area();
            String taken = Campus.spotTaken(ow, a.x0(), a.z0(), a.x1(), a.z1());
            if (taken != null) return taken;
            for (ConstructData.Site s : ConstructData.get(ow).sites.values())
                if (a.x0() <= s.x1b && a.x1() >= s.x0b && a.z0() <= s.z1b && a.z1() >= s.z0b) return "Something is already built on this ground.";
            String on = LaunchLand.things(ow, a, b -> false, true);
            if (on.equals(LaunchLand.WAIT)) return "Still looking at the ground. Press again in a few seconds.";
            if (!on.isEmpty()) return on + " Nothing was paid. Pick other land.";
            Outcome o = Land.buy(p, LandSize.M, x, z);
            if (!o.ok()) return o.say();
            var deeds = PropertyData.get(ow).deeds;
            land = deeds.get(deeds.size() - 1);
            bought = "The land is yours, " + money(q.price()) + " paid. ";
        } else return "Pick your land first.";
        Outcome o = Campus.survey(p, land.id, pick.preset(), pick.firm.id(), pick.front, pick.style);
        if (!o.ok()) return bought + o.say();
        Order order = CampusData.get(p.server).orders.get(CampusData.get(p.server).nextId - 1);
        order.slots.removeIf(s -> s.piece.startsWith("launch_") && !pick.piece(s.piece));
        order.total = order.slots.stream().mapToLong(s -> s.price).sum();
        CampusData.get(p.server).setDirty();
        LaunchData plans = LaunchData.get(p.server);
        plans.plans.put(order.id, new LaunchData.Plan(pick.ids(), 0, List.of()));
        plans.setDirty();
        return bought + MEASURING;
    }
    private static int number(String s) { try { return Integer.parseInt(s.substring(s.indexOf(':') + 1)); } catch (NumberFormatException e) { return Integer.MIN_VALUE; } }
    static String refused(Claim c, String why) {
        return LaunchLand.name(c) + " cannot take a launch site: " + switch (why) {
            case LaunchLand.OIL -> "it is an oil plot.";
            case LaunchLand.SMALL -> "it is smaller than " + LandSize.M.side + " x " + LandSize.M.side + " blocks.";
            case LaunchLand.BUILT -> "something is built on it.";
            default -> "somebody is at work on it.";
        };
    }

    // ------------------------------------------------------------------ 2. the one payment
    private static LaunchData.Plan plan(ServerPlayer p, Order o) {
        return LaunchData.get(p.server).plans.getOrDefault(o.id, new LaunchData.Plan(List.of(), 0, List.of()));
    }
    /** the ticked equipment of an order, at today's price and without what is bought already */
    static long gearCost(ServerPlayer p, Order o) {
        LaunchData.Plan plan = plan(p, o);
        return (plan.ids().isEmpty() ? 0 : Install.cost(p, o.id, true, plan.ids())) + (plan.yard() == 0 || plan.yardIds().isEmpty() ? 0 : Install.cost(p, plan.yard(), false, plan.yardIds()));
    }
    private static Order order(ServerPlayer p, int id) {
        Order o = CampusData.get(p.server).orders.get(id);
        return o != null && launch(o) && Campus.canManage(p, o) ? o : null;
    }
    public static boolean launch(Order o) { return o.preset.startsWith("launch_site") || o.slots.stream().anyMatch(s -> s.piece.startsWith("launch_")); }

    private static String overLimit(ServerPlayer p, long cost) {
        BizData.Biz b = Business.active(p);
        if (b == null) return "";
        int role = b.role(p.getUUID());
        long most = role == BizData.EMPLOYEE ? b.empLimit : role == BizData.PARTNER ? b.limit.getOrDefault(p.getUUID(), 0L) : 0;
        if (role != BizData.EMPLOYEE && most <= 0 || cost <= most) return "";
        return "This costs " + money(cost) + " and you may spend up to " + money(most) + " of " + b.name + " at a time. Nothing was paid. An owner can pay it.";
    }

    /** Buildings and equipment in one payment, all or nothing: money, spending limit and ground are looked at before the first dollar is taken. */
    private static String pay(ServerPlayer p, CompoundTag d) {
        Order o = order(p, d.getInt("order"));
        if (o == null || o.state != Order.State.REVIEW) return "This order is not waiting for a payment.";
        long gear = gearCost(p, o), cost = o.total + gear;
        if (d.getLong("shown") != cost) return "The price is now " + money(cost) + ". Nothing was paid. Look at it and press again.";
        if (balance(p) < cost) return short_(p, cost);
        String limit = overLimit(p, cost);
        if (!limit.isEmpty()) return limit;
        String way = LaunchLook.inTheWay(p.server.overworld(), o);
        if (!way.isEmpty()) return "Nothing was paid. " + way;
        Outcome out = Campus.confirm(p, o.id, d.getBoolean("tall"));
        if (!out.ok()) return "Nothing was paid. " + out.say();
        long rest = Campus.stillNeeded(o);
        if (rest > 0) {
            Outcome more = Campus.topUp(p, o.id, -1);
            if (!more.ok()) return "The builders have their deposit and start. The rest is still open: " + more.say();
        }
        String no = buyGear(p, o);
        if (!no.isEmpty()) return "The buildings are paid. The equipment is not: " + no;
        return "Paid " + money(cost) + ". " + (gear > 0 ? "The buildings go up now and the equipment is installed in them. " : "The buildings go up now. ") + "Nothing more to pay.";
    }
    private static String short_(ServerPlayer p, long cost) {
        return "Not enough money: this costs " + money(cost) + " and " + (Business.payerOf(p).isEmpty() ? "you have " : Business.payerName(p) + " has ") + money(balance(p)) + ". Nothing was paid.";
    }
    /** "" when everything ticked is bought or there was nothing to buy */
    private static String buyGear(ServerPlayer p, Order o) {
        LaunchData plans = LaunchData.get(p.server);
        LaunchData.Plan plan = plan(p, o);
        String no = "";
        if (!plan.ids().isEmpty() && Install.cost(p, o.id, true, plan.ids()) > 0) no = Turnkey.installer.buy(p, o.id, true, plan.ids());
        if (no.isEmpty() && plan.yard() != 0 && Install.cost(p, plan.yard(), false, plan.yardIds()) > 0) no = Turnkey.installer.buy(p, plan.yard(), false, plan.yardIds());
        if (no.isEmpty()) { plans.plans.remove(o.id); plans.setDirty(); }
        return no;
    }
    private static String gear(ServerPlayer p, CompoundTag d) {
        Order o = order(p, d.getInt("order"));
        if (o == null || o.state == Order.State.CANCELLED) return "That order is not open.";
        long cost = gearCost(p, o);
        if (cost <= 0) return "Nothing left to buy.";
        if (d.getLong("shown") != cost) return "The price is now " + money(cost) + ". Nothing was paid. Look at it and press again.";
        if (balance(p) < cost) return short_(p, cost);
        String limit = overLimit(p, cost);
        if (!limit.isEmpty()) return limit;
        String no = buyGear(p, o);
        return no.isEmpty() ? "Paid " + money(cost) + ". It is installed as the buildings stand." : no;
    }

    /** One missing kind of equipment from the "Ready to launch?" list. */
    private static String fix(ServerPlayer p, CompoundTag d) {
        for (Install.Group g : Install.groups(p, d.getInt("site"))) {
            if (!g.item().equals(d.getString("item")) || g.needed() == d.getBoolean("opt")) continue;
            if (g.free().isEmpty()) return g.why().isEmpty() ? "It is bought already." : g.why();
            if (d.getLong("shown") != g.price()) return "The price is now " + money(g.price()) + ". Nothing was paid. Look at it and press again.";
            String no = Turnkey.installer.buy(p, d.getInt("site"), false, g.free());
            return no.isEmpty() ? "Paid " + money(g.price()) + ". The crew installs it." : no;
        }
        return "That is not your building.";
    }

    private static List<ConstructData.Site> grounds(ServerPlayer p) {
        List<ConstructData.Site> out = new ArrayList<>();
        for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values()) {
            Claim c = s.done && s.what.equals("launch_ground") ? claimAt(p, s) : null;
            if (c != null && Campus.orderOn(p.server, c.kind, c.id) == null && ConstructData.get(p.server.overworld()).sites.values().stream()
                    .noneMatch(o -> o.what.equals("launch_anvil") && o.cx == s.cx && o.cz == s.cz)) out.add(s);
        }
        return out;
    }
    private static Claim claimAt(ServerPlayer p, ConstructData.Site s) {
        for (Claim c : PropertyData.get(p.server.overworld()).deeds) if (c.isMember(p.getUUID()) && c.contains(s.cx, s.cz)) return c;
        return null;
    }
    private static int anvilStyle(ConstructData.Site g) {
        if (Looks.has("launch_anvil", g.style)) return g.style;
        List<Integer> l = Looks.of("launch_anvil");
        return l.isEmpty() ? 0 : l.get(0);
    }
    private static void unpaint(ServerLevel lv, Order o) {
        ConstructData.Site g = o.over > 0 ? ConstructData.get(lv).sites.get(o.over) : null;
        if (g == null || !g.what.equals("launch_ground")) return;
        int w = o.x1 - o.x0 + 1, n = 0;
        for (int k = 0; k < g.pos.size(); k++) {
            BlockPos q = g.pos.get(k);
            Block b = g.state.get(k).getBlock();
            if (!BuiltInRegistries.BLOCK.getKey(b).getPath().endsWith("_concrete") || lv.getBlockState(q).getBlock() != b) continue;
            lv.setBlock(q, Blocks.GRAVEL.defaultBlockState(), 2);
            if (q.getX() >= o.x0 && q.getX() <= o.x1 && q.getZ() >= o.z0 && q.getZ() <= o.z1) o.hard.clear((q.getZ() - o.z0) * w + q.getX() - o.x0);
            n++;
        }
        if (n > 0) CampusData.get(lv.getServer()).setDirty();
    }
    private static String addAnvil(ServerPlayer p, CompoundTag d) {
        Catalogue.Firm f = LaunchPick.builder();
        ConstructData.Site g = null;
        for (ConstructData.Site s : grounds(p)) if (s.id == d.getInt("site")) g = s;
        if (f == null || g == null) return "That free ground is not there any more.";
        Claim c = claimAt(p, g);
        int style = anvilStyle(g);
        Outcome o = Campus.addon(p, c.id, g.id, "launch_anvil", f.id(), style);
        if (!o.ok()) return o.say();
        ConstructData.Site yard = powerYard(p, c);
        LaunchData plans = LaunchData.get(p.server);
        plans.plans.put(CampusData.get(p.server).nextId - 1, new LaunchData.Plan(needed("launch_anvil", style).stream().map(s -> "launch_anvil/" + s).toList(),
                yard == null ? 0 : yard.id, yard == null ? List.of() : yardIds()));
        plans.setDirty();
        return MEASURING;
    }

    // ------------------------------------------------------------------ what the pages show
    private static ListTag strings(List<String> l) { ListTag t = new ListTag(); for (String s : l) t.add(StringTag.valueOf(s)); return t; }

    static CompoundTag state(ServerPlayer p, String action, CompoundTag d) {
        CompoundTag t = new CompoundTag();
        boolean on = Turnkey.on();
        t.putBoolean("on", on);
        if (!on) return t;
        t.putString("payer", Business.payerOf(p).isEmpty() ? "Your money" : Business.payerName(p));
        t.putLong("balance", balance(p));
        ListTag mine = mine(p);
        t.put("mine", mine);
        String tab = d.getString("tab");
        if (action.equals("open")) tab = mine.isEmpty() ? "new" : "mine";
        if (action.equals("survey") || action.equals("anvil") || action.equals("pay")) {
            Order last = CampusData.get(p.server).orders.get(CampusData.get(p.server).nextId - 1);
            if (!action.equals("pay") && last != null && last.state == Order.State.SURVEY && order(p, last.id) != null && !d.getString("sel").equals("o" + last.id)) { tab = "mine"; d.putString("sel", "o" + last.id); }
        }
        t.putString("tab", tab);
        switch (tab) {
            case "mine" -> t.put("site", site(p, mine, d.getString("sel")));
            case "add" -> t.put("grounds", groundRows(p));
            default -> fresh(p, action, d, t);
        }
        return t;
    }

    /** the four steps of a new site */
    private static void fresh(ServerPlayer p, String action, CompoundTag d, CompoundTag t) {
        ServerLevel ow = p.server.overworld();
        LaunchPick pick = new LaunchPick(d);
        LaunchLand.Choice ch = LaunchLand.choice(p);
        String land = d.getString("land");
        if (d.getBoolean("first")) { Claim here = LaunchLand.standing(p, ch); if (here != null) land = "own:" + here.id; }
        ListTag rows = new ListTag();
        for (List<Claim> l : List.of(ch.ok(), ch.checking())) for (Claim c : l) {
            CompoundTag r = new CompoundTag();
            r.putString("key", "own:" + c.id); r.putString("name", LaunchLand.name(c)); r.putString("note", l == ch.ok() ? LaunchLand.where(p, c) : "Looking at the ground...");
            r.putBoolean("ok", l == ch.ok());
            rows.add(r);
        }
        t.put("lands", rows);
        t.putBoolean("wait", !ch.checking().isEmpty());
        StringBuilder hidden = new StringBuilder();
        for (Map.Entry<String, Integer> e : ch.hidden().entrySet()) hidden.append(hidden.isEmpty() ? "" : ", ").append(e.getValue()).append(' ').append(e.getValue() > 1 && e.getKey().equals(LaunchLand.OIL) ? "oil plots" : e.getKey());
        String under = LaunchLand.underHim(p, ch);
        if (!under.isEmpty()) hidden.append(". Here: ").append(under);
        t.putString("hidden", hidden.toString());
        ListTag boxes = new ListTag();
        for (Claim c : ch.all()) { boolean ok = ch.ok().contains(c); boxes.add(new net.minecraft.nbt.IntArrayTag(new int[]{c.x0, c.z0, c.x1, c.z1, ok ? 1 : 0, c.id})); }
        t.put("boxes", boxes);
        ListTag siteBoxes = new ListTag();
        for (ConstructData.Site s : ConstructData.get(ow).sites.values())
            siteBoxes.add(new net.minecraft.nbt.IntArrayTag(new int[]{s.x0b, s.z0b, s.x1b, s.z1b}));
        t.put("sites", siteBoxes);
        boolean chose = land.equals("here") || land.equals("spot");
        int x = chose ? d.getInt("lx") : p.getBlockX(), z = chose ? d.getInt("lz") : p.getBlockZ();
        Area spot = LaunchLand.spotAt(x, z);
        Claim owned = LaunchLand.ownerCovering(p, spot);
        CompoundTag h = new CompoundTag();
        h.putInt("x", x); h.putInt("z", z);
        Area at = null;
        if (owned != null) {
            String whyS = LaunchLand.whySpot(ow, spot);
            String on = whyS.isEmpty() ? LaunchLand.things(ow, spot, q -> LaunchLand.isClaimSign(ow, q), false) : "";
            boolean clear = whyS.isEmpty() && (on.isEmpty() || on.equals(LaunchLand.WAIT));
            h.putBoolean("owned", true);
            h.putLong("price", 0L);
            h.putIntArray("box", new int[]{spot.x0(), spot.z0(), spot.x1(), spot.z1()});
            if (!whyS.isEmpty()) h.putString("no", whyS);
            else if (!clear) h.putString("no", on);
            if (chose && !whyS.isEmpty()) t.putString("landNo", whyS);
            else if (chose && !clear) t.putString("landNo", on);
            if (chose && clear) {
                at = spot;
                t.putString("landName", "Your land at " + spot.cx() + ", " + spot.cz());
                t.putLong("landPrice", 0L);
            }
        } else {
            LandQuote q = Land.quote(p, LandSize.M, x, z);
            boolean own = q.refusals().stream().anyMatch(r -> r.code().equals("own"));
            String on = own || !q.ok() ? "" : LaunchLand.things(ow, q.area(), b -> false, false);
            boolean clear = on.isEmpty() || on.equals(LaunchLand.WAIT);
            h.putBoolean("owned", false);
            h.putLong("price", q.price());
            h.putIntArray("box", new int[]{q.area().x0(), q.area().z0(), q.area().x1(), q.area().z1()});
            if (own) h.putString("no", "Partly overlaps your plot — click further inside your plot (for $0) or further outside (to buy).");
            else if (!q.ok()) h.putString("no", q.refusals().get(0).say());
            else if (!clear) h.putString("no", on);
            if (chose && !q.ok()) t.putString("landNo", own ? h.getString("no") : q.refusals().get(0).say());
            else if (chose && !clear) t.putString("landNo", on);
            if (chose && q.ok() && clear) {
                at = q.area();
                t.putString("landName", "New land at " + at.cx() + ", " + at.cz());
                t.putLong("landPrice", q.price());
            }
        }
        t.put("here", h);
        if (land.startsWith("own:")) {
            Claim c = LaunchLand.byId(p, number(land));
            if (c != null && ch.ok().contains(c)) { at = LaunchLand.square(ow, c); t.putString("landName", LaunchLand.name(c)); }
            else { if (c != null && !ch.checking().contains(c)) t.putString("landNo", LaunchLand.name(c) + " can no longer take a launch site. Pick other land."); land = ""; }
        } else if (!chose) land = "";
        t.putString("land", land);
        String town = at == null ? null : Land.launchRefusal(ow, at);
        if (town != null) t.putString("near", town.replace("No launch pad here: ", "Careful: ") + " You can still build here.");
        ListTag looks = new ListTag();
        for (int style : Looks.of("launch_control")) {
            CompoundTag l = new CompoundTag();
            l.putString("name", Looks.name(style));
            l.putString("pic", "textures/gui/turnkey/site_" + Looks.picture("launch_control", style).replaceAll(".*__|\\.png$", "") + ".png");
            looks.add(l);
        }
        t.put("looks", looks);
        t.putInt("look", pick.look);
        t.putInt("front", pick.front);
        t.putString("bad", pick.problem());
        if (pick.firm == null) return;
        t.put("rows", pick.rows());
        t.putString("builder", pick.firm.name());
        t.putLong("ground", pick.groundworks());
        t.putLong("buildings", pick.buildings());
        t.putLong("equipment", pick.equipment());
        t.putInt("pieces", pick.ids().size());
        List<String> names = new ArrayList<>();
        for (String id : LaunchPick.PIECES) if (pick.piece(id) && !id.equals(LaunchPick.GROUND)) names.add(LaunchPick.title(id));
        t.put("names", strings(names));
    }

    private static ListTag groundRows(ServerPlayer p) {
        ListTag g = new ListTag();
        Catalogue.Firm f = LaunchPick.builder();
        for (ConstructData.Site s : grounds(p)) {
            if (f == null) break;
            Claim c = claimAt(p, s);
            int style = anvilStyle(s);
            ConstructData.Site yard = powerYard(p, c);
            CompoundTag r = new CompoundTag();
            r.putInt("site", s.id);
            r.putString("name", LaunchLand.name(c)); r.putString("note", LaunchLand.where(p, c));
            r.putLong("price", Catalogue.price(f, Catalogue.piece("launch_anvil"), 0));
            r.putLong("equipment", Turnkey.installer.quote("launch_anvil", style, needed("launch_anvil", style)) + (yard == null ? 0 : Install.cost(p, yard.id, false, yardIds())));
            r.putBoolean("yard", yard != null);
            g.add(r);
        }
        return g;
    }

    private static ListTag mine(ServerPlayer p) {
        ListTag out = new ListTag();
        java.util.Set<Integer> busy = new java.util.HashSet<>();
        for (Order o : CampusData.get(p.server).orders.values()) {
            if (!o.open() || !launch(o) || !Campus.canManage(p, o)) continue;
            CompoundTag r = new CompoundTag();
            Claim c = Campus.claim(p.server, o.claimKind, o.claimId);
            r.putString("key", "o" + o.id); r.putString("name", o.over > 0 ? "Anvil Pad" : "Launch Site");
            r.putString("note", o.state == Order.State.SURVEY ? "Measuring" : o.state == Order.State.REVIEW ? "Waits for you" : "Building");
            r.putString("at", c == null ? "" : (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2);
            out.add(r);
            if (o.over == 0) busy.add(o.claimId);
        }
        for (Claim c : LaunchReady.sites(p)) {
            if (busy.contains(c.id)) continue;
            CompoundTag r = new CompoundTag();
            r.putString("key", "c" + c.id); r.putString("name", "Launch site"); r.putString("note", "Ready to launch?");
            r.putString("at", (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2);
            out.add(r);
        }
        return out;
    }

    private static CompoundTag site(ServerPlayer p, ListTag mine, String sel) {
        CompoundTag t = new CompoundTag();
        boolean known = false;
        for (int i = 0; i < mine.size(); i++) known |= mine.getCompound(i).getString("key").equals(sel);
        if (!known) {
            if (mine.isEmpty()) return t;
            sel = mine.getCompound(0).getString("key");
            for (Claim c : LaunchReady.sites(p)) if (c.contains(p.getBlockX(), p.getBlockZ()) && !sel.startsWith("o")) sel = "c" + c.id;
        }
        t.putString("key", sel);
        if (sel.startsWith("c")) {
            Claim c = LaunchLand.byId(p, Integer.parseInt(sel.substring(1)));
            if (c != null) { t.put("ready", LaunchReady.rows(p, c)); t.putString("title", LaunchLand.name(c)); }
            return t;
        }
        Order o = order(p, Integer.parseInt(sel.substring(1)));
        if (o == null) return t;
        if (o.state == Order.State.ACTIVE && !o.waiting.isEmpty()) unpaint(p.server.overworld(), o);
        t.putInt("order", o.id);
        t.putString("state", o.state.name());
        t.putString("title", (o.over > 0 ? "Anvil Pad, " : "") + "land at " + (o.x0 + o.x1) / 2 + ", " + (o.z0 + o.z1) / 2);
        long gear = gearCost(p, o);
        t.putLong("total", o.total); t.putLong("equipment", gear);
        t.putLong("need", o.state == Order.State.ACTIVE ? Campus.stillNeeded(o) : 0);
        t.putString("note", o.note.isEmpty() ? "" : "Not in the price: " + o.note);
        t.putString("status", o.state == Order.State.SURVEY ? "The builders are measuring the ground. You pay nothing yet." : o.waiting.isEmpty() ? "At work: " + o.stage.label + "." : o.waiting);
        double done = 0, all = 0;
        int pieces = 0;
        for (Slot s : o.slots) {
            if (s.state == Slot.State.SKIPPED) continue;
            all += s.price;
            done += s.state == Slot.State.DONE ? s.price : s.size > 0 ? s.price * Math.min(1.0, s.cursor / (double) s.size) : 0;
            if (s.kind.equals("building") && !s.piece.equals("launch_ground")) pieces++;
        }
        t.putInt("pct", all <= 0 ? 0 : (int) (done * 100 / all));
        t.putInt("buildings", pieces);
        t.putInt("waiting", Install.waiting(p.server, o));
        if (o.state != Order.State.REVIEW) return t;
        List<String> gone = new ArrayList<>();
        o.removals.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                .forEach(e -> {
                    String k = e.getKey().startsWith("tall:") ? e.getKey().substring(5) : e.getKey();
                    ResourceLocation rl = ResourceLocation.tryParse(k);
                    String name = rl != null ? BuiltInRegistries.BLOCK.get(rl).getName().getString() : k;
                    gone.add(String.format("%,d", e.getValue()) + " " + name);
                });
        t.put("gone", strings(gone));
        t.putBoolean("tall", !o.tall.isEmpty());
        if (!o.seen) { o.seen = true; CampusData.get(p.server).setDirty(); }
        return t;
    }
}
