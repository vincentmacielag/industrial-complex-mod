/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class Trains {
    private Trains() {}

    public record Station(int id, String name, String nation, int x, int y, int z, int line) {}
    /** one run of a train: clock minutes are game minutes since midnight (day time 0 = 06:00); the ticks are Level#getDayTime() values (late trains arrive later than planned) */
    public record Service(int line, int train, int from, int to, int trip, boolean freight, int departClock, int arriveClock, long departDayTick, long arriveDayTick) {}
    public interface Arrival { void arrived(ServerLevel level, Service svc, List<ItemStack> cargo, CompoundTag data); }

    static final Map<String, Arrival> HANDLERS = new HashMap<>();
    public static void onArrival(String key, Arrival handler) { HANDLERS.put(key, handler); }

    static RailNet net(ServerLevel lv) { return RailNet.get(lv.getServer().overworld()); }

    /** every terminal that belongs to a built line */
    public static List<Station> stations(ServerLevel lv) {
        RailNet n = net(lv); List<Station> out = new ArrayList<>();
        for (RailNet.Station s : n.stations.values()) { var ls = Timetable.linesOf(n, s); if (!ls.isEmpty()) out.add(new Station(s.id, s.name, s.nation, s.x, s.y, s.z, ls.get(0).id)); }
        return out;
    }
    /** nearest terminal within maxDist blocks (horizontal), or null */
    public static Station stationNear(ServerLevel lv, int x, int z, double maxDist) {
        Station best = null; double bd = maxDist;
        for (Station s : stations(lv)) { double d = Math.hypot(s.x() - x, s.z() - z); if (d <= bd) { bd = d; best = s; } }
        return best;
    }
    /** the terminal in that nation's capital, or null (spawn town = "spawn") */
    public static Station stationOfNation(ServerLevel lv, String nation) { for (Station s : stations(lv)) if (s.nation().equals(nation)) return s; return null; }
    /** true when one line joins the two terminals */
    public static boolean connected(ServerLevel lv, int from, int to) { return line(net(lv), from, to) != null; }

    static RailNet.Line line(RailNet n, int from, int to) {
        for (RailNet.Line l : n.lines.values()) if (l.built && l.track != null && ((l.stA == from && l.stB == to) || (l.stA == to && l.stB == from))) return l;
        return null;
    }

    /** next freight departure from `from` to `to`, or null when there is no line, no timetable yet, or no freight trip */
    public static Service nextFreight(ServerLevel lv, int from, int to) { return next(lv, from, to, true); }
    /** next departure of any kind (passenger and freight trains both carry goods in their boxcars only on freight trips) */
    public static Service nextService(ServerLevel lv, int from, int to) { return next(lv, from, to, false); }

    static Service next(ServerLevel lv, int from, int to, boolean freightOnly) {
        RailNet n = net(lv); RailNet.Line l = line(n, from, to);
        if (l == null) return null;
        Timetable.ensure(n, l);
        if (l.ttCycle <= 0) return null;
        boolean atA = l.stA == from; RailNet.TrainRec t = Desks.trainOf(n, l);
        if (t == null) return null;
        double now = Timetable.clock(lv), bestOff = 1e9; int bestK = -1;
        for (int k = 0; k < l.ttK; k++) {
            if (freightOnly && !Timetable.isFreight(l, k)) continue;
            double off = ((Timetable.depMin(l, atA, k) - now + 720 + 2880) % 1440) - 720;
            if (off < -Timetable.LATE_MAX) off += 1440;
            // a train waiting at the platform right now with this trip as its next one counts as "now"
            if (off < bestOff) { bestOff = off; bestK = k; }
        }
        if (bestK < 0) return null;
        double depOff = Math.max(0, bestOff);
        long dayNow = lv.getDayTime();
        long dep = dayNow + Math.round(depOff / Timetable.TICK_MIN), arr = dep + Math.round(l.ttRun / Timetable.TICK_MIN);
        return new Service(l.id, t.id, from, to, bestK, Timetable.isFreight(l, bestK), Timetable.depMin(l, atA, bestK), (Timetable.depMin(l, atA, bestK) + l.ttRun) % 1440, dep, arr);
    }

    /**
     * Puts goods on the given freight service. Returns the consignment id (> 0), or -1 when the service is not a freight trip / the line is unknown.
     * The goods leave with the train at its departure from svc.from() (call this before then; at the latest while the train still stands there) and
     * the callback registered under handlerKey gets them when the train stops at svc.to(). data comes back unchanged.
     */
    public static long load(ServerLevel lv, Service svc, String handlerKey, List<ItemStack> cargo, CompoundTag data) {
        if (svc == null || !svc.freight()) return -1;
        RailNet n = net(lv); RailNet.Line l = n.lines.get(svc.line());
        if (l == null || line(n, svc.from(), svc.to()) == null) return -1;
        TrainsData d = TrainsData.get(lv);
        TrainsData.Cons c = new TrainsData.Cons();
        c.id = n.newId(); c.svc = svc; c.key = handlerKey == null ? "" : handlerKey; c.data = data == null ? new CompoundTag() : data.copy();
        for (ItemStack s : cargo) if (!s.isEmpty()) c.cargo.add(s.copy());
        d.list.add(c); d.setDirty();
        IndComplex.LOG.info("[trains] consignment {} loaded: {} stacks, {} -> {} on trip {} (leaves {})", c.id, c.cargo.size(), svc.from(), svc.to(), svc.trip(), Timetable.fmt(svc.departClock()));
        return c.id;
    }
    /** consignments waiting for / riding a train (for status screens) */
    public static int pending(ServerLevel lv) { return TrainsData.get(lv).list.size(); }

    // ------------------------------------------------------------------ hooks from Timetable
    static void onDeparted(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station from) {
        TrainsData d = TrainsData.get(lv);
        for (TrainsData.Cons c : d.list) if (c.state == 0 && c.svc.line() == line.id && c.svc.from() == from.id && r.freightSvc && c.svc.trip() == r.svcK) { c.state = 1; d.setDirty(); }
    }
    static void onArrived(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station here) {
        TrainsData d = TrainsData.get(lv);
        if (d.list.isEmpty()) return;
        for (Iterator<TrainsData.Cons> it = d.list.iterator(); it.hasNext(); ) {
            TrainsData.Cons c = it.next();
            if (c.state != 1 || c.svc.line() != line.id || c.svc.to() != here.id) continue;
            Arrival h = HANDLERS.get(c.key);
            if (h == null) { IndComplex.LOG.warn("[trains] consignment {} arrived but no handler '{}' is registered; keeping it", c.id, c.key); continue; }
            it.remove(); d.setDirty();
            try { h.arrived(lv, c.svc, c.cargo, c.data); } catch (Throwable ex) { IndComplex.LOG.error("[trains] arrival handler failed", ex); }
            IndComplex.LOG.info("[trains] consignment {} delivered at {}", c.id, here.name);
        }
    }

    /** saved: goods in transit, and where each station's board stands */
    static final class TrainsData extends SavedData {
        static final class Cons { long id; int state; Service svc; String key = ""; CompoundTag data = new CompoundTag(); final List<ItemStack> cargo = new ArrayList<>(); }
        final List<Cons> list = new ArrayList<>();
        final Map<Integer, BlockPos> boards = new HashMap<>();
        static TrainsData get(ServerLevel lv) { return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TrainsData::new, TrainsData::load, null), "indcomplex_trains"); }
        static TrainsData load(CompoundTag t, HolderLookup.Provider r) {
            TrainsData d = new TrainsData();
            for (Tag x : t.getList("cons", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x; Cons k = new Cons(); k.id = c.getLong("id"); k.state = c.getInt("st"); k.key = c.getString("key"); k.data = c.getCompound("data");
                int[] s = c.getIntArray("svc"); long[] q = c.getLongArray("svcT");
                if (s.length >= 6 && q.length >= 2) k.svc = new Service(s[0], s[1], s[2], s[3], s[4], s[5] != 0, c.getInt("dc"), c.getInt("ac"), q[0], q[1]);
                for (Tag y : c.getList("cargo", Tag.TAG_COMPOUND)) { ItemStack is = ItemStack.parseOptional(r, (CompoundTag) y); if (!is.isEmpty()) k.cargo.add(is); }
                if (k.svc != null) d.list.add(k);
            }
            for (Tag x : t.getList("boards", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; d.boards.put(c.getInt("id"), new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z"))); }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            ListTag l = new ListTag();
            for (Cons k : list) {
                CompoundTag c = new CompoundTag(); c.putLong("id", k.id); c.putInt("st", k.state); c.putString("key", k.key); c.put("data", k.data);
                Service s = k.svc; c.putIntArray("svc", new int[]{s.line(), s.train(), s.from(), s.to(), s.trip(), s.freight() ? 1 : 0}); c.putLongArray("svcT", new long[]{s.departDayTick(), s.arriveDayTick()});
                c.putInt("dc", s.departClock()); c.putInt("ac", s.arriveClock());
                ListTag cl = new ListTag(); for (ItemStack is : k.cargo) cl.add(is.save(r)); c.put("cargo", cl);
                l.add(c);
            }
            t.put("cons", l);
            ListTag bl = new ListTag(); for (var e : boards.entrySet()) { CompoundTag c = new CompoundTag(); c.putInt("id", e.getKey()); c.putInt("x", e.getValue().getX()); c.putInt("y", e.getValue().getY()); c.putInt("z", e.getValue().getZ()); bl.add(c); } t.put("boards", bl);
            return t;
        }
    }
}
