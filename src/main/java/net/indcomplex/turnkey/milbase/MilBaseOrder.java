/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.campus.SiteLand;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.Looks;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 043 milbases: server coordinator for the selectable-layout Military Base builder & site defense add-ons.
 * - Pick any of 5 military base layouts, customize spots/walls/pads/style/facing, survey for free, pay once.
 * - Order standalone military/security buildings onto ANY owned deeded site (factories, fabs, launch sites, ports, land).
 */
public final class MilBaseOrder {
    private MilBaseOrder() {}

    private static final Set<String> ADDON_SET = Set.of(MilBaseLayouts.ADDONS);

    public static boolean on() { return HqConfig.builders() && net.indcomplex.core.Lanes.on("hq") && SiteLand.on(); }

    public static boolean isMilOrder(Order o) {
        if (o == null) return false;
        if (MilBaseLayouts.isMilPreset(o.preset)) return true;
        return o.preset.isEmpty() && o.slots.stream().anyMatch(s -> s.kind.equals("building") && ADDON_SET.contains(s.piece));
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String say = "";
        if (!on()) say = HqConfig.OFF;
        else if (action.equals("open") || action.equals("refresh")) say = "";
        else if (p.level() != p.server.overworld()) say = "Builders only work in the overworld. Go there first.";
        else say = act(p, action, d);
        CompoundTag snap = state(p, action, d);
        snap.putString("say", say);
        MilBaseNet.send(p, snap);
    }

    public static String act(ServerPlayer p, String action, CompoundTag d) {
        return switch (action) {
            case "survey" -> surveyLayout(p, d);
            case "addon" -> surveyAddon(p, d);
            case "pay" -> payOrder(p, d);
            case "rest" -> payRest(p, d);
            case "drop" -> Campus.cancel(p, d.getInt("order")).say();
            default -> "";
        };
    }

    private static String money(long v) { return "$" + String.format("%,d", v); }
    private static long balance(ServerPlayer p) { long b = Business.balance(p); return b >= 0 ? b : Hooks.balance.balance(p); }

    private static String overLimit(ServerPlayer p, long cost) {
        BizData.Biz b = Business.active(p);
        if (b == null) return "";
        int role = b.role(p.getUUID());
        long most = role == BizData.EMPLOYEE ? b.empLimit : role == BizData.PARTNER ? b.limit.getOrDefault(p.getUUID(), 0L) : 0;
        if (role != BizData.EMPLOYEE && most <= 0 || cost <= most) return "";
        return "This costs " + money(cost) + " and you may spend up to " + money(most) + " of " + b.name + " at a time. Nothing was paid. An owner can pay it.";
    }

    private static String surveyLayout(ServerPlayer p, CompoundTag d) {
        MilBasePick pick = new MilBasePick(d);
        String bad = pick.problem();
        if (!bad.isEmpty()) return bad;
        int claimId = d.getInt("claim");
        Outcome o = Campus.surveyCustom(p, claimId, pick.layoutId, pick.firm.id(), pick.front, pick.look, pick.overrides, pick.walls, pick.pads);
        return o.say();
    }

    /** Order a single military / security building on ANY owned deeded site where the player stands. */
    private static String surveyAddon(ServerPlayer p, CompoundTag d) {
        String piece = d.getString("addon");
        if (!ADDON_SET.contains(piece)) return "Pick a military building add-on first.";
        Catalogue.Piece cp = Catalogue.piece(piece);
        if (cp == null) return "That building is not available on this server.";
        Catalogue.Firm firm = MilBasePick.pickFirm(d.getString("firm"), cp.fort());
        if (firm == null) return "No builder firm can construct that building.";
        Claim c = Campus.claim(p.server, Claim.Kind.DEED, d.getInt("claim"));
        if (c == null || !c.isMember(p.getUUID())) {
            // Fall back to the owned deed the player is standing on
            c = standingDeed(p);
        }
        if (c == null) return "Stand on any of your owned land (factory, launch site, port, or plot) to place this building.";
        int rot = d.getInt("rot") & 3;
        int look = d.getInt("look");
        Outcome o = Campus.surveySingle(p, Claim.Kind.DEED, c.id, piece, firm.id(), p.getBlockX(), p.getBlockZ(), rot, look);
        return o.say();
    }

