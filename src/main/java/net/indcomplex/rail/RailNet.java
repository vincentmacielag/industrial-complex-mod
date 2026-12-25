/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.nio.ByteBuffer;
import java.util.*;

/** Saved state of the whole railway: lines (centre-line splines), stations, trains and escort contracts. */
public final class RailNet extends SavedData {
    public static final int DWELL = 0, RUN = 1, HELD = 2, DISABLED = 3, PARKED = 4;

    public static final class Station {
        public int id, line; public boolean endB; public String name = "", nation = "";
        public double s; public int x, y, z, ux, uz;   // centre of the platform; (ux,uz) = unit axis pointing along the line
        public boolean built; public BlockPos office;
        /** Side of the track the platform is on (+1 / -1), and: the spawn town's own station, which exists before any line does (line = -1 until then). */
        public int side = 1; public boolean hub;
        CompoundTag save() { CompoundTag c = new CompoundTag(); c.putInt("id", id); c.putInt("line", line); c.putBoolean("b", endB); c.putString("name", name); c.putString("nation", nation); c.putDouble("s", s); c.putIntArray("p", new int[]{x, y, z, ux, uz}); c.putBoolean("built", built); c.putInt("side", side); c.putBoolean("hub", hub); if (office != null) c.putLong("office", office.asLong()); return c; }
        static Station load(CompoundTag c) { Station s = new Station(); s.id = c.getInt("id"); s.line = c.getInt("line"); s.endB = c.getBoolean("b"); s.name = c.getString("name"); s.nation = c.getString("nation"); s.s = c.getDouble("s"); int[] p = c.getIntArray("p"); s.x = p[0]; s.y = p[1]; s.z = p[2]; s.ux = p[3]; s.uz = p[4]; s.built = c.getBoolean("built"); s.side = c.contains("side") ? c.getInt("side") : 1; s.hub = c.getBoolean("hub"); if (c.contains("office")) s.office = BlockPos.of(c.getLong("office")); return s; }
    }

    public static final class Line {
        public int id; public String name = "", kind = "main", nationA = "", nationB = "";
        public int stA = -1, stB = -1, builtTo, version;
        public Track track; public boolean built, planned;
        public final List<int[]> crossings = new ArrayList<>();   // {sampleIndex, x, y, z} of each level crossing
        public double vmax = 26;
        public int ttRun, ttCycle, ttK, ttT0, ttFreight;
        CompoundTag save() {
            CompoundTag c = new CompoundTag(); c.putInt("id", id); c.putString("name", name); c.putString("kind", kind); c.putString("na", nationA); c.putString("nb", nationB);
            c.putInt("stA", stA); c.putInt("stB", stB); c.putInt("builtTo", builtTo); c.putBoolean("built", built); c.putBoolean("planned", planned); c.putDouble("vmax", vmax); c.putIntArray("tt", new int[]{ttRun, ttCycle, ttK, ttT0, ttFreight});
            if (track != null) {
                ByteBuffer bb = ByteBuffer.allocate(track.n * 13);
                for (int i = 0; i < track.n; i++) { bb.putFloat(track.x[i]); bb.putFloat(track.y[i]); bb.putFloat(track.z[i]); bb.put(track.type[i]); }
                c.putByteArray("track", bb.array());
            }
            ListTag cl = new ListTag(); for (int[] a : crossings) cl.add(new IntArrayTag(a)); c.put("cross", cl);
            return c;
        }
        static Line load(CompoundTag c) {
            Line l = new Line(); l.id = c.getInt("id"); l.name = c.getString("name"); l.kind = c.getString("kind"); l.nationA = c.getString("na"); l.nationB = c.getString("nb");
            l.stA = c.getInt("stA"); l.stB = c.getInt("stB"); l.builtTo = c.getInt("builtTo"); l.built = c.getBoolean("built"); l.planned = c.getBoolean("planned"); l.vmax = c.getDouble("vmax");
            int[] tt = c.getIntArray("tt"); if (tt.length >= 5) { l.ttRun = tt[0]; l.ttCycle = tt[1]; l.ttK = tt[2]; l.ttT0 = tt[3]; l.ttFreight = tt[4]; }
            byte[] b = c.getByteArray("track");
            if (b.length > 0) {
                ByteBuffer bb = ByteBuffer.wrap(b); int n = b.length / 13;
                float[] x = new float[n], y = new float[n], z = new float[n]; byte[] t = new byte[n];
                for (int i = 0; i < n; i++) { x[i] = bb.getFloat(); y[i] = bb.getFloat(); z[i] = bb.getFloat(); t[i] = bb.get(); }
                l.track = new Track(x, y, z, t);
            }
            for (Tag t : c.getList("cross", Tag.TAG_INT_ARRAY)) l.crossings.add(((IntArrayTag) t).getAsIntArray());
            return l;
        }
    }

