/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.List;
import java.util.Map;
import net.indcomplex.cargo.Cargo;
import net.indcomplex.cargo.CargoBlocks;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.CargoEngine;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

public final class Warehouse {
    private Warehouse() {}

    record Run(int moved, String did, String stuck) {}

    /** CargoEngine: a trip unloaded n of this at a bay. Noted only for a bay inside a site's warehouse. */
    public static void landed(MinecraftServer s, String account, BlockPos bay, ItemStack what, int n) {
        if (!Estate.on()) return;
        ServerLevel ow = s.overworld();
        net.indcomplex.property.Claim c = net.indcomplex.property.PropertyData.get(ow).claimAt(bay.getX(), bay.getZ());
        EstateData.Site site = Estate.siteOf(ow, c);
        if (site == null || Estate.buildings(ow, site).stream().noneMatch(b -> b.what.contains("warehouse") && Sorters.inside(b, bay))) return;
        note(site, account, bay.asLong(), what, n);
        EstateData.get(s).setDirty();
    }

    static void note(EstateData.Site site, String account, long bay, ItemStack what, int n) {
        for (EstateData.Delivery d : site.inbox)
            if (d.bay == bay && d.account.equals(account) && ItemStack.isSameItemSameComponents(d.what, what)) { d.count += n; return; }
        site.inbox.add(new EstateData.Delivery(account, bay, what, n));
    }

    static Run move(MinecraftServer s, EstateData.Site site, List<Sorters.Building> all, List<Sorters.Box> boxes,
                    Map<Sorters.Box, Sorters.Building> in, int maxStacks) {
        int moved = 0;
        String did = null, stuck = null;
        for (Sorters.Building w : all) {
            if (!w.warehouse) continue;
            CargoEngine g = Cargo.engine(s);
            java.util.UUID boss = Sorters.owner(s, site);
            if (boss == null) continue;
            var set = bayAt(g.data, w);
            String account = set == null ? null : set.getKey();
            BlockPos at = set == null ? null : set.getValue();
            if (account == null) {
                account = w.company.isEmpty() ? boss.toString() : "biz:" + w.company;
                BlockPos bay = findBay(s.overworld(), w);
                if (bay == null) { stuck = "No shipping: the warehouse has no Loading Bay. Put one inside it."; continue; }
                if (g.env.role(account, boss) < 0) { stuck = "No shipping: you are not a member of the warehouse's company."; continue; }
                g.data.bays.computeIfAbsent(account, a -> new java.util.HashSet<>()).add(bay.asLong());
                g.data.setDirty();
                at = bay;
            }
            if (g.env.role(account, boss) < 0) { stuck = "No shipping: the warehouse's Loading Bay serves a company you are not in."; continue; }
            String store = net.indcomplex.cargo.Places.bayId(at);   // this island's stock
            int cap = g.capacity(account, store);

            // out: "ship out" chests -> the shipping company's stock
            for (Sorters.Box x : boxes) {
                if (in.get(x) != w || !site.ship.contains(x.pos.asLong())) continue;
                for (int i = 0; i < x.inv.getSlots() && moved < maxStacks; i++) {
                    ItemStack st = x.inv.extractItem(i, 64, true);
                    if (st.isEmpty() || !st.getItem().canFitInsideContainerItems()) continue;
                    ItemStack rest = st.copy();
                    g.data.insert(account, store, rest, cap);
                    int n = st.getCount() - rest.getCount();
                    if (n <= 0) { stuck = "Waiting: the shipping company's stock is full (" + cap + " stacks). Send a truck."; continue; }
                    x.inv.extractItem(i, n, false);
                    Long before = site.sent.put(BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), x.pos.asLong());
                    if (before == null || before != x.pos.asLong()) EstateData.get(s).setDirty();
                    moved++;
                    did = "Put " + n + " " + st.getHoverName().getString() + " out for shipping.";
                }
            }
        }

        // in: what trips unloaded at a bay inside a warehouse -> its ordinary chests
        for (var it = site.inbox.iterator(); it.hasNext() && moved < maxStacks; ) {
            EstateData.Delivery d = it.next();
            Sorters.Building w = null;
            for (Sorters.Building b : all) if (b.warehouse && Sorters.inside(b.at, BlockPos.of(d.bay))) w = b;
            CargoEngine g = Cargo.engine(s);
            java.util.UUID boss = Sorters.owner(s, site);
            if (w == null || boss == null) continue;
            if (g.env.role(d.account, boss) < 0) { stuck = "No unloading: the warehouse's Loading Bay serves a company you are not in."; continue; }
            List<ItemStack> stock = g.data.store(d.account, net.indcomplex.cargo.Places.bayId(BlockPos.of(d.bay)));
            int left = 0;
            for (ItemStack st : stock) if (ItemStack.isSameItemSameComponents(st, d.what)) left += st.getCount();
            d.count = Math.min(d.count, left);   // taken or shipped on by hand since it arrived
            String what = d.what.getHoverName().getString();
            for (int k = 0; k < stock.size() && d.count > 0 && moved < maxStacks; k++) {
                ItemStack st = stock.get(k);
                if (!ItemStack.isSameItemSameComponents(st, d.what)) continue;
                ItemStack rest = st.copyWithCount(Math.min(st.getCount(), d.count));
                int want = rest.getCount();
                for (Sorters.Box x : boxes) {
                    if (rest.isEmpty()) break;
                    if (in.get(x) != w || site.ship.contains(x.pos.asLong())
                            || x.be instanceof net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity && !rest.getItem().canFitInsideContainerItems()) continue;
                    rest = ItemHandlerHelper.insertItemStacked(x.inv, rest, false);
                }
                int n = want - rest.getCount();
                if (n <= 0) { stuck = "Waiting: the warehouse chests are full, deliveries stay at the Loading Bay."; break; }
                st.shrink(n);
                if (st.isEmpty()) stock.set(k, ItemStack.EMPTY);
                d.count -= n;
                g.data.setDirty();
                moved++;
                did = "Unloaded " + n + " " + what + " into the warehouse.";
            }
            if (d.count <= 0) it.remove();
            EstateData.get(s).setDirty();
        }
        return new Run(moved, did, stuck);
    }

    /** A Loading Bay standing inside the warehouse and its account, null if none is set up. */
    private static java.util.Map.Entry<String, BlockPos> bayAt(CargoData data, Sorters.Building w) {
        for (var e : data.bays.entrySet())
            for (long p : e.getValue()) if (Sorters.inside(w.at, BlockPos.of(p))) return java.util.Map.entry(e.getKey(), BlockPos.of(p));
        return null;
    }

    /** A Loading Bay the builders placed, which nobody has set up yet. */
    private static BlockPos findBay(ServerLevel ow, Sorters.Building w) {
        for (BlockPos p : BlockPos.betweenClosed(w.at.x0b, w.at.floorY - 1, w.at.z0b, w.at.x1b, w.at.floorY + 4, w.at.z1b))
            if (ChunkGate.hasChunk(ow, p.getX() >> 4, p.getZ() >> 4) && ow.getBlockState(p).is(CargoBlocks.BAY.get())) return p.immutable();
        return null;
    }
}
