/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.install;

import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MachineType;
import net.indcomplex.power.Gen;
import net.indcomplex.power.Power;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.space.Big;
import net.indcomplex.turnkey.Placed;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

public final class Install {
    private Install() {}

    /** A building a package can be bought for: a construction site, or a building of a campus order that is not up yet. */
    public record Target(String key, int site, int order, int slot, String piece, int tier, int style, boolean built, String label, int x, int z) {}

    // ------------------------------------------------------------------ prices
    public static long price(Spot t) { return Lanes.hidden(t.item()) ? 0 : net.indcomplex.airdef.AirSpots.roomPrice(t.item(), Spots.price(t)); }
    public static long total(Spot t) { long p = price(t); return p + Spots.fee(p); }

    static boolean matches(Spot t, String piece, List<String> ids) { return ids.contains(t.id()) || ids.contains(piece + "/" + t.id()); }

    /** The package variants of a building: its sets, or "" alone. */
    public static List<String> sets(List<Spot> spots) {
        List<String> out = new ArrayList<>();
        for (Spot t : spots) if (t.needed() && !t.set().isEmpty() && price(t) > 0 && !out.contains(t.set())) out.add(t.set());
        if (out.contains(OPS)) out.add(OPS_SMALL);   // 042 airdef: the whole room, or only what works at once
        if (out.isEmpty()) out.add("");
        return out;
    }
    /** 042 airdef: OPS_SMALL is on no spot, so its package is the items without a set */
    static final String OPS = "ops", OPS_SMALL = "ops_small";
    public static List<Spot> pack(List<Spot> spots, String set, boolean gens) {
        List<Spot> out = new ArrayList<>();
        for (Spot t : spots) if (t.needed() && (t.set().isEmpty() || t.set().equals(set)) && (gens || !t.generator()) && price(t) > 0) out.add(t);
        return out;
    }
    public static String setName(String set) {
        return switch (set) {
            case "machining" -> "Machine shop";
            case "foundry" -> "Foundry and plate mill";
            case "auto" -> "Car line";
            case "arms" -> "Arms works";
            case "armor" -> "Armor production line";
            case "weapons" -> "Weapons and optics line";
            case "engines" -> "Engine works";
            case "airframe" -> "Airframe line";
            case "rocket" -> "Rocket propulsion line";
            case "pharma" -> "Pharma line";
            case "marine" -> "Marine fitting shop";
            case "power" -> "Power generation";
            case "logistics" -> "Logistics and dispatch";
            case "security" -> "Security and armory";
            case OPS -> "Operations room";
            case OPS_SMALL -> "Small operations room";
            case "" -> "Equipment";
            default -> set;
        };
    }
    public static String itemName(String item) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(item)).getName().getString();
    }

    // ------------------------------------------------------------------ targets and rights
    static Target target(MinecraftServer s, ConstructData.Site c) {
        Catalogue.Piece p = Catalogue.piece(c.what);
        return p == null || c.wall ? null : new Target("s" + c.id, c.id, 0, 0, c.what, c.tier, c.style, c.done, p.label(), c.cx, c.cz);
    }
    static Target target(Order o, int i) {
        Slot b = o.slots.get(i);
        Catalogue.Piece p = Catalogue.piece(b.piece);
        if (p == null || !b.kind.equals("building") || b.state == Slot.State.SKIPPED || b.state == Slot.State.DONE || !o.open()) return null;
        return new Target("o" + o.id + ":" + i, 0, o.id, i, b.piece, b.tier, b.style, false, p.label() + " (order " + o.id + ")", b.cx, b.cz);
    }

    static Claim claimAt(MinecraftServer s, int x, int z) { return PropertyData.get(s.overworld()).claimAt(x, z); }

    /** Owner of the land under the building or one of its company or partners; off claimed land, who ordered it. */
    static boolean may(ServerPlayer p, ConstructData.Site c) {
        Claim cl = claimAt(p.server, c.cx, c.cz);
        return cl != null ? cl.isMember(p.getUUID()) : c.owner.equals(p.getUUID());
    }

    public static List<Target> targets(ServerPlayer p) {
        List<Target> out = new ArrayList<>();
        for (ConstructData.Site c : ConstructData.get(p.server.overworld()).sites.values()) {
            Target t = c.wall || Spots.of(c.what, c.style).isEmpty() || !may(p, c) ? null : target(p.server, c);
            if (t != null) out.add(t);
        }
        for (Order o : CampusData.get(p.server).orders.values()) {
            if (!o.open() || !Campus.canManage(p, o)) continue;
            for (int i = 0; i < o.slots.size(); i++) {
                Target t = target(o, i);
                if (t != null && !Spots.of(t.piece, t.style).isEmpty()) out.add(t);
            }
        }
        return out;
    }

    static InstallData.Line line(InstallData d, Target t, String spot) {
        for (InstallData.Line l : d.lines.values())
            if (l.spot.equals(spot) && (t.site > 0 ? l.site == t.site : l.order == t.order && l.slot == t.slot)) return l;
        return null;
    }

    static Placed at(MinecraftServer s, ConstructData.Site c, Spot t) {
        Catalogue.Piece p = Catalogue.piece(c.what);
        return p == null || t.auto() ? null : Spots.place(p, c.id, c.tier, c.style, c.rot, c.cx, c.cz, c.floorY, t);
    }
    static boolean loaded(ServerLevel lv, BlockPos a, BlockPos b) {
        for (int x = a.getX() >> 4; x <= b.getX() >> 4; x++)
            for (int z = a.getZ() >> 4; z <= b.getZ() >> 4; z++) if (!lv.hasChunk(x, z)) return false;
        return true;
    }
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> LOOK =
            net.minecraft.server.level.TicketType.create("indcomplex_install_look", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 600);
    static void reach(MinecraftServer s, Target t) {
        if (!t.built) return;
        ServerLevel lv = s.overworld();
        ConstructData.Site c = ConstructData.get(lv).sites.get(t.site);
        if (c == null) return;
        java.util.Set<Long> need = new java.util.LinkedHashSet<>();
        for (Spot spot : Rooms.spots(lv, t.piece, t.tier, t.style)) {
            Placed at = at(s, c, spot);
            if (at == null) continue;
            for (int x = at.min().getX() >> 4; x <= at.max().getX() >> 4; x++)
                for (int z = at.min().getZ() >> 4; z <= at.max().getZ() >> 4; z++) need.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        }
        for (long k : need) {
            var cp = new net.minecraft.world.level.ChunkPos(k);
            lv.getChunkSource().addRegionTicket(LOOK, cp, 0, cp);
            lv.getChunk(cp.x, cp.z);
        }
    }
    static boolean filled(MinecraftServer s, Target t, Spot spot) {
        if (!t.built) return false;
        ConstructData.Site c = ConstructData.get(s.overworld()).sites.get(t.site);
        Placed at = c == null ? null : at(s, c, spot);
        return at != null && loaded(s.overworld(), at.min(), at.max()) && Spots.filled(s.overworld(), at);
    }

    /** 040 leadfix: "" = the installer finds the spot free, else what stands in it. A building that is not loaded or not up yet counts as free. */
    static String blocked(MinecraftServer s, Target t, Spot spot) {
        if (!t.built) return "";
        ServerLevel lv = s.overworld();
        ConstructData.Site c = ConstructData.get(lv).sites.get(t.site);
        Placed at = c == null ? null : at(s, c, spot);
        if (at == null || !loaded(lv, at.min(), at.max())) return "";
        MachineType type = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(spot.item())) instanceof MultiblockControllerBlock ? Rooms.type(spot.item()) : null;
        for (BlockPos q : cells(at, type)) {
            BlockState now = lv.getBlockState(q);
            if (ownLamp(lv, t.site, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(spot.item())), q, now)) continue;
            if (!now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty())) return now.getBlock().getName().getString() + " at " + q.getX() + ", " + q.getY() + ", " + q.getZ();
        }
        return "";
    }

    /** Every cell the item will fill. 042 airdef: also of things that are bigger than one block without being machines. */
    static List<BlockPos> cells(Placed at, MachineType type) {
        if (type != null) return Multiblock.cells(origin(at.min(), at.facing(), type), at.facing(), type);
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(at.spot().item())) instanceof net.indcomplex.airdef.AirTypes.ManyCells m ? m.cells(at.min(), at.facing()) : List.of(at.min());
    }
    /** 042 airdef: the wall display and lamps hang on the wall behind them, everything else stands on the floor. */
    static boolean hangs(Block block) { return block instanceof net.indcomplex.power.LightBlock || net.indcomplex.airdef.AirSpots.hangs(block); }

    /** 042 airdef: older control centers have a ceiling lamp where the wall display goes. Only what the building crew hung there itself, by its record; never a block of a player. */
    private static boolean ownLamp(ServerLevel lv, int site, Block item, BlockPos q, BlockState now) {
        if (!net.indcomplex.airdef.AirSpots.hangs(item) || !lamp(now)) return false;
        ConstructData.Site c = site <= 0 ? null : ConstructData.get(lv).sites.get(site);
        int i = c == null || !c.what.equals(net.indcomplex.airdef.AirDef.CENTER) ? -1 : c.pos.indexOf(q);
        return i >= 0 && c.state.get(i).is(now.getBlock());
    }
    private static boolean lamp(BlockState s) { return s.is(net.minecraft.world.level.block.Blocks.CHAIN) || s.getBlock() instanceof net.minecraft.world.level.block.LanternBlock || s.getBlock() instanceof net.indcomplex.power.LightBlock; }
    /** Takes these down with the rest of their chain, and off the building's record so no repair hangs them up again. */
    private static void unhang(ServerLevel lv, int site, Block item, List<BlockPos> lamps) {
        ConstructData cd = ConstructData.get(lv);
        ConstructData.Site c = cd.sites.get(site);
        for (BlockPos from : lamps) for (BlockPos q = from; ownLamp(lv, site, item, q, lv.getBlockState(q)); q = q.above()) {
            lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            int i = c.pos.indexOf(q);
            c.pos.remove(i); c.state.remove(i); c.next = c.pos.size();
            cd.setDirty();
        }
    }

    // ------------------------------------------------------------------ buying
    private record Pick(Target target, Spot spot) {}

    /** What buy() would charge for of these spots right now: not filled, not ordered, nothing in the way. After reach(). */
    private static List<Spot> free(MinecraftServer s, InstallData d, Target t, List<String> ids) {
        List<Spot> out = new ArrayList<>();
        for (Spot spot : Rooms.spots(s.overworld(), t.piece, t.tier, t.style))
            if (matches(spot, t.piece, ids) && !spot.auto() && price(spot) > 0 && line(d, t, spot.id()) == null && !filled(s, t, spot) && blocked(s, t, spot).isEmpty()) out.add(spot);
        return out;
    }
    /** 043: exactly what buying these spots costs now (id = a standing building, or a campus order), so one page can show one sum. */
    public static long cost(ServerPlayer p, int id, boolean campusOrder, List<String> ids) {
        long sum = 0;
        for (Target t : where(p, id, campusOrder)) { reach(p.server, t); for (Spot spot : free(p.server, InstallData.get(p.server), t, ids)) sum += total(spot); }
        return sum;
    }
    /** 043: the same items of one standing building together. free = the spots that can still be bought, price = for all of those. */
    public record Group(String item, boolean needed, int total, int filled, int ordered, List<String> free, String why, long price) {}
    public static List<Group> groups(ServerPlayer p, int site) {
        List<Group> out = new ArrayList<>();
        ConstructData.Site c = ConstructData.get(p.server.overworld()).sites.get(site);
        Target t = c == null || !may(p, c) ? null : target(p.server, c);
        if (t == null) return out;
        reach(p.server, t);
        InstallData d = InstallData.get(p.server);
        java.util.Map<String, List<Spot>> kinds = new java.util.LinkedHashMap<>();
        for (Spot spot : Rooms.spots(p.server.overworld(), t.piece, t.tier, t.style)) if (price(spot) > 0) kinds.computeIfAbsent(spot.item() + (spot.needed() ? "" : "+"), k -> new ArrayList<>()).add(spot);
        for (List<Spot> l : kinds.values()) {
            int filled = 0, ordered = 0;
            long sum = 0;
            String why = "";
            List<String> free = new ArrayList<>();
            for (Spot spot : l) {
                InstallData.Line line = line(d, t, spot.id());
                if (line != null) { ordered++; if (!line.why.isEmpty()) why = line.why; continue; }
                if (filled(p.server, t, spot)) { filled++; continue; }
                String in = blocked(p.server, t, spot);
                if (spot.auto()) why = "No free place in this building.";
                else if (!in.isEmpty()) why = in + " stands in its place.";
                else { free.add(t.piece + "/" + spot.id()); sum += total(spot); }
            }
            out.add(new Group(l.get(0).item(), l.get(0).needed(), l.size(), filled, ordered, free, why, sum));
        }
        return out;
    }
    /** items paid for and not in place yet, for the buildings of an order (and the finished ones that came from it) */
    public static int waiting(MinecraftServer s, Order o) {
        int n = 0;
        for (InstallData.Line l : InstallData.get(s).lines.values())
            if (l.order == o.id || l.site > 0 && o.slots.stream().anyMatch(b -> b.siteId == l.site)) n++;
        return n;
    }

    /** "" = bought and paid, else the sentence to show. */
    public static String buy(ServerPlayer p, List<Target> where, List<String> ids) {
        if (!Turnkey.on()) return Turnkey.OFF;
        MinecraftServer s = p.server;
        sweep(s);   // a building that has just finished: its order lines move to the site first, so no spot is sold twice
        InstallData d = InstallData.get(s);
        List<Pick> picks = new ArrayList<>();
        long total = 0;
        for (Target t : where) {
            if (t.order > 0) {
                Order o = CampusData.get(s).orders.get(t.order);
                if (o == null || !Campus.canManage(p, o)) return "That order is not yours.";
                // until it is confirmed nothing was taken and the order only names the player: the current payer pays, each line keeps its own account
                if (o.state != Order.State.SURVEY && o.state != Order.State.REVIEW && !o.account.payingWith(p)) return "Equipment is paid from the same account as the building: " + (o.account.bizId().isEmpty()
                        ? "your own money" : Business.nameOf(o.account.bizId())) + ". Switch to paying that way, then press again.";
            } else {
                ConstructData.Site c = ConstructData.get(s.overworld()).sites.get(t.site);
                if (c == null || !may(p, c)) return "That building is not yours.";
            }
            reach(s, t);
            for (Spot spot : free(s, d, t, ids)) {
                picks.add(new Pick(t, spot));
                total += total(spot);
            }
        }
        if (picks.isEmpty()) return "Nothing to buy there: those spots are filled, already ordered or not free.";
        Account a = Account.charge(p, total, "Equipment with installation: " + picks.size() + " items");
        if (a == null) return (Business.payerOf(p).isEmpty() ? "You need $" : Business.nameOf(Business.payerOf(p)) + " needs $") + String.format("%,d", total) + " for the equipment."
                + (Business.payerOf(p).isEmpty() ? "" : " Put money in with the Company bank app.");
        List<InstallData.Line> bought = new ArrayList<>();
        for (Pick k : picks) {
            InstallData.Line l = new InstallData.Line();
            l.id = d.nextId++;
            l.site = k.target.site; l.order = k.target.order; l.slot = k.target.slot;
            l.room = picks.size() > 3 && k.target.piece.equals(net.indcomplex.airdef.AirDef.CENTER);
            l.piece = k.target.piece; l.spot = k.spot.id(); l.item = k.spot.item(); l.paid = total(k.spot); l.account = a;
            d.lines.put(l.id, l);
            if (!l.room) bought.add(l);
        }
        d.batch(bought);
        d.setDirty();
        return "";
    }

    static final class Seam implements Turnkey.Installer {
        @Override public long quote(String piece, int style, List<String> spotIds) {
            long sum = 0;
            for (Spot t : Spots.of(piece, style)) if (matches(t, piece, spotIds)) sum += total(t);
            return sum;
        }
        @Override public String buy(ServerPlayer p, int id, boolean campusOrder, List<String> spotIds) {
            if (campusOrder && !CampusData.get(p.server).orders.containsKey(id)) return "That order is not open.";
            return Install.buy(p, where(p, id, campusOrder), spotIds);
        }
    }
    /** the buildings behind an order or a building number */
    private static List<Target> where(ServerPlayer p, int id, boolean campusOrder) {
        List<Target> where = new ArrayList<>();
        if (campusOrder) {
            Order o = CampusData.get(p.server).orders.get(id);
            if (o == null) return where;
            for (int i = 0; i < o.slots.size(); i++) {
                Slot b = o.slots.get(i);
                Target t = target(o, i);
                if (t == null && b.kind.equals("building") && b.state == Slot.State.DONE) {
                    ConstructData.Site c = ConstructData.get(p.server.overworld()).sites.get(b.siteId);
                    if (c != null) t = target(p.server, c);
                }
                if (t != null) where.add(t);
            }
        } else {
            ConstructData.Site c = ConstructData.get(p.server.overworld()).sites.get(id);
            Target t = c == null ? null : target(p.server, c);
            if (t != null) where.add(t);
        }
        return where;
    }

    /** A whole package: the needed items of one variant, with or without generators. */
    public static String buyPackage(ServerPlayer p, Target t, String set, boolean gens) {
        return buy(p, List.of(t), packageIds(p, t, set, gens));
    }
    private static List<String> packageIds(ServerPlayer p, Target t, String set, boolean gens) {
        List<String> ids = new ArrayList<>();
        for (Spot s : pack(Rooms.spots(p.server.overworld(), t.piece, t.tier, t.style), set, gens)) ids.add(t.piece + "/" + s.id());
        return ids;
    }
    /** 043: what buyPackage would charge now */
    static long packageCost(ServerPlayer p, Target t, String set, boolean gens) {
        long sum = 0;
        reach(p.server, t);
        for (Spot s : free(p.server, InstallData.get(p.server), t, packageIds(p, t, set, gens))) sum += total(s);
        return sum;
    }

    // ------------------------------------------------------------------ money back
    static void giveBack(MinecraftServer s, InstallData d, InstallData.Line l, String why) { giveBack(s, d, List.of(l), why); }
    private static void giveBack(MinecraftServer s, InstallData d, List<InstallData.Line> lines, String why) {
        long sum = 0;
        int n = 0;
        for (InstallData.Line l : lines) {
            if (d.lines.remove(l.id) == null) continue;
            l.account.refund(s, l.paid, "Equipment money back: " + itemName(l.item));
            sum += l.paid;
            n++;
            int[] b = d.batches.get(l.batch);
            if (b != null) b[0]--;
        }
        if (n == 0) return;
        d.setDirty();
        tell(s, lines.get(0), "$" + String.format("%,d", sum) + " back for " + (n == 1 ? "the " + itemName(lines.get(0).item) : n + " pieces of equipment") + ": " + why + ".", ChatFormatting.YELLOW);
        for (InstallData.Line l : lines) progress(s, d, l);
    }
    public static String refund(ServerPlayer p, int lineId) {
        InstallData d = InstallData.get(p.server);
        InstallData.Line l = d.lines.get(lineId);
        if (l == null) return "That item is installed or paid back already.";
        ConstructData.Site c = l.site > 0 ? ConstructData.get(p.server.overworld()).sites.get(l.site) : null;
        boolean payer = p.getUUID().equals(l.account.player()) || (!l.account.bizId().isEmpty() && Business.isMember(l.account.bizId(), p.getUUID()));
        if (!payer && (c == null || !may(p, c))) return "That is not your order.";
        giveBack(p.server, d, l, "cancelled");
        return "";
    }
    /** for the self-check: what went into the chat */
    static List<String> heard;
    private static void tell(MinecraftServer s, InstallData.Line l, String text, ChatFormatting color) {
        if (heard != null) heard.add(text);
        Bank.tell(s, l.account.player(), (text.startsWith("installed: ") ? "Equipment " : "Equipment: ") + text, color == ChatFormatting.GREEN);
    }

    /** for self-checks of other packages */
    public static void sweepNow(MinecraftServer s) { sweep(s); }
    /** Follows campus orders to their finished sites and pays back what lost its building or its land. */
    static void sweep(MinecraftServer s) {
        InstallData d = InstallData.get(s);
        if (d.lines.isEmpty()) return;
        ConstructData cd = ConstructData.get(s.overworld());
        java.util.Map<List<Object>, List<InstallData.Line>> back = new java.util.LinkedHashMap<>();
        java.util.function.BiConsumer<InstallData.Line, String> lost = (l, why) -> back.computeIfAbsent(List.of(l.account.player(), l.account.bizId(), l.batch, why), k -> new ArrayList<>()).add(l);
        for (InstallData.Line l : new ArrayList<>(d.lines.values())) {
            if (l.order > 0) {
                Order o = CampusData.get(s).orders.get(l.order);
                Slot b = o == null || l.slot >= o.slots.size() ? null : o.slots.get(l.slot);
                if (b != null && b.state == Slot.State.DONE && b.siteId > 0) { l.site = b.siteId; l.order = 0; d.setDirty(); }
                else if (b == null || b.state == Slot.State.SKIPPED || o.state == Order.State.CANCELLED) { lost.accept(l, "its building was not built"); continue; }
                else continue;
            }
            ConstructData.Site c = cd.sites.get(l.site);
            if (c == null) { lost.accept(l, "its building is gone"); continue; }
            Claim cl = claimAt(s, c.cx, c.cz);
            if (cl != null && !cl.isMember(l.account.player()) && (l.account.bizId().isEmpty() || !l.account.bizId().equals(cl.biz)))
                lost.accept(l, "the land is not yours any more");
        }
        back.forEach((k, l) -> giveBack(s, d, l, (String) k.get(3)));
    }

    // ------------------------------------------------------------------ placing
    private static int cursor;
    /** /indc check turnkey buys with a stand-in who is not on the player list. */
    static ServerPlayer standIn;

    /** Tries one bought item whose building stands and is loaded. */
    static void placeOne(MinecraftServer s) {
        if (!Turnkey.on()) return;
        InstallData d = InstallData.get(s);
        if (d.lines.isEmpty()) return;
        ServerLevel lv = s.overworld();
        ConstructData cd = ConstructData.get(lv);
        List<InstallData.Line> all = new ArrayList<>(d.lines.values());
        for (int n = 0; n < all.size(); n++) {
            InstallData.Line l = all.get(Math.floorMod(cursor++, all.size()));
            ConstructData.Site c = l.site > 0 ? cd.sites.get(l.site) : null;
            if (c == null || !c.done) continue;
            Spot spot = null;
            for (Spot t : Rooms.spots(lv, c.what, c.tier, c.style)) if (t.id().equals(l.spot)) spot = t;
            if (spot == null || spot.auto() || !spot.item().equals(l.item)) { giveBack(s, d, l, "that spot is not in this building any more"); return; }
            Placed at = at(s, c, spot);
            if (at == null) continue;
            if (!loaded(lv, at.min(), at.max())) {
                // Keep remote finished buildings loaded so purchased equipment installs even while away or after relog
                Target t = target(s, c);
                if (t != null) reach(s, t);
                if (!loaded(lv, at.min(), at.max())) continue;
            }
            if (Spots.filled(lv, at)) { giveBack(s, d, l, "you filled the spot yourself"); return; }
            String why = place(lv, at, l);
            if (why.isEmpty()) {
                d.lines.remove(l.id);
                if (l.room) room(s, d, l, "");
                else {
                    int[] b = d.batches.get(l.batch);
                    if (b != null) b[1]++;
                    for (InstallData.Line o : d.lines.values()) if (o.batch == l.batch && o.site == l.site) o.why = "";
                    progress(s, d, l);
                }
            } else {
                // medfix036: say once that a paid machine waits, so the money is never silently stuck
                boolean first = l.why.isEmpty();
                l.why = why;
                if (first && l.room) room(s, d, l, why);
                else if (first) progress(s, d, l);
            }
            d.setDirty();
            return;
        }
    }

    /** 043: counts above the hotbar while the crew works; one line in the chat when a building is done and one at the end. */
    private static void progress(MinecraftServer s, InstallData d, InstallData.Line l) {
        int[] b = d.batches.get(l.batch);
        if (b == null) return;
        int left = 0, here = 0, wait = 0;
        String why = "";
        for (InstallData.Line o : d.lines.values()) if (o.batch == l.batch) {
            left++;
            if (o.site != l.site || o.order != l.order) continue;
            if (o.why.isEmpty()) here++; else { wait++; if (why.isEmpty()) why = o.why; }
        }
        ServerPlayer p = s.getPlayerList().getPlayer(l.account.player());
        if (p == null && standIn != null && standIn.getUUID().equals(l.account.player())) p = standIn;
        String line = "installed: " + b[1] + " of " + b[0];
        if (left == 0) {
            d.batches.remove(l.batch);
            d.setDirty();
            if (b[1] == 0) return;
            ConstructData.Site c = l.site > 0 ? ConstructData.get(s.overworld()).sites.get(l.site) : null;
            Claim land = c == null ? null : claimAt(s, c.cx, c.cz);
            // more is on its way to this land: the last lot says what is missing
            boolean busy = land != null && d.lines.values().stream().map(o -> ConstructData.get(s.overworld()).sites.get(o.site)).anyMatch(o -> o != null && land.contains(o.cx, o.cz));
            String more = p == null || c == null || busy ? "" : Turnkey.afterInstall.of(p, c);
            tell(s, l, (b[0] == 1 ? "installed: " + itemName(l.item) + "." : line + ", all done.") + (more.isEmpty() ? "" : " " + more), ChatFormatting.GREEN);
        } else if (b[1] == 0 && wait == 0) { /* only money went back so far */ }
        else if (here > 0 || l.order > 0) { if (p != null) p.displayClientMessage(Component.literal("Equipment " + line), true); }
        else if (wait == 0) tell(s, l, line + ".", ChatFormatting.GRAY);
        else tell(s, l, line + ". " + (wait == 1 ? "One waits: " : wait + " wait: ") + why + " Clear it, or press Refund on the Equipment page.", ChatFormatting.YELLOW);
    }

    /** 042: one line for the whole room, once everything that can go in is in. */
    private static void room(MinecraftServer s, InstallData d, InstallData.Line l, String why) {
        int left = 0, wait = 0;
        for (InstallData.Line o : d.lines.values()) if (o.room && o.site == l.site) { left++; if (!o.why.isEmpty()) { wait++; if (why.isEmpty()) why = o.why; } }
        if (left > wait) return;
        if (wait == 0) tell(s, l, "The operations room is installed.", ChatFormatting.GREEN);
        else tell(s, l, "The operations room is ready except for " + wait + (wait == 1 ? " thing that is" : " things that are") + " paid but " + (wait == 1 ? "waits. " : "wait. ") + why + " Clear it, or press Refund on the equipment screen.", ChatFormatting.YELLOW);
    }

    /** "" = placed, else why it waits. Never writes over anything but air and loose plants. */
    static String place(ServerLevel lv, Placed at, InstallData.Line l) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(l.item));
        ServerPlayer buyer = lv.getServer().getPlayerList().getPlayer(l.account.player());
        if (buyer == null && standIn != null && standIn.getUUID().equals(l.account.player())) buyer = standIn;
        MachineType type = block instanceof MultiblockControllerBlock ? Rooms.type(l.item) : null;
        Direction f = at.facing();
        BlockPos origin = at.min();
        List<BlockPos> cells = cells(at, type);
        if (type != null) origin = origin(at.min(), f, type);
        boolean hangs = hangs(block);
        List<BlockPos> lamps = new ArrayList<>();
        for (BlockPos q : cells) {
            BlockState now = lv.getBlockState(q);
            if (ownLamp(lv, l.site, block, q, now)) { lamps.add(q.immutable()); now = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(); }
            if (!now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty()))
                return "Blocked by " + now.getBlock().getName().getString() + " at " + q.toShortString() + ".";
            BlockPos wall = q.relative(f.getOpposite());
            if (hangs && !lv.getBlockState(wall).isFaceSturdy(lv, wall, f)) return "No solid wall behind it at " + wall.toShortString() + ".";
            if (!hangs && q.getY() == at.min().getY() && !lv.getBlockState(q.below()).isFaceSturdy(lv, q.below(), Direction.UP) && !onTower(lv, block, q))
                return "No solid floor at " + q.below().toShortString() + ".";
        }
        AABB spotBox = new AABB(at.min().getX(), at.min().getY(), at.min().getZ(), at.max().getX() + 1, at.max().getY() + 1, at.max().getZ() + 1);
        List<LivingEntity> inSpot = lv.getEntitiesOfClass(LivingEntity.class, spotBox);
        if (!inSpot.isEmpty()) {
            boolean blocked = false;
            for (LivingEntity le : inSpot) {
                if (le instanceof net.minecraft.world.entity.player.Player) {
                    blocked = true;
                } else if (!stepOutOfBox(lv, le, at.min(), at.max(), spotBox)) {
                    blocked = true;
                }
            }
            if (blocked) return "Somebody is standing in the spot.";
        }
        if (!lamps.isEmpty()) unhang(lv, l.site, block, lamps);
        boolean placedGen = false;
        for (Gen g : Gen.values()) if (g.type == type) {
            Power.place(lv, origin, f, g);
            placedGen = true;
            break;
        }
        if (!placedGen) {
            BlockState st = block.defaultBlockState();
            if (st.getBlock().getStateDefinition().getProperty("facing") instanceof DirectionProperty dp && dp.getPossibleValues().contains(f)) st = st.setValue(dp, f);
            else if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, f);
            lv.setBlock(origin, st, 3);
            block.setPlacedBy(lv, origin, st, buyer, new ItemStack(block));
            if (block == net.indcomplex.cargo.CargoBlocks.BAY.get() && lv == lv.getServer().overworld()) {
                net.indcomplex.cargo.CargoBlocks.registerBay(lv, origin, l.account != null ? l.account.player() : null, l.account != null ? l.account.bizId() : "");
            }
            if (l.account != null && l.account.player() != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                    && lv.getBlockEntity(origin) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
                if (!(block instanceof net.indcomplex.storage.StorageBlock sb) || sb.partOf(st) == 0)
                    net.indcomplex.orders.Sites.put(lv, origin, l.account.player());
            }
            // Ensure shipping crates installed while the buyer is away still belong to the buyer
            if (l.account != null && l.account.player() != null && lv.getBlockEntity(origin) instanceof net.indcomplex.ship.ShipCrateBE cr && cr.owner == null) {
                cr.owner = l.account.player();
                if (cr.ownerName == null || cr.ownerName.isEmpty()) {
                    if (buyer != null) cr.ownerName = buyer.getGameProfile().getName();
                    else {
                        Claim cl = claimAt(lv.getServer(), origin.getX(), origin.getZ());
                        if (cl != null && l.account.player().equals(cl.owner) && cl.ownerName != null) cr.ownerName = cl.ownerName;
                        else if (lv.getServer().getProfileCache() != null)
                            lv.getServer().getProfileCache().get(l.account.player()).ifPresent(gp -> cr.ownerName = gp.getName());
                    }
                }
                cr.setChanged();
            }
        }
        if (net.indcomplex.machine.ListPaid.covers(new ItemStack(block)) && lv.getBlockEntity(origin) instanceof net.indcomplex.machine.MultiblockBlockEntity pm)
            pm.setListPaid(l.paid * 10 / 11);
        if (!placedGen && type != null && lv.getBlockEntity(origin) instanceof net.indcomplex.machine.ProductionMachineBlockEntity pm) {
            if (l.account != null && l.account.player() != null) ShopRegistry.owner(lv, origin, l.account.player());
            ShopRegistry.touchNow(pm);
        }
        return "";
    }

    /** Steps a hired worker / NPC / mob cleanly out of a machine install spot onto the nearest clear floor tile outside it. */
    private static boolean stepOutOfBox(ServerLevel lv, LivingEntity e, BlockPos min, BlockPos max, AABB box) {
        int y0 = min.getY();
        for (int pad = 1; pad <= 6; pad++) {
            for (int dy : new int[]{0, 1, -1}) {
                int y = y0 + dy;
                for (int x = min.getX() - pad; x <= max.getX() + pad; x++) {
                    for (int z = min.getZ() - pad; z <= max.getZ() + pad; z++) {
                        boolean onBorder = x == min.getX() - pad || x == max.getX() + pad || z == min.getZ() - pad || z == max.getZ() + pad;
                        if (!onBorder) continue;
                        BlockPos p = new BlockPos(x, y, z);
                        if (!lv.isLoaded(p)) continue;
                        var below = lv.getBlockState(p.below());
                        if (!Block.isFaceFull(below.getCollisionShape(lv, p.below()), Direction.UP)) continue;
                        AABB there = e.getBoundingBox().move(x + 0.5 - e.getX(), y - e.getY(), z + 0.5 - e.getZ());
                        if (there.intersects(box)) continue;
                        if (!lv.noCollision(e, there.deflate(0.05))) continue;
                        e.teleportTo(x + 0.5, y, z + 0.5);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Tower sections stand on the section below and catch arms hang on a section, so the tower goes up bottom first. */
    private static boolean onTower(ServerLevel lv, Block block, BlockPos q) {
        String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (id.equals(Big.TOWER)) return isTower(lv, q.below());
        if (!id.equals(Big.ARM)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) if (isTower(lv, q.relative(d))) return true;
        return false;
    }
    private static boolean isTower(ServerLevel lv, BlockPos q) {
        return BuiltInRegistries.BLOCK.getKey(lv.getBlockState(q).getBlock()).getPath().equals(Big.TOWER);
    }

    /** The controller position that makes the machine's lowest corner be min. */
    static BlockPos origin(BlockPos min, Direction f, MachineType type) {
        int x = 0, z = 0;
        for (BlockPos q : Multiblock.cells(BlockPos.ZERO, f, type)) { x = Math.min(x, q.getX()); z = Math.min(z, q.getZ()); }
        return min.offset(-x, 0, -z);
    }
}
