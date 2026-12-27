/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Known ports and each player's active freight job (world-wide, stored with the overworld). */
public class NavalData extends SavedData {
    public static final class Port {
        public BlockPos pos; public String name; public boolean searched;
        /** Set for ports with a known layout (built by PortBuilder): shore origin, seaward direction, deck level, last day a ship was sent. */
        public BlockPos origin; public net.minecraft.core.Direction dir; public int deckY; public long lastShipDay = -1;
        /** Player-built naval port metadata (Coastal Shipyard & Naval Port). */
        public boolean playerPort; public UUID owner; public String biz = ""; public String dockId = "";
        Port(BlockPos pos, String name) { this.pos = pos; this.name = name; }
        public boolean hasLayout() { return origin != null && dir != null; }
        public BlockPos dockBlock() { return PortBuilder.worldPos(origin, dir, 5, 6, 1, deckY); }
        public boolean isOwnerOrMember(UUID u) {
            if (!playerPort || u == null) return false;
            if (u.equals(owner)) return true;
            return !biz.isEmpty() && net.indcomplex.business.Business.isMember(biz, u);
        }
    }
    public static final class ActiveJob {
        public final String item; public final int count; public final BlockPos origin, dest; public final String destName; public final long reward;
        /** the freighter the load was put on; null for a job saved before this was remembered */
        public UUID ship;
        ActiveJob(String item, int count, BlockPos origin, BlockPos dest, String destName, long reward) {
            this.item = item; this.count = count; this.origin = origin; this.dest = dest; this.destName = destName; this.reward = reward;
        }
    }

    private static final String[] FIRST = {"Gull", "Brass", "Pelican", "Anchor", "Fogbank", "Driftwood", "Tern", "Saltmarsh", "Granite", "Lantern",
            "Heron", "Copper", "Windward", "Barnacle", "Cormorant", "Ironwater", "Harbor", "Kestrel", "Mariner", "Stormline"};
    private static final String[] SECOND = {"Point", "Cove", "Landing", "Quay", "Bay", "Wharf", "Docks", "Reach", "Basin", "Roads"};

    /** Ports found by the world generator (worldgen thread cannot touch SavedData): drained on the server tick. */
    public static final java.util.concurrent.ConcurrentLinkedQueue<long[]> PENDING = new java.util.concurrent.ConcurrentLinkedQueue<>();
    public final Map<Long, Port> ports = new LinkedHashMap<>();

    /** Register a port with its layout (or complete a kiosk-created record that is near it). */
    public Port registerPort(BlockPos origin, net.minecraft.core.Direction dir, int deckY) {
        Port p = null;
        for (Port q : ports.values()) if (q.origin != null && q.origin.distSqr(origin) < 9) { p = q; break; }
        if (p == null) {
            p = nearest(origin, 40);
            if (p != null && p.origin != null) p = null;
        }
        if (p == null) { p = new Port(origin, nameFor(origin)); ports.put(origin.asLong(), p); }
        p.origin = origin; p.dir = dir; p.deckY = deckY; p.pos = origin;
        setDirty();
        return p;
    }
    /** Register a player-owned Naval Port pier (attached to a Coastal Shipyard). */
    public Port registerPlayerPort(BlockPos origin, net.minecraft.core.Direction dir, int deckY, String name, UUID owner, String biz, String dockId) {
        Port p = ports.get(origin.asLong());
        if (p == null) {
            p = new Port(origin, name == null || name.isEmpty() ? nameFor(origin) : name);
            ports.put(origin.asLong(), p);
        } else if (name != null && !name.isEmpty()) {
            p.name = name;
        }
        p.origin = origin; p.dir = dir; p.deckY = deckY; p.pos = origin;
        p.playerPort = true; p.owner = owner; p.biz = biz == null ? "" : biz; p.dockId = dockId == null ? "" : dockId;
        setDirty();
        return p;
    }

    public void drainPending() {
        long[] a;
        while ((a = PENDING.poll()) != null) registerPort(BlockPos.of(a[0]), net.minecraft.core.Direction.from2DDataValue((int) a[1]), (int) a[2]);
    }
    public final Map<UUID, ActiveJob> jobs = new HashMap<>();

