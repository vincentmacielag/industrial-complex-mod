/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.PriceRules;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.Saturation;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Ship {
    private Ship() {}

    /** Storage the robots and the manager can use. Never a shipping crate (export dock): that one sells or ships what it gets. */
    private static final Set<String> STORAGE = Set.of(
            "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel",
            "indcomplex:part_bin", "indcomplex:loading_bay",
            "indcomplex:pallet_rack", "indcomplex:steel_shelving",
            "indcomplex:bar_stock_rack", "indcomplex:tool_cabinet", "indcomplex:storage_workbench");

    public record Target(long pos, String name, long away) {}

    /** Ore and rock only: never a tool, a battery pack or a robot that lies in the warehouse. */
    public static boolean goods(ItemStack s) {
        // plain stacks only: a stamped, named or filled item has its own price or contents and is never sold or moved in bulk
        return !s.isEmpty() && s.getComponentsPatch().isEmpty() && !s.isDamageableItem() && !s.is(Supply.battery()) && !s.is(Supply.robot());
    }

    /** What the warehouse holds of goods: item id to number. */
    public static Map<String, Integer> stock(Env env, String account, MineSites.Site site) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (ItemStack s : env.data.store(account, OreApi.key(site.id))) if (goods(s)) m.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum);
        return m;
    }

    // ------------------------------------------------------------------ selling
    /** What a sale pays: the best buyer's price, never above nine tenths of value, the market slipping with volume. */
    public static long pay(Env env, ItemStack s, int n) {
        String id = Prices.idOf(s.getItem());
        long day = Bank.day(env.server);
        ItemStack one = s.copyWithCount(1);
        var bids = Prices.bids(id, day, one, "");
        if (bids.isEmpty() || n <= 0) return 0;
        long base = id.startsWith("minecraft:") ? Math.max(1, Math.round(Prices.vanillaValue(id))) : Prices.base(id);
        double best = bids.get(0).exact() * n, value = PriceRules.value(one);
        if (value > 0 && base > 0) best = Math.min(best, value * Saturation.batchMult(id, day, base, n) * n * 0.9);
        return (long) Math.floor(Math.max(0, best) + 1e-6);
    }

    /** Sells up to want.get(id) of each item out of the warehouse. Returns the money paid; 'want' is left holding what was not sold. */
    public static long sell(Env env, String account, MineSites.Site site, Map<String, Integer> want, boolean record) {
        List<ItemStack> store = env.data.store(account, OreApi.key(site.id));
        long total = 0;
        for (var e : want.entrySet()) {
            int left = e.getValue();
            ItemStack kind = ItemStack.EMPTY;
            int have = 0;
            for (ItemStack s : store) if (goods(s) && Prices.idOf(s.getItem()).equals(e.getKey())) { kind = s; have += s.getCount(); }
            int n = Math.min(left, have);
            long money = n > 0 ? pay(env, kind, n) : 0;
            if (money <= 0) continue;
            for (var it = store.iterator(); it.hasNext() && n > 0; ) {
                ItemStack s = it.next();
                if (!goods(s) || !Prices.idOf(s.getItem()).equals(e.getKey())) continue;
                int took = Math.min(n, s.getCount());
                s.shrink(took);
                n -= took;
                left -= took;
                if (s.isEmpty()) it.remove();
            }
            if (record) Saturation.record(e.getKey(), Bank.day(env.server), e.getValue() - left);
            e.setValue(left);
            total += money;
        }
        if (total > 0) {
            env.data.setDirty();
            env.credit(account, total, "Ore sold: " + site.name);
        }
        return total;
    }

    // ------------------------------------------------------------------ facilities
    public static boolean owns(String account, Claim c) {
        if (c == null || c.owner == null) return false;
        return c.company() ? account.equals("biz:" + c.biz) : account.equals(c.owner.toString());
    }

    /** True when this mine account may deliver to this claim: same account, or owned/company-shared by the same player. */
    public static boolean owns(ServerLevel ow, String account, Claim c) {
        if (owns(account, c)) return true;
        if (c == null || c.owner == null || ow == null) return false;
        var bd = net.indcomplex.business.BizData.get(ow.getServer());
        if (account.startsWith("biz:")) {
            var mineBiz = bd.biz.get(account.substring(4));
            if (mineBiz == null) return false;
            if (!c.company()) return mineBiz.role(c.owner) >= net.indcomplex.business.BizData.PARTNER;
            var targetBiz = bd.biz.get(c.biz);
            if (targetBiz == null) return false;
            for (var e : mineBiz.members.entrySet()) {
                if (e.getValue() >= net.indcomplex.business.BizData.PARTNER && targetBiz.role(e.getKey()) >= net.indcomplex.business.BizData.PARTNER) return true;
            }
            return false;
        }
        try {
            java.util.UUID u = java.util.UUID.fromString(account);
            if (c.isMember(u)) return true;
            if (c.company()) {
                var targetBiz = bd.biz.get(c.biz);
                return targetBiz != null && targetBiz.role(u) >= net.indcomplex.business.BizData.EMPLOYEE;
            }
        } catch (IllegalArgumentException ignored) {}
        return false;
    }

    public static List<Claim> claims(ServerLevel ow) {
        PropertyData d = PropertyData.get(ow);
        List<Claim> l = new ArrayList<>(d.exts);
        l.addAll(d.deeds);
        l.addAll(d.lots.values());
        l.removeIf(c -> "mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind));   // a plot is where the ore comes from
        return l;
    }

    private static boolean storage(BlockEntity be) {
        if (!STORAGE.contains(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString())) return false;
        // one half of a double chest is enough: it takes for both
        return !(be.getBlockState().getBlock() instanceof ChestBlock) || be.getBlockState().getValue(ChestBlock.TYPE) != ChestType.RIGHT;
    }

    private static String nice(String s) {
        s = s.replace("_claim", " plot").replace('_', ' ');
        return s.isEmpty() ? "Site" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static boolean theirs(ServerLevel ow, String account, BlockEntity be) {
        if (!"indcomplex:loading_bay".equals(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString())) return true;
        var map = net.indcomplex.cargo.CargoData.get(ow.getServer()).bays;
        var bays = map.get(account);
        if (bays != null && bays.contains(be.getBlockPos().asLong())) return true;
        Claim cl = PropertyData.get(ow).claimAt(be.getBlockPos().getX(), be.getBlockPos().getZ());
        if (cl != null && owns(ow, account, cl)) {
            String alt = cl.company() ? "biz:" + cl.biz : cl.owner.toString();
            var altBays = map.get(alt);
            return altBays != null && altBays.contains(be.getBlockPos().asLong());
        }
        return false;
    }

    private static String label(ServerLevel ow, Claim c, BlockEntity be) {
        BlockPos q = be.getBlockPos();
        String place = c.lotKind.isEmpty() ? "" : nice(c.lotKind);
        if (place.isEmpty() && ow != null) {
            var cd = net.indcomplex.construct.ConstructData.get(ow);
            double best = 64 * 64;
            for (var s : cd.sites.values()) {
                if (s.wall || !c.contains(s.cx, s.cz)) continue;
                double d2 = (double) (q.getX() - s.cx) * (q.getX() - s.cx) + (double) (q.getZ() - s.cz) * (q.getZ() - s.cz);
                if (d2 < best) {
                    var pc = net.indcomplex.construct.Catalogue.piece(s.what);
                    if (pc != null) { place = pc.label(); best = d2; }
                }
            }
        }
        if (place.isEmpty() && c.business != null && !c.business.isEmpty()) place = c.business;
        if (place.isEmpty()) place = "Site";
        return place + ": " + be.getBlockState().getBlock().getName().getString() + " at " + q.getX() + " " + q.getY() + " " + q.getZ();
    }

    /** Deeds and lots cover all heights (y0 == 0 && y1 == 0); only EXT plots with explicit y bounds restrict height. */
    private static boolean inY(Claim c, int y) {
        return (c.y0 == 0 && c.y1 == 0) || (y >= c.y0 && y <= c.y1);
    }

    /** What the page calls a chosen container. */
    static String name(ServerLevel ow, String account, List<Claim> claims, long pos) {
        BlockPos q = BlockPos.of(pos);
        BlockEntity be = ow.getBlockEntity(q);
        for (Claim c : claims) if (be != null && owns(ow, account, c) && c.contains(q.getX(), q.getZ()) && inY(c, q.getY())) return label(ow, c, be);
        return "your container";
    }

    /** What these goods would sell for. */
    static long worth(Env env, Map<String, Integer> m) {
        long t = 0;
        for (var e : m.entrySet()) t += pay(env, new ItemStack(Prices.item(e.getKey())), e.getValue());
        return t;
    }

    /** Every storage container on the account's (or player's companies') land. Handles large plots without loading empty grass chunks. */
    public static List<Target> targets(ServerLevel ow, String account, List<Claim> claims, int fromX, int fromZ) {
        return targets(ow, account, claims, fromX, fromZ, null);
    }

    public static List<Target> targets(ServerLevel ow, String account, List<Claim> claims, int fromX, int fromZ, BlockPos nearPlayer) {
        List<Target> out = new ArrayList<>();
        java.util.Set<Long> seenPos = new java.util.HashSet<>();
        int loadedBudget = 0;
        var cd = net.indcomplex.construct.ConstructData.get(ow);
        var shopReg = net.indcomplex.shop.ShopRegistry.get(ow.getServer());
        String owDim = ow.dimension().location().toString();
        for (Claim c : claims) {
            if (!owns(ow, account, c) || out.size() >= 80) continue;
            int cx0 = c.x0 >> 4, cx1 = c.x1 >> 4, cz0 = c.z0 >> 4, cz1 = c.z1 >> 4;
            int n = (cx1 - cx0 + 1) * (cz1 - cz0 + 1);
            List<BlockEntity> found = new ArrayList<>();
            java.util.Set<Long> scannedChunks = new java.util.HashSet<>();
            // 1. Always scan every already-loaded chunk on the claim (zero disk I/O, catches large plots & player's current site!)
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
                var chunk = ow.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                scannedChunks.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos q = be.getBlockPos();
                    if (c.contains(q.getX(), q.getZ()) && inY(c, q.getY()) && storage(be) && theirs(ow, account, be) && seenPos.add(q.asLong())) found.add(be);
                }
            }
            // 2. For unloaded chunks: load all chunks of small claims, or load only building/machine chunks of huge claims
            if (n <= 64 && loadedBudget + n <= 200) {
                for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
                    long ck = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
                    if (!scannedChunks.add(ck)) continue;
                    loadedBudget++;
                    for (BlockEntity be : ow.getChunk(cx, cz).getBlockEntities().values()) {
                        BlockPos q = be.getBlockPos();
                        if (c.contains(q.getX(), q.getZ()) && inY(c, q.getY()) && storage(be) && theirs(ow, account, be) && seenPos.add(q.asLong())) found.add(be);
                    }
                }
            } else if (loadedBudget < 200) {
                java.util.Set<Long> hot = new java.util.LinkedHashSet<>();
                for (var s : cd.sites.values()) {
                    if (s.wall || !c.contains(s.cx, s.cz)) continue;
                    int scx = s.cx >> 4, scz = s.cz >> 4;
                    for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                        int tx = scx + dx, tz = scz + dz;
                        if (tx >= cx0 && tx <= cx1 && tz >= cz0 && tz <= cz1) hot.add(net.minecraft.world.level.ChunkPos.asLong(tx, tz));
                    }
                }
                for (var rec : shopReg.recs.values()) {
                    if (!owDim.equals(rec.dim) || !c.contains(rec.pos.getX(), rec.pos.getZ())) continue;
                    int rcx = rec.pos.getX() >> 4, rcz = rec.pos.getZ() >> 4;
                    hot.add(net.minecraft.world.level.ChunkPos.asLong(rcx, rcz));
                }
                for (long ck : hot) {
                    if (loadedBudget >= 200 || !scannedChunks.add(ck)) continue;
                    loadedBudget++;
                    int tx = net.minecraft.world.level.ChunkPos.getX(ck), tz = net.minecraft.world.level.ChunkPos.getZ(ck);
                    for (BlockEntity be : ow.getChunk(tx, tz).getBlockEntities().values()) {
                        BlockPos q = be.getBlockPos();
                        if (c.contains(q.getX(), q.getZ()) && inY(c, q.getY()) && storage(be) && theirs(ow, account, be) && seenPos.add(q.asLong())) found.add(be);
                    }
                }
            }
            // Prefer Part Bins and Loading Bays first, then proximity to player, so industrial bins are never crowded out by barrels
            found.sort((a, b) -> {
                String ka = BuiltInRegistries.BLOCK.getKey(a.getBlockState().getBlock()).toString();
                String kb = BuiltInRegistries.BLOCK.getKey(b.getBlockState().getBlock()).toString();
                int pa = ka.equals("indcomplex:part_bin") || ka.equals("indcomplex:loading_bay") ? 0 : 1;
                int pb = kb.equals("indcomplex:part_bin") || kb.equals("indcomplex:loading_bay") ? 0 : 1;
                if (pa != pb) return Integer.compare(pa, pb);
                if (nearPlayer != null) return Double.compare(a.getBlockPos().distSqr(nearPlayer), b.getBlockPos().distSqr(nearPlayer));
                return Long.compare(a.getBlockPos().asLong(), b.getBlockPos().asLong());
            });
            int here = 0;
            for (BlockEntity be : found) {
                if (here >= 6 || out.size() >= 80) break;
                BlockPos q = be.getBlockPos();
                long away = Math.round(Math.hypot(q.getX() - fromX, q.getZ() - fromZ));
                out.add(new Target(q.asLong(), label(ow, c, be), away));
                here++;
            }
        }
        out.sort((a, b) -> {
            if (nearPlayer != null) {
                boolean an = BlockPos.of(a.pos).distSqr(nearPlayer) <= 96 * 96;
                boolean bn = BlockPos.of(b.pos).distSqr(nearPlayer) <= 96 * 96;
                if (an != bn) return an ? -1 : 1;
            }
            return Long.compare(a.away, b.away);
        });
        return out;
    }

    /** The carrier's price for ore from your own mine: the mill's delivery price, $15 plus $1 per stack per km (to the next 0.1 km). */
    public static long fee(int stacks, long away) {
        double km = Math.max(1, Math.ceil(away / 100.0)) / 10.0;
        return net.indcomplex.mill.Mill.DELIVERY_BASE + Math.round(net.indcomplex.mill.Mill.DELIVERY_STACK_KM * stacks * km);
    }

    public static long away(MineSites.Site site, long target) {
        BlockPos q = BlockPos.of(target);
        int[] w = OreApi.warehouse(site);
        return Math.round(Math.hypot(q.getX() - w[0], q.getZ() - w[1]));
    }

    public static int stacks(Map<String, Integer> m) {
        int n = 0;
        for (var e : m.entrySet()) n += (e.getValue() + Math.max(1, Prices.item(e.getKey()).getDefaultMaxStackSize()) - 1) / Math.max(1, Prices.item(e.getKey()).getDefaultMaxStackSize());
        return n;
    }

    /** null = the chosen container is gone or no longer on the account's land. */
    static IItemHandler target(ServerLevel ow, String account, List<Claim> claims, long pos) {
        BlockPos q = BlockPos.of(pos);
        if (claims.stream().noneMatch(c -> owns(ow, account, c) && c.contains(q.getX(), q.getZ()) && inY(c, q.getY()))) return null;
        ow.getChunk(q.getX() >> 4, q.getZ() >> 4);
        BlockEntity be = ow.getBlockEntity(q);
        if (be == null || !STORAGE.contains(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString()) || !theirs(ow, account, be)) return null;
        IItemHandler h = ow.getCapability(Capabilities.ItemHandler.BLOCK, q, null);
        for (Direction d : Direction.values()) if (h == null) h = ow.getCapability(Capabilities.ItemHandler.BLOCK, q, d);
        return h;
    }

    private record DeliverOne(int moved, long cost, String say) {}

    /** Delivers 'want' into a single destination container; 'want' is left holding what did not fit. */
    private static DeliverOne deliverTo(Env env, ServerLevel ow, long targetPos, String account, java.util.UUID actor, MineSites.Site site,
                                        Map<String, Integer> want, List<Claim> claims) {
        IItemHandler h = target(ow, account, claims, targetPos);
        if (h == null) return new DeliverOne(0, 0, "The chosen container is gone: the goods wait in the warehouse. Choose another one.");
        // a full container costs nothing and books nothing, day after day
        boolean room = env.data.store(account, OreApi.key(site.id)).stream().anyMatch(s -> goods(s) && want.containsKey(Prices.idOf(s.getItem()))
                && ItemHandlerHelper.insertItemStacked(h, s.copyWithCount(1), true).isEmpty());
        if (!room) return new DeliverOne(0, 0, "The chosen container is full: the goods wait in the warehouse.");
        long away = away(site, targetPos), most = fee(stacks(want), away);
        String why = env.debit(account, actor, most, "Ore delivery: " + site.name);
        if (why != null) return new DeliverOne(0, 0, "Delivery fee " + Money.fmt(most) + " not paid: " + why);
        List<ItemStack> store = env.data.store(account, OreApi.key(site.id));
        Map<String, Integer> moved = new LinkedHashMap<>();
        for (var it = store.iterator(); it.hasNext(); ) {
            ItemStack s = it.next();
            if (!goods(s)) continue;
            String id = Prices.idOf(s.getItem());
            int n = Math.min(s.getCount(), want.getOrDefault(id, 0));
            if (n <= 0) continue;
            int in = n - ItemHandlerHelper.insertItemStacked(h, s.copyWithCount(n), false).getCount();
            if (in <= 0) continue;
            s.shrink(in);
            if (s.isEmpty()) it.remove();
            moved.merge(id, in, Integer::sum);
            want.merge(id, -in, Integer::sum);
        }
        want.values().removeIf(v -> v <= 0);
        long cost = moved.isEmpty() ? 0 : fee(stacks(moved), away);
        if (cost < most) env.credit(account, most - cost, "Ore delivery, not used: " + site.name);
        if (moved.isEmpty()) return new DeliverOne(0, 0, "The chosen container is full: the goods wait in the warehouse.");
        env.data.setDirty();
        int total = moved.values().stream().mapToInt(Integer::intValue).sum();
        return new DeliverOne(total, cost, "Delivered " + total + " items for " + Money.fmt(cost) + (want.isEmpty() ? "." : "; the container is full, the rest waits in the warehouse."));
    }

    /**
     * Takes up to want.get(id) of each item from the warehouse into its chosen container, for one carrier's fee per destination.
     * What does not fit stays in the warehouse and in 'want'. Returns what happened, in one sentence.
     */
    public static String deliver(Env env, ServerLevel ow, MineBook.Cfg c, String account, java.util.UUID actor, MineSites.Site site,
                                 Map<String, Integer> want, List<Claim> claims) {
        Map<String, Integer> have = stock(env, account, site);
        want.replaceAll((k, v) -> Math.min(v, have.getOrDefault(k, 0)));
        want.values().removeIf(v -> v <= 0);
        if (want.isEmpty()) return "Nothing to deliver.";
        Map<Long, Map<String, Integer>> byPos = new LinkedHashMap<>();
        Map<String, Integer> unrouted = new LinkedHashMap<>();
        for (var e : want.entrySet()) {
            MineBook.DeliverRoute r = c.deliverRoute(e.getKey());
            if (r == null) unrouted.put(e.getKey(), e.getValue());
            else byPos.computeIfAbsent(r.pos, k -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
        }
        if (byPos.isEmpty()) return "No facility is chosen.";
        if (byPos.size() == 1 && unrouted.isEmpty()) {
            long onlyPos = byPos.keySet().iterator().next();
            return deliverTo(env, ow, onlyPos, account, actor, site, want, claims).say();
        }
        int delivered = 0, dests = 0;
        long totalCost = 0;
        List<String> problems = new ArrayList<>();
        Map<String, Integer> remaining = new LinkedHashMap<>(unrouted);
        for (var e : byPos.entrySet()) {
            Map<String, Integer> sub = new LinkedHashMap<>(e.getValue());
            DeliverOne one = deliverTo(env, ow, e.getKey(), account, actor, site, sub, claims);
            if (one.moved() > 0) {
                delivered += one.moved();
                totalCost += one.cost();
                dests++;
                if (!sub.isEmpty()) problems.add(one.say());
            } else {
                problems.add(one.say());
            }
            sub.forEach((k, v) -> { if (v > 0) remaining.merge(k, v, Integer::sum); });
        }
        want.clear();
        want.putAll(remaining);
        if (delivered <= 0) return String.join(" ", problems);
        String summary = "Delivered " + delivered + " items to " + dests + (dests == 1 ? " container" : " containers") + " for " + Money.fmt(totalCost) + ".";
        return problems.isEmpty() ? summary : summary + " " + String.join(" ", problems);
    }

    // ------------------------------------------------------------------ after each game day of work
    /** Sells or delivers the day's load as the plot (or the item) says; anything still waiting for the facility is tried again. */
    public static void load(Env env, ServerLevel ow, MineBook.Cfg c, String account, java.util.UUID actor, MineSites.Site site, List<ItemStack> load,
                            List<Claim> claims, boolean record) {
        if (!load.isEmpty()) {
            c.last.clear();
            for (ItemStack s : load) c.last.merge(Prices.idOf(s.getItem()), s.getCount(), Integer::sum);
            c.lastAt = env.now();
        }
        Map<String, Integer> sell = new LinkedHashMap<>();
        for (ItemStack s : load) {
            String id = Prices.idOf(s.getItem());
            if (c.mode(id) == MineBook.SELL) sell.merge(id, s.getCount(), Integer::sum);
            else if (c.mode(id) == MineBook.DELIVER && c.deliverRoute(id) != null) c.owed.merge(id, s.getCount(), Integer::sum);
            // stone, coal and gems are not for the mill: they stay
            else if (c.mode(id) == MineBook.MILL && MillShip.millable(id)) c.toMill.merge(id, s.getCount(), Integer::sum);
        }
        c.owed.keySet().removeIf(id -> c.mode(id) != MineBook.DELIVER || c.deliverRoute(id) == null);
        c.note = "";
        if (!sell.isEmpty()) {
            long money = sell(env, account, site, sell, record);
            if (money > 0) c.note = "Last load sold for " + Money.fmt(money) + ".";
            if (record) net.indcomplex.hq.my.PlaceBook.take(env.server, "mine:" + c.pad, money);
        }
        if (!c.owed.isEmpty()) {
            String said = deliver(env, ow, c, account, actor, site, c.owed, claims);
            c.note = c.note.isEmpty() ? said : c.note + " " + said;
        }
        c.toMill.keySet().removeIf(id -> c.mode(id) != MineBook.MILL || !MillShip.millable(id));
        Map<String, Integer> there = stock(env, account, site);
        c.toMill.replaceAll((k, v) -> Math.min(v, there.getOrDefault(k, 0)));
        c.toMill.values().removeIf(v -> v <= 0);
        if (!c.toMill.isEmpty()) {
            String said = MillShip.send(env, ow, c, account, actor, site, c.toMill, -1).say();
            c.note = c.note.isEmpty() ? said : c.note + " " + said;
        }
    }
}
