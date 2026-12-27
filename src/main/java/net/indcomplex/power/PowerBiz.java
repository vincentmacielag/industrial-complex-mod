/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Lanes;
import net.indcomplex.datacenter.Hosting;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.hq.my.PlaceBook;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Away;
import net.indcomplex.manage.AwayCap;
import net.indcomplex.manage.Crew;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.power.SiteData;
import net.indcomplex.turnkey.power.SiteKw;
import net.indcomplex.turnkey.power.SitePower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class PowerBiz extends SavedData {
    /** Dollars for one kW over a real hour; below what town power costs, so buying power to sell it never pays. */
    public static final int PAY = 50;
    public static final int MOST = 600;
    public static final long[] BUDGETS = {0, 1_000, 5_000, 25_000};
    private static final int MINUTE = 1200, REACH = 5;
    /** What an operator may burn: fuel, never somebody's tools or furniture. */
    private static final List<String> FUELS = List.of("minecraft:coal", "minecraft:charcoal", "minecraft:coal_block", "indcomplex:fuel_barrel", "indcomplex:jet_fuel_barrel",
            "indcomplex:reactor_fuel_assembly", "indcomplex:fusion_fuel_cell");

    public static final class Conf {
        public boolean paused;
        String who = "";
        public long budget, spent, spentDay, bought, sold;
        double due;
        /** What went out in the last minute, and why nothing did; not saved. */
        public transient int kw;
        public transient String why = "", fuel = "";
    }

    /** Position -> tier of every generator seen on somebody's land. */
    private final Map<Long, Integer> gens = new LinkedHashMap<>();
    private final Map<String, Conf> conf = new HashMap<>();

    public static boolean on() { return Lanes.on("parity2") && Lanes.on("manage"); }

    public static PowerBiz get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(PowerBiz::new, PowerBiz::load), "indc_power_biz");
    }

    /** Sold land starts afresh: the new owner never buys fuel by the old one's setting. */
    public Conf of(Claim c) {
        Conf k = conf.get(TownPower.key(c));
        if (k == null || !k.who.equals(account(c))) { k = new Conf(); k.who = account(c); conf.put(TownPower.key(c), k); setDirty(); }
        return k;
    }

    /** The generators on this property (the small portable one feeds nobody else), loaded or not. */
    public List<BlockPos> on(Claim c) {
        List<BlockPos> out = new ArrayList<>();
        for (var e : gens.entrySet()) if (e.getValue() > 0 && c.contains(BlockPos.getX(e.getKey()), BlockPos.getZ(e.getKey()))) out.add(BlockPos.of(e.getKey()));
        return out;
    }

    /** 043: every steam turbine seen on somebody's land, loaded or not. */
    List<BlockPos> turbines() {
        List<BlockPos> out = new ArrayList<>();
        gens.forEach((k, tier) -> { if (tier == Gen.STEAM.ordinal()) out.add(BlockPos.of(k)); });
        return out;
    }

    public boolean any() { return !gens.isEmpty(); }

    // ------------------------------------------------------------------ by itself
    public static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 200 != 137 || !on()) return;
        PowerBiz d = get(s);
        ServerLevel ow = s.overworld();
        for (var g : PowerGrid.gensOf(ow)) {
            Integer was = d.gens.put(g.pos().asLong(), g.tier());
            if (was == null || was != g.tier()) d.setDirty();
        }
        if (d.gens.keySet().removeIf(k -> ow.isLoaded(BlockPos.of(k)) && !(ow.getBlockEntity(BlockPos.of(k)) instanceof GeneratorBE))) d.setDirty();
        if (d.gens.isEmpty()) return;
        Map<Claim, List<BlockPos>> by = new LinkedHashMap<>();
        for (var e : d.gens.entrySet()) {
            if (e.getValue() == 0) continue;
            Claim c = PropertyData.get(ow).claimAt(BlockPos.getX(e.getKey()), BlockPos.getZ(e.getKey()));
            if (c != null && c.owner != null) by.computeIfAbsent(c, k -> new ArrayList<>()).add(BlockPos.of(e.getKey()));
        }
        by.forEach((c, at) -> d.refuel(s, c, at));
        if (t % MINUTE == 137) d.sell(s, by);
    }

    /** Set only by the self-check, whose owner is in no player list. */
    public static ServerPlayer forCheck;

    private static String account(Claim c) { return Away.of(c.owner, c.biz); }

    /** Somebody of the owner side who may act now, else null. */
    private static ServerPlayer boss(MinecraftServer s, Claim c) {
        if (forCheck != null) return forCheck;
        ServerPlayer on = Roster.api.boss(s, account(c));
        return on != null ? on : Away.onShift(s, account(c)) ? Away.standIn(s, c.owner) : null;
    }

    private void refuel(MinecraftServer s, Claim c, List<BlockPos> at) {
        String account = account(c);
        Conf k = of(c);
        boolean operator = Roster.api.count(s, account, StaffRole.POWER_OPERATOR) > 0, buyer = Roster.api.count(s, account, StaffRole.FUEL_BUYER) > 0 && k.budget > 0 && !k.paused;
        if (!operator && !buyer) return;
        ServerPlayer boss = boss(s, c);
        if (boss == null) return;
        ServerLevel ow = s.overworld();
        long day = Bank.day(s);
        if (k.spentDay != day) { k.spentDay = day; k.spent = 0; setDirty(); }
        for (BlockPos pos : at) {
            if (!ow.isLoaded(pos) || !(ow.getBlockEntity(pos) instanceof GeneratorBE be) || be.gen.free || !be.enabled) continue;
            if (be.gen == Gen.STEAM && operator && be.water < be.gen.cap / 2) { be.addFuel(ItemStack.EMPTY, true); be.setChanged(); }
            if (be.fuel >= be.gen.cap / 4) continue;
            if (operator && fromChests(ow, c, be)) continue;
            if (!buyer) continue;
            Fill f = fill(boss, c, be);
            if (f == null) { k.fuel = "No shop sells fuel for it today"; continue; }
            long room = k.budget - k.spent;
            if (f.price > room && f.n > 1) f = fill(boss, c, be, (int) Math.max(1, f.n * Math.max(0, room) / f.price));
            if (f == null || f.price > room) { k.fuel = "The day's amount for fuel is used up"; continue; }
            if (!Crew.debit(s, account, f.price, "Fuel for a generator")) { k.fuel = "Not enough money for fuel: " + Money.fmt(f.price); continue; }
            be.addFuel(new ItemStack(f.item, f.n), false);
            be.setChanged();
            k.fuel = "";
            k.spent += f.price; k.bought += f.price;
            setDirty();
        }
    }

    private static boolean fromChests(ServerLevel ow, Claim c, GeneratorBE be) {
        BlockPos p = be.getBlockPos();
        boolean any = false;
        for (BlockPos b : BlockPos.betweenClosed(p.offset(-REACH, -1, -REACH), p.offset(REACH, 2, REACH))) {
            if (!c.contains(b.getX(), b.getZ()) || !ow.isLoaded(b)) continue;
            var e = ow.getBlockEntity(b);
            if (!(e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity) || e instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) continue;
            Container k = (Container) e;
            for (int i = 0; i < k.getContainerSize(); i++) {
                ItemStack s = k.getItem(i);
                int per = s.isEmpty() || !FUELS.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()) ? 0 : be.gen.burnTicks(s);
                int n = per <= 0 ? 0 : Math.min(s.getCount(), (be.gen.cap - be.fuel) / per);   // only whole pieces that fit
                if (n <= 0) continue;
                int used = be.addFuel(s.copyWithCount(n), false);
                if (used <= 0) continue;
                k.removeItem(i, used);
                k.setChanged();
                be.setChanged();
                any = true;
            }
        }
        return any;
    }

    // ------------------------------------------------------------------ buying fuel
    /** n pieces of this fuel fit into the tank and cost this much. */
    public record Fill(Item item, int n, long price) {}

    /** The cheapest full tank for this generator, null = full, free, or nobody sells fuel for it. */
    public static Fill fill(ServerPlayer who, Claim c, GeneratorBE be) { return fill(who, c, be, 64); }

    private static Fill fill(ServerPlayer who, Claim c, GeneratorBE be, int most) {
        Fill best = null;
        double each = 0;
        for (String id : FUELS) {
            Item i = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            int per = be.gen.burnTicks(new ItemStack(i)), n = per <= 0 ? 0 : Math.min(most, (be.gen.cap - be.fuel) / per);
            if (n <= 0) continue;
            Supplies.Quote q = Supplies.quote(who, c.owner, i, n);
            if (q == null) continue;
            double tick = q.price() / (double) (per * (long) n);
            if (best == null || tick < each) { best = new Fill(i, n, q.price()); each = tick; }
        }
        return best;
    }

    /** By hand from the page: null = done, else why not. */
    public static String refill(ServerPlayer p, Claim c, BlockPos pos, long shown) {
        ServerLevel ow = p.server.overworld();
        ow.getChunk(pos);
        if (!c.contains(pos.getX(), pos.getZ()) || !(ow.getBlockEntity(pos) instanceof GeneratorBE be)) return "That generator is gone.";
        SitePower.before(ow, be);   // the time nobody saw it is burnt first
        SitePower.after(ow, be);    // and written down, so it is not burnt again when nothing is bought
        if (be.gen == Gen.STEAM && be.water < 12000) be.addFuel(ItemStack.EMPTY, true);
        Fill f = fill(p, c, be);
        if (f == null) return be.gen.free ? "It needs no fuel." : (be.gen.cap - be.fuel) * 4 < be.gen.cap ? "The tank is full." : "No shop sells fuel for it today.";
        if (f.price > shown) return "It costs " + Money.fmt(f.price) + " now. Look at the page again.";
        if (!Crew.debit(p.server, account(c), f.price, "Fuel for a generator")) return "You need " + Money.fmt(f.price) + ".";
        be.addFuel(new ItemStack(f.item, f.n), false);
        be.setChanged();
        SitePower.after(ow, be);
        PowerBiz d = get(p.server);
        d.of(c).bought += f.price;
        d.setDirty();
        return null;
    }

    public static String turn(ServerPlayer p, Claim c, BlockPos pos, boolean on) {
        ServerLevel ow = p.server.overworld();
        ow.getChunk(pos);
        if (!c.contains(pos.getX(), pos.getZ()) || !(ow.getBlockEntity(pos) instanceof GeneratorBE be)) return "That generator is gone.";
        SitePower.before(ow, be);
        be.enabled = on;
        if (!on && be.running) { be.running = false; PowerGrid.genChanged(ow, be); }   // now, not at its next tick: else it is still paid for
        be.setChanged();
        SitePower.after(ow, be);
        be.sync();
        return null;
    }

    // ------------------------------------------------------------------ selling
    /** kW the generators of each property make that nothing uses. */
    private Map<Claim, Integer> spare(MinecraftServer s, Map<Claim, List<BlockPos>> by) {
        ServerLevel ow = s.overworld();
        Map<Claim, Integer> out = new LinkedHashMap<>();
        Set<BlockPos> sites = new HashSet<>();
        Set<Claim> first = new HashSet<>();
        joined.clear();
        Set<Long> seen = new HashSet<>();
        Map<UUID, Double> own = new HashMap<>();   // data centers that run on their owner's generators
        Hosting.sites(s).values().forEach(l -> l.forEach(x -> {
            Claim c = x.generator && x.load > 0 ? PropertyData.get(ow).claimAt(BlockPos.getX(x.key), BlockPos.getZ(x.key)) : null;
            if (c != null && c.owner != null) own.merge(c.owner, x.load, Double::sum);
        }));
        by.forEach((c, at) -> {
            int kw = 0;
            Map<BlockPos, Integer> loose = new LinkedHashMap<>();
            for (BlockPos pos : at) {
                if (SiteData.get(ow).gens.containsKey(pos.asLong())) {   // part of a site: its record knows what the whole site uses
                    BlockPos key = SitePower.siteKey(ow, pos);
                    if (key != null && sites.add(key)) { kw += SitePower.spare(ow, pos); first.add(c); }
                    else if (key != null && !first.contains(c)) joined.add(c);
                } else if (ow.isLoaded(pos) && ow.getBlockEntity(pos) instanceof GeneratorBE be && be.running) {
                    kw += SiteKw.supply(be.gen.ordinal(), ow, pos);
                    loose.put(pos, be.range());
                }
            }
            for (var g : loose.entrySet()) {   // every machine in its range is fed first
                BlockPos p = g.getKey();
                int r = g.getValue();
                for (int x = p.getX() - r >> 4; x <= p.getX() + r >> 4; x++) for (int z = p.getZ() - r >> 4; z <= p.getZ() + r >> 4; z++) {
                    var ch = ow.getChunkSource().getChunkNow(x, z);
                    if (ch != null) for (var e : ch.getBlockEntities().entrySet())
                        if (e.getKey().distSqr(p) <= (double) r * r && seen.add(e.getKey().asLong())) kw -= SiteKw.of(e.getValue().getBlockState());
                }
            }
            double racks = own.getOrDefault(c.owner, 0.0), take = Math.min(racks, Math.max(0, kw));
            if (racks > 0) own.put(c.owner, racks - take);
            out.put(c, (int) Math.max(0, kw - Math.ceil(take)));
        });
        return out;
    }

    /** Properties whose spare power was counted with the one next to them this time. */
    private final Set<Claim> joined = new HashSet<>();

    private void sell(MinecraftServer s, Map<Claim, List<BlockPos>> by) {
        Map<UUID, Integer> sold = new HashMap<>();
        spare(s, by).forEach((c, kw) -> {
            Conf k = of(c);
            String account = account(c);
            k.kw = 0;
            if (k.paused) { k.why = "Paused"; return; }
            if (account.startsWith("b:") && !net.indcomplex.business.BizData.get(s).biz.containsKey(Crew.bizId(account))) { k.why = "That company is closed"; return; }
            if (Roster.api.count(s, account, StaffRole.POWER_OPERATOR) == 0) { k.why = "Nobody sells the power"; return; }
            if (boss(s, c) == null) { k.why = "Away without a Manager on shift"; return; }
            int go = Math.min(kw, MOST - sold.getOrDefault(c.owner, 0));
            if (go <= 0) { k.why = kw > 0 ? "You sell the most one owner can: " + MOST + " kW" : joined.contains(c) ? "Its power is sold together with your land next to it" : "No power is left over"; return; }
            boolean away = forCheck == null && Roster.api.boss(s, account) == null;
            double pay = go * (double) PAY / 60 * (away ? AwayCap.rate(s, account) : 1);
            if (!AwayCap.fits(s, account, (long) Math.ceil(pay))) { k.why = "The limit for work while you are away is reached"; return; }
            sold.merge(c.owner, go, Integer::sum);
            k.kw = go;
            k.why = "";
            k.due += pay;
            long whole = (long) Math.floor(k.due);
            if (whole > 0) {
                k.due -= whole;
                k.sold += whole;
                Crew.credit(s, account, whole, "Power sold to the town");
                PlaceBook.take(s, "power:" + TownPower.key(c), whole);
            }
            setDirty();
        });
    }

    /** For the self-check: a minute of selling, now. */
    public static void seen(MinecraftServer s, GeneratorBE be) { get(s).gens.put(be.getBlockPos().asLong(), be.gen.ordinal()); }
    public static void sellNow(MinecraftServer s, Claim c) { get(s).sell(s, Map.of(c, get(s).on(c))); }
    public static void refuelNow(MinecraftServer s, Claim c) { get(s).refuel(s, c, get(s).on(c)); }
    public static void forget(MinecraftServer s, Claim c) {
        PowerBiz d = get(s);
        d.on(c).forEach(p -> d.gens.remove(p.asLong()));
        d.conf.remove(TownPower.key(c));
        d.setDirty();
    }

    // ------------------------------------------------------------------ saving
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag g = new CompoundTag(), all = new CompoundTag();
        gens.forEach((p, k) -> g.putInt(Long.toString(p), k));
        conf.forEach((key, k) -> {
            CompoundTag c = new CompoundTag();
            c.putBoolean("paused", k.paused); c.putString("who", k.who);
            c.putLong("budget", k.budget); c.putLong("spent", k.spent); c.putLong("spentDay", k.spentDay); c.putLong("bought", k.bought); c.putLong("sold", k.sold);
            c.putDouble("due", k.due);
            all.put(key, c);
        });
        t.put("gens", g);
        t.put("conf", all);
        return t;
    }

    public static PowerBiz load(CompoundTag t, HolderLookup.Provider reg) {
        PowerBiz d = new PowerBiz();
        CompoundTag g = t.getCompound("gens"), all = t.getCompound("conf");
        for (String k : g.getAllKeys()) d.gens.put(Long.parseLong(k), g.getInt(k));
        for (String key : all.getAllKeys()) {
            CompoundTag c = all.getCompound(key);
            Conf k = new Conf();
            k.paused = c.getBoolean("paused"); k.who = c.getString("who");
            k.budget = c.getLong("budget"); k.spent = c.getLong("spent"); k.spentDay = c.getLong("spentDay"); k.bought = c.getLong("bought"); k.sold = c.getLong("sold");
            k.due = c.getDouble("due");
            d.conf.put(key, k);
        }
        return d;
    }
}
