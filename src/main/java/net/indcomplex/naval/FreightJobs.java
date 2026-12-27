/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.haul.HaulPay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Freight job rules: offers per port per day, loading the hold, delivery payout by distance. */
public final class FreightJobs {
    private FreightJobs() {}
    public static final int MAX_LOAD = 2048;
    private static final Item[] GOODS() { return new Item[]{Items.COAL, Items.IRON_INGOT, Items.COPPER_INGOT, Items.OAK_LOG, Items.WHEAT,
            Items.SAND, Items.COBBLESTONE, Items.REDSTONE, Items.CLAY_BALL, Items.GUNPOWDER}; }
    private static final int[] LOADS = {256, 512, 1024, 1536, 2048};

    public record Offer(Item item, int count, BlockPos dest, String destName, long reward, int distance) {}

    public static String money(long v) { return String.format(Locale.ROOT, "$%,d", v); }

    /** Find a couple of undiscovered neighbour ports once per port (cached). */
    public static void discover(ServerLevel level, NavalData data, NavalData.Port from) {
        if (from.searched) return;
        from.searched = true;
        data.setDirty();
        TagKey<Structure> tag = TagKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath("indcomplex", "port"));
        int[][] dirs = {{600, 0}, {-600, 0}, {0, 600}, {0, -600}};
        for (int[] d : dirs) {
            try {
                BlockPos at = level.findNearestMapStructure(tag, from.pos.offset(d[0], 0, d[1]), 48, true);
                if (at != null) data.add(new BlockPos(at.getX() + 8, level.getSeaLevel(), at.getZ() + 8));
            } catch (Exception ignored) {}
        }
    }

    public static List<Offer> offers(ServerLevel level, NavalData data, NavalData.Port home) {
        List<NavalData.Port> dests = new ArrayList<>();
        for (NavalData.Port p : data.ports.values()) {
            double dx = p.pos.getX() - home.pos.getX(), dz = p.pos.getZ() - home.pos.getZ();
            if (p != home && Math.sqrt(dx * dx + dz * dz) > 120) dests.add(p);
        }
        List<Offer> out = new ArrayList<>();
        if (dests.isEmpty()) return out;
        long day = net.indcomplex.core.Days.of(level);
        RandomSource r = RandomSource.create(home.pos.asLong() * 31 + day * 7919);
        Item[] goods = GOODS();
        for (int i = 0; i < 5; i++) {
            NavalData.Port d = dests.get(r.nextInt(dests.size()));
            Item item = goods[r.nextInt(goods.length)];
            int count = LOADS[r.nextInt(LOADS.length)];
            double dx = d.pos.getX() - home.pos.getX(), dz = d.pos.getZ() - home.pos.getZ();
            int dist = (int) Math.sqrt(dx * dx + dz * dz);
            out.add(new Offer(item, count, d.pos, d.name, reward(dist, count), dist));
        }
        return out;
    }

    /** $2 per block for a light load up to $10 per block for a full hold. */
    public static long reward(int dist, int count) {
        double load = Mth.clamp(count / (double) MAX_LOAD, 0.0, 1.0);
        double rate = 2.0 + 8.0 * load;
        return Math.max(150, Math.round(dist * rate / 10.0) * 10);
    }

    public static CargoFreighter nearestFreighter(ServerLevel level, BlockPos near) {
        List<CargoFreighter> all = alongside(level, near);
        return all.isEmpty() ? null : all.get(0);
    }
    private static CargoFreighter nearestFreighter(ServerLevel level, BlockPos near, ServerPlayer p) {
        for (CargoFreighter f : alongside(level, near)) if (NavyRules.mayUse(f, p)) return f;
        return null;
    }
    private static String noShip(ServerLevel level, BlockPos near, String none) {
        return nearestFreighter(level, near) == null ? none : "The freighter at this pier belongs to someone else. Bring your own alongside.";
    }

    /** every freighter at this pier, nearest first */
    private static List<CargoFreighter> alongside(ServerLevel level, BlockPos near) {
        List<CargoFreighter> all = new ArrayList<>(level.getEntitiesOfClass(CargoFreighter.class, new AABB(near).inflate(45)));
        all.sort(java.util.Comparator.comparingDouble(f -> f.distanceToSqr(near.getX(), near.getY(), near.getZ())));
        return all;
    }

    private static List<CargoFreighter> cargoShips(ServerLevel level, BlockPos kiosk, NavalData.ActiveJob j, ServerPlayer p) {
        List<CargoFreighter> all = alongside(level, kiosk);
        if (j.ship != null) all.removeIf(f -> !f.getUUID().equals(j.ship));
        else {
            all.removeIf(f -> NavalData.get(level).jobs.values().stream().anyMatch(o -> f.getUUID().equals(o.ship)) || !NavyRules.mayUse(f, p));
            all.sort(java.util.Comparator.comparing(f -> !f.hasPassenger(p)));
        }
        return all;
    }

    private static int capacity(CargoFreighter f, Item item) {
        int cap = 0;
        for (int i = 0; i < f.hold.getContainerSize(); i++) {
            ItemStack s = f.hold.getItem(i);
            if (s.isEmpty()) cap += new ItemStack(item).getMaxStackSize();
            else if (s.is(item)) cap += s.getMaxStackSize() - s.getCount();
        }
        return cap;
    }

    public static void accept(ServerPlayer p, ServerLevel level, BlockPos kiosk, NavalData data, NavalData.Port home, Offer o) {
        if (data.jobs.containsKey(p.getUUID())) { msg(p, "You already have a freight job. Deliver it or cancel it first."); return; }
        CargoFreighter f = nearestFreighter(level, kiosk, p);
        if (f == null) { msg(p, noShip(level, kiosk, "Bring a cargo freighter alongside the pier first, then take the job.")); return; }
        if (capacity(f, o.item()) < o.count()) { msg(p, "Not enough room in the freighter's hold for this load."); return; }
        int left = o.count();
        while (left > 0) {
            ItemStack s = new ItemStack(o.item(), Math.min(left, o.item().getDefaultMaxStackSize()));
            left -= s.getCount() - f.hold.addItem(s).getCount();
        }
        NavalData.ActiveJob job = new NavalData.ActiveJob(BuiltInRegistries.ITEM.getKey(o.item()).toString(), o.count(), home.pos, o.dest(), o.destName(), o.reward());
        job.ship = f.getUUID();
        data.jobs.put(p.getUUID(), job);
        data.setDirty();
        level.playSound(null, kiosk, net.minecraft.sounds.SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1f, 0.8f);
        msg(p, "Loaded " + o.count() + "x " + new ItemStack(o.item()).getHoverName().getString() + " onto your freighter. Deliver to "
                + o.destName() + " (" + o.dest().getX() + ", " + o.dest().getZ() + ") for " + money(o.reward()) + ".");
    }

    public static void deliver(ServerPlayer p, ServerLevel level, BlockPos kiosk, NavalData data) {
        NavalData.ActiveJob j = data.jobs.get(p.getUUID());
        if (j == null) return;
        double dx = j.dest.getX() - kiosk.getX(), dz = j.dest.getZ() - kiosk.getZ();
        if (Math.sqrt(dx * dx + dz * dz) > 110) { msg(p, "This is not " + j.destName + "."); return; }
        CargoFreighter f = nearestFreighter(level, kiosk, p);
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(j.item));
        for (CargoFreighter own : alongside(level, kiosk)) if (own.getUUID().equals(j.ship) && own.hold.countItem(item) >= j.count) f = own;
        if (f == null) { msg(p, noShip(level, kiosk, "Bring your freighter alongside the pier.")); return; }
        int have = f.hold.countItem(item);
        if (have < j.count) { msg(p, "Your hold only has " + have + " of " + j.count + " cargo items."); return; }
        f.hold.removeItem(item, j.count);
        Hooks.deposit.deposit(p, j.reward, "Freight delivery to " + j.destName);
        data.jobs.remove(p.getUUID());
        data.setDirty();
        level.playSound(null, kiosk, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
        level.playSound(null, kiosk, ModSounds.CONTRACT_WIN.get(), SoundSource.BLOCKS, 0.7f, 1f);
        msg(p, "Cargo delivered! +" + money(j.reward) + " paid by the " + j.destName + " harbor master.");
    }

    /**
     * What a cancel costs right now: the load goes back out of the freighter it was put on, whatever is not there is paid.
     * ship = that freighter is at this pier; back = items it gives back.
     */
    public record Cancel(boolean ship, int back, int missing, long cost) {}

    /** what this many missing cargo items cost: 1.25 x the list price, and never under the cheapest shop price */
    public static long marketCost(String itemId, int count, long day) {
        if (count <= 0) return 0;
        double list = Math.max(1, Math.max(Prices.base(itemId), Prices.vanillaValue(itemId)));
        long shop = 0;
        for (String s : Catalog.suppliers()) {
            long u = Catalog.unit(s, itemId, day, 64);
            if (u > 0 && (shop == 0 || u < shop)) shop = u;
        }
        return (long) Math.ceil(Math.max(list * HaulPay.HARBOR_MISSING, shop) * count);
    }

    public static Cancel cancelQuote(ServerPlayer p, ServerLevel level, BlockPos kiosk, NavalData.ActiveJob j) {
        List<CargoFreighter> ships = cargoShips(level, kiosk, j, p);
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(j.item));
        if (item == Items.AIR) return new Cancel(!ships.isEmpty(), 0, 0, 0);   // the item no longer exists: nothing to take or pay
        int back = 0;
        for (CargoFreighter f : ships) back += f.hold.countItem(item);
        back = Math.min(j.count, back);
        return new Cancel(!ships.isEmpty(), back, j.count - back, marketCost(j.item, j.count - back, Bank.day(level.getServer())));
    }

    public static String cancelText(Cancel q) {
        if (!q.ship()) return "The freighter you loaded is not at this pier: bring it here to give the cargo back, or if it is lost, confirm to pay "
                + money(q.cost()) + " for the whole load and end the job.";
        if (q.missing() == 0) return "Cancelling takes the " + q.back() + " cargo items back out of the freighter, and you pay nothing.";
        return "Cancelling takes back " + q.back() + " cargo items from the freighter, and you pay " + money(q.cost()) + " for the " + q.missing() + " that are missing.";
    }

    /** The confirmed cancel. Returns true when the job has ended. */
    public static boolean cancel(ServerPlayer p, ServerLevel level, BlockPos kiosk, NavalData data) {
        NavalData.ActiveJob j = data.jobs.get(p.getUUID());
        if (j == null) return false;
        Cancel q = cancelQuote(p, level, kiosk, j);
        if (q.cost() > 0 && !Bank.charge(p, q.cost(), "Harbor freight: cargo not returned")) {
            msg(p, "The job stays open because " + money(q.cost()) + " is needed for the " + q.missing()
                    + " missing cargo items: put them back on the freighter you loaded and bring it to this pier, or cancel again when the money is there.");
            return false;
        }
        List<CargoFreighter> ships = cargoShips(level, kiosk, j, p);
        data.jobs.remove(p.getUUID());
        data.setDirty();
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(j.item));
        int left = q.back();
        for (CargoFreighter f : ships) if (left > 0) left -= f.hold.removeItem(item, left);
        msg(p, "Freight job cancelled. " + (q.back() > 0 ? q.back() + " cargo items went back to the port. " : "")
                + (q.cost() > 0 ? "You paid " + money(q.cost()) + " for " + q.missing() + " missing ones." : "Nothing to pay."));
        return true;
    }

    static void msg(ServerPlayer p, String s) { p.sendSystemMessage(Component.literal("[Harbor] " + s)); }
}
