/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.automation.Links;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.storage.ExportDockBE;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.storage.StorageBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Where a missing thing comes from: who sells it, and which container nearby already holds it. Words only. */
public final class Where {
    private Where() {}

    static String at(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    static String block(ServerLevel lv, BlockPos p) { return lv.getBlockState(p).getBlock().getName().getString(); }

    record Offer(String seller, long price) {}

    /** The cheapest seller of one on the phone's Market, online shipping included. Null = none. */
    static Offer offer(MinecraftServer server, UUID owner, Item item) {
        String id = Prices.idOf(item);
        long day = Bank.day(server), best = Long.MAX_VALUE;
        String who = null;
        for (String sup : Catalog.suppliers()) {
            if (sup.equals("rustys_salvage") || Shops.IN_PERSON_ONLY.contains(sup)) continue;
            long u = Catalog.unit(sup, id, day, 1);
            if (u > 0 && u < best) { best = u; who = sup; }
        }
        return who == null ? null : new Offer(Companies.get(who).name(), Math.round(best * 1.10));
    }

    /** A seller on the phone's Market first, else a kind of shop you visit, else "". */
    static String buy(MinecraftServer server, UUID owner, Item item) {
        String id = Prices.idOf(item);
        long day = Bank.day(server);
        String best = null;
        boolean bestKnown = false;
        long bestUnit = Long.MAX_VALUE;
        for (String sup : Catalog.suppliers()) {
            if (sup.equals("rustys_salvage") || Shops.IN_PERSON_ONLY.contains(sup)) continue;   // salvage changes daily
            long u = Catalog.unit(sup, id, day, 64);
            if (u <= 0) continue;
            boolean known = EconData.get(server).isKnown(owner, sup);
            if (best == null || known && !bestKnown || known == bestKnown && u < bestUnit) { best = sup; bestKnown = known; bestUnit = u; }
        }
        if (best != null) return "on the phone's Market from " + Companies.get(best).name() + (bestKnown ? "" : " (meet them in town first)");
        String shop = null;
        boolean shady = true;
        for (var e : Shops.SELLERS.entrySet()) {
            Companies.Company c = Companies.get(e.getKey());
            if (c == null || c.kind() != Companies.Kind.FACTION && !Shops.IN_PERSON_ONLY.contains(c.id())) continue;
            if (e.getValue().of(id, day) <= 0) continue;
            boolean bad = c.id().endsWith("_den") || c.id().endsWith("_fence") || c.id().endsWith("_arms");
            String name = seller(c);
            if (shop == null || shady && !bad || shady == bad && name.compareTo(shop) < 0) { shop = name; shady = bad; }
        }
        return shop == null ? "" : "at " + shop;
    }

    /** Who sells in person, as the player reads it after "at ": a name and where, never the company's description. */
    public static String seller(Companies.Company c) {
        if (c.kind() == Companies.Kind.FACTION) for (var n : net.indcomplex.factions.Nation.list()) {
            if (c.id().equals(n.id())) return "the quartermaster in " + n.name();
            if (c.id().startsWith(n.id() + "_")) return "the " + c.name() + " in " + n.name();
        }
        return c.name() + " (in person)";
    }

    /** For a player who is not on the server (the permission hook needs one). */
    private static boolean mayOpen(ServerLevel lv, UUID owner, BlockPos p) {
        var c = net.indcomplex.property.PropertyData.get(lv.getServer().overworld()).claimAt(p.getX(), p.getZ());
        return c == null || c.owner == null || c.isMember(owner) || c.ownerShares(owner);
    }

    record Box(BlockPos pos, String name, Map<Item, Integer> held) {}

    /** Containers this player may use around here that the robots do not use. Loaded chunks only. */
    static List<Box> others(ServerLevel lv, UUID owner, BlockPos from, Set<BlockPos> used, int range) {
        List<Box> out = new ArrayList<>();
        if (from == null) return out;
        ServerPlayer who = lv.getServer().getPlayerList().getPlayer(owner);
        Set<BlockPos> seen = new java.util.HashSet<>();
        for (int cx = (from.getX() - range) >> 4; cx <= (from.getX() + range) >> 4; cx++)
            for (int cz = (from.getZ() - range) >> 4; cz <= (from.getZ() + range) >> 4; cz++) {
                if (!net.indcomplex.core.ChunkGate.hasChunk(lv, cx, cz)) continue;
                for (BlockEntity be : List.copyOf(lv.getChunk(cx, cz).getBlockEntities().values())) {
                    BlockPos p = be.getBlockPos();
                    if (!OrderManager.storage(be) || be instanceof ShipCrateBE || be instanceof ExportDockBE || p.distSqr(from) > (double) range * range) continue;
                    BlockPos unit = OrderManager.unit(lv, p);
                    if (used.contains(unit) || !seen.add(unit)) continue;
                    if (!StorageBlock.floorCell(lv, p).equals(p) || !(who != null ? Hooks.canBuild.can(who, p) : mayOpen(lv, owner, p))) continue;
                    var h = Links.handler(lv, unit);
                    if (h == null) continue;
                    Map<Item, Integer> held = new HashMap<>();
                    for (int i = 0; i < h.getSlots(); i++) {
                        ItemStack s = h.getStackInSlot(i);
                        if (!s.isEmpty()) held.merge(s.getItem(), s.getCount(), Integer::sum);
                    }
                    if (!held.isEmpty()) out.add(new Box(unit.immutable(), block(lv, unit), held));
                }
            }
        return out;
    }
}
