/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Per drydock: has the dock been built into the world, and the ship project running in it. Stored with the overworld. */
public class DockData extends SavedData {
    public static final int DRY = 0, FLOODING = 1, GATE_OPEN = 2, AFLOAT = 3, DRAINING = 4, CLOSING = 5;

    public static final class State {
        public boolean built, skipped, registered, checked;
        public long board;                    // project board block
        public int phase = DRY, phaseTick;    // dock water state machine
        public String ship = "";              // ship type id of the running project, "" = none
        public int stage;                     // 0..STAGES-1 building, STAGES = finished
        public double work;                   // work done in the current stage
        public int placed;                    // model blocks of the current stage already in the basin
        public final Map<String, Integer> delivered = new LinkedHashMap<>();
        public int welders; public long wageDay = -1;
        public final Map<String, Integer> extras = new LinkedHashMap<>();   // fit-out parts on a finished ship
        public String pending = "";           // "keep" or "sell" while a launch runs
        public String owner = "";
        /** 040 parity2: 0 = working, 1 = nothing is built, 2 = only a ship for a won order goes on; saved */
        public int pause;
        /** Paused now; with the pause buttons switched off nothing stays paused for good. */
        public boolean still() { return pause == 1 && net.indcomplex.core.Lanes.on("parity2"); }
        // 043 yard: below
        /** the country's order this ship is built for (contract id), 0 = none */
        public int deal;
        /** permanent nuclear submarine faction lock: 0 = NONE, 1 = WEST (US/NATO), -1 = EAST (Russia/PLAN) */
        public int subBloc;
        /** yard people only warships need: trade id -> count */
        public final Map<String, Integer> crew = new LinkedHashMap<>();
        public int shape;                     // ShipModel shape the project was started with; 0 = from before the number
        /** player uuid -> item -> parts that player handed into the running project (stages already built included) */
        public final Map<String, Map<String, Integer>> paid = new LinkedHashMap<>();
        /** player uuid -> item -> parts of scrapped projects waiting to be collected ("" = nobody on record) */
        public final Map<String, Map<String, Integer>> back = new LinkedHashMap<>();
    }
    static void add(Map<String, Map<String, Integer>> to, String who, String item, int n) {
        if (n > 0) to.computeIfAbsent(who, k -> new LinkedHashMap<>()).merge(item, n, Integer::sum);
    }
    /** admin reset: the dock's state goes, the players' parts stay */
    void reset(String id) {
        State old = docks.remove(id);
        if (old != null && (!old.paid.isEmpty() || !old.back.isEmpty())) {
            State s = st(id); s.back.putAll(old.back);
            old.paid.forEach((who, items) -> items.forEach((item, n) -> add(s.back, who, item, n)));
        }
        setDirty();
    }
    private static CompoundTag write(Map<String, Map<String, Integer>> m) {
        CompoundTag t = new CompoundTag();
        for (var e : m.entrySet()) { CompoundTag c = new CompoundTag(); for (var q : e.getValue().entrySet()) c.putInt(q.getKey(), q.getValue()); t.put(e.getKey(), c); }
        return t;
    }
    private static void read(CompoundTag t, Map<String, Map<String, Integer>> to) {
        for (String who : t.getAllKeys()) { CompoundTag c = t.getCompound(who); for (String k : c.getAllKeys()) add(to, who, k, c.getInt(k)); }
    }
    private static void rebuildPaid(State s) {
        ShipTypes.Type t = ShipTypes.get(s.ship); if (t == null) return;
        for (int i = 0; i < Math.min(s.stage, ShipTypes.STAGES); i++) t.stages().get(i).need().forEach((k, n) -> add(s.paid, s.owner, k, n));
        s.delivered.forEach((k, n) -> add(s.paid, s.owner, k, n));
        s.extras.forEach((k, n) -> add(s.paid, s.owner, k, n));
    }
    public final Map<String, Long> debts = new LinkedHashMap<>();
    public final Map<String, State> docks = new LinkedHashMap<>();

    /** id -> {x, z} of a dock that moved in the jar: the spot this world uses (DockDef.settle). */
    public final Map<String, int[]> spots = new LinkedHashMap<>();

    public State st(String id) { return docks.computeIfAbsent(id, k -> new State()); }

    // ------------------------------------------------------------------ for sale lists and map (only reads: no chunk is loaded, no build starts)
    /** Given up in this world: it could not be built. A dock that stands never counts as given up. */
    public boolean givenUp(String id) { State s = docks.get(id); return s != null && s.skipped && !s.built; }
    public boolean stands(String id) { State s = docks.get(id); return s != null && s.built; }

    /** Every shipyard of this world that can still be had (nothing outside a map world: docks are only built there). */
    public static List<DockDef> offered(ServerLevel any) {
        if (!net.indcomplex.map.NationMap.mapMode) return List.of();
        DockData data = get(any);
        return DockDef.list().stream().filter(d -> !d.dynamic && !data.givenUp(d.id)).toList();
    }
    /** "Patrol Boat, Gunboat": the ships whose hull this dock takes. */
    public static String fitsText(DockDef d) {
        return ShipTypes.ALL.values().stream().filter(t -> ShipTypes.fits(t, d)).map(ShipTypes.Type::label).collect(java.util.stream.Collectors.joining(", "));
    }
    public static BlockPos boardSpot(ServerLevel any, DockDef d) { return d.at(-6, -(d.hw + 6), d.deckY(any.getServer().overworld()) + 1); }

