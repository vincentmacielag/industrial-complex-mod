/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import net.indcomplex.chips.FabCrew;
import net.indcomplex.chips.FabRole;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.DeskData.Desk;
import net.indcomplex.hq.my.DeskData.Keep;
import net.indcomplex.manage.Away;
import net.indcomplex.manage.Crew;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.metals.SmeltRecipe;
import net.indcomplex.metals.SmelterBlockEntity;
import net.indcomplex.metals.Smelters;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.progress.Research;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.ShipCrateBE;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

import java.util.*;

/**
 * 040 parity2: the ingot mill. Ingots come out of furnaces, not off a machine with orders, so the desk of the place runs them: the
 * Furnace Operator loads ore and fuel from the chests by the furnace and takes the ingots out, the buyer fills those chests.
 * Items only move chest to furnace to crate or chest.
 */
final class Ingots {
    private Ingots() {}

    static final int LOT = 16;
    private static final int REACH = 5;

    static boolean on() { return Lanes.on("parity2"); }

    private static String id(SmeltRecipe r) { return Prices.idOf(r.output().get()); }
    private static boolean ingot(SmeltRecipe r) { return Prices.path(id(r)).endsWith("_ingot"); }

    /** Something a furnace can make for sale. */
    static boolean makes(Item i) { return on() && Smelters.ALL.stream().anyMatch(r -> ingot(r) && r.output().get() == i); }

    /** The ingots the furnaces on this land can make, in the order of the recipes. */
    static List<String> products(List<ShopRegistry.Rec> furnaces) {
        Set<String> kinds = new HashSet<>(), out = new LinkedHashSet<>();
        for (ShopRegistry.Rec r : furnaces) kinds.add(r.snap.getString("type"));
        for (SmeltRecipe r : Smelters.ALL) if (ingot(r) && kinds.contains(r.furnace().display)) out.add(id(r));
        return new ArrayList<>(out);
    }

    private static boolean here(ServerLevel ow, Claim home, BlockPos at) {
        Claim c = PropertyData.get(ow).claimAt(at.getX(), at.getZ());
        return c != null && Objects.equals(c.owner, home.owner) && Objects.equals(c.biz, home.biz);
    }

    private static List<SmelterBlockEntity> furnaces(MinecraftServer s, Desk d, Claim home) {
        List<SmelterBlockEntity> out = new ArrayList<>();
        ServerLevel ow = s.overworld();
        for (ShopRegistry.Rec r : FabCrew.machines(s, FabRole.Plant.INGOT, d.box[0], d.box[1], d.box[2], d.box[3]))
            if (ow.isLoaded(r.pos) && here(ow, home, r.pos) && ow.getBlockEntity(r.pos) instanceof SmelterBlockEntity f && f.handler() != null) out.add(f);
        return out;
    }

    /** The chests and barrels by the furnaces, on the same land. */
    private static List<Container> chests(ServerLevel ow, Claim home, List<SmelterBlockEntity> furnaces) {
        Map<BlockPos, Container> out = new LinkedHashMap<>();
        for (SmelterBlockEntity f : furnaces)
            for (BlockPos b : BlockPos.betweenClosed(f.getBlockPos().offset(-REACH, -1, -REACH), f.getBlockPos().offset(REACH, 2, REACH)))
                if (ChunkGate.has(ow, b) && (ow.getBlockEntity(b) instanceof ChestBlockEntity || ow.getBlockEntity(b) instanceof BarrelBlockEntity)
                        && ow.getBlockEntity(b) instanceof RandomizableContainerBlockEntity k && k.getLootTable() == null && here(ow, home, b)) out.putIfAbsent(b.immutable(), k);
        return new ArrayList<>(out.values());
    }

    private static int count(List<Container> all, Item item) {
        int n = 0;
        for (Container k : all) for (int i = 0; i < k.getContainerSize(); i++) if (k.getItem(i).is(item)) n += k.getItem(i).getCount();
        return n;
    }

