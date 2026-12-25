/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.function.Consumer;

public final class SpaceData extends SavedData {
    public static final int VERSION = 1;
    public static final String BAG_OFFERS = "offers", BAG_OWED = "owed", BAG_WINDOW = "window", BAG_FIRSTS = "firsts",
            BAG_REPORTS = "reports", BAG_SATELLITES = "satellites", BAG_CREW = "crew", BAG_MOON = "moon";

    public final Map<UUID, Vehicle> vehicles = new LinkedHashMap<>();
    public final Map<UUID, Flight> flights = new LinkedHashMap<>();
    private final Map<BlockPos, SiteRec> pieces = new LinkedHashMap<>();
    private CompoundTag bags = new CompoundTag(), heirs = new CompoundTag();
    private final ListTag badVehicles = new ListTag(), badFlights = new ListTag(), badPieces = new ListTag();
    private CompoundTag raw = new CompoundTag();
    private boolean broken;
    private int loadedVersion = VERSION;
    /** True when clients need a new copy. */
    boolean resync = true;

    public static SpaceData get(MinecraftServer s) {
        SpaceData d = s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SpaceData::new, SpaceData::load, null), "indcomplex_space");
        if (d.loadedVersion != VERSION) d.backUp(s);
        return d;
    }

    public boolean broken() { return broken; }
    public void changed() { resync = true; setDirty(); }
    public CompoundTag bag(String name) {
        if (!bags.contains(name)) bags.put(name, new CompoundTag());
        return bags.getCompound(name);
    }

    // pieces
    public Collection<SiteRec> pieces() { return pieces.values(); }
    public SiteRec piece(BlockPos p) { return pieces.get(p); }
    public void addPiece(BlockPos p, String piece, Direction facing, String owner) {
        pieces.put(p.immutable(), new SiteRec(p.immutable(), piece, facing, owner)); changed();
    }
    public void removePiece(BlockPos p) { if (pieces.remove(p) != null) changed(); }
    public void setPieceOwner(BlockPos p, String owner) {
        SiteRec r = pieces.get(p);
        if (r != null && !r.owner().equals(owner)) { pieces.put(r.pos(), r.withOwner(owner)); changed(); }
    }

    // records
    public List<Vehicle> vehiclesOf(String owner) { return vehicles.values().stream().filter(v -> v.owner.equals(owner)).toList(); }
    public List<Flight> flightsOf(String owner) { return flights.values().stream().filter(f -> f.owner.equals(owner)).toList(); }
    public Vehicle vehicleOnMount(BlockPos mount) {
        for (Vehicle v : vehicles.values()) if (v.mountPos.equals(mount) && !Big.isShip(v)) return v;
        return null;
    }
    public Flight activeFlightAt(BlockPos mount) {
        for (Flight f : flights.values()) if (f.active() && f.mountPos.equals(mount)) return f;
        return null;
    }

    // owners
    Set<String> ownerKeys() {
        Set<String> o = new HashSet<>();
        for (Vehicle v : vehicles.values()) o.add(v.owner);
        for (Flight f : flights.values()) o.add(f.owner);
        for (SiteRec r : pieces.values()) o.add(r.owner());
        o.remove("");
        return o;
    }
    void heir(String biz, UUID owner) {
        if (!heirs.hasUUID(biz) || !heirs.getUUID(biz).equals(owner)) { heirs.putUUID(biz, owner); setDirty(); }
    }
    UUID heirOf(String biz) { return heirs.hasUUID(biz) ? heirs.getUUID(biz) : null; }
    void renameOwner(String from, String to) {
        for (Vehicle v : vehicles.values()) if (v.owner.equals(from)) v.owner = to;
        for (Flight f : flights.values()) if (f.owner.equals(from)) f.owner = to;
        for (SiteRec r : new ArrayList<>(pieces.values())) if (r.owner().equals(from)) pieces.put(r.pos(), r.withOwner(to));
        changed();
    }

    // save and load
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        if (broken) return raw.copy();
        CompoundTag t = raw.copy();
        t.putInt("version", VERSION);
        ListTag v = badVehicles.copy(), f = badFlights.copy(), p = badPieces.copy();
        for (Vehicle x : vehicles.values()) v.add(x.save());
        for (Flight x : flights.values()) f.add(x.save());
        for (SiteRec x : pieces.values()) {
            CompoundTag e = new CompoundTag();
            e.putLong("p", x.pos().asLong()); e.putString("id", x.piece()); e.putInt("f", x.facing().get3DDataValue()); e.putString("o", x.owner());
            p.add(e);
        }
        t.put("vehicles", v); t.put("flights", f); t.put("pieces", p); t.put("bags", bags); t.put("heirs", heirs);
        return t;
    }

    public static SpaceData load(CompoundTag tag, HolderLookup.Provider reg) {
        SpaceData d = new SpaceData();
        d.raw = tag.copy();
        try {
            d.loadedVersion = tag.getInt("version");
            if (d.loadedVersion > VERSION) throw new IllegalStateException("written by a newer version " + d.loadedVersion);
            each(tag, "vehicles", d.badVehicles, e -> { Vehicle v = Vehicle.load(e); d.vehicles.put(v.id, v); });
            each(tag, "flights", d.badFlights, e -> { Flight f = Flight.load(e); d.flights.put(f.id, f); });
            each(tag, "pieces", d.badPieces, e -> {
                if (!e.contains("p") || e.getString("id").isEmpty()) throw new IllegalStateException("piece without place or id");
                BlockPos p = BlockPos.of(e.getLong("p"));
                d.pieces.put(p, new SiteRec(p, e.getString("id"), Direction.from3DDataValue(e.getInt("f")), e.getString("o")));
            });
            d.bags = tag.getCompound("bags").copy();
            d.heirs = tag.getCompound("heirs").copy();
        } catch (Throwable ex) {
            IndComplex.LOG.error("space data could not be read; kept as it is, rockets stand still", ex);
            d.broken = true;
        }
        return d;
    }
    private static void each(CompoundTag tag, String key, ListTag bad, Consumer<CompoundTag> read) {
        for (Tag e : tag.getList(key, Tag.TAG_COMPOUND)) {
            try { read.accept((CompoundTag) e); }
            catch (Throwable ex) { IndComplex.LOG.error("space: one {} entry could not be read; kept", key, ex); bad.add(e.copy()); }
        }
    }
    private void backUp(MinecraftServer s) {
        try {
            Path f = s.getWorldPath(LevelResource.ROOT).resolve("data/indcomplex_space.dat");
            if (Files.exists(f)) Files.copy(f, f.resolveSibling("indcomplex_space.dat.v" + loadedVersion + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ex) { IndComplex.LOG.warn("space: could not copy the old data file aside", ex); }
        loadedVersion = VERSION;
    }
}