    private static Claim standingDeed(ServerPlayer p) {
        for (Claim c : PropertyData.get(p.server.overworld()).deeds)
            if (c.isMember(p.getUUID()) && c.contains(p.getBlockX(), p.getBlockZ())) return c;
        return null;
    }

    private static Order myOrder(ServerPlayer p, int id) {
        Order o = CampusData.get(p.server).orders.get(id);
        return o != null && isMilOrder(o) && Campus.canManage(p, o) ? o : null;
    }

    private static String payOrder(ServerPlayer p, CompoundTag d) {
        Order o = myOrder(p, d.getInt("order"));
        if (o == null || o.state != Order.State.REVIEW) return "That order is not waiting for confirmation.";
        long cost = o.total;
        if (d.getLong("shown") != cost) return "The price is now " + money(cost) + ". Nothing was paid. Check the price and press again.";
        if (balance(p) < cost) return "Not enough money: this costs " + money(cost) + " and you have " + money(balance(p)) + ". Nothing was paid.";
        String lim = overLimit(p, cost);
        if (!lim.isEmpty()) return lim;
        if (!o.seen) { o.seen = true; CampusData.get(p.server).setDirty(); }
        Outcome conf = Campus.confirm(p, o.id, d.getBoolean("tall"));
        if (!conf.ok()) return "Nothing was paid. " + conf.say();
        long rest = Campus.stillNeeded(o);
        if (rest > 0) {
            Outcome top = Campus.topUp(p, o.id, -1);
            if (!top.ok()) return "Deposit paid and crews started. Remaining balance: " + top.say();
        }
        return "Paid " + money(cost) + ". Construction crews are building your military base now.";
    }

    private static String payRest(ServerPlayer p, CompoundTag d) {
        Order o = myOrder(p, d.getInt("order"));
        if (o == null || o.state != Order.State.ACTIVE) return "That order is not running.";
        long need = Campus.stillNeeded(o);
        if (d.getLong("shown") != need) return "Remaining balance is now " + money(need) + ". Nothing was paid. Press again.";
        return Campus.topUp(p, o.id, -1).say();
    }

