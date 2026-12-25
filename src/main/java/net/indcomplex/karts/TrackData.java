/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Every timing track: its gates and best laps. Kept in the world save, so breaking a board loses no times. */
public class TrackData extends SavedData {
    public static final int TOP = 10, MAX_GATES = 16;

    public record Rec(UUID driver, String name, long millis) {}

    public static final class Track {
        public final String dim;
        public final BlockPos board;
        public UUID owner;
        public boolean active = true;
        /** goes up when the gates change, so a lap already running on the old layout is dropped; not saved */
        public int rev;
        /** each gate is the list of its strip blocks; gate 0 is start and finish */
        public final List<long[]> gates = new ArrayList<>();
        /** best laps per vehicle item id, fastest first, one per driver */
        public final Map<String, List<Rec>> best = new TreeMap<>();

        Track(String dim, BlockPos board) { this.dim = dim; this.board = board; }

        /** shortest possible lap in blocks: the nearest points of each pair of gates that follow each other */
        public double loopLength() {
            double sum = 0;
            for (int i = 0; i < gates.size(); i++) {
                double near = Double.MAX_VALUE;
                for (long a : gates.get(i)) for (long b : gates.get((i + 1) % gates.size()))
                    near = Math.min(near, Math.sqrt(BlockPos.of(a).distSqr(BlockPos.of(b))));
                if (near < Double.MAX_VALUE) sum += near;
            }
            return sum;
        }

        /** puts a lap on the board; true if it is now the fastest for that vehicle */
        public boolean record(String vehicle, UUID driver, String name, long millis) {
            List<Rec> l = best.computeIfAbsent(vehicle, k -> new ArrayList<>());
            for (Iterator<Rec> it = l.iterator(); it.hasNext(); ) {
                Rec r = it.next();
                if (!r.driver().equals(driver)) continue;
                if (r.millis() <= millis) return false;
                it.remove();
            }
            l.add(new Rec(driver, name, millis));
            l.sort(Comparator.comparingLong(Rec::millis));
            while (l.size() > TOP) l.remove(l.size() - 1);
            return l.get(0).driver().equals(driver) && l.get(0).millis() == millis;
        }

        public long bestOf(String vehicle) {
            List<Rec> l = best.get(vehicle);
            return l == null || l.isEmpty() ? 0 : l.get(0).millis();
        }
    }

    private final Map<String, Track> tracks = new LinkedHashMap<>();
    /** goes up with every change of the gates, so the timer knows to rebuild its lookup */
    public int layout;

    private static final SavedData.Factory<TrackData> FACTORY = new SavedData.Factory<>(TrackData::new, TrackData::load);

    public static TrackData get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(FACTORY, "indcomplex_kart_tracks"); }

    public static String key(String dim, BlockPos board) { return dim + "@" + board.asLong(); }
    public static String key(ServerLevel l, BlockPos board) { return key(l.dimension().location().toString(), board); }

    public Track track(String key) { return tracks.get(key); }
    public Collection<Track> all() { return tracks.values(); }

    public Track make(ServerLevel l, BlockPos board) {
        setDirty();
        return tracks.computeIfAbsent(key(l, board), k -> new Track(l.dimension().location().toString(), board.immutable()));
    }

    public void forget(String key) { if (tracks.remove(key) != null) changedLayout(); }

    public void changedLayout() { layout++; setDirty(); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag list = new ListTag();
        for (Track t : tracks.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("dim", t.dim);
            c.putLong("board", t.board.asLong());
            if (t.owner != null) c.putUUID("owner", t.owner);
            c.putBoolean("active", t.active);
            ListTag gates = new ListTag();
            for (long[] g : t.gates) { CompoundTag x = new CompoundTag(); x.putLongArray("at", g); gates.add(x); }
            c.put("gates", gates);
            ListTag recs = new ListTag();
            for (var e : t.best.entrySet()) for (Rec r : e.getValue()) {
                CompoundTag x = new CompoundTag();
                x.putString("vehicle", e.getKey());
                x.putUUID("driver", r.driver());
                x.putString("name", r.name());
                x.putLong("millis", r.millis());
                recs.add(x);
            }
            c.put("best", recs);
            list.add(c);
        }
        tag.put("tracks", list);
        return tag;
    }

    public static TrackData load(CompoundTag tag, HolderLookup.Provider reg) {
        TrackData d = new TrackData();
        for (Tag raw : tag.getList("tracks", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) raw;
            Track t = new Track(c.getString("dim"), BlockPos.of(c.getLong("board")));
            if (c.hasUUID("owner")) t.owner = c.getUUID("owner");
            t.active = c.getBoolean("active");
            for (Tag g : c.getList("gates", Tag.TAG_COMPOUND)) t.gates.add(((CompoundTag) g).getLongArray("at"));
            for (Tag r : c.getList("best", Tag.TAG_COMPOUND)) {
                CompoundTag x = (CompoundTag) r;
                t.best.computeIfAbsent(x.getString("vehicle"), k -> new ArrayList<>())
                        .add(new Rec(x.getUUID("driver"), x.getString("name"), x.getLong("millis")));
            }
            d.tracks.put(key(t.dim, t.board), t);
        }
        return d;
    }
}