    public static final class TrainRec {
        public int id, line, dir = 1, state = DWELL, looted, guards = 3, contract = -1, departures;
        public double sc, v, timer, locoHealth = 160, nextStopS = -1;
        public String[] cars = {};
        public String kind = "mixed", name = "";
        public UUID entity;
        public boolean guardsOut, brake, ambushed; public long lastDepart;
        public int svcK = -1; public boolean freightSvc; public double lateMin, planArrAbs; public long arrTick; public boolean announcedArr;
        public double length() { double t = 0; for (String c : cars) t += Cars.len(c); return t + Math.max(0, cars.length - 1) * Cars.GAP; }
        CompoundTag save() {
            CompoundTag c = new CompoundTag(); c.putInt("id", id); c.putInt("line", line); c.putInt("dir", dir); c.putInt("state", state); c.putInt("looted", looted); c.putInt("guards", guards); c.putInt("contract", contract);
            c.putDouble("sc", sc); c.putDouble("v", v); c.putDouble("timer", timer); c.putDouble("lh", locoHealth); c.putString("kind", kind); c.putString("name", name); c.putString("cars", String.join(",", cars));
            c.putBoolean("brake", brake); c.putBoolean("ambushed", ambushed); c.putBoolean("gout", guardsOut); c.putInt("deps", departures);
            c.putInt("svcK", svcK); c.putBoolean("fsvc", freightSvc); c.putDouble("late", lateMin); c.putDouble("pArr", planArrAbs);
            return c;
        }
        static TrainRec load(CompoundTag c) {
            TrainRec t = new TrainRec(); t.id = c.getInt("id"); t.line = c.getInt("line"); t.dir = c.getInt("dir"); t.state = c.getInt("state"); t.looted = c.getInt("looted"); t.guards = c.getInt("guards"); t.contract = c.getInt("contract");
            t.sc = c.getDouble("sc"); t.v = c.getDouble("v"); t.timer = c.getDouble("timer"); t.locoHealth = c.getDouble("lh"); t.kind = c.getString("kind"); t.name = c.getString("name");
            String cs = c.getString("cars"); t.cars = cs.isEmpty() ? new String[0] : cs.split(","); t.brake = c.getBoolean("brake"); t.ambushed = c.getBoolean("ambushed"); t.guardsOut = c.getBoolean("gout"); t.departures = c.getInt("deps");
            t.svcK = c.contains("svcK") ? c.getInt("svcK") : -1; t.freightSvc = c.getBoolean("fsvc"); t.lateMin = c.getDouble("late"); t.planArrAbs = c.getDouble("pArr");
            return t;
        }
    }

