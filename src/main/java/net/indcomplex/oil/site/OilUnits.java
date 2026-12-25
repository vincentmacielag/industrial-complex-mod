/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class OilUnits {
    private OilUnits() {}

    /** Order is saved by ordinal: add only at the end. */
    public enum State {
        EMPTY("No unit on this spot"), WORKING("Working"), OFF("Switched off"), NO_OPERATOR("Waiting for a Refinery Operator"),
        NO_INPUT("Waiting: nothing to work on"), FULL("Stopped: the tank is full"), LIMIT("Stopped: the amount you asked for is there"),
        NO_FILLER("Waiting for a Barrel Filler"), BARRELS_FULL("Waiting: filled barrels are not being moved");

        public final String text;
        State(String text) { this.text = text; }
        /** 0 dark, 1 green, 2 yellow, 3 red */
        public int lamp() { return this == EMPTY ? 0 : this == WORKING ? 1 : this == OFF ? 3 : 2; }
        public static State of(int i) { return values()[Math.floorMod(i, values().length)]; }
    }

    /** ticks a hand-started unit runs without an operator (20 minutes) */
    public static final int HAND_TICKS = 24000;
    /** barrels one use of an unmanned filler fills */
    public static final int HAND_BARRELS = 16;
    private static final Product[] BEST_FIRST = {Product.JET, Product.DIESEL, Product.GASOLINE, Product.REFINED, Product.CRUDE};

    // ------------------------------------------------------------------ spots

    public static OilPlots.Spot spot(String id) {
        for (OilPlots.Spot s : OilPlots.spots()) if (s.id().equals(id)) return s;
        return null;
    }

    /** The spot whose floor, or whose lamp post just outside the front left corner, covers this column. */
    public static OilPlots.Spot spotAt(OilPlots.Plot plot, int x, int z) {
        for (OilPlots.Spot s : OilPlots.spots()) {
            if (plot.rect(s.u(), s.v(), s.w(), s.d()).has(x, z)) return s;
            if (s.kind() != UnitKind.TANK) {
                BlockPos lamp = plot.at(s.u() - 1, s.v() + s.d(), 0);
                if (lamp.getX() == x && lamp.getZ() == z) return s;
            }
        }
        return null;
    }

    static String colour(UnitKind k) {
        return switch (k) {
            case CRUDE_UNIT -> "orange";
            case CRACKER -> "red";
            case HYDRO -> "green";
            case JET_UNIT -> "blue";
            case FILLER -> "white";
            case TANK -> "round tank";
        };
    }

    // ------------------------------------------------------------------ place and take

    /** A unit item used at pos (the floor block of a spot). Null = placed (take one item), else the sentence to show and the item stays. */
    public static String place(ServerPlayer p, UnitKind kind, BlockPos pos) {
        if (!Lanes.on("oil")) return "The oil business is switched off on this server.";
        OilPlots.Plot plot = OilPlots.at(pos.getX(), pos.getZ());
        OilPlots.Spot spot = plot == null || p.serverLevel() != p.server.overworld() ? null : spotAt(plot, pos.getX(), pos.getZ());
        if (spot == null || spot.kind() == UnitKind.TANK) return "This goes on a marked spot of an oil plot.";
        RefinerySite s = OilSites.get(p.server).sites.get(plot.id());
        if (s == null) return "Nobody has bought this oil plot yet.";
        if (!OilStaff.member(p, s)) return "That is not your refinery.";
        if (!s.facility) return "Order the refinery building first.";
        if (spot.kind() != kind) return "This spot is for the " + spot.kind().title + ". The " + kind.title + " goes on a " + colour(kind) + " spot.";
        if (s.units.containsKey(spot.id())) return "A unit already stands here.";
        OilPlantData data = OilPlantData.get(p.server);
        OilPlantData.Plant pl = data.plant(s.plot);
        int floor = OilPlant.findFloor(p.serverLevel(), plot);
        if (floor == OilPlantData.NONE) floor = pos.getY();
        if (pos.getY() < floor || pos.getY() > floor + 2) return "Use it on the marked floor of the spot.";
        if (!OilPlant.room(p.serverLevel(), plot, spot, floor)) return "Something is standing on this spot. Clear the space over the marked floor.";
        pl.floor = floor;
        pl.off.remove(spot.id());
        s.units.put(spot.id(), kind);
        refresh(s, p.server.overworld().getGameTime());
        data.setDirty();
        OilSites.get(p.server).setDirty();
        OilPlant.sync(p.serverLevel(), s);
        return null;
    }

    /** Takes the unit off the spot and returns its item to the player. Null = done. */
    public static String remove(ServerPlayer p, RefinerySite s, String spot) {
        if (!OilStaff.manages(p, s)) return "Only the owner (or a partner of the company) can take a unit away.";
        UnitKind kind = s.units.remove(spot);
        if (kind == null) return "There is nothing to take.";
        OilSites.get(p.server).setDirty();
        OilPlantData data = OilPlantData.get(p.server);
        OilPlantData.Plant pl = data.plant(s.plot);
        pl.state.remove(spot);
        pl.off.remove(spot);
        s.handRun.remove(spot);
        data.setDirty();
        OilPlant.sync(p.server.overworld(), s);
        ItemStack back = new ItemStack(BuiltInRegistries.ITEM.get(net.indcomplex.core.Reg.id(kind.item)));
        if (!p.getInventory().add(back)) p.drop(back, false);
        return null;
    }

    // ------------------------------------------------------------------ production

    /** Units that are manned or hand-started work for this many ticks. Fillers too. */
    public static void run(RefinerySite s, long now, int ticks) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        OilPlantData.Plant pl = server == null || s.plot.equals("check") ? new OilPlantData.Plant() : OilPlantData.get(server).plant(s.plot);
        step(s, pl, now, ticks);
        if (server != null && !s.plot.equals("check")) {
            OilPlantData.get(server).setDirty();
            OilPlant.sync(server.overworld(), s);
        }
    }

    /** One step on a record with its settings. No world access: the self check uses it. */
    static void step(RefinerySite s, OilPlantData.Plant pl, long now, int ticks) {
        // the main unit first, so what it makes can be used in the same step
        long made = 0;
        for (String id : active(s, pl, UnitKind.CRUDE_UNIT, now)) {
            long n = Math.min(amount(UnitKind.CRUDE_UNIT, ticks), Math.min(s.amount(Product.CRUDE), room(s, pl, Product.REFINED)));
            s.add(Product.REFINED, s.take(Product.CRUDE, n));
            made += n;
            pl.state.put(id, state(n, s.amount(Product.CRUDE) == 0 && n == 0, pl, s, Product.REFINED).ordinal());
        }
        // gasoline and diesel units share refined oil equally when there is not enough
        List<String> gas = active(s, pl, UnitKind.CRACKER, now), dsl = active(s, pl, UnitKind.HYDRO, now);
        long wantG = Math.min(gas.size() * amount(UnitKind.CRACKER, ticks), room(s, pl, Product.GASOLINE));
        long wantD = Math.min(dsl.size() * amount(UnitKind.HYDRO, ticks), room(s, pl, Product.DIESEL));
        // refined oil is a product too: while a filler works, a quarter of the new oil is left for its barrels
        boolean barrelling = pl.barrels(Product.REFINED) && gas.size() + dsl.size() > 0 && !active(s, pl, UnitKind.FILLER, now).isEmpty();
        pl.reserve = barrelling ? Math.min(pl.reserve + made / 4, Math.min(s.amount(Product.REFINED), HAND_BARRELS * RefinerySite.MB)) : 0;
        long have = s.amount(Product.REFINED) - pl.reserve, g = wantG, d = wantD;
        if (g + d > have) {
            g = Math.min(wantG, have / 2);
            d = Math.min(wantD, have - g);
            g = Math.min(wantG, have - d);
        }
        s.add(Product.GASOLINE, s.take(Product.REFINED, g));
        s.add(Product.DIESEL, s.take(Product.REFINED, d));
        share(s, pl, gas, UnitKind.CRACKER, g, ticks);
        share(s, pl, dsl, UnitKind.HYDRO, d, ticks);
        // jet units take only part of the new diesel, so diesel keeps coming; with no new diesel they use the stock
        List<String> jet = active(s, pl, UnitKind.JET_UNIT, now);
        long wantJ = Math.min(jet.size() * amount(UnitKind.JET_UNIT, ticks), room(s, pl, Product.JET));
        long budget = s.jetShare <= 0 ? 0 : d > 0 ? d * s.jetShare / 100 : wantJ;
        long j = Math.min(Math.min(wantJ, budget), s.amount(Product.DIESEL));
        s.add(Product.JET, s.take(Product.DIESEL, j));
        share(s, pl, jet, UnitKind.JET_UNIT, j, ticks);
        for (String id : active(s, pl, UnitKind.FILLER, now)) {
            long refined = s.amount(Product.REFINED);
            int n = bottle(s, pl, (int) (UnitKind.FILLER.perHour * (long) ticks / 72000));
            pl.reserve = Math.max(0, pl.reserve - (refined - s.amount(Product.REFINED)));
            State st = n > 0 ? State.WORKING : sum(s.atFiller) >= RefinerySite.FILLER_CAP ? State.BARRELS_FULL : State.NO_INPUT;
            pl.state.put(id, st.ordinal());
        }
        refresh(s, pl, now);
    }

    private static void share(RefinerySite s, OilPlantData.Plant pl, List<String> ids, UnitKind k, long moved, int ticks) {
        for (String id : ids) {
            long n = Math.min(moved, amount(k, ticks));
            moved -= n;
            pl.state.put(id, state(n, s.amount(k.in) < RefinerySite.MB, pl, s, k.out).ordinal());
        }
    }

    private static State state(long moved, boolean noInput, OilPlantData.Plant pl, RefinerySite s, Product out) {
        if (moved > 0) return State.WORKING;
        if (room(s, pl, out) == 0) return pl.limit[out.ordinal()] >= 0 && s.amount(out) < s.capacity(out) ? State.LIMIT : State.FULL;
        return State.NO_INPUT;
    }

    /** Barrels of every allowed product, best paying first. */
    private static int bottle(RefinerySite s, OilPlantData.Plant pl, int most) {
        int done = 0;
        for (Product p : BEST_FIRST) if (pl.barrels(p) && done < most) done += s.fill(p, most - done);
        return done;
    }

    private static int sum(int[] a) { int n = 0; for (int x : a) n += x; return n; }

    /** millibarrels one unit of this kind moves in this many ticks */
    public static long amount(UnitKind k, int ticks) { return k.perHour * RefinerySite.MB * ticks / 72000; }

    /** How much more of a product may be made. */
    static long room(RefinerySite s, OilPlantData.Plant pl, Product p) {
        int l = pl.limit[p.ordinal()];
        long most = l < 0 ? s.capacity(p) : Math.min(s.capacity(p), l * RefinerySite.MB);
        return Math.max(0, most - s.amount(p));
    }

    private static boolean manned(RefinerySite s, UnitKind k) {
        return s.staff.contains(k == UnitKind.FILLER ? Role.BARREL_FILLER : Role.REFINERY_OPERATOR);
    }

    private static List<String> active(RefinerySite s, OilPlantData.Plant pl, UnitKind k, long now) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, UnitKind> e : new java.util.TreeMap<>(s.units).entrySet())
            if (e.getValue() == k && !pl.off.contains(e.getKey()) && (manned(s, k) || s.handRun.getOrDefault(e.getKey(), 0L) > now)) l.add(e.getKey());
        return l;
    }

    /** Sets the states that do not depend on a step: off, nobody there. */
    static void refresh(RefinerySite s, OilPlantData.Plant pl, long now) {
        pl.state.keySet().removeIf(id -> !s.units.containsKey(id));
        for (Map.Entry<String, UnitKind> e : s.units.entrySet()) {
            boolean there = manned(s, e.getValue()) || s.handRun.getOrDefault(e.getKey(), 0L) > now;
            State old = State.of(pl.state.getOrDefault(e.getKey(), 0));
            if (pl.off.contains(e.getKey())) pl.state.put(e.getKey(), State.OFF.ordinal());
            else if (!there) pl.state.put(e.getKey(), (e.getValue() == UnitKind.FILLER ? State.NO_FILLER : State.NO_OPERATOR).ordinal());
            else if (old == State.EMPTY || old == State.OFF || old == State.NO_OPERATOR || old == State.NO_FILLER)
                pl.state.put(e.getKey(), State.WORKING.ordinal());
        }
    }

    private static void refresh(RefinerySite s, long now) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) refresh(s, OilPlantData.get(server).plant(s.plot), now);
    }

    // ------------------------------------------------------------------ by hand

    /** Using a unit or its lamp: says how it is doing; with nobody hired it starts the unit (or fills barrels). */
    public static String use(ServerPlayer p, RefinerySite s, String spot) {
        UnitKind k = s.units.get(spot);
        if (k == null) return "No unit here yet. This spot is for the " + spot(spot).kind().title + ".";
        if (!Lanes.on("oil")) return "The oil business is switched off on this server.";
        OilPlantData data = OilPlantData.get(p.server);
        OilPlantData.Plant pl = data.plant(s.plot);
        long now = p.server.overworld().getGameTime();
        String say = null;
        if (pl.off.contains(spot)) say = k.title + " is switched off. Switch it on on the control screen (Machines).";
        else if (!manned(s, k)) {
            if (k == UnitKind.FILLER) {
                int n = bottle(s, pl, HAND_BARRELS);
                say = n > 0 ? "Filled " + n + " barrels. Move them to the depot at the control screen."
                        : "Nothing to fill: the tanks are empty or too many barrels are waiting.";
            } else if (s.handRun.getOrDefault(spot, 0L) <= now) {
                s.handRun.put(spot, now + HAND_TICKS);
                say = "You started the " + k.title + ". It runs for 20 minutes. A Refinery Operator keeps it going for you.";
            }
            refresh(s, pl, now);
            data.setDirty();
            OilSites.get(p.server).setDirty();
            OilPlant.sync(p.server.overworld(), s);
        }
        return say != null ? say : k.title + ": " + State.of(pl.state.getOrDefault(spot, 0)).text + ".";
    }

    /** A barrel used on the crude intake: into the tanks if it fits. Returns the sentence; takes the item only when it went in. */
    public static String pour(ServerPlayer p, RefinerySite s, ItemStack held) {
        if (!Lanes.on("oil")) return "The oil business is switched off on this server.";
        String id = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
        for (Product q : Product.values()) {
            if (!q.item.equals(id)) continue;
            if (s.capacity(q) - s.amount(q) < RefinerySite.MB) return "That tank is full.";
            s.add(q, RefinerySite.MB);
            held.shrink(1);
            OilSites.get(p.server).setDirty();
            return "Poured in. " + OilStaff.name(q) + ": " + s.amount(q) / RefinerySite.MB + " of " + s.capacity(q) / RefinerySite.MB + " barrels.";
        }
        return "Use a barrel of crude oil (or of a product) here to pour it into the tanks.";
    }
}
