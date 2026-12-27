/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

final class CampusView {
    private CampusView() {}
    static final String[] SINGLES = {"hq_small", "hq_medium", "hq_large", "warehouse", "gatehouse"};

    private static ListTag rects(List<int[]> list) {
        ListTag out = new ListTag();
        for (int[] r : list) out.add(new net.minecraft.nbt.IntArrayTag(r));
        return out;
    }

    static String landName(Claim c) {
        return (c.kind == Claim.Kind.EXT ? "Dock lot" : "Land") + " at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2;
    }

    static String slotName(Slot s) {
        Catalogue.Piece p = Catalogue.piece(s.piece);
        // 042 milsite: below
        if (SiteWalls.is(s)) {
            Catalogue.Wall w = Catalogue.wall(s.piece);
            return (s.kind.equals("foundation") ? "Foundation: " : "") + (w == null ? s.piece : w.label()) + ", " + SiteWalls.length(s) + " blocks" + (s.run[6] == 1 ? " and gate" : "");
        }
        if (p != null) return (s.kind.equals("foundation") ? "Foundation: " : "") + p.label();
        return switch (s.kind) { case "clear" -> "Clearing"; case "level" -> "Levelling"; case "road" -> "Road"; case "parking" -> "Parking"; case "pad" -> "Helipad";
            case "fill" -> "Filling lava and holes"; case "smooth" -> "Softening steep ground"; case "lamps" -> "Street lamp";
            case "power" -> "Power Yard"; case "fence" -> "Fence and gate"; default -> Campus.blockName(s.piece); };
    }

    static String status(Order o) {
        if (o.open() && !Campus.on()) return "Waiting: builders are switched off on this server. Cancel gives your unused money back.";
        return switch (o.state) {
            case SURVEY -> "Surveying the ground, " + Survey.percent(o) + "% done.";
            case REVIEW -> o.waiting;
            case ACTIVE -> o.waiting.isEmpty() ? "Working: " + o.stage.label + "." : o.waiting;
            case DONE -> finished(o);
            case CANCELLED -> "Cancelled.";
        };
    }

    static String finished(Order o) {
        int skipped = 0, built = 0;
        for (Slot s : o.slots) {
            if (s.kind.equals("foundation")) continue;
            if (s.state == Slot.State.SKIPPED) skipped++;
            else if (s.kind.equals("building") || s.kind.equals("block") || s.kind.equals("pad")) built++;
        }
        if (skipped == 0) return "Finished.";
        return (built == 0 ? "Closed: nothing was built, " : "Finished, but ") + skipped + (skipped == 1 ? " part was" : " parts were") + " skipped. The money for skipped parts went back.";
    }

    private static int percent(Order o) {
        if (o.state == Order.State.DONE) return 100;
        double done = 0, all = 0;
        for (Slot s : o.slots) {
            if (s.state == Slot.State.SKIPPED) continue;
            all += s.price;
            done += s.state == Slot.State.DONE ? s.price : s.size > 0 ? s.price * Math.min(1.0, s.cursor / (double) s.size) : 0;
        }
        return all <= 0 ? 0 : (int) (done * 100 / all);
    }

    private static String title(Order o) {
        Preset p = o.preset.isEmpty() ? null : Presets.get(o.preset);
        if (p != null) return p.label();
        if (o.flat()) return "Making the land flat (free)";
        if (o.works()) return "Site works";
        for (Slot s : o.slots) if (s.kind.equals("building")) return slotName(s);
        return "Build order";
    }