    /** An escort contract: ride/follow the train of a line from one station to the other. */
    public static final class Contract {
        public int id, train, fromStation, toStation, state;   // 0 waiting for departure, 1 escorting, 2 done/failed
        public long pay; public UUID player; public String cargo = "";
        public double ambushS = -1; public boolean ambushDone; public int carsAtStart, lootedAtStart;
        CompoundTag save() { CompoundTag c = new CompoundTag(); c.putInt("id", id); c.putInt("train", train); c.putInt("f", fromStation); c.putInt("t", toStation); c.putInt("st", state); c.putLong("pay", pay); c.putUUID("p", player); c.putString("cargo", cargo); c.putDouble("as", ambushS); c.putBoolean("ad", ambushDone); c.putInt("lo", lootedAtStart); return c; }
        static Contract load(CompoundTag c) { Contract k = new Contract(); k.id = c.getInt("id"); k.train = c.getInt("train"); k.fromStation = c.getInt("f"); k.toStation = c.getInt("t"); k.state = c.getInt("st"); k.pay = c.getLong("pay"); k.player = c.getUUID("p"); k.cargo = c.getString("cargo"); k.ambushS = c.getDouble("as"); k.ambushDone = c.getBoolean("ad"); k.lootedAtStart = c.getInt("lo"); return k; }
    }

    public final Map<Integer, Line> lines = new LinkedHashMap<>();
    public final Map<Integer, Station> stations = new LinkedHashMap<>();
    public final Map<Integer, TrainRec> trains = new LinkedHashMap<>();
    public final Map<Integer, Contract> contracts = new LinkedHashMap<>();
    public final Set<String> linked = new HashSet<>();          // "a|b" nation pairs already planned
    public final List<int[]> capitals = new ArrayList<>();      // registered capital sites {x, z}
    public final List<String> capitalNation = new ArrayList<>();
    public int nextId = 1;

    public static RailNet get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(RailNet::new, RailNet::load, null), "indcomplex_rail");
    }
    public int newId() { setDirty(); return nextId++; }

    static RailNet load(CompoundTag t, HolderLookup.Provider r) {
        RailNet n = new RailNet(); n.nextId = Math.max(1, t.getInt("next"));
        for (Tag x : t.getList("lines", Tag.TAG_COMPOUND)) { Line l = Line.load((CompoundTag) x); n.lines.put(l.id, l); }
        for (Tag x : t.getList("stations", Tag.TAG_COMPOUND)) { Station s = Station.load((CompoundTag) x); n.stations.put(s.id, s); }
        for (Tag x : t.getList("trains", Tag.TAG_COMPOUND)) { TrainRec s = TrainRec.load((CompoundTag) x); n.trains.put(s.id, s); }
        for (Tag x : t.getList("contracts", Tag.TAG_COMPOUND)) { Contract s = Contract.load((CompoundTag) x); n.contracts.put(s.id, s); }
        for (Tag x : t.getList("linked", Tag.TAG_STRING)) n.linked.add(x.getAsString());
        for (Tag x : t.getList("caps", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; n.capitals.add(new int[]{c.getInt("x"), c.getInt("z")}); n.capitalNation.add(c.getString("n")); }
        return n;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putInt("next", nextId);
        ListTag a = new ListTag(); for (Line l : lines.values()) a.add(l.save()); t.put("lines", a);
        ListTag b = new ListTag(); for (Station s : stations.values()) b.add(s.save()); t.put("stations", b);
        ListTag c = new ListTag(); for (TrainRec s : trains.values()) c.add(s.save()); t.put("trains", c);
        ListTag d = new ListTag(); for (Contract s : contracts.values()) d.add(s.save()); t.put("contracts", d);
        ListTag e = new ListTag(); for (String s : linked) e.add(StringTag.valueOf(s)); t.put("linked", e);
        ListTag f = new ListTag(); for (int i = 0; i < capitals.size(); i++) { CompoundTag q = new CompoundTag(); q.putInt("x", capitals.get(i)[0]); q.putInt("z", capitals.get(i)[1]); q.putString("n", capitalNation.get(i)); f.add(q); } t.put("caps", f);
        return t;
    }
}