    /** Moves up to n of the item out of the chests; what came out is one stack. */
    private static ItemStack take(List<Container> all, Item item, int n) {
        ItemStack out = ItemStack.EMPTY;
        for (Container k : all) for (int i = 0; i < k.getContainerSize() && out.getCount() < n; i++) {
            ItemStack s = k.getItem(i);
            if (!s.is(item) || !out.isEmpty() && !ItemStack.isSameItemSameComponents(out, s)) continue;
            ItemStack got = k.removeItem(i, n - out.getCount());
            if (out.isEmpty()) out = got; else out.grow(got.getCount());
            k.setChanged();
        }
        return out;
    }

    /** Puts it away; what found no room comes back. */
    private static ItemStack put(List<Container> all, ItemStack what) {
        ItemStack left = what.copy();
        for (boolean empty : new boolean[]{false, true}) for (Container k : all) for (int i = 0; i < k.getContainerSize() && !left.isEmpty(); i++) {
            ItemStack s = k.getItem(i);
            if (empty != s.isEmpty() || !s.isEmpty() && !ItemStack.isSameItemSameComponents(s, left) || !k.canPlaceItem(i, left)) continue;
            int n = Math.min(left.getCount(), left.getMaxStackSize() - s.getCount());
            if (n <= 0) continue;
            ItemStack now = left.copyWithCount(s.getCount() + n);
            k.setItem(i, now);
            left.shrink(n);
            k.setChanged();
        }
        return left;
    }

    private static int free(List<Container> all) {
        int n = 0;
        for (Container k : all) for (int i = 0; i < k.getContainerSize(); i++) if (k.getItem(i).isEmpty()) n++;
        return n;
    }