    static CompoundTag list(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("on", Campus.on());
        ListTag orders = new ListTag();
        List<Order> mine = Campus.ordersFor(p);
        mine.removeIf(o -> o.cleared);
        mine.sort(java.util.Comparator.<Order, Boolean>comparing(o -> !o.open()).thenComparingInt(o -> -o.id));     // open first, newest first
        for (Order o : mine) {
            CompoundTag c = new CompoundTag();
            c.putBoolean("over", !o.open() && Campus.canManage(p, o));
            c.putInt("id", o.id); c.putString("title", title(o)); c.putString("status", status(o)); c.putInt("pct", percent(o));
            orders.add(c);
        }
        t.put("orders", orders);
        ListTag claims = new ListTag();
        PropertyData data = PropertyData.get(p.server.overworld());
        for (List<Claim> list : List.of(data.deeds, data.exts))
            for (Claim c : list) {
                if (!c.isMember(p.getUUID()) || (c.kind == Claim.Kind.EXT && !"drydock".equals(c.lotKind)) || c.kind == Claim.Kind.LOT) continue;
                CompoundTag n = new CompoundTag();
                n.putInt("id", c.id); n.putString("kind", c.kind.name()); n.putString("name", landName(c));
                n.putInt("w", c.x1 - c.x0 + 1); n.putInt("d", c.z1 - c.z0 + 1);
                n.putIntArray("box", new int[]{c.x0, c.z0, c.x1, c.z1});
                // 042 milsite: the plots touching it, so the screen knows what fits across them
                if (SiteLand.on() && c.kind == Claim.Kind.DEED) {
                    ListTag near = new ListTag();
                    for (int[] b : SiteLand.boxes(SiteLand.group(p.server.overworld(), c))) near.add(new net.minecraft.nbt.IntArrayTag(b));
                    n.put("land", near);
                }
                claims.add(n);
            }
        t.put("claims", claims);
        ListTag firms = new ListTag();
        for (Catalogue.Firm f : Campus.firms()) {
            CompoundTag n = new CompoundTag();
            n.putString("id", f.id()); n.putString("name", f.name()); n.putDouble("mult", f.mult()); n.putBoolean("fort", f.fort());
            firms.add(n);
        }
        t.put("firms", firms);
        ListTag layouts = new ListTag();
        for (Preset pre : Presets.all()) {
            if (pre.id().startsWith("launch_site") && !net.indcomplex.turnkey.Turnkey.on()) continue;
            CompoundTag n = new CompoundTag();
            if (pre.military() && !SiteLand.on()) continue;   // 042 milsite
            int side = Math.max(pre.w(), pre.d());
            n.putInt("w", pre.w()); n.putInt("d", pre.d()); n.putBoolean("fort", pre.fort()); n.putInt("look", pre.look());
            n.putString("id", pre.id()); n.putString("name", pre.label()); n.putInt("side", side); n.putBoolean("water", pre.water()); n.putBoolean("fence", pre.fence());
            ListTag parts = new ListTag();
            long base = 0;
            ListTag own = new ListTag();
            for (Preset.Part part : pre.pieces()) {
                Catalogue.Piece piece = Catalogue.piece(part.piece());
                if (piece != null) own.add(net.minecraft.nbt.StringTag.valueOf(piece.id()));
                var bay = Campus.isBlock(part.piece()) ? Campus.blockPrice(part.piece()) : null;
                CompoundTag r = new CompoundTag();
                int w = bay != null ? 3 : 0, d = w;
                if (piece != null) {
                    int tier = Math.min(part.tier(), piece.tiers() - 1);
                    int[] size = piece.sizes()[Math.min(tier, piece.sizes().length - 1)];
                    boolean turned = (part.rot() & 1) == 1;
                    w = turned ? size[1] : size[0]; d = turned ? size[0] : size[1];
                    base += piece.base()[tier];
                }
                if (w == 0) {
                    r.putString("name", (Campus.isBlock(part.piece()) ? Campus.blockName(part.piece()) : part.piece().replace('_', ' ')) + " (not on this server)");
                } else {
                    r.putString("name", (piece != null ? piece.label() : Campus.blockName(part.piece())) + (part.decoration() ? " (decoration)" : ""));
                    r.putIntArray("r", new int[]{part.x() - w / 2, part.z() - d / 2, part.x() + w / 2, part.z() + d / 2});
                }
                parts.add(r);
            }
            // 042 milsite: below
            ListTag walls = new ListTag(), pads = new ListTag();
            for (Preset.Wall r : pre.walls()) {
                Catalogue.Wall wall = Catalogue.wall(r.wall());
                if (wall == null) continue;
                int len = Math.abs(r.x2() - r.x1()) + Math.abs(r.z2() - r.z1()) + 1;
                base += wall.perCell()[r.tier()] * len + (r.gate() == null ? 0 : Catalogue.gateBase(r.tier()));
                walls.add(new net.minecraft.nbt.IntArrayTag(new int[]{Math.min(r.x1(), r.x2()), Math.min(r.z1(), r.z2()), Math.max(r.x1(), r.x2()), Math.max(r.z1(), r.z2())}));
            }
            int h = net.indcomplex.ship.heli.SitePad.HALF;
            if (net.indcomplex.ship.heli.SitePad.on()) for (int[] a : pre.pads()) pads.add(new net.minecraft.nbt.IntArrayTag(new int[]{a[0] - h + 2, a[1] - h + 2, a[0] + h - 2, a[1] + h - 2}));
            n.put("walls", walls); n.put("pads", pads); n.putLong("flat", pads.size() * net.indcomplex.ship.heli.Heli.PAD);
            n.put("parts", parts);
            n.put("pieces", own);
            n.put("roads", rects(pre.roads())); n.put("parking", rects(pre.parking())); n.put("power", rects(pre.power()));
            n.putLong("base", base + Math.round((double) pre.w() * pre.d() * CrewRates.GROUND_PER_BLOCK));
            layouts.add(n);
        }
        t.put("layouts", layouts);
        ListTag singles = new ListTag();
        for (String id : SINGLES) {
            Catalogue.Piece piece = Catalogue.piece(id);
            if (piece == null) continue;
            CompoundTag n = new CompoundTag();
            n.putString("id", id); n.putString("name", piece.label()); n.putInt("w", piece.sizes()[0][0]); n.putInt("d", piece.sizes()[0][1]); n.putLong("base", piece.base()[0]);
            singles.add(n);
        }
        t.put("singles", singles);
        return t;
    }

