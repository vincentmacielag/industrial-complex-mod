/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Slot;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.MapLayers.Icon;
import net.indcomplex.map.MapLayers.Mark;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * maptrue: the places a player can find. The mod's random structures are worked out from the structure placement (no chunk is made or
 * loaded), a little each tick around the players, and kept in the world. Plus map sites, company lots and the player's own buildings.
 */
public final class MapPlaces {
    private MapPlaces() {}

    static final String PLACES = "places";
    private static final int RADIUS = 5000;
    /** Criminal places: found on foot only (the hideout layer shows them once known). */
    private static final Set<String> HIDDEN = Set.of("fence_hideout");

    record Cand(String set, int rx, int rz) {
        String key() { return set + "|" + rx + "|" + rz; }
    }

    static final class Found extends SavedData {
        final Set<String> done = new HashSet<>();
        final Map<Long, String> at = new LinkedHashMap<>(); // chunk -> structure id path

        static Found of(MinecraftServer sv) {
            return sv.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Found::new, Found::load, null), "indcomplex_mapplaces");
        }
        static Found load(CompoundTag t, HolderLookup.Provider r) {
            Found f = new Found();
            for (Tag s : t.getList("done", Tag.TAG_STRING)) f.done.add(s.getAsString());
            for (Tag e : t.getList("at", Tag.TAG_COMPOUND)) f.at.put(((CompoundTag) e).getLong("c"), ((CompoundTag) e).getString("s"));
            return f;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            ListTag d = new ListTag(), a = new ListTag();
            for (String s : done) d.add(net.minecraft.nbt.StringTag.valueOf(s));
            for (var e : at.entrySet()) { CompoundTag c = new CompoundTag(); c.putLong("c", e.getKey()); c.putString("s", e.getValue()); a.add(c); }
            t.put("done", d); t.put("at", a);
            return t;
        }
    }

    private static final ArrayDeque<Cand> queue = new ArrayDeque<>();
    private static int refillAt, turn;
    /** Working out one spot can take a quarter second (generator heights), so it runs beside the server tick, as vanilla world generation does. */
    private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread th = new Thread(r, "indcomplex-mapplaces");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY);
        return th;
    });
    private record Done(MinecraftServer server, String key, long chunk, String id) {}
    private static final java.util.concurrent.ConcurrentLinkedQueue<Done> results = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final Set<String> pending = new HashSet<>();
    static long worstNanos; // on the server thread

    static void init() {
        NeoForge.EVENT_BUS.addListener(MapPlaces::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { queue.clear(); results.clear(); pending.clear(); refillAt = 0; });
        MapLayers.layer(new MapLayers.Layer(PLACES, "Industry and places", Icon.YARD, 0xFFD6A15C, true));
        MapLayers.add(PLACES, MapPlaces::places);
        MapLayers.add(MapLayers.LAUNCH, MapPlaces::launchPlaces);
        MapLayers.add(MapLayers.LAND_OWN, MapPlaces::ownBuildings);
    }

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        int now = sv.getTickCount();
        if (now < 200 || now % 2 != 0 || !NationMap.mapMode || !Lanes.on("maptrue") || sv.getPlayerList().getPlayers().isEmpty()) return;
        if (queue.isEmpty() && pending.isEmpty() && results.isEmpty()) {
            if (now < refillAt) return;
            refillAt = now + 200;
            var players = sv.getPlayerList().getPlayers();   // one player a pass: a full server does not add up in one tick
            ServerPlayer p = players.get(Math.floorMod(turn++, players.size()));
            if (p.level() == sv.overworld()) queueAround(sv, p.getBlockX(), p.getBlockZ(), RADIUS);
        }
        work(sv);
    }

    /** The mod's set is known by its first structure: world/NoStructures hands the sets out without their own keys. Null = not ours. */
    private static String ours(StructureSet set) {
        var key = set.structures().isEmpty() ? null : set.structures().get(0).structure().unwrapKey().orElse(null);
        return key == null || !key.location().getNamespace().equals("indcomplex") ? null : key.location().getPath();
    }

    /** Puts every region not yet looked at within r blocks in line, the nearest first. */
    static void queueAround(MinecraftServer sv, int x, int z, int r) {
        long start = System.nanoTime();
        Found f = Found.of(sv);
        List<Cand> add = new ArrayList<>();
        Map<Cand, Long> far = new java.util.HashMap<>();
        for (var h : sv.overworld().getChunkSource().getGeneratorState().possibleStructureSets()) {
            String name = ours(h.value());
            if (name == null || !(h.value().placement() instanceof RandomSpreadStructurePlacement p)) continue;
            int span = p.spacing() * 16;
            for (int rx = Math.floorDiv(x - r, span); rx <= Math.floorDiv(x + r, span); rx++) for (int rz = Math.floorDiv(z - r, span); rz <= Math.floorDiv(z + r, span); rz++) {
                Cand c = new Cand(name, rx, rz);
                long dx = (long) rx * span + span / 2 - x, dz = (long) rz * span + span / 2 - z;
                if (dx * dx + dz * dz <= (long) r * r && !f.done.contains(c.key())) { add.add(c); far.put(c, dx * dx + dz * dz); }
            }
        }
        add.sort(Comparator.comparingLong(far::get));
        queue.addAll(add);
        worstNanos = Math.max(worstNanos, System.nanoTime() - start);
    }

    /** check: what one refill of the full radius costs the server thread; nothing stays queued. */
    static long refillNanos(MinecraftServer sv, int x, int z) {
        var before = new ArrayList<>(queue);
        queue.clear();
        long start = System.nanoTime();
        queueAround(sv, x, z, RADIUS);
        long took = System.nanoTime() - start;
        queue.clear();
        queue.addAll(before);
        return took;
    }

    /** One step on the server thread: takes in what is worked out and hands over the next spot. Returns how many are left. */
    static int work(MinecraftServer sv) {
        long start = System.nanoTime();
        Found f = Found.of(sv);
        for (Done d; (d = results.poll()) != null; ) {
            if (d.server != sv) continue;
            pending.remove(d.key);
            f.done.add(d.key);
            if (d.id != null) f.at.put(d.chunk, d.id);
            f.setDirty();
        }
        while (pending.size() < 4 && !queue.isEmpty()) {
            Cand c = queue.poll();
            if (f.done.contains(c.key()) || !pending.add(c.key())) continue;
            ServerLevel lv = sv.overworld();
            var state = lv.getChunkSource().getGeneratorState();
            state.ensureStructuresGenerated();
            WORKER.execute(() -> {
                Done d = new Done(sv, c.key(), 0, null);
                try { d = look(lv, c); }
                catch (Throwable ex) { net.indcomplex.IndComplex.LOG.warn("map places: {} not worked out: {}", c.key(), ex.toString()); }
                results.add(d);
            });
        }
        worstNanos = Math.max(worstNanos, System.nanoTime() - start);
        return queue.size() + pending.size();
    }

    private static Done look(ServerLevel lv, Cand c) {
        Done none = new Done(lv.getServer(), c.key(), 0, null);
        var state = lv.getChunkSource().getGeneratorState();
        for (var h : state.possibleStructureSets()) {
            if (!c.set.equals(ours(h.value()))) continue;
            StructureSet set = h.value();
            var p = (RandomSpreadStructurePlacement) set.placement();
            ChunkPos at = p.getPotentialStructureChunk(state.getLevelSeed(), c.rx * p.spacing(), c.rz * p.spacing());
            if (Math.abs(at.getMiddleBlockX()) > NationMap.BORDER || Math.abs(at.getMiddleBlockZ()) > NationMap.BORDER || atSea(at) || !p.isStructureChunk(state, at.x, at.z)) return none;
            for (var entry : set.structures()) { // our sets hold one structure each
                Structure s = entry.structure().value();
                var gen = lv.getChunkSource().getGenerator();
                StructureStart st = s.generate(lv.registryAccess(), gen, gen.getBiomeSource(), state.randomState(), lv.getServer().getStructureManager(),
                        state.getLevelSeed(), at, 0, lv, s.biomes()::contains);
                if (!st.isValid()) continue;
                String id = entry.structure().unwrapKey().map(k -> k.location().getPath()).orElse(c.set);
                return HIDDEN.contains(id) ? none : new Done(lv.getServer(), c.key(), at.toLong(), id);
            }
            return none;
        }
        return none;
    }

    /** Open sea all round: nothing of ours stands there, and asking the generator costs far more than the map raster. */
    private static boolean atSea(ChunkPos c) {
        NationMap m = NationMap.get();
        for (int dx = -96; dx <= 96; dx += 96) for (int dz = -96; dz <= 96; dz += 96)
            if (m.heightAt(c.getMiddleBlockX() + dx, c.getMiddleBlockZ() + dz) >= 62) return false;
        return true;
    }

    static String title(String id) {
        var s = net.indcomplex.world.Sites.get(id);
        if (s != null) return s.name();
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    /** The structures found so far; one in a loaded chunk that does not have it is dropped (an older world). */
    private static void structures(ServerPlayer p, boolean launch, Consumer<Mark> out) {
        if (!Lanes.on("maptrue") || !NationMap.mapMode) return;
        Found f = Found.of(p.server);
        ServerLevel lv = p.server.overworld();
        var reg = lv.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        double px = p.getX(), pz = p.getZ();
        List<Map.Entry<Long, String>> all = new ArrayList<>(f.at.entrySet());
        all.removeIf(e -> e.getValue().equals("launch_facility") != launch);
        all.sort(Comparator.comparingDouble(e -> { ChunkPos c = new ChunkPos(e.getKey()); return Math.hypot(c.getMiddleBlockX() - px, c.getMiddleBlockZ() - pz); }));
        if (all.size() > 250) all = all.subList(0, 250);
        all.sort(Map.Entry.comparingByKey()); // a steady order: an unchanged layer is not sent again
        for (var e : all) {
            ChunkPos c = new ChunkPos(e.getKey());
            LevelChunk chunk = lv.getChunkSource().getChunkNow(c.x, c.z);
            if (chunk != null) {
                Structure s = reg.get(net.indcomplex.core.Reg.id(e.getValue()));
                StructureStart st = s == null ? null : chunk.getStartForStructure(s);
                if (st == null || !st.isValid()) continue;
            }
            out.accept(Mark.at("st_" + e.getKey(), title(e.getValue()), c.getMiddleBlockX(), c.getMiddleBlockZ())
                    .icon(launch ? Icon.LAUNCH : Icon.YARD).text(launch ? "A launch site." : "Found out in the country."));
        }
    }

    private static void places(ServerPlayer p, Consumer<Mark> out) {
        if (!Lanes.on("maptrue") || !NationMap.mapMode) return;
        for (NationMap.Site s : NationMap.get().sites) {
            String what = switch (s.kind()) { case "plant" -> "Works."; case "base" -> "Military base."; case "hamlet" -> "Hamlet."; case "dock" -> "Dock."; case "outpost" -> "Outpost."; default -> null; };
            if (what == null || s.name() == null || s.name().isEmpty()) continue;
            out.accept(Mark.at("site_" + s.id(), s.name(), s.x(), s.z()).icon(s.kind().equals("hamlet") ? Icon.TOWN : s.kind().equals("dock") ? Icon.PORT : Icon.YARD).text(what));
        }
        structures(p, false, out);
    }

    private static void launchPlaces(ServerPlayer p, Consumer<Mark> out) {
        if (!Lanes.on("maptrue")) return;
        for (Lot l : lots()) if (l.rockets) out.accept(Mark.at("co_" + l.id, l.name, l.x, l.z).icon(Icon.LAUNCH).area(l.w, l.d).text("A rocket company's site."));
        structures(p, true, out);
    }

    record Lot(String id, String name, String trade, boolean rockets, int x, int z, int w, int d) {}
    private static List<Lot> lots;

    /** The other companies' lots (npc_companies.json on the lots of areas.json). */
    static synchronized List<Lot> lots() {
        if (lots != null) return lots;
        List<Lot> out = new ArrayList<>();
        try {
            Map<String, JsonObject> cos = new LinkedHashMap<>();
            for (JsonElement e : read("npc_companies").getAsJsonArray("companies")) cos.put(e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject());
            for (JsonElement e : read("nations_map/areas").getAsJsonArray("areas")) {
                JsonObject a = e.getAsJsonObject();
                String area = a.get("id").getAsString();
                if (a.has("hq")) for (var h : a.getAsJsonObject("hq").entrySet()) lot(out, cos.get(h.getKey()), area, h.getValue(), " headquarters");
                if (a.has("branches")) for (var b : a.getAsJsonObject("branches").entrySet())
                    lot(out, cos.get(b.getValue().getAsString()), area + "_" + b.getKey(), a.getAsJsonObject("lots").get(b.getKey()), "");
            }
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("map places: company lots not read", ex); }
        return lots = out;
    }

    private static void lot(List<Lot> out, JsonObject c, String where, JsonElement rect, String suffix) {
        if (c == null || rect == null) return;
        var r = rect.getAsJsonArray();
        int x0 = r.get(0).getAsInt(), z0 = r.get(1).getAsInt(), x1 = r.get(2).getAsInt(), z1 = r.get(3).getAsInt();
        String trade = c.get("trade").getAsString();
        out.add(new Lot(where + "_" + c.get("id").getAsString(), c.get("name").getAsString() + suffix, trade, trade.equals("rockets"),
                (x0 + x1) / 2, (z0 + z1) / 2, Math.abs(x1 - x0) + 1, Math.abs(z1 - z0) + 1));
    }

    private static JsonObject read(String name) throws Exception {
        try (var in = MapPlaces.class.getResourceAsStream("/data/indcomplex/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void ownBuildings(ServerPlayer p, Consumer<Mark> out) {
        if (!Lanes.on("maptrue")) return;
        PropertyData d = PropertyData.get(p.server.overworld());
        List<Claim> mine = new ArrayList<>(d.lots.values());
        mine.addAll(d.deeds); mine.addAll(d.exts);
        mine.removeIf(c -> c.owner == null || !c.isMember(p.getUUID()));
        for (Order o : CampusData.get(p.server).orders.values()) {
            if (mine.stream().noneMatch(c -> c.kind == o.claimKind && c.id == o.claimId)) continue;
            int i = 0;
            for (Slot s : o.slots) {
                i++;
                if (!s.kind.equals("building") || s.state != Slot.State.DONE) continue;
                out.accept(Mark.at("bld_" + o.id + "_" + i, title(s.piece), (s.x0 + s.x1) / 2, (s.z0 + s.z1) / 2)
                        .area(s.x1 - s.x0 + 1, s.z1 - s.z0 + 1).color(0xFFD1D5DB).text("Your building."));
            }
        }
    }
}