    /** One item type per input of the recipe: of the kinds allowed, what the chests hold most of. */
    private static Map<Item, Integer> pick(SmeltRecipe r, List<Container> chests) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (SmeltRecipe.In in : r.inputs()) {
            Item best = in.items().stream().max(Comparator.comparingInt(i -> count(chests, i))).orElse(null);
            if (best != null) out.merge(best, in.count, Integer::sum);
        }
        return out;
    }

    /** Would the furnace make something else out of these? It takes the first recipe that fits. */
    private static boolean other(SmeltRecipe r, Map<Item, Integer> in) {
        for (SmeltRecipe x : Smelters.forKind(r.furnace())) {
            if (x == r) return false;
            if (x.output().get() != r.output().get() && x.inputs().stream().allMatch(i -> in.keySet().stream().anyMatch(i.items()::contains))) return true;
        }
        return false;
    }

    /** What is there of it: in the crate, in the chests, and in the furnaces. */
    private static int have(Desk d, String id, List<SmelterBlockEntity> furnaces) {
        int n = d.goods().getOrDefault(id, 0) + d.stock().getOrDefault(id, 0);
        for (SmelterBlockEntity f : furnaces) {
            ItemStack out = f.items.getStackInSlot(SmelterBlockEntity.OUT);
            if (Prices.idOf(out.getItem()).equals(id)) n += out.getCount();
            List<SmeltRecipe> rs = Smelters.forKind(f.kind());
            if (f.units > 0 && f.active >= 0 && f.active < rs.size() && id(rs.get(f.active)).equals(id)) n += f.units * rs.get(f.active).outCount();
        }
        return n;
    }

    private static boolean emptyInputs(SmelterBlockEntity f) {
        for (int i = 0; i < 3; i++) if (!f.items.getStackInSlot(SmelterBlockEntity.IN0 + i).isEmpty()) return false;
        return true;
    }

    private static boolean fuelled(SmelterBlockEntity f) { return f.grid() || f.heat >= f.kind().heatPerUnit || !f.items.getStackInSlot(SmelterBlockEntity.FUEL).isEmpty(); }

    private static ServerPlayer boss(MinecraftServer s, Claim c) {
        if (net.indcomplex.power.PowerBiz.forCheck != null) return net.indcomplex.power.PowerBiz.forCheck;
        String account = Places.accountOf(c.biz, c.owner);
        ServerPlayer on = Roster.api.boss(s, account);
        return on != null ? on : Away.onShift(s, account) ? Away.standIn(s, c.owner) : null;
    }

    /** One turn (5 s) of the furnaces of this place. */
    static void work(MinecraftServer s, Desk d, Claim home, boolean buyTurn) {
        if (!on()) return;
        List<Keep> keep = d.keep.values().stream().filter(k -> Prices.item(k.item) != null && makes(Prices.item(k.item)) && Crew.role(s, Places.accountOf(home.biz, home.owner), k.who) >= net.indcomplex.business.BizData.PARTNER).toList();
        if (keep.isEmpty()) { d.melt = "Nothing picked: choose an ingot on Make and sell"; return; }
        if (!PlantDesk.hired(s, d, r -> r == FabRole.ING_FURNACE, null)) { d.melt = "No Furnace Operator hired"; return; }
        ServerPlayer boss = boss(s, home);
        if (boss == null) { d.melt = "Stands still while you are away: a Manager keeps it going on his shift"; return; }
        ServerLevel ow = s.overworld();
        List<SmelterBlockEntity> all = furnaces(s, d, home);
        if (all.isEmpty()) { d.melt = "No furnace of yours is loaded here"; return; }
        List<Container> chests = chests(ow, home, all), out = new ArrayList<>();
        if (chests.isEmpty()) { d.melt = "Put a chest within " + REACH + " blocks of the furnace, for ore and fuel"; return; }
        for (long k : d.crates.keySet()) {
            BlockPos at = BlockPos.of(k);
            if (ow.isLoaded(at) && ow.getBlockEntity(at) instanceof ShipCrateBE crate && here(ow, home, at) && PlantDesk.ours(s, crate, home)) out.add(crate);
        }
        out.addAll(chests);
        String said = "", short_ = "";
        boolean moved = false, busy = false, below = false;
        for (SmelterBlockEntity f : all) {
            ItemStack done = f.items.getStackInSlot(SmelterBlockEntity.OUT);
            if (!done.isEmpty() && makes(done.getItem())) {   // also an ingot no longer picked: it would block the furnace
                ItemStack rest = put(out, done);
                if (rest.getCount() != done.getCount()) { f.items.setStackInSlot(SmelterBlockEntity.OUT, rest); moved = true; }
                if (!rest.isEmpty()) { said = "The shipping crate and the chests are full"; continue; }
            }
        }
        if (moved) PlantDesk.scan(s, d);
        for (SmelterBlockEntity f : all) {
            if (f.units > 0) { busy = true; if (!said.startsWith("Melting")) said = "Melting " + (f.active >= 0 && f.active < Smelters.forKind(f.kind()).size() ? Prices.nice(id(Smelters.forKind(f.kind()).get(f.active))) : "metal"); continue; }
            boolean loaded = !emptyInputs(f);
            if (!loaded) {
                for (Keep k : keep) {
                    int have = have(d, k.item, all);
                    if (have >= k.limit) continue;
                    boolean can = false;
                    for (SmeltRecipe r : Smelters.forKind(f.kind())) {
                        if (!id(r).equals(k.item)) continue;
                        if (!Research.mayMelt(s, k.who, r.id())) { short_ = Prices.nice(k.item) + " needs its research first"; continue; }
                        can = below = true;
                        Map<Item, Integer> in = pick(r, chests);
                        int units = Math.min(f.kind().batch, (k.limit - have + r.outCount() - 1) / r.outCount());
                        for (var e : in.entrySet()) units = Math.min(units, Math.min(64, count(chests, e.getKey())) / e.getValue());
                        if (units <= 0 || in.size() > 3 || other(r, in)) {
                            if (units <= 0) short_ = "Put " + words(r) + " in a chest by the furnace";
                            continue;
                        }
                        int slot = SmelterBlockEntity.IN0;
                        for (var e : in.entrySet()) f.items.setStackInSlot(slot++, take(chests, e.getKey(), e.getValue() * units));
                        f.worksFor(k.who);
                        loaded = true;
                        break;
                    }
                    if (loaded || !can) { if (loaded) break; }
                }
            }
            if (loaded && !fuelled(f)) {
                for (Item fuel : List.of(Items.COAL, Items.CHARCOAL)) {
                    ItemStack got = f.items.getStackInSlot(SmelterBlockEntity.FUEL).isEmpty() ? take(chests, fuel, 8) : ItemStack.EMPTY;
                    if (!got.isEmpty()) f.items.setStackInSlot(SmelterBlockEntity.FUEL, got);
                }
                if (!fuelled(f)) short_ = "The furnace has no fuel or power: put coal in a chest by it";
            }
            if (loaded && fuelled(f)) busy = true;
        }
        if (buyTurn && d.budget > 0 && PlantDesk.hired(s, d, r -> r == FabRole.ING_BUYER, null)) {
            long day = Bank.day(s);
            if (d.spentDay != day) { d.spentDay = day; d.spent = 0; }
            for (Keep k : keep) if (have(d, k.item, all) < k.limit) {
                Buy b = need(s, boss, home, k.item, all, chests);
                if (b == null || b.items.isEmpty()) continue;
                String why = b.why.isEmpty() ? pay(s, d, home, b, chests, d.budget - d.spent) : b.why;
                d.why = why == null ? "" : why;
                if (why == null) { d.spent += b.price; short_ = ""; break; }
            }
        }
        d.melt = !short_.isEmpty() && !busy ? short_ : said.isEmpty() ? below || busy ? "Loading the furnace" : "Stock is full" : said;
    }

    private static String words(SmeltRecipe r) {
        List<String> out = new ArrayList<>();
        for (SmeltRecipe.In in : r.inputs()) out.add(Prices.nice(Prices.idOf(in.items().get(0))));
        return String.join(" and ", out);
    }

    // ------------------------------------------------------------------ buying ore and fuel
    /** What one load of this ingot still needs, and what it costs; why = it cannot be bought. */
    record Buy(Map<Item, Integer> items, long price, String why) {}

    private static Buy need(MinecraftServer s, ServerPlayer boss, Claim home, String item, List<SmelterBlockEntity> all, List<Container> chests) {
        Buy best = null;
        for (SmelterBlockEntity f : all) for (SmeltRecipe r : Smelters.forKind(f.kind())) {
            if (!id(r).equals(item) || !Research.mayMelt(s, home.owner, r.id()) && !Research.mayMelt(s, boss.getUUID(), r.id())) continue;
            Map<Item, Integer> miss = new LinkedHashMap<>(), full = new LinkedHashMap<>();
            long price = 0;
            String why = "";
            for (SmeltRecipe.In in : r.inputs()) {
                int want = Math.min(64, in.count * Math.min(LOT, f.kind().batch));
                Item kind = null;
                long cost = Long.MAX_VALUE;
                int miss_ = 0;
                for (Item i : in.items()) {
                    int lack = Math.max(0, want - count(chests, i));
                    Supplies.Quote q = lack == 0 ? null : Supplies.quote(boss, home.owner, i, lack);
                    long c = lack == 0 ? 0 : q == null ? Long.MAX_VALUE : q.price();
                    if (c < cost) { kind = i; cost = c; miss_ = lack; }
                }
                if (kind == null) { why = Supplies.why(s, in.items().get(0)); break; }
                full.merge(kind, in.count, Integer::sum);
                if (miss_ > 0) { miss.merge(kind, miss_, Integer::sum); price += cost; }
            }
            if (why.isEmpty() && other(r, full)) continue;
            boolean cold = !fuelled(f);
            if (why.isEmpty() && cold && count(chests, Items.CHARCOAL) + count(chests, Items.COAL) < 8) {
                Supplies.Quote q = Supplies.quote(boss, home.owner, Items.COAL, 8);
                if (q != null) { miss.merge(Items.COAL, 8, Integer::sum); price += q.price(); } else why = Supplies.why(s, Items.COAL);
            }
            Buy b = new Buy(miss, price, why);
            if (best == null || !best.why.isEmpty() && why.isEmpty() || why.isEmpty() && price < best.price) best = b;
        }
        return best;
    }

    /** Pays and puts it in the chests; null = done, else why not (then nothing was paid). */
    private static String pay(MinecraftServer s, Desk d, Claim home, Buy b, List<Container> chests, long most) {
        if (b.price > most) return "One load costs " + Money.fmt(b.price) + ", that is over the day's amount";
        int slots = 0;
        for (var e : b.items.entrySet()) slots += (e.getValue() + e.getKey().getDefaultMaxStackSize() - 1) / e.getKey().getDefaultMaxStackSize();
        if (free(chests) < slots) return "The chests by the furnace are full";
        if (!Crew.debit(s, Places.accountOf(home.biz, home.owner), b.price, "Ore and fuel for the ingot mill")) return "Not enough money for ore: " + Money.fmt(b.price);
        d.bought += b.price;
        for (var e : b.items.entrySet()) for (int n = e.getValue(); n > 0; ) {
            int now = Math.min(n, e.getKey().getDefaultMaxStackSize());
            put(chests, new ItemStack(e.getKey(), now));
            n -= now;
        }
        PlantDesk.scan(s, d);
        return null;
    }

    static Buy ask(ServerPlayer p, Desk d, Claim home, String item) {
        List<SmelterBlockEntity> all = furnaces(p.server, d, home);
        if (all.isEmpty() && home != null) {
            net.indcomplex.core.ChunkGate.loadBriefly(p.server.overworld(), home.center(64));
            all = furnaces(p.server, d, home);
        }
        List<Container> chests = chests(p.server.overworld(), home, all);
        if (all.isEmpty()) return new Buy(Map.of(), 0, "Go to the furnace first: it is not loaded.");
        if (chests.isEmpty()) return new Buy(Map.of(), 0, "Put a chest within " + REACH + " blocks of the furnace first.");
        return need(p.server, p, home, item, all, chests);
    }

    static String buy(ServerPlayer p, Desk d, Claim home, String item, long shown) {
        Buy b = ask(p, d, home, item);
        if (b == null) return "That is not made here.";
        if (!b.why.isEmpty()) return b.why;
        if (b.items.isEmpty()) return "The chests hold enough for a load.";
        if (b.price > shown) return "The price changed to " + Money.fmt(b.price) + ". Look at the page again.";
        return pay(p.server, d, home, b, chests(p.server.overworld(), home, furnaces(p.server, d, home)), Long.MAX_VALUE);
    }

    static String status(IndustrialNpc n) {
        if (n.level().getServer() == null) return "";
        for (Desk d : DeskData.get(n.level().getServer()).desks) if (FabCrew.worksAt(n, d.box[0], d.box[1], d.box[2], d.box[3])) {
            FabRole r = FabRole.of(n.role());
            if (d.paused) return "Paused";
            if (r == FabRole.ING_BUYER) return d.budget == 0 ? "Waiting: set an amount for buying on Make and sell" : d.why.isEmpty() ? "Buys ore and coal when the chests run low" : "Waiting: " + d.why;
            if (r == FabRole.ING_HANDLER) return !d.handler ? "Waiting: switch on Let the clerk sell on Make and sell" : d.tick.isEmpty() ? "Waiting: tick the ingots he may sell" : "Sells the ticked ingots from the crate";
            return d.melt.isEmpty() ? "Waiting: pick an ingot on Make and sell" : d.melt.startsWith("Melting") ? "Making: " + d.melt.substring(8) : "Waiting: " + d.melt;
        }
        return "Waiting: open Make and sell once and pick an ingot";
    }
}