    static CompoundTag order(Order o) {
        CompoundTag t = new CompoundTag();
        t.putInt("id", o.id); t.putString("title", title(o)); t.putString("state", o.state.name()); t.putString("status", status(o)); t.putInt("pct", percent(o));
        t.putString("note", o.note);
        t.putLong("total", o.total); t.putLong("account", o.siteAccount); t.putLong("spent", o.spent); t.putLong("back", o.refunded);
        t.putLong("deposit", Campus.deposit(o)); t.putLong("need", Campus.stillNeeded(o)); t.putLong("next", Campus.nextNeeded(o)); t.putLong("refund", Campus.refundable(o));
        t.putBoolean("tick", o.state == Order.State.ACTIVE && !o.removeTall && o.slots.stream().anyMatch(s -> s.waiting.startsWith(Stepper.NEEDS_TICK)));
        t.putIntArray("box", new int[]{o.x0, o.z0, o.x1, o.z1});
        ListTag slots = new ListTag();
        for (int i = 0; i < o.slots.size(); i++) {
            Slot s = o.slots.get(i);
            CompoundTag n = new CompoundTag();
            n.putInt("i", i); n.putString("kind", s.kind.equals("building") && SiteWalls.is(s) ? "wall" : s.kind); n.putString("name", slotName(s)); n.putString("state", s.state.name());
            n.putString("waiting", s.waiting); n.putLong("price", s.price);
            n.putInt("pct", s.state == Slot.State.DONE ? 100 : s.size > 0 ? (int) (s.cursor * 100L / s.size) : 0);
            n.putIntArray("r", new int[]{s.x0 - o.x0, s.z0 - o.z0, s.x1 - o.x0, s.z1 - o.z0});
            slots.add(n);
        }
        t.put("slots", slots);
        if (o.state == Order.State.ACTIVE) for (int i = 0; i < o.slots.size(); i++) {
            Slot s = o.slots.get(i);
            if (s.state != Slot.State.WAITING || !s.kind.equals("building") && !s.kind.equals("foundation") && !s.kind.equals("block") && !s.kind.equals("pad")) continue;
            if (t.contains("stuck") && !s.waiting.equals(o.waiting)) continue;
            t.putInt("stuck", i); t.putString("stuckName", slotName(s));
            if (s.waiting.equals(o.waiting)) break;
        }
        for (int i = 0; net.indcomplex.turnkey.Turnkey.on() && i < o.slots.size(); i++) {
            Slot s = o.slots.get(i);
            if (!s.kind.equals("building") || net.indcomplex.turnkey.Spots.of(s.piece, s.style).isEmpty()) continue;
            String key = s.state == Slot.State.DONE ? "s" + s.siteId : o.open() && s.state != Slot.State.SKIPPED ? "o" + o.id + ":" + i : "";
            if (key.isEmpty()) continue;
            t.putString("equip", key);
            break;
        }
        ListTag gone = new ListTag();
        o.removals.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(60).forEach(e -> {
            CompoundTag n = new CompoundTag();
            boolean tall = e.getKey().startsWith("tall:");
            n.putString("block", tall ? e.getKey().substring(5) : e.getKey().toLowerCase(Locale.ROOT)); n.putInt("n", e.getValue()); n.putBoolean("tall", tall);
            gone.add(n);
        });
        t.put("gone", gone);
        return t;
    }
}