    public static CompoundTag state(ServerPlayer p, String action, CompoundTag d) {
        CompoundTag t = new CompoundTag();
        boolean on = on();
        t.putBoolean("on", on);
        if (!on) return t;
        t.putString("payer", Business.payerOf(p).isEmpty() ? "Your money" : Business.payerName(p));
        t.putLong("balance", balance(p));

        ListTag orders = orderRows(p);
        t.put("orders", orders);

        String tab = d.getString("tab");
        if (action.equals("open")) tab = orders.isEmpty() ? "new" : "orders";
        if ((action.equals("survey") || action.equals("addon")) && !orders.isEmpty()) {
            Order last = CampusData.get(p.server).orders.get(CampusData.get(p.server).nextId - 1);
            if (last != null && last.state == Order.State.SURVEY && myOrder(p, last.id) != null) {
                tab = "orders";
                d.putInt("order", last.id);
            }
        }
        if (tab.isEmpty()) tab = "new";
        t.putString("tab", tab);

        // Owned deeds (both empty and built — add-ons work on any owned site!)
        ServerLevel ow = p.server.overworld();
        ListTag claims = new ListTag();
        Claim standing = standingDeed(p);
        for (Claim c : PropertyData.get(ow).deeds) {
            if (!c.isMember(p.getUUID())) continue;
            CompoundTag n = new CompoundTag();
            n.putInt("id", c.id);
            n.putString("name", Campus.landName(c));
            n.putInt("w", c.x1 - c.x0 + 1);
            n.putInt("d", c.z1 - c.z0 + 1);
            n.putIntArray("box", new int[]{c.x0, c.z0, c.x1, c.z1});
            n.putBoolean("here", standing != null && standing.id == c.id);
            ListTag near = new ListTag();
            for (int[] b : SiteLand.boxes(SiteLand.group(ow, c))) near.add(new IntArrayTag(b));
            n.put("land", near);
            claims.add(n);
        }
        t.put("claims", claims);
        if (standing != null) t.putInt("hereClaim", standing.id);

        // Layouts catalogue
        ListTag layouts = new ListTag();
        for (MilBaseLayouts.Info info : MilBaseLayouts.ALL) {
            Preset pre = Presets.get(info.id());
            if (pre == null) continue;
            CompoundTag l = new CompoundTag();
            l.putString("id", info.id());
            l.putString("name", info.shortName());
            l.putString("role", info.role());
            l.putString("size", info.sizeLabel());
            l.putInt("w", pre.w());
            l.putInt("d", pre.d());
            l.putInt("spots", pre.pieces().size());
            l.putInt("pads", pre.pads().size());
            l.putBoolean("hasWalls", !pre.walls().isEmpty());
            layouts.add(l);
        }
        t.put("layouts", layouts);

        // Selected layout & customization details
        MilBasePick pick = new MilBasePick(d);
        t.putString("layout", pick.layoutId);
        t.putInt("front", pick.front);
        t.putInt("look", pick.look);
        t.putBoolean("walls", pick.walls);
        t.putBoolean("pads", pick.pads);
        t.putString("bad", pick.problem());
        if (pick.preset != null) {
            t.putInt("pw", pick.preset.w());
            t.putInt("pd", pick.preset.d());
            t.put("spots", pick.spotRows());
            t.put("roads", rects(pick.preset.roads()));
            t.put("parking", rects(pick.preset.parking()));
            ListTag wRects = new ListTag();
            for (Preset.Wall w : pick.preset.walls())
                wRects.add(new IntArrayTag(new int[]{Math.min(w.x1(), w.x2()), Math.min(w.z1(), w.z2()), Math.max(w.x1(), w.x2()), Math.max(w.z1(), w.z2())}));
            t.put("wallRects", wRects);
            ListTag pRects = new ListTag();
            int h = net.indcomplex.ship.heli.SitePad.HALF;
            for (int[] pad : pick.preset.pads()) pRects.add(new IntArrayTag(new int[]{pad[0] - h + 2, pad[1] - h + 2, pad[0] + h - 2, pad[1] + h - 2}));
            t.put("padRects", pRects);
        }
        if (pick.firm != null) {
            t.putString("firm", pick.firm.id());
            t.putString("firmName", pick.firm.name());
            t.putLong("groundCost", pick.groundPrice());
            t.putLong("wallsCost", pick.wallsPrice());
            t.putLong("padsCost", pick.padsPrice());
            t.putLong("bldgCost", pick.buildingsPrice());
            t.putLong("estTotal", pick.estimatedTotal());
        }
        ListTag looksTag = new ListTag();
        for (int lk : pick.availableLooks()) {
            CompoundTag lt = new CompoundTag();
            lt.putInt("id", lk);
            lt.putString("name", Looks.name(lk));
            looksTag.add(lt);
        }
        t.put("looks", looksTag);

        // Standalone defense add-ons for ANY owned site
        Catalogue.Firm fortFirm = MilBasePick.pickFirm("", true);
        ListTag addons = new ListTag();
        for (String id : MilBaseLayouts.ADDONS) {
            Catalogue.Piece cp = Catalogue.piece(id);
            if (cp == null || fortFirm == null) continue;
            int tier = cp.fort() && cp.tiers() > 1 ? 1 : 0;
            int[] sz = cp.size(tier);
            CompoundTag a = new CompoundTag();
            a.putString("id", id);
            a.putString("name", cp.label());
            a.putInt("w", sz[0]);
            a.putInt("d", sz[1]);
            a.putLong("price", Catalogue.price(fortFirm, cp, tier));
            addons.add(a);
        }
        t.put("addons", addons);

        // Selected order detail
        if (tab.equals("orders")) {
            int oid = d.getInt("order");
            if (oid <= 0 && !orders.isEmpty()) oid = orders.getCompound(0).getInt("id");
            Order o = myOrder(p, oid);
            if (o != null) t.put("detail", orderDetail(p, o));
        }
        return t;
    }