    public static NavalData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(NavalData::new, NavalData::load), "indcomplex_naval");
    }

    public static String nameFor(BlockPos p) {
        int h = Objects.hash(p.getX() >> 5, p.getZ() >> 5) & 0x7fffffff;
        return "Port " + FIRST[h % FIRST.length] + " " + SECOND[(h / 31) % SECOND.length];
    }

    /** The port record near a position (creating one at pos if none within range). */
    public Port ensurePort(BlockPos pos) {
        Port p = nearest(pos, 90);
        if (p != null) return p;
        p = new Port(pos, nameFor(pos));
        ports.put(pos.asLong(), p);
        setDirty();
        return p;
    }
    public Port nearest(BlockPos pos, double maxDist) {
        Port best = null; double bd = maxDist * maxDist;
        for (Port p : ports.values()) {
            double dx = p.pos.getX() - pos.getX(), dz = p.pos.getZ() - pos.getZ(), d = dx * dx + dz * dz;
            if (d <= bd) { bd = d; best = p; }
        }
        return best;
    }
    public Port add(BlockPos pos) {
        Port ex = nearest(pos, 90);
        if (ex != null) return ex;
        Port p = new Port(pos, nameFor(pos));
        ports.put(pos.asLong(), p);
        setDirty();
        return p;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag pl = new ListTag();
        for (Port p : ports.values()) {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", p.pos.asLong()); c.putString("name", p.name); c.putBoolean("searched", p.searched);
            if (p.hasLayout()) { c.putLong("origin", p.origin.asLong()); c.putInt("dir", p.dir.get2DDataValue()); c.putInt("deckY", p.deckY); }
            c.putLong("lastShipDay", p.lastShipDay);
            if (p.playerPort) {
                c.putBoolean("playerPort", true);
                if (p.owner != null) c.putUUID("owner", p.owner);
                if (!p.biz.isEmpty()) c.putString("biz", p.biz);
                if (!p.dockId.isEmpty()) c.putString("dockId", p.dockId);
            }
            pl.add(c);
        }
        t.put("ports", pl);
        ListTag jl = new ListTag();
        for (var e : jobs.entrySet()) {
            ActiveJob j = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putUUID("player", e.getKey()); c.putString("item", j.item); c.putInt("count", j.count);
            c.putLong("origin", j.origin.asLong()); c.putLong("dest", j.dest.asLong()); c.putString("destName", j.destName); c.putLong("reward", j.reward);
            if (j.ship != null) c.putUUID("ship", j.ship);
            jl.add(c);
        }
        t.put("jobs", jl);
        return t;
    }

    public static NavalData load(CompoundTag t, HolderLookup.Provider reg) {
        NavalData d = new NavalData();
        for (Tag x : t.getList("ports", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Port p = new Port(BlockPos.of(c.getLong("pos")), c.getString("name"));
            p.searched = c.getBoolean("searched");
            if (c.contains("origin")) { p.origin = BlockPos.of(c.getLong("origin")); p.dir = net.minecraft.core.Direction.from2DDataValue(c.getInt("dir")); p.deckY = c.getInt("deckY"); }
            p.lastShipDay = c.contains("lastShipDay") ? c.getLong("lastShipDay") : -1;
            if (c.getBoolean("playerPort")) {
                p.playerPort = true;
                if (c.hasUUID("owner")) p.owner = c.getUUID("owner");
                p.biz = c.getString("biz");
                p.dockId = c.getString("dockId");
            }
            d.ports.put(p.pos.asLong(), p);
        }
        for (Tag x : t.getList("jobs", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.jobs.put(c.getUUID("player"), new ActiveJob(c.getString("item"), c.getInt("count"), BlockPos.of(c.getLong("origin")),
                    BlockPos.of(c.getLong("dest")), c.getString("destName"), c.getLong("reward")));
            if (c.hasUUID("ship")) d.jobs.get(c.getUUID("player")).ship = c.getUUID("ship");
        }
        return d;
    }
}
