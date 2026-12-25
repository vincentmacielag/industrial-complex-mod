/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.haul;

import net.indcomplex.business.Business;
import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.CivilianCar;
import net.indcomplex.core.CompanyKind;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.law.Arrest;
import net.indcomplex.map.NationMap;
import net.indcomplex.security.Wanted;
import net.indcomplex.vehicles.Pickup;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Hauling for firms: loads the player drives himself in a pickup, van or box truck. Accept on the board (deposit),
 * drive to the pickup yard, load, drive to the drop yard, unload, get pay plus deposit back. The cargo is only a saved
 * record, never an item. Public for other modules: {@link #onDelivered}, {@link HaulPay}, {@link Firms}.
 */
public final class Haul {
    private Haul() {}

    static final int REFILL_TICKS = HaulPay.REFILL_TICKS, BOARD = HaulPay.BOARD, BOARD_SHIPPING = HaulPay.BOARD_SHIPPING,
            LOAD_TICKS = HaulPay.LOAD_TICKS, JUMP = HaulPay.JUMP;

    /** "where the loaded truck was last seen" is not known */
    private static final int UNKNOWN = Integer.MIN_VALUE;

    /** the switch of this feature (server config features.lanesOff): off = no tick and no new or running jobs, records stay */
    public static boolean on() { return Lanes.on("haul"); }
    static final String OFF = "Hauling is switched off on this server: your load and deposit are kept until it is switched on again.";

    /** a loading yard for the map screens */
    public record Place(String id, String name, int x, int z, String text) {}
    /** every yard, and this player's own pickup and drop yard with a note. Reads saved data only. Empty when switched off. */
    public static List<Place> places(ServerPlayer p) {
        List<Place> out = new ArrayList<>();
        NationMap m = NationMap.of(p.server.overworld());
        if (m == null || !on()) return out;
        HaulData.Job j = HaulData.get(p.server).active.get(p.getUUID());
        for (Firms.Yard y : Firms.yards(m)) {
            String text = "Firms load and unload here.";
            if (j != null && y.x() == j.toX && y.z() == j.toZ) text = "Deliver your load of " + j.goods.toLowerCase(Locale.ROOT) + " here.";
            else if (j != null && j.state == HaulData.TAKEN && y.x() == j.fromX && y.z() == j.fromZ) text = "Pick up your load of " + j.goods.toLowerCase(Locale.ROOT) + " here.";
            out.add(new Place("haul_" + y.site(), y.name(), y.x(), y.z(), text));
        }
        return out;
    }

    /** called after a load was delivered and paid: (the player who unloaded, the finished job) */
    public static final List<BiConsumer<ServerPlayer, HaulData.Job>> onDelivered = new ArrayList<>();

    // ---- test seams (the self-check uses a stand-in player that cannot really sit in a truck)
    static ServerPlayer bot;
    static Function<ServerPlayer, Entity> seat = p -> { Entity v = p.getVehicle(); return v != null && v.getControllingPassenger() == p ? v : null; };

    static ServerPlayer find(MinecraftServer s, UUID id) {
        if (id == null) return null;
        if (bot != null && bot.getUUID().equals(id)) return bot;
        return s.getPlayerList().getPlayer(id);
    }

    /** what is remembered about a loaded vehicle between ticks (not saved) */
    private static final class Track {
        long tick = -2;
        float health;
        final double[] x = new double[16], z = new double[16];
        int n, cooldown;
    }
    private record Pending(int jobId, boolean unload, UUID vehicle, int left, double x, double z) {}
    private static final Map<UUID, Track> TRACKS = new HashMap<>();        // by job owner
    private static final Map<UUID, Pending> PENDING = new HashMap<>();      // by the player loading or unloading
    private static final Set<String> HINTED = new HashSet<>();

    public static void init(IEventBus modBus) {
        modBus.addListener(HaulNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(Haul::onLeave);
        NeoForge.EVENT_BUS.addListener(Haul::commands);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { TRACKS.clear(); PENDING.clear(); HINTED.clear(); bot = null; });
        net.indcomplex.core.Checks.add("haul", HaulCheck::run);
    }

    // ------------------------------------------------------------------ small helpers
    static void say(ServerPlayer p, String msg, ChatFormatting c) { p.sendSystemMessage(Component.literal("[Hauling] " + msg).withStyle(c)); }
    private static void tell(MinecraftServer s, UUID id, String msg, ChatFormatting c) { ServerPlayer p = find(s, id); if (p != null) say(p, msg, c); }

    static boolean member(HaulData.Job j, UUID u) {
        return u.equals(j.owner) || !j.bizId.isEmpty() && Business.isMember(j.bizId, u) || Business.sameBiz(j.owner, u);
    }
    static HaulData.Job jobFor(ServerPlayer p) {
        HaulData d = HaulData.get(p.server);
        HaulData.Job j = d.active.get(p.getUUID());
        Entity v = seat.apply(p);
        if (v != null) for (HaulData.Job o : d.active.values()) if (v.getUUID().equals(o.vehicle) && member(o, p.getUUID())) return o;
        if (j != null) return j;
        for (HaulData.Job o : d.active.values()) if (member(o, p.getUUID())) return o;
        return null;
    }

    /** tonnes this vehicle carries; 0 = not a hauling vehicle */
    public static int capacity(Entity v) {
        if (v instanceof CivilianCar c) return c.kind == CarKind.BOX ? HaulPay.BOX_T : c.kind == CarKind.VAN ? HaulPay.VAN_T : c.kind == CarKind.PICKUP ? HaulPay.PICKUP_T : 0;
        return v instanceof Pickup ? HaulPay.PICKUP_T : 0;
    }
    /** why this player cannot use this vehicle for a load, or null */
    static String refuseVehicle(ServerPlayer p, Entity v, int tonnes) {
        if (v == null) return "Sit in the driver seat of a pickup, van or box truck first.";
        int cap = capacity(v);
        if (cap == 0) return "Loads go on a pickup, van or box truck only.";
        VehicleBase vb = (VehicleBase) v;
        if (vb.isStolen() || vb instanceof CivilianCar c && c.hot) return "The yard will not load a stolen vehicle.";
        if (vb instanceof CivilianCar c) {
            if (c.display()) return "That is a display car.";
            if (c.locked() && !c.hasKey(p)) return "That vehicle is locked to its owner.";
        } else if (!vb.faction().isEmpty()) return "The yard will not load an army vehicle.";
        if (cap < tonnes) return "This load is " + tonnes + " t and this vehicle carries " + cap + " t: bring a " + need(tonnes) + ".";
        return null;
    }
    static String need(int tonnes) { return tonnes <= 1 ? "pickup, van or box truck" : tonnes <= 2 ? "van or box truck" : "box truck"; }

    static boolean inZone(Entity v, int x, int z) { return v.level().dimension() == Level.OVERWORLD && Math.hypot(v.getX() - x, v.getZ() - z) <= Firms.ZONE; }

    static int landOf(NationMap m, double x, double z) {
        double best = Double.MAX_VALUE; int land = m.mainLandmass();
        for (NationMap.Site s : m.sites) { double dx = s.x() - x, dz = s.z() - z, dd = dx * dx + dz * dz; if (dd < best) { best = dd; land = s.landmass(); } }
        return m.roadGroup(land);
    }

    // ------------------------------------------------------------------ board
    static int boardMax(ServerPlayer p) { return CompanyKind.is(Business.payerOf(p), "shipping") ? BOARD_SHIPPING : BOARD; }

    static List<HaulData.Job> board(ServerPlayer p) {
        NationMap m = NationMap.of(p.server.overworld());
        if (m == null) return List.of();
        List<Firms.Yard> yards = Firms.yards(m);
        return board(p, yards, landOf(m, p.getX(), p.getZ()));
    }
    static List<HaulData.Job> board(ServerPlayer p, List<Firms.Yard> yards, int land) {
        HaulData d = HaulData.get(p.server);
        String key = p.getUUID() + "|" + land;
        List<HaulData.Job> b = d.boards.get(key);
        int max = boardMax(p);
        boolean fill = b == null;
        if (b == null) b = new ArrayList<>();
        // a shipping company has 4 more places: they are filled once
        if (max == BOARD_SHIPPING && d.widened.add(key)) fill = true;
        if (fill) {
            Random rnd = new Random();
            while (b.size() < max) {
                if (!Firms.addOffer(yards, b, land, p.getX(), p.getZ(), rnd)) break;
                b.get(b.size() - 1).id = d.nextId++;
            }
            if (!b.isEmpty()) { d.boards.put(key, b); d.credit.putIfAbsent(p.getUUID(), 0); d.setDirty(); }
        }
        return b.size() > max ? b.subList(0, max) : b;
    }

    /** every second of online time counts toward one new offer */
    private static void refill(MinecraftServer s, HaulData d) {
        NationMap m = NationMap.of(s.overworld());
        if (m == null) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            Integer c = d.credit.get(p.getUUID());
            if (c == null) continue;
            int now = Math.min(REFILL_TICKS, c + 20);
            if (now >= REFILL_TICKS) {
                int land = landOf(m, p.getX(), p.getZ());
                List<HaulData.Job> b = d.boards.get(p.getUUID() + "|" + land);
                if (b != null && b.size() < boardMax(p) && Firms.addOffer(Firms.yards(m), b, land, p.getX(), p.getZ(), new Random())) {
                    b.get(b.size() - 1).id = d.nextId++;
                    now -= REFILL_TICKS;
                }
            }
            d.credit.put(p.getUUID(), now);
            d.setDirty();
        }
    }

    static void returnLoad(ServerPlayer p, List<Firms.Yard> yards, int x, int z, int capacity) {
        HaulData d = HaulData.get(p.server);
        Firms.Yard at = null;
        for (Firms.Yard y : yards) if (y.x() == x && y.z() == z) at = y;
        if (at == null) return;
        List<HaulData.Job> b = d.boards.computeIfAbsent(p.getUUID() + "|" + at.land(), k -> new ArrayList<>());
        for (HaulData.Job o : b) if (o.fromX == x && o.fromZ == z && o.tonnes <= capacity) return;
        Random rnd = new Random();
        int[] sizes = capacity >= 6 ? new int[]{2, 4, 6} : capacity >= 2 ? new int[]{1, 2} : new int[]{1};
        HaulData.Job j = Firms.offer(yards, at, sizes[rnd.nextInt(sizes.length)], rnd);
        if (j == null) return;
        j.id = d.nextId++;
        while (b.size() >= boardMax(p)) b.remove(0);
        b.add(j);
        d.credit.put(p.getUUID(), Math.max(-2 * REFILL_TICKS, d.credit.getOrDefault(p.getUUID(), 0) - REFILL_TICKS));
        d.setDirty();
    }

    // ------------------------------------------------------------------ accept, load, unload, give up
    /** null = accepted, else why not (empty = the player was already told) */
    static String accept(ServerPlayer p, int id) {
        if (!on()) return OFF;
        HaulData d = HaulData.get(p.server);
        if (d.active.containsKey(p.getUUID())) return "You already have a load. Deliver or abandon it first.";
        if (Wanted.level(p) >= 1) return "No firm hands you a load while the police are looking for you.";
        if (Arrest.isJailed(p)) return "No firm hands you a load while you are in jail.";
        HaulData.Job j = null; List<HaulData.Job> from = null;
        for (var en : d.boards.entrySet()) if (en.getKey().startsWith(p.getUUID() + "|"))
            for (HaulData.Job o : en.getValue()) if (o.id == id) { j = o; from = en.getValue(); }
        if (j == null) return "That offer is gone.";
        String biz = Business.payerOf(p);
        boolean shipping = CompanyKind.is(biz, "shipping");
        long pay = shipping ? HaulPay.shipping(j.pay) : j.pay;
        long dep = HaulPay.deposit(pay);
        if (!Bank.charge(p, dep, "Haul deposit, load #" + j.id))
            return biz.isEmpty() ? "You need " + Money.fmt(dep) + " for the deposit." : "The company cannot pay the " + Money.fmt(dep) + " deposit.";
        from.remove(j);
        j.owner = p.getUUID(); j.bizId = biz; j.shipping = shipping; j.pay = pay; j.deposit = dep; j.state = HaulData.TAKEN;
        d.active.put(j.owner, j);
        d.credit.putIfAbsent(j.owner, 0);
        d.setDirty();
        say(p, "Pick up " + j.tonnes + " t of " + j.goods.toLowerCase(Locale.ROOT) + " at the " + j.fromName + ", x " + j.fromX + " z " + j.fromZ + ": "
                + Firms.way(p.getX(), p.getZ(), j.fromX, j.fromZ) + " of you. Drive a " + need(j.tonnes) + " there, stop, and press Load.", ChatFormatting.YELLOW);
        return null;
    }

    /** why the vehicle cannot be loaded or unloaded right now, or null */
    static String refuseWork(ServerPlayer p, HaulData.Job j, boolean unload, Entity v) {
        if (!on()) return OFF;
        if (j == null) return "You have no load. Accept one on the hauling board first.";
        if (!unload && j.state == HaulData.LOADED) return "The load is already on the truck.";
        if (unload && j.state != HaulData.LOADED) return "Nothing is on the truck yet: load at the " + j.fromName + " first.";
        if (!member(j, p.getUUID())) return "Only the owner of this load or his company can handle it.";
        if (Arrest.isJailed(p)) return "The load waits until you are out of jail.";
        if (!unload && Wanted.level(p) >= 1) return "The yard waits for the police to stop looking for you before it loads.";
        String r = refuseVehicle(p, v, j.tonnes);
        if (r != null) return r;
        if (unload) {
            if (!v.getUUID().equals(j.vehicle)) return "The load is not on this vehicle: drive the one it was loaded on.";
        } else {
            for (HaulData.Job o : HaulData.get(p.server).active.values()) if (o != j && v.getUUID().equals(o.vehicle)) return "This truck already has a load.";
            for (Map.Entry<UUID, Pending> en : PENDING.entrySet()) if (!en.getKey().equals(p.getUUID()) && v.getUUID().equals(en.getValue().vehicle)) return "This truck already has a load.";
        }
        int x = unload ? j.toX : j.fromX, z = unload ? j.toZ : j.fromZ;
        if (!inZone(v, x, z)) return "Drive to the " + (unload ? j.toName : j.fromName) + " first: " + Firms.way(v.getX(), v.getZ(), x, z) + ".";
        return null;
    }

    /** press Load or Unload: starts the 10 seconds. null = started */
    static String start(ServerPlayer p, boolean unload) {
        HaulData.Job j = jobFor(p);
        Entity v = seat.apply(p);
        String r = refuseWork(p, j, unload, v);
        if (r != null) return r;
        PENDING.put(p.getUUID(), new Pending(j.id, unload, v.getUUID(), LOAD_TICKS, v.getX(), v.getZ()));
        return null;
    }

    private static void workTick(MinecraftServer s) {
        for (UUID u : new ArrayList<>(PENDING.keySet())) {
            Pending w = PENDING.get(u);
            ServerPlayer p = find(s, u);
            if (p == null) { PENDING.remove(u); continue; }
            HaulData.Job j = null;
            for (HaulData.Job o : HaulData.get(s).active.values()) if (o.id == w.jobId) j = o;
            Entity v = seat.apply(p);
            PENDING.remove(u);
            String r = refuseWork(p, j, w.unload, v);
            if (r == null && !v.getUUID().equals(w.vehicle)) r = "You changed vehicles.";
            if (r == null && Math.hypot(v.getX() - w.x, v.getZ() - w.z) > 0.05) r = "Stop the truck, then press " + (w.unload ? "Unload" : "Load") + " again.";
            if (r != null) { say(p, (w.unload ? "Unloading" : "Loading") + " stopped. " + r, ChatFormatting.RED); continue; }
            if (w.left > 1) { PENDING.put(u, new Pending(w.jobId, w.unload, w.vehicle, w.left - 1, v.getX(), v.getZ())); continue; }
            if (w.unload) deliver(p, j, v); else loaded(p, j, v);
        }
    }

    static void loaded(ServerPlayer p, HaulData.Job j, Entity v) {
        j.state = HaulData.LOADED; j.vehicle = v.getUUID(); j.started = true;
        j.lastX = (int) Math.floor(v.getX()); j.lastZ = (int) Math.floor(v.getZ());
        TRACKS.remove(j.owner);
        HaulData.get(p.server).setDirty();
        say(p, "Loaded. Deliver to the " + j.toName + ", x " + j.toX + " z " + j.toZ + ": " + Firms.way(v.getX(), v.getZ(), j.toX, j.toZ)
                + ". Full pay if you arrive within " + clock(Math.max(0, j.deadline - j.ticks)) + ".", ChatFormatting.YELLOW);
    }

    static String clock(long ticks) { long s = ticks / 20; return s / 60 + ":" + String.format(Locale.US, "%02d", s % 60); }

    static long payNow(HaulData.Job j) { return HaulPay.payout(j.pay, j.ticks, j.deadline, j.damage, j.lost, j.airlifted); }

    /** Money back to where it came from: the company that paid the deposit, else (or if it is gone) the owner. */
    private static void credit(MinecraftServer s, HaulData.Job j, ServerPlayer by, long amount, String reason) {
        if (amount <= 0) return;
        ServerPlayer owner = find(s, j.owner);
        if (!j.bizId.isEmpty() && Business.payCompany(j.bizId, owner != null ? owner : by, amount, reason)) return;
        Bank.pay(s, j.owner, amount, reason);
    }

    static void deliver(ServerPlayer p, HaulData.Job j, Entity v) {
        MinecraftServer s = p.server;
        HaulData d = HaulData.get(s);
        if (d.active.get(j.owner) != j) return;
        long pay = payNow(j);
        d.active.remove(j.owner);   // closed and saved before any money moves: it can only be paid once
        d.last.put(j.owner, "Last load: " + j.goods + " delivered to the " + j.toName + ", paid " + Money.fmt(pay) + " plus your " + Money.fmt(j.deposit) + " deposit.");
        d.setDirty();
        TRACKS.remove(j.owner);
        credit(s, j, p, j.deposit, "Haul deposit back, load #" + j.id);
        credit(s, j, p, pay, "Haul pay, load #" + j.id);
        say(p, "Delivered. " + Money.fmt(pay) + " pay" + (pay < j.pay ? " (of " + Money.fmt(j.pay) + ")" : "") + " and your " + Money.fmt(j.deposit) + " deposit are paid.", ChatFormatting.GREEN);
        if (!p.getUUID().equals(j.owner)) tell(s, j.owner, p.getGameProfile().getName() + " delivered your load: " + Money.fmt(pay) + " and the deposit are paid.", ChatFormatting.GREEN);
        Bank.cash(p);
        NationMap m = NationMap.of(s.overworld());
        ServerPlayer owner = find(s, j.owner);
        if (m != null && owner != null) returnLoad(owner, Firms.yards(m), j.toX, j.toZ, capacity(v));
        for (var h : onDelivered) h.accept(p, j);
    }

    /** the vehicle is gone: the cargo is back at the pickup yard, pay x0.75, the deposit stays safe, the clock keeps running */
    static void lose(MinecraftServer s, HaulData.Job j, String why) {
        if (j.state != HaulData.LOADED) return;
        j.state = HaulData.TAKEN; j.vehicle = null; j.lost = true;
        TRACKS.remove(j.owner);
        HaulData.get(s).setDirty();
        tell(s, j.owner, why + " The cargo is back at the " + j.fromName + " (x " + j.fromX + " z " + j.fromZ + "). The pay is now three quarters, your deposit is safe, the clock keeps running.", ChatFormatting.RED);
    }

    static void fail(MinecraftServer s, HaulData.Job j, String why) {
        HaulData d = HaulData.get(s);
        if (d.active.get(j.owner) != j) return;
        d.active.remove(j.owner);
        d.last.put(j.owner, "Last load: " + j.goods + " " + why + ". The " + Money.fmt(j.deposit) + " deposit is lost.");
        d.setDirty();
        TRACKS.remove(j.owner);
        tell(s, j.owner, "Your load of " + j.goods.toLowerCase(Locale.ROOT) + " " + why + ". The " + Money.fmt(j.deposit) + " deposit is lost.", ChatFormatting.RED);
    }

    static String abandon(ServerPlayer p) {
        if (!on()) return OFF;
        HaulData.Job j = HaulData.get(p.server).active.get(p.getUUID());
        if (j == null) return "You have no load of your own to abandon.";
        fail(p.server, j, "was abandoned");
        return null;
    }
    static String reclaim(ServerPlayer p) {
        if (!on()) return OFF;
        HaulData.Job j = HaulData.get(p.server).active.get(p.getUUID());
        if (j == null || j.state != HaulData.LOADED) return "There is no cargo on a truck to reclaim.";
        lose(p.server, j, "You reclaimed the cargo.");
        return null;
    }

    // ------------------------------------------------------------------ events
    private static void onLeave(EntityLeaveLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel lv) || !(e.getEntity() instanceof VehicleBase v)) return;
        Entity.RemovalReason why = v.getRemovalReason();
        if (why == null || !why.shouldDestroy()) return;   // chunk unloads, restarts and log-outs keep the cargo on board
        for (HaulData.Job j : new ArrayList<>(HaulData.get(lv.getServer()).active.values()))
            if (v.getUUID().equals(j.vehicle)) lose(lv.getServer(), j, "The truck with your load is gone.");
    }

    private static void tick(MinecraftServer s) {
        if (!on()) {
            // the truck may be driven while nothing is counted: forget where it was, so it is not taken for a teleport later
            for (HaulData.Job j : HaulData.get(s).active.values())
                if (j.lastX != UNKNOWN) { j.lastX = UNKNOWN; HaulData.get(s).setDirty(); }
            if (PENDING.isEmpty() && SHOWN.isEmpty()) return;
            PENDING.clear();
            for (UUID u : SHOWN) { ServerPlayer p = find(s, u); if (p != null) HaulNet.hud(p, null, 0, 0); }
            SHOWN.clear();
            return;
        }
        if (!PENDING.isEmpty()) workTick(s);
        HaulData d = HaulData.get(s);
        boolean second = s.getTickCount() % 20 == 3;
        for (HaulData.Job j : new ArrayList<>(d.active.values())) jobTick(s, j, second);
        if (second) { refill(s, d); hud(s, d); }
    }

    static Entity vehicleOf(MinecraftServer s, HaulData.Job j) {
        if (j.vehicle == null) return null;
        for (ServerLevel lv : s.getAllLevels()) { Entity e = lv.getEntity(j.vehicle); if (e != null && !e.isRemoved()) return e; }
        return null;
    }

    /** true while the delivery clock of this job runs */
    static boolean clockRuns(MinecraftServer s, HaulData.Job j, Entity v) {
        if (!j.started) return false;
        ServerPlayer owner = find(s, j.owner);
        if (owner != null) return !Arrest.isJailed(owner);
        Entity driver = v == null ? null : v.getControllingPassenger();
        return driver instanceof ServerPlayer p && member(j, p.getUUID()) && !Arrest.isJailed(p);
    }

    static void jobTick(MinecraftServer s, HaulData.Job j, boolean second) {
        Entity e = j.state == HaulData.LOADED ? vehicleOf(s, j) : null;
        if (e instanceof VehicleBase v) watch(s, j, v, second);
        if (second && clockRuns(s, j, e)) {
            j.ticks += 20;
            HaulData.get(s).setDirty();
            if (HaulPay.timeFactor(j.ticks, j.deadline) <= 0) fail(s, j, "was not delivered in twice the time");
        }
    }

    /** damage, jolts, jumps and helicopter slings of a loaded vehicle */
    static void watch(MinecraftServer s, HaulData.Job j, VehicleBase v, boolean second) {
        if (v.level().dimension() != Level.OVERWORLD) { lose(s, j, "Your truck left this world."); return; }
        if (second) {
            if (j.lastX != UNKNOWN && Math.hypot(v.getX() - j.lastX, v.getZ() - j.lastZ) > JUMP) { lose(s, j, "Your truck jumped a long way at once, so the cargo did not come along."); return; }
            int nx = (int) Math.floor(v.getX()), nz = (int) Math.floor(v.getZ());
            if (nx != j.lastX || nz != j.lastZ) { j.lastX = nx; j.lastZ = nz; HaulData.get(s).setDirty(); }
            if (v.slungBy != 0 && !j.airlifted) { j.airlifted = true; tell(s, j.owner, "Your load is flying under a helicopter: that pays half.", ChatFormatting.GOLD); }
        }
        long now = s.getTickCount();
        Track t = TRACKS.get(j.owner);
        if (t == null || t.tick < now - 1) { t = new Track(); t.health = v.health(); TRACKS.put(j.owner, t); }
        t.tick = now;
        double weight = j.cls == HaulPay.FRAGILE ? 2 : 1;
        if (v.health() < t.health) damage(s, j, (t.health - v.health()) / v.maxHealth() * weight);
        t.health = v.health();
        System.arraycopy(t.x, 1, t.x, 0, 15); System.arraycopy(t.z, 1, t.z, 0, 15);
        t.x[15] = v.getX(); t.z[15] = v.getZ();
        if (t.n < 16) t.n++;
        if (t.cooldown > 0) t.cooldown--;
        if (t.n == 16 && t.cooldown == 0 && v.slungBy == 0 && jolt(t.x, t.z)) { damage(s, j, HaulPay.JOLT_DAMAGE * weight); t.cooldown = 20; }
    }
    /**
     * A sudden stop: the average speed of 5 ticks is over 0.36 below the 5 before (braking is gentler than that), and the
     * truck stays behind for 5 more ticks (so a short network stall that catches up again is not counted).
     */
    static boolean jolt(double[] x, double[] z) {
        double before = Math.hypot(x[5] - x[0], z[5] - z[0]) / 5, after = Math.hypot(x[10] - x[5], z[10] - z[5]) / 5;
        double since = Math.hypot(x[15] - x[5], z[15] - z[5]) / 10;
        return before < 3 && before - after > 0.36 && after < 0.2 && since < 0.2;
    }
    private static void damage(MinecraftServer s, HaulData.Job j, double add) {
        if (add <= 0 || j.damage >= HaulPay.MAX_DAMAGE) return;
        j.damage = Math.min(HaulPay.MAX_DAMAGE, j.damage + add);
        HaulData.get(s).setDirty();
    }

    // ------------------------------------------------------------------ the line on screen
    private static final Set<UUID> SHOWN = new HashSet<>();

    private static void hud(MinecraftServer s, HaulData d) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            HaulData.Job j = d.active.isEmpty() ? null : jobFor(p);
            // a company member only sees the line for somebody else's load while driving the truck that carries it
            if (j != null && !j.owner.equals(p.getUUID()) && (seat.apply(p) == null || !seat.apply(p).getUUID().equals(j.vehicle))) j = null;
            if (j == null) { if (SHOWN.remove(p.getUUID())) HaulNet.hud(p, null, 0, 0); continue; }
            boolean loaded = j.state == HaulData.LOADED;
            int x = loaded ? j.toX : j.fromX, z = loaded ? j.toZ : j.fromZ;
            StringBuilder line = new StringBuilder(loaded ? "Deliver to the " + j.toName : "Load at the " + j.fromName);
            Pending w = PENDING.get(p.getUUID());
            if (w != null) line = new StringBuilder((w.unload ? "Unloading, " : "Loading, ") + (w.left + 19) / 20 + " s: stay stopped");
            else {
                if (j.started) line.append("  |  time ").append(j.ticks <= j.deadline ? clock(j.deadline - j.ticks) : "late, pay falling");
                if (j.damage > 0) line.append("  |  damage ").append(Math.round(j.damage * 100)).append('%');
            }
            SHOWN.add(p.getUUID());
            HaulNet.hud(p, line.toString(), x, z);
            Entity v = seat.apply(p);
            if (v != null && w == null && capacity(v) > 0 && inZone(v, x, z) && HINTED.add(p.getUUID() + "|" + j.id + "|" + loaded)) {
                MutableComponent link = Component.literal(loaded ? "[Unload]" : "[Load]").withStyle(st -> st.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, loaded ? "/haul unload" : "/haul load")));
                p.sendSystemMessage(Component.literal("[Hauling] You are at the yard. Stop the truck and press ").withStyle(ChatFormatting.YELLOW).append(link));
            }
        }
    }

    // ------------------------------------------------------------------ commands
    private static int result(ServerPlayer p, String why, String done) {
        if (why == null) { if (done != null) say(p, done, ChatFormatting.YELLOW); return 1; }
        if (!why.isEmpty()) say(p, why, ChatFormatting.RED);
        return 0;
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("haul")
                .executes(c -> { HaulNet.command(c.getSource().getPlayerOrException()); return 1; })
                .then(Commands.literal("load").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); return result(p, start(p, false), "Loading takes 10 seconds. Stay stopped."); }))
                .then(Commands.literal("unload").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); return result(p, start(p, true), "Unloading takes 10 seconds. Stay stopped."); }))
                .then(Commands.literal("reclaim").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); return result(p, reclaim(p), null); }))
                .then(Commands.literal("abandon")
                        .executes(c -> { say(c.getSource().getPlayerOrException(), "Abandoning loses the deposit. Type /haul abandon confirm to do it.", ChatFormatting.GOLD); return 1; })
                        .then(Commands.literal("confirm").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); return result(p, abandon(p), null); })))
                .then(Commands.literal("yards").requires(src -> src.hasPermission(2))
                        .then(Commands.literal("test").executes(c -> { HaulYards.test(c.getSource()); return 1; }))));
    }
}