    private static ListTag rects(List<int[]> list) {
        ListTag out = new ListTag();
        for (int[] r : list) out.add(new IntArrayTag(r));
        return out;
    }

    private static ListTag orderRows(ServerPlayer p) {
        ListTag out = new ListTag();
        List<Order> list = new ArrayList<>();
        for (Order o : CampusData.get(p.server).orders.values())
            if (o.open() && isMilOrder(o) && Campus.canManage(p, o)) list.add(o);
        list.sort((a, b) -> Integer.compare(b.id, a.id));
        for (Order o : list) {
            CompoundTag r = new CompoundTag();
            r.putInt("id", o.id);
            Preset pre = o.preset.isEmpty() ? null : Presets.get(o.preset);
            String title = pre != null ? MilBaseLayouts.info(pre.id()).shortName() : "Defense Add-On";
            r.putString("title", title);
            r.putString("state", o.state.name());
            r.putString("note", o.state == Order.State.SURVEY ? "Measuring" : o.state == Order.State.REVIEW ? "Ready to pay" : "Building");
            r.putString("at", (o.x0 + o.x1) / 2 + ", " + (o.z0 + o.z1) / 2);
            out.add(r);
        }
        return out;
    }

    private static CompoundTag orderDetail(ServerPlayer p, Order o) {
        CompoundTag t = new CompoundTag();
        t.putInt("id", o.id);
        t.putString("state", o.state.name());
        Preset pre = o.preset.isEmpty() ? null : Presets.get(o.preset);
        t.putString("title", (pre != null ? pre.label() : "Site Defense Add-On") + " at " + (o.x0 + o.x1) / 2 + ", " + (o.z0 + o.z1) / 2);
        t.putLong("total", o.total);
        t.putLong("need", o.state == Order.State.ACTIVE ? Campus.stillNeeded(o) : 0);
        t.putString("note", o.note);
        t.putString("status", o.state == Order.State.SURVEY ? "Surveying the ground for free..."
                : o.waiting.isEmpty() ? "At work: " + o.stage.label + "." : o.waiting);
        double done = 0, all = 0;
        int bldgs = 0;
        for (Slot s : o.slots) {
            if (s.state == Slot.State.SKIPPED) continue;
            all += s.price;
            done += s.state == Slot.State.DONE ? s.price : s.size > 0 ? s.price * Math.min(1.0, s.cursor / (double) s.size) : 0;
            if (s.kind.equals("building")) bldgs++;
        }
        t.putInt("pct", all <= 0 ? 0 : (int) (done * 100 / all));
        t.putInt("buildings", bldgs);
        if (o.state == Order.State.REVIEW) {
            ListTag gone = new ListTag();
            o.removals.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(24).forEach(e -> {
                String k = e.getKey().startsWith("tall:") ? e.getKey().substring(5) : e.getKey();
                gone.add(StringTag.valueOf(String.format("%,d", e.getValue()) + " " + BuiltInRegistries.BLOCK.get(ResourceLocation.parse(k)).getName().getString()));
            });
            t.put("gone", gone);
            t.putBoolean("tall", !o.tall.isEmpty());
            if (!o.seen) { o.seen = true; CampusData.get(p.server).setDirty(); }
        }
        return t;
    }
}