    public static DockData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(DockData::new, DockData::load), "indcomplex_drydocks");
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (var e : docks.entrySet()) {
            State s = e.getValue(); CompoundTag c = new CompoundTag();
            c.putString("id", e.getKey()); c.putBoolean("built", s.built); c.putBoolean("skipped", s.skipped); if (s.pause != 0) c.putInt("pause", s.pause); c.putBoolean("registered", s.registered); c.putBoolean("checked", s.checked);
            c.putLong("board", s.board); c.putInt("phase", s.phase); c.putInt("phaseTick", s.phaseTick); c.putString("ship", s.ship);
            c.putInt("stage", s.stage); c.putDouble("work", s.work); c.putInt("placed", s.placed); c.putInt("welders", s.welders); c.putLong("wageDay", s.wageDay);
            c.putString("pending", s.pending); c.putString("owner", s.owner); c.putInt("shape", s.shape);
            CompoundTag d = new CompoundTag(); for (var q : s.delivered.entrySet()) d.putInt(q.getKey(), q.getValue()); c.put("deliv", d);
            CompoundTag x = new CompoundTag(); for (var q : s.extras.entrySet()) x.putInt(q.getKey(), q.getValue()); c.put("extras", x);
            c.put("paid", write(s.paid)); c.put("back", write(s.back));
            if (s.deal != 0) c.putInt("deal", s.deal);
            if (s.subBloc != 0) c.putInt("subBloc", s.subBloc);
            if (!s.crew.isEmpty()) { CompoundTag cr = new CompoundTag(); s.crew.forEach(cr::putInt); c.put("crew", cr); }
            l.add(c);
        }
        t.put("docks", l);
        if (!debts.isEmpty()) { CompoundTag de = new CompoundTag(); debts.forEach(de::putLong); t.put("debts", de); }
        CompoundTag sp = new CompoundTag(); for (var q : spots.entrySet()) sp.putIntArray(q.getKey(), q.getValue()); t.put("spots", sp);
        return t;
    }
    public static DockData load(CompoundTag t, HolderLookup.Provider reg) {
        DockData d = new DockData();
        for (Tag x : t.getList("docks", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x; State s = new State();
            s.built = c.getBoolean("built"); s.skipped = c.getBoolean("skipped"); s.pause = c.getInt("pause"); s.registered = c.getBoolean("registered"); s.checked = c.getBoolean("checked"); s.board = c.getLong("board");
            s.phase = c.getInt("phase"); s.phaseTick = c.getInt("phaseTick"); s.ship = c.getString("ship"); s.stage = c.getInt("stage"); s.work = c.getDouble("work");
            s.placed = c.getInt("placed"); s.welders = c.getInt("welders"); s.wageDay = c.getLong("wageDay"); s.pending = c.getString("pending"); s.owner = c.getString("owner"); s.shape = c.getInt("shape");
            CompoundTag dl = c.getCompound("deliv"); for (String k : dl.getAllKeys()) s.delivered.put(k, dl.getInt(k));
            CompoundTag ex = c.getCompound("extras"); for (String k : ex.getAllKeys()) s.extras.put(k, ex.getInt(k));
            if (c.contains("paid")) read(c.getCompound("paid"), s.paid); else rebuildPaid(s);
            read(c.getCompound("back"), s.back);
            s.deal = c.getInt("deal");
            s.subBloc = c.getInt("subBloc");
            CompoundTag cr = c.getCompound("crew"); for (String k : cr.getAllKeys()) s.crew.put(k, cr.getInt(k));
            d.docks.put(c.getString("id"), s);
        }
        CompoundTag de = t.getCompound("debts"); for (String k : de.getAllKeys()) d.debts.put(k, de.getLong(k));
        CompoundTag sp = t.getCompound("spots");
        for (String k : sp.getAllKeys()) if (sp.getIntArray(k).length == 2) d.spots.put(k, sp.getIntArray(k));
        return d;
    }
    public BlockPos boardPos(String id) { State s = docks.get(id); return s == null || s.board == 0 ? null : BlockPos.of(s.board); }

    /** Launch a finished coaster or cargo freighter into the shipping company's fleet. null = started, else why not. */
    public static String launchForCargo(ServerLevel lv, String dockId, String account) {
        DockDef d = DockDef.get(dockId);
        DockData.State st = DockData.get(lv).docks.get(dockId);
        if (d == null || st == null || !(st.ship.equals("coaster") || st.ship.equals("cargo_freighter")))
            return "Only a finished coaster or cargo freighter can join the shipping fleet.";
        return DockOps.launch(lv, d, st, "cargo:" + account);
    }
}
