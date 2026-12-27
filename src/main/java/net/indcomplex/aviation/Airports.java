/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aviation;

import com.google.gson.Gson;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.map.NationMap;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.ship.ShipData;
import net.indcomplex.ship.Travel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.InputStreamReader;
import java.util.*;

/** The civilian airports and airstrips: loads airports.json, registers them as flight stops and builds them chunk by chunk as players come near. */
public final class Airports {
    private Airports() {}
    static final int MARGIN = 20;
    private static List<Ap> ALL = List.of();
    private static final Map<String, Ap> BY_ID = new LinkedHashMap<>();
    private static final Map<String, AirLayout> LAY = new HashMap<>();
    private static final Map<String, LongArrayList> CHUNKS = new HashMap<>();
    private static boolean loaded, registered;
    /** Every airport is closed until an operator opens it (/indc air open <id>). Open, it is looked over as a whole (AirCheck) and only then built. */
    public static final String NOT_OPEN = "airport not open yet", BUILDING = "airport is still being built";
    /** the airport a sale lot belongs to, or null */
    public static Ap ofLot(Claim c) { String p = AirPark.parkOf(c.key); if (p != null && byId(p) != null) return byId(p); for (Ap a : all()) if (c.key.startsWith(a.id + "_")) return a; return null; }
    /** open and checked: it builds, sells tickets and sells its lots */
    public static boolean ready(MinecraftServer sv, Ap a) { AirData d = AirData.get(sv); return d.done.contains("open:" + a.id) && d.done.contains("pass:" + a.id); }
    /** ready and every one of its chunks stands: only then do flights go there */
    public static boolean complete(MinecraftServer sv, Ap a) { return ready(sv, a) && (lazy(a) || missing(AirData.get(sv), a, null, 0).isEmpty()); }
    /** Airports of the new areas ("<area>_air"): open by themselves and are built when somebody first comes near or buys a ticket there. */
    static boolean lazy(Ap a) { return a.id.endsWith("_air"); }
    /** opened but not finished: the reason to show instead of "not open yet" */
    public static boolean building(MinecraftServer sv, ShipData.Stop st) { Ap a = ofStop(st); return a != null && AirData.get(sv).done.contains("open:" + a.id) && !complete(sv, a); }
    private static Ap ofStop(ShipData.Stop st) {
        Ap a = atStop(st.at());
        if (a == null) for (Ap q : all()) if (!q.isPark() && q.name.equals(st.name)) a = q;
        return a;
    }
    /** may a ticket go from or to this airfield stop? Stops that are no airport of ours are not on the list. */
    public static boolean flies(MinecraftServer sv, ShipData.Stop st) {
        Ap a = ofStop(st);
        return a == null || complete(sv, a);
    }

    /** How many sale lots the airfield's layout has (they are registered on the nations map only). */
    public static int lotCount(String id) { load(); Ap a = byId(id); return a == null ? 0 : lay(a).lots.size(); }

    static synchronized void load() {
        if (loaded) return;
        loaded = true;
        use(AirPark.with(read("airports.json"), null));
        IndComplex.LOG.info("[air] {} airports/airstrips loaded", ALL.size());
    }
    static List<Ap> read(String file) {
        try (var in = Airports.class.getResourceAsStream("/data/indcomplex/" + file)) {
            if (in == null) { IndComplex.LOG.warn("[air] {} missing", file); return List.of(); }
            return List.of(new Gson().fromJson(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8), Ap[].class));
        } catch (Exception ex) { IndComplex.LOG.error("[air] cannot read {}", file, ex); return List.of(); }
    }
    private static void use(List<Ap> list) {
        ALL = List.copyOf(list);
        BY_ID.clear(); LAY.clear(); CHUNKS.clear(); BLEND.clear(); planned = null;
        for (Ap p : ALL) BY_ID.put(p.id, p);
        net.indcomplex.world.NoStructures.changed();
    }

    static synchronized void choose(MinecraftServer sv) {
        load();
        ServerLevel lv = sv.overworld();
        AirData d = AirData.get(sv);
        PropertyData pd = PropertyData.get(lv);
        AirPark.load(d);
        Map<String, Ap> old = new HashMap<>();
        for (Ap a : read("airports_032.json")) old.put(a.id, a);
        Gson gson = new Gson();
        List<Ap> out = new ArrayList<>();
        for (Ap jar : AirPark.with(read("airports.json"), d)) {
            String own = d.placed.get(jar.id);
            Ap now = own != null ? gson.fromJson(own, Ap.class) : jar;
            boolean built = d.built.containsKey(now.id) && !d.built.get(now.id).isEmpty();
            boolean owned = pd.exts.stream().anyMatch(c -> c.owner != null && mine(c, now));
            if (built || owned) d.done.add("kept:" + now.id);
            String pin = d.pin.get(now.id);
            Ap use = now;
            if (d.done.contains("kept:" + now.id)) use = pin != null ? gson.fromJson(pin, Ap.class) : old.getOrDefault(now.id, now);
            Ap before = pin != null ? gson.fromJson(pin, Ap.class) : old.getOrDefault(now.id, now);
            if (!same(use, now)) IndComplex.LOG.info("[air] {} stays at its old position {} {} (built or owned here)", use.id, use.cx(), use.cz());
            if (!same(use, before)) {
                IndComplex.LOG.info("[air] {} moves from {} {} to {} {}", use.id, before.cx(), before.cz(), use.cx(), use.cz());
                d.done.remove("pass:" + use.id); d.done.remove("blend:" + use.id); d.held.remove(use.id);
                net.indcomplex.world.Blend.reset(lv, use.id);
            }
            d.pin.put(use.id, gson.toJson(use));
            out.add(use);
        }
        d.setDirty();
        use(out);
    }
    /**
     * /indc air place: take the entry for one airport from world/indc_airports.json and keep it in the save, or (reset) drop it and go back
     * to the jar's. Only for an airport of which nothing stands and nothing is owned. It ends up closed and unchecked, and its stop and
     * unsold lots move at once. Returns null when done, else why not.
     */
    static String place(MinecraftServer sv, Ap a, boolean reset) {
        AirData d = AirData.get(sv);
        ServerLevel lv = sv.overworld();
        if (d.built.containsKey(a.id) && !d.built.get(a.id).isEmpty() || d.done.contains("blend:" + a.id)) return a.id + " is already built or half built here: it stays where it is";
        if (PropertyData.get(lv).exts.stream().anyMatch(c -> c.owner != null && mine(c, a))) return "a lot of " + a.id + " is owned: it stays where it is";
        if (d.done.contains("open:" + a.id) && !d.held.containsKey(a.id)) return a.id + " is open and being checked or built: /indc air close " + a.id + " first";
        Gson gson = new Gson();
        Ap jar = null;
        for (Ap q : AirPark.with(read("airports.json"), null)) if (q.id.equals(a.id)) jar = q;
        boolean filed = jar == null;   // a park only a file knows
        if (filed) jar = AirPark.stub(a.id);
        if (jar == null) return "no entry " + a.id + " in the jar";
        // a filed park taken out while it holds the lots would leave them with no site at all
        if (filed && reset && AirPark.holds(jar)) return a.id + " holds the lots of its town: /indc air close " + a.id + " first";
        Ap to = jar;
        if (!reset) {
            java.nio.file.Path file = sv.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("indc_airports.json").normalize();
            try {
                var root = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file));
                com.google.gson.JsonElement found = null;
                if (root.isJsonArray()) { for (var e : root.getAsJsonArray()) if (e.isJsonObject() && e.getAsJsonObject().has("id") && a.id.equals(e.getAsJsonObject().get("id").getAsString())) found = e; }
                else found = root.getAsJsonObject().get(a.id);
                if (found == null) return "no entry " + a.id + " in " + file;
                to = gson.fromJson(found, Ap.class);
                String bad = wrong(lv, to, jar);
                if (bad != null) return a.id + " in " + file.getFileName() + ": " + bad;
            } catch (java.nio.file.NoSuchFileException ex) { return "there is no file " + file;
            } catch (Exception ex) { return "cannot read " + file + ": " + ex.getMessage(); }
        }
        close(sv, a);
        if (reset) d.placed.remove(a.id); else d.placed.put(a.id, gson.toJson(to));
        d.done.remove("kept:" + a.id);
        d.pin.put(a.id, gson.toJson(to));
        d.setDirty();
        if (filed && reset) {   // gone again: nothing but the file knew it
            d.pin.remove(a.id);
            ALL = ALL.stream().filter(q -> !q.id.equals(a.id)).toList();
            BY_ID.remove(a.id); LAY.remove(a.id); CHUNKS.remove(a.id); BLEND.remove(a.id);
            net.indcomplex.world.NoStructures.changed();
            IndComplex.LOG.info("[air] {} taken out", a.id);
            return null;
        }
        // the one list everything on the server reads, and what was worked out from the old entry
        List<Ap> list = new ArrayList<>(ALL);
        int at = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).id.equals(a.id)) at = i;
        if (at < 0) list.add(to); else list.set(at, to);
        ALL = List.copyOf(list);
        planned = null; BY_ID.put(a.id, to); LAY.remove(a.id); CHUNKS.remove(a.id); BLEND.remove(a.id);
        net.indcomplex.world.Blend.reset(lv, a.id);
        net.indcomplex.world.NoStructures.changed();
        if (registered) registerAll(lv);
        IndComplex.LOG.info("[air] {} placed at {} {} {} ({})", a.id, to.cx(), to.y, to.cz(), reset ? "the jar's entry" : "stored in the save");
        return null;
    }
    private static String wrong(ServerLevel lv, Ap p, Ap jar) {
        if (!jar.id.equals(p.id) || !jar.type.equals(p.type) || jar.name != null && !jar.name.equals(p.name) || !jar.nation.equals(p.nation) || jar.park != p.park) return "id, name, nation, type and park must be as in the jar";
        if (p.town == null) p.town = jar.town;
        if (p.name == null) p.name = p.town + " Aerospace Park";
        if (p.o < 0 || p.o > 3) return "o must be 0..3";
        if (p.y < lv.getMinBuildHeight() + 16 || p.y > lv.getMaxBuildHeight() - 64) return "y is out of range";
        if (Math.abs((long) p.ox) > 29_000_000 || Math.abs((long) p.oz) > 29_000_000) return "ox / oz out of range";
        if (p.fp == null || p.fp.length != 4 || p.fp[0] >= p.fp[2] || p.fp[1] >= p.fp[3] || (long) p.fp[2] - p.fp[0] > 600 || (long) p.fp[3] - p.fp[1] > 600) return "fp must be x0, z0, x1, z1";
        AirLayout l = new AirLayout(p);
        if (l.minX < p.fp[0] || l.minZ < p.fp[1] || l.maxX > p.fp[2] || l.maxZ > p.fp[3]) return "the layout does not fit in fp: it needs " + l.minX + " " + l.minZ + " to " + l.maxX + " " + l.maxZ;
        if (p.link != null && p.link.length > 0) {
            if (p.link.length < 2) return "link needs at least two points";
            for (int i = 0; i < p.link.length; i++) {
                int[] q = p.link[i];
                if (q == null || q.length != 3 || q[2] < lv.getMinBuildHeight() || q[2] >= lv.getMaxBuildHeight()) return "link point " + i + " must be x, z, y";
                if (i > 0 && Math.hypot((double) q[0] - p.link[i - 1][0], (double) q[1] - p.link[i - 1][1]) > 64) return "link point " + i + " is more than 64 from the one before";
            }
            int[] s = p.link[0];
            if (s[0] < p.fp[0] - 8 || s[0] > p.fp[2] + 8 || s[1] < p.fp[1] - 8 || s[1] > p.fp[3] + 8) return "link must start at the pad";
        }
        for (Ap q : ALL) if (!q.id.equals(p.id) && p.fp[0] <= q.fp[2] && p.fp[2] >= q.fp[0] && p.fp[1] <= q.fp[3] && p.fp[3] >= q.fp[1]) return "fp overlaps " + q.id;
        return null;
    }

    private static boolean same(Ap a, Ap b) { return a.o == b.o && a.ox == b.ox && a.oz == b.oz && a.y == b.y && Arrays.equals(a.fp, b.fp) && Arrays.deepEquals(a.link, b.link); }

    /** stop and unsold lots of an airport that has moved since they were registered; the old For Sale boards go on a list to be taken down */
    private static void moveLots(ServerLevel lv, AirData d, Ap a, AirLayout l) {
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (AirLayout.Lot t : l.lots) for (Claim q : pd.exts) {
            if (!q.key.equals(t.key()) || q.owner != null) continue;
            int xa = a.wx(t.u0(), t.v0()), xb = a.wx(t.u1(), t.v1()), za = a.wz(t.u0(), t.v0()), zb = a.wz(t.u1(), t.v1());
            int x0 = Math.min(xa, xb), x1 = Math.max(xa, xb), z0 = Math.min(za, zb), z1 = Math.max(za, zb), y0 = a.g() - 4, y1 = a.g() + 40;
            if (q.x0 == x0 && q.x1 == x1 && q.z0 == z0 && q.z1 == z1 && q.y0 == y0 && q.y1 == y1) continue;
            if (q.signPlaced) d.drop.add(q.signPos);
            q.x0 = x0; q.x1 = x1; q.z0 = z0; q.z1 = z1; q.y0 = y0; q.y1 = y1;
            q.signPos = a.pos(t.signU(), 1, t.signV()).asLong(); q.presetSign = true; q.signPlaced = false; q.turned = false;
            d.drop.remove(q.signPos);
            pd.setDirty(); d.setDirty();
            IndComplex.LOG.info("[air] lot {} moved to {} {}", q.key, x0, z0);
        }
    }
    /** a park's three lots to the park: registered there in a world that has none of them yet, else moved (only unsold ones move) */
    static void sync(ServerLevel lv, Ap p) {
        Set<String> k = AirPark.keys(p);
        if (PropertyData.get(lv.getServer().overworld()).exts.stream().anyMatch(c -> k.contains(c.key))) moveLots(lv, AirData.get(lv.getServer()), p, lay(p));
        else registerLots(lv, p, lay(p));
    }
    static void back(ServerLevel lv, Ap home) { moveLots(lv, AirData.get(lv.getServer()), home, lay(home)); }
    static void forget(Ap a) { LAY.remove(a.id); }
    /** is this lot one that this airport or park sells? */
    static boolean mine(Claim c, Ap a) {
        String p = AirPark.parkOf(c.key);
        return p != null ? p.equals(a.id) : c.key.startsWith(a.id + "_");
    }
    private static void dropBoards(ServerLevel lv) {
        AirData d = AirData.get(lv.getServer());
        if (d.drop.isEmpty()) return;
        for (var it = d.drop.iterator(); it.hasNext(); ) {
            BlockPos p = BlockPos.of(it.nextLong());
            if (!ChunkGate.around(lv, p)) continue;
            if (lv.getBlockState(p).is(net.indcomplex.property.Property.FOR_SALE_SIGN.get())) lv.removeBlock(p, false);
            it.remove(); d.setDirty();
        }
    }
    public static List<Ap> all() { load(); return ALL; }
    /** pads with their blend ring and the access roads, airports and hangar parks (core/Planned) */
    public static List<int[]> plannedFootprints() {
        List<Ap> list = new ArrayList<>(all());
        if (Airports.class.getResource("/data/indcomplex/airparks.json") != null)   // hangar parks, when the jar has them
            for (Ap p : read("airparks.json")) if (!BY_ID.containsKey(p.id)) list.add(p);
        List<int[]> out = new ArrayList<>();
        for (Ap a : list) {
            int m = a.intl() || a.park ? 20 : 56;
            out.add(new int[]{a.fp[0] - m, a.fp[1] - m, a.fp[2] + m, a.fp[3] + m});
            if (a.link != null) for (int i = 1; i < a.link.length; i++) out.add(new int[]{a.link[i - 1][0], a.link[i - 1][1], a.link[i][0], a.link[i][1], 13});
        }
        return out;
    }
    private static List<int[]> planned;
    /** does the box meet land an airport or hangar park is planned on (ring and access road included)? Nations-map worlds only. */
    public static boolean onPlanned(net.minecraft.world.level.levelgen.structure.BoundingBox b) {
        if (!net.indcomplex.map.NationMap.mapMode) return false;
        if (planned == null) planned = plannedFootprints();
        for (int[] r : planned)
            if (r.length == 4 ? r[0] <= b.maxX() && r[2] >= b.minX() && r[1] <= b.maxZ() && r[3] >= b.minZ() : net.indcomplex.core.Planned.near(r, b)) return true;
        return false;
    }
    /** Is this vehicle standing where an airport put one of its own planes? */
    public static boolean onPlaneMark(net.minecraft.world.entity.Entity e) {
        for (Ap a : all()) for (var s : lay(a).sp)
            if (s.k().equals("plane") && Math.abs(e.getX() - s.p().getX() - 0.5) < 0.7 && Math.abs(e.getZ() - s.p().getZ() - 0.5) < 0.7) return true;
        return false;
    }
    public static Ap byId(String id) { load(); return BY_ID.get(id); }
    public static Ap nearest(BlockPos p) {
        Ap best = null; double bd = 1e18;
        for (Ap a : all()) { double d = Math.pow(a.cx() - p.getX(), 2) + Math.pow(a.cz() - p.getZ(), 2); if (d < bd) { bd = d; best = a; } }
        return best;
    }
    static AirLayout lay(Ap a) { return LAY.computeIfAbsent(a.id, k -> new AirLayout(a)); }

    /** true when this stop (a Travel airfield) is run by the aviation module: Travel must not build its own booth there */
    public static boolean managed(ShipData.Stop st) {
        if (!"airfield".equals(st.kind) || st.counter == Long.MIN_VALUE) return false;
        for (Ap a : all()) if (!a.isPark() && lay(a).counter.asLong() == st.counter) return true;
        return false;
    }
    /** the airport whose terminal stop is at (or next to) this position */
    static Ap atStop(BlockPos p) {
        for (Ap a : all()) if (!a.isPark() && Math.abs(lay(a).stop.getX() - p.getX()) < 12 && Math.abs(lay(a).stop.getZ() - p.getZ()) < 12) return a;
        return null;
    }

    // ------------------------------------------------------------------------------------------------ registration (stops + lots)
    static double nationMult(String n) {
        return switch (n) { case "ostrand", "tarnfell" -> 1.5; case "valemont" -> 1.4; case "ironhaven" -> 1.35; case "kaldera" -> 1.1; case "sunreach" -> 1.0; default -> 1.2; };
    }
    static void registerAll(ServerLevel lv) {
        AirData d = AirData.get(lv.getServer());
        for (Ap a : all()) {
            AirLayout l = lay(a);
            try {
                if (a.isPark()) {   // no flight stop; its lots only once it has been opened
                    if (AirPark.holds(a)) sync(lv, a);
                    continue;
                }
                // the stop of a moved airport goes with it (same name), so there is never a second one
                List<ShipData.Stop> mine = ShipData.get(lv.getServer()).stops.stream().filter(s -> "airfield".equals(s.kind) && s.name.equals(a.name)).toList();
                if (!mine.isEmpty() && mine.get(0).pos != l.stop.asLong()) { mine.get(0).pos = l.stop.asLong(); ShipData.get(lv.getServer()).setDirty(); }
                for (int i = 1; i < mine.size(); i++) { ShipData.get(lv.getServer()).stops.remove(mine.get(i)); ShipData.get(lv.getServer()).setDirty(); }
                ShipData.Stop st = Travel.addStop(lv, l.stop, a.name, a.nation, "airfield");
                if (st.counter != l.counter.asLong()) { st.counter = l.counter.asLong(); ShipData.get(lv.getServer()).setDirty(); }
                if (a.park && !d.done.contains("lots:" + a.id)) {
                    registerLots(lv, a, l);
                    d.done.add("lots:" + a.id); d.setDirty();
                } else if (a.park) moveLots(lv, d, a, l);
            } catch (Exception ex) { IndComplex.LOG.error("[air] register {} failed", a.id, ex); }
        }
        registered = true;
        IndComplex.LOG.info("[air] {} airports registered as flight stops", all().stream().filter(a -> !a.isPark()).count());
    }
    private static void registerLots(ServerLevel lv, Ap a, AirLayout l) {
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (AirLayout.Lot t : l.lots) {
            long base = switch (t.kind()) { case "aerospace" -> 10_000_000L; case "hangar" -> 2_500_000L; default -> 1_200_000L; };
            long price = Math.round(base * nationMult(a.nation) / 10000.0) * 10000L;
            int xa = a.wx(t.u0(), t.v0()), xb = a.wx(t.u1(), t.v1()), za = a.wz(t.u0(), t.v0()), zb = a.wz(t.u1(), t.v1());
            BlockPos mn = new BlockPos(Math.min(xa, xb), a.g() - 4, Math.min(za, zb)), mx = new BlockPos(Math.max(xa, xb), a.g() + 40, Math.max(za, zb));
            boolean isNew = pd.exts.stream().noneMatch(q -> q.key.equals(t.key()));
            PropertyExt.register(lv, t.key(), mn, mx, t.kind(), price, a.nation);
            if (isNew) for (Claim q : pd.exts) if (q.key.equals(t.key())) {
                q.signPos = a.pos(t.signU(), 1, t.signV()).asLong(); q.presetSign = true; pd.setDirty();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ what to build, and when
    private static final class Want { Ap ap; BlockPos c; int r; long until; boolean all; }
    private static final Map<String, Want> WANTS = new LinkedHashMap<>();
    private static List<Ap> active = List.of();

    public static void force(Ap a) {
        Want w = new Want(); w.ap = a; w.all = true; w.until = Long.MAX_VALUE; WANTS.put("all:" + a.id, w); FORCED.add(a);
    }

    /** the airport being looked over (one at a time) */
    private static AirCheck check;

    /** null = opened, else why not */
    static String open(MinecraftServer sv, Ap a) {
        if (a.isPark()) { String no = AirPark.take(sv, a); if (no != null) return no; }
        AirData d = AirData.get(sv);
        d.done.add("open:" + a.id); d.held.remove(a.id); d.setDirty();
        IndComplex.LOG.info("[air] {} opened", a.id);
        return null;
    }
    static void close(MinecraftServer sv, Ap a) {
        AirData d = AirData.get(sv);
        d.done.remove("open:" + a.id); d.done.remove("pass:" + a.id); d.held.remove(a.id); d.setDirty();
        WANTS.values().removeIf(w -> w.ap == a); FORCED.remove(a);
        if (check != null && check.a == a) check = null;
        IndComplex.LOG.info("[air] {} closed (what is built stays)", a.id);
        if (a.isPark()) AirPark.giveBack(sv, a);
    }

    /** open airports: check the next unchecked one; after a restart go on building the checked ones */
    private static void jobs(ServerLevel lv) {
        AirData d = AirData.get(lv.getServer());
        if (check == null) for (Ap a : all()) {
            if (!d.done.contains("open:" + a.id) || d.done.contains("pass:" + a.id) || d.held.containsKey(a.id)) continue;
            check = new AirCheck(lv, d, a);
            IndComplex.LOG.info("[air] {} check started", a.id);
            break;
        }
        for (Ap a : all()) if (lazy(a) && d.done.add("auto:" + a.id)) { d.done.add("open:" + a.id); d.done.add("pass:" + a.id); d.setDirty(); }
        for (Ap a : all()) if (!lazy(a) && ready(lv.getServer(), a) && !WANTS.containsKey("all:" + a.id) && d.of(a.id).size() < chunks(a).size()) force(a);
    }
    private static void checkTick(ServerLevel lv) {
        AirData d = AirData.get(lv.getServer());
        Ap a = check.a;
        if (!check.tick(lv, d)) return;
        if (check.held != null) {
            d.held.put(a.id, check.held);
            IndComplex.LOG.warn("[air] {} held, not built: {} stands there (/indc air open {} looks again)", a.id, check.held, a.id);
        } else {
            d.done.add("pass:" + a.id); d.setDirty();
            IndComplex.LOG.info("[air] {} check passed: building", a.id);
            lv.getDataStorage().save();   // the pass is on disk before the first block: a hard stop mid-build never re-checks the airport's own blocks
            force(a);
        }
        d.setDirty();
        check = null;
    }
    /** a ticket was bought for this airport: build around its terminal now. true = the terminal area stands */
    static boolean urgent(MinecraftServer sv, BlockPos dest) {
        Ap a = atStop(dest);
        if (a == null || !ready(sv, a)) return true;
        AirData d = AirData.get(sv);
        AirLayout l = lay(a);
        Want w = WANTS.computeIfAbsent("u:" + a.id, k -> { Want n = new Want(); n.ap = a; n.c = l.stop; n.r = 56; return n; });
        w.until = sv.getTickCount() + 400;
        return missing(d, a, l.stop, 56).isEmpty() && !d.of(a.id).isEmpty();
    }

    static LongArrayList chunks(Ap a) {
        return CHUNKS.computeIfAbsent(a.id, k -> {
            LongOpenHashSet s = new LongOpenHashSet();
            int e = MARGIN + 2;
            for (int cx = (a.fp[0] - e) >> 4; cx <= (a.fp[2] + e) >> 4; cx++) for (int cz = (a.fp[1] - e) >> 4; cz <= (a.fp[3] + e) >> 4; cz++) s.add(ChunkPos.asLong(cx, cz));
            if (a.link != null) for (int[] p : a.link) for (int cx = (p[0] - 14) >> 4; cx <= (p[0] + 14) >> 4; cx++) for (int cz = (p[1] - 14) >> 4; cz <= (p[1] + 14) >> 4; cz++) s.add(ChunkPos.asLong(cx, cz));
            return new LongArrayList(s);
        });
    }
    static List<Long> missing(AirData d, Ap a, BlockPos c, int r) {
        List<Long> out = new ArrayList<>();
        LongOpenHashSet have = d.of(a.id);
        for (long k : chunks(a)) {
            if (have.contains(k)) continue;
            if (c != null) {
                int x = ChunkPos.getX(k) * 16 + 8, z = ChunkPos.getZ(k) * 16 + 8;
                if (Math.abs(x - c.getX()) > r + 8 || Math.abs(z - c.getZ()) > r + 8) continue;
            }
            out.add(k);
        }
        return out;
    }
    public static int[] progress(MinecraftServer sv, Ap a) {
        return new int[]{AirData.get(sv).of(a.id).size(), chunks(a).size()};
    }

    public static void onTick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        if (!NationMap.mapMode) return;
        int tc = sv.getTickCount();
        ServerLevel lv = sv.overworld();
        if (!registered) { if (tc > 200 && tc % 20 == 7) registerAll(lv); return; }
        if (tc % 20 == 11) { dropBoards(lv); jobs(lv); }
        if (check != null) try { checkTick(lv); } catch (Exception ex) {
            IndComplex.LOG.error("[air] check of {} failed", check.a.id, ex);
            AirData.get(sv).held.put(check.a.id, "the check failed: " + ex); AirData.get(sv).setDirty(); check = null;
        }
        if (tc % 20 == 3) refreshActive(lv);
        if (tc % 2 != 0) return;
        try { step(lv, tc); } catch (Exception ex) { IndComplex.LOG.error("[air] build step failed", ex); }
        try { blendTick(lv, tc); } catch (Exception ex) { IndComplex.LOG.error("[air] blend failed", ex); }
    }

    private static void refreshActive(ServerLevel lv) {
        List<Ap> out = new ArrayList<>();
        for (Ap a : all()) {
            for (ServerPlayer p : lv.players()) {
                int dx = Math.max(Math.max(a.fp[0] - p.getBlockX(), p.getBlockX() - a.fp[2]), 0), dz = Math.max(Math.max(a.fp[1] - p.getBlockZ(), p.getBlockZ() - a.fp[3]), 0);
                if (dx < 220 && dz < 220) { out.add(a); break; }
            }
        }
        active = out;
    }

    private static void step(ServerLevel lv, int tc) {
        AirData d = AirData.get(lv.getServer());
        List<Map.Entry<String, Want>> order = new ArrayList<>(WANTS.entrySet());
        order.sort(Comparator.comparing(q -> q.getValue().all));
        Iterator<Map.Entry<String, Want>> it = order.iterator();
        while (it.hasNext()) {
            Map.Entry<String, Want> entry = it.next();
            Want w = entry.getValue();
            if (tc > w.until || !ready(lv.getServer(), w.ap)) { WANTS.remove(entry.getKey()); continue; }
            List<Long> miss = missing(d, w.ap, w.all ? null : w.c, w.r);
            if (miss.isEmpty()) { WANTS.remove(entry.getKey()); if (w.all) IndComplex.LOG.info("[air] {} built", w.ap.id); continue; }
            int cx0 = w.all ? w.ap.cx() : w.c.getX(), cz0 = w.all ? w.ap.cz() : w.c.getZ();
            BlockPos here = new BlockPos(cx0, 64, cz0);
            miss.sort(Comparator.comparingDouble(k -> Math.pow(ChunkPos.getX(k) * 16 + 8 - here.getX(), 2) + Math.pow(ChunkPos.getZ(k) * 16 + 8 - here.getZ(), 2)));
            int asked = 0;
            for (long k : miss) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (ChunkGate.ready(lv, cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15)) { buildChunk(lv, d, w.ap, cx, cz); return; }
                if (++asked >= 12) break;
            }
            return;
        }
        // 2) chunks near players that are loaded anyway
        for (Ap a : active) {
            if (!ready(lv.getServer(), a) || d.done.contains("blocked:" + a.id)) continue;
            LongOpenHashSet have = d.of(a.id);
            for (long k : chunks(a)) {
                if (have.contains(k)) continue;
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (!ChunkGate.hasChunk(lv, cx, cz)) continue;
                buildChunk(lv, d, a, cx, cz);
                return;
            }
        }
        // 3) 040 leadfix: built by an older version: each chunk is looked over once for plants left on the paving
        for (Ap a : active) {
            LongOpenHashSet have = d.of(a.id), swept = d.swept.computeIfAbsent(a.id, q -> new LongOpenHashSet());
            if (swept.size() >= have.size()) continue;
            for (long k : have) {
                int cx = ChunkPos.getX(k), cz = ChunkPos.getZ(k);
                if (swept.contains(k) || !ChunkGate.hasChunk(lv, cx, cz)) continue;
                int n = sweep(lv, a, lay(a), cx, cz);
                if (n > 0) IndComplex.LOG.info("[air] {}: {} loose plants taken off chunk {} {}", a.id, n, cx, cz);
                swept.add(k);
                d.setDirty();
                return;
            }
        }
    }

    /**
     * Plants that nothing holds up: an older build took the lower half of tall grass and left the upper one over the concrete.
     * Only what could not stand there by itself goes (so nothing planted in earth or a pot), never on owned land or inside a building.
     */
    static int sweep(ServerLevel lv, Ap a, AirLayout lay, int cx, int cz) {
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        int x0 = cx << 4, z0 = cz << 4, n = 0;
        List<AirLayout.Bld> near = java.util.stream.Stream.concat(lay.blds.stream(), lay.lotBlds.stream())
                .filter(b -> b.x() + b.ex() > x0 && b.x() < x0 + 16 && b.z() + b.ez() > z0 && b.z() < z0 + 16).toList();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            int top = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            for (int y = top; y <= top + 1; y++) {
                BlockState st = lv.getBlockState(mp.set(x, y, z));
                if (!(st.getBlock() instanceof net.minecraft.world.level.block.BushBlock) || st.canSurvive(lv, mp)) continue;
                if (lv.getBlockState(mp.below()).getBlock() instanceof net.minecraft.world.level.block.FarmBlock) break;   // a field in the dark is still somebody's field
                int fx = x, fz = z;
                if (weight(a, x, z)[0] < 0.03 || near.stream().anyMatch(b -> fx >= b.x() && fx < b.x() + b.ex() && fz >= b.z() && fz < b.z() + b.ez())) break;
                Claim c = pd.claimAt(x, z);
                if (c != null && c.owner != null) break;
                lv.setBlock(mp, Blocks.AIR.defaultBlockState(), 18);
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------------ terrain + blocks of one chunk
    private static double smooth(double s) { s = Math.max(0, Math.min(1, s)); return s * s * (3 - 2 * s); }
    static boolean isGround(BlockState st) {
        return !(st.isAir() || st.canBeReplaced() || st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || !st.getFluidState().isEmpty());
    }
    private static boolean topOk(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)
                || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.TERRACOTTA) || s.is(Blocks.RED_TERRACOTTA) || s.is(Blocks.STONE);
    }

    /** the ground the terrain work starts from: below water, trees and plants */
    private static int naturalGround(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int nat = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        while (nat > lv.getMinBuildHeight() + 2 && !isGround(lv.getBlockState(m.set(x, nat, z)))) nat--;
        return nat;
    }

    /** the height the terrain work brings a column to */
    private static int level(ServerLevel lv, double[] w, int nat) {
        int T = w[0] >= 1 ? (int) Math.round(w[1]) : (int) Math.round(nat + (w[1] - nat) * w[0]);
        return Math.max(lv.getMinBuildHeight() + 3, Math.min(lv.getMaxBuildHeight() - 5, T));
    }

    /** the lowest block the terrain step of {@link #buildChunk} may change in this column; the ground itself where it changes nothing */
    static int lowestCut(ServerLevel lv, Ap a, int x, int z) {
        int nat = naturalGround(lv, x, z);
        double[] w = weight(a, x, z);
        if (w[0] < 0.03) return nat + 1;
        int T = level(lv, w, nat);
        return T <= nat ? T : nat + 1;
    }

    /** the lowest y of every column the plan writes to: its boxes, its hand-built templates and its single blocks (as {@link #buildChunk} places them) */
    static Long2IntOpenHashMap planDepth(Ap a) {
        Long2IntOpenHashMap low = new Long2IntOpenHashMap();
        low.defaultReturnValue(Integer.MAX_VALUE);
        AirLayout lay = lay(a);
        for (AirLayout.Op op : lay.ops)
            for (int x = op.x0(); x <= op.x1(); x++) for (int z = op.z0(); z <= op.z1(); z++) lower(low, x, z, op.y0());
        for (AirLayout.Bld bl : lay.blds)
            net.indcomplex.world.Arch.landmark((px, py, pz, st) -> lower(low, px, pz, py), bl.nation(), bl.name(), bl.x(), a.g(), bl.z(), bl.front());
        for (AirLayout.Sp s : lay.sp) lower(low, s.p().getX(), s.p().getZ(), s.p().getY());
        return low;
    }
    private static void lower(Long2IntOpenHashMap low, int x, int z, int y) {
        long k = BlockPos.asLong(x, 0, z);
        if (y < low.get(k)) low.put(k, y);
    }

    /** {weight, ground y} of the terrain work at a column (the airport pad blends out over MARGIN blocks; the link road over 12) */
    static double[] weight(Ap a, int x, int z) {
        int[] f = a.fp;
        double dx = Math.max(Math.max(f[0] - x, x - f[2]), 0), dz = Math.max(Math.max(f[1] - z, z - f[3]), 0);
        double d = Math.hypot(dx, dz);
        double wf = d <= 0 ? 1 : blendOn(a) ? 0 : smooth(1 - d / MARGIN), tgt = a.g();
        double wl = 0, ly = a.g();
        if (a.link != null && a.link.length > 1 && wf < 1) {
            double best = 1e9, by = 0;
            for (int i = 0; i + 1 < a.link.length; i++) {
                int[] p = a.link[i], q = a.link[i + 1];
                double vx = q[0] - p[0], vz = q[1] - p[1], len2 = vx * vx + vz * vz;
                double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - p[0]) * vx + (z - p[1]) * vz) / len2));
                double px = p[0] + vx * t, pz = p[1] + vz * t, dd = Math.hypot(x - px, z - pz);
                if (dd < best) { best = dd; by = p[2] + (q[2] - p[2]) * t; }
            }
            if (best < 12.5) { wl = best <= 4.5 ? 1 : smooth(1 - (best - 4.5) / 8.0); ly = by; }
            if (best <= 3.5) return new double[]{1, ly, 1};   // third entry: road surface
        }
        return wl > wf ? new double[]{wl, ly, 0} : new double[]{wf, tgt, 0};
    }

    // ---- r7-blend: the ring round an airstrip pad is graded by the shared Blend kit (width follows the height difference, whole trees, biome top, plants, fence, no dirt walls)
    private static final Map<String, net.indcomplex.world.Blend.Spec> BLEND = new HashMap<>();
    static boolean blendOn(Ap a) { return net.indcomplex.world.Blend.enabled && !a.intl() && !a.isPark(); }
    static net.indcomplex.world.Blend.Spec blendSpec(Ap a) {
        return BLEND.computeIfAbsent(a.id, k -> new net.indcomplex.world.Blend.Spec(a.id, a.fp[0], a.fp[1], a.fp[2], a.fp[3], a.g()).width(8, 56)
                .edge(net.indcomplex.world.Blend.Edge.FENCE).seed(a.id.hashCode()).skip((x, z) -> a.link != null && a.link.length > 1 && weight(a, x, z)[0] > 0.03 && dist(a, x, z) > 0));
    }
    private static double dist(Ap a, int x, int z) {
        int[] f = a.fp; double dx = Math.max(Math.max(f[0] - x, x - f[2]), 0), dz = Math.max(Math.max(f[1] - z, z - f[3]), 0); return Math.hypot(dx, dz);
    }
    private static final Set<Ap> FORCED = new LinkedHashSet<>();
    private static void blendTick(ServerLevel lv, int tc) {
        Set<Ap> run = new LinkedHashSet<>(active); run.addAll(FORCED);
        for (Ap a : run) {
            if (!blendOn(a) || !ready(lv.getServer(), a)) continue;
            AirData d = AirData.get(lv.getServer());
            if (d.done.add("blend:" + a.id)) d.setDirty();
            var sp = blendSpec(a);
            if (tc % 20 == 3) net.indcomplex.world.Blend.request(lv, sp);
            if (net.indcomplex.world.Blend.tick(lv, sp, 2_500_000L)) FORCED.remove(a);
        }
    }

    /** A chest or machine at the airport's floor or on the ground. Ones buried under both are the world's own dungeons: counting them left holes in a sold hangar. */
    private static boolean holdsStore(ServerLevel lv, int x, int z, int floor) {
        for (BlockPos p : lv.getChunk(x >> 4, z >> 4).getBlockEntitiesPos()) if (p.getX() == x && p.getZ() == z && p.getY() >= Math.min(floor, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1)) return true;
        return false;
    }

    static void buildChunk(ServerLevel lv, AirData d, Ap a, int cx, int cz) {
        AirLayout lay = lay(a);
        HangarSwap.drawnNew(lv, d, a, lay, cx, cz);
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        int x0 = cx << 4, z0 = cz << 4;
        boolean[] skip = new boolean[256];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            Claim c = pd.claimAt(x0 + i, z0 + j);
            // this chunk has never been built: an airport lot bought from the tablet before anyone came here still gets its building (never over a container or machine)
            skip[i * 16 + j] = c != null && c.owner != null && !(mine(c, a) && !holdsStore(lv, x0 + i, z0 + j, a.g() - 1));
        }
        // the road or street the access road joins stays as it is
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++)
            if (!skip[i * 16 + j] && AirCheck.joins(a, x0 + i, z0 + j) && AirCheck.roadColumn(lv, x0 + i, z0 + j)) skip[i * 16 + j] = true;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        BlockState DIRT = Blocks.DIRT.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), ROAD = Blocks.GRAY_CONCRETE.defaultBlockState(), LINE = Blocks.YELLOW_CONCRETE.defaultBlockState();
        int minY = lv.getMinBuildHeight(), maxY = lv.getMaxBuildHeight() - 2;
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
            if (skip[i * 16 + j]) continue;
            int x = x0 + i, z = z0 + j;
            double[] w = weight(a, x, z);
            if (w[0] < 0.03) continue;
            int ub = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            int nat = naturalGround(lv, x, z);
            BlockState top = lv.getBlockState(mp.set(x, nat, z));
            if (!topOk(top)) top = Blocks.GRASS_BLOCK.defaultBlockState();
            int T = level(lv, w, nat);
            boolean changes = T != nat;
            if (changes || w[0] >= 1) {
                for (int y = nat + 1; y < T; y++) lv.setBlock(mp.set(x, y, z), DIRT, 18);
                if (T < nat) for (int y = nat; y > T; y--) lv.setBlock(mp.set(x, y, z), AIR, 18);
                lv.setBlock(mp.set(x, T, z), w[2] > 0 ? ROAD : top, 18);
            }
            if (changes || w[0] >= 0.5) for (int y = T + 1; y <= Math.min(maxY, Math.max(ub, nat + 1) + 2); y++) {   // combbuild: +2, the upper half of a tall plant was left floating
                if (!lv.getBlockState(mp.set(x, y, z)).isAir()) lv.setBlock(mp, AIR, 18);
            }
            if (w[2] > 0) {
                // a dashed centre line: the closest link point is within half a block of this column
                if (nearCentre(a, x, z) && Math.floorMod(x + z, 8) < 4) lv.setBlock(mp.set(x, T, z), LINE, 18);
            }
        }
        // the plan
        for (AirLayout.Op op : lay.ops) {
            if (op.x1() < x0 || op.x0() > x0 + 15 || op.z1() < z0 || op.z0() > z0 + 15) continue;
            int xa = Math.max(op.x0(), x0), xb = Math.min(op.x1(), x0 + 15), za = Math.max(op.z0(), z0), zb = Math.min(op.z1(), z0 + 15);
            for (int x = xa; x <= xb; x++) for (int z = za; z <= zb; z++) {
                if (skip[(x - x0) * 16 + (z - z0)]) continue;
                for (int y = Math.max(minY, op.y0()); y <= Math.min(maxY, op.y1()); y++) lv.setBlock(mp.set(x, y, z), op.s(), 18);
            }
        }
        // hand-built templates (terminal, hangar): stamped into this chunk only, labels once
        for (AirLayout.Bld bl : java.util.stream.Stream.concat(lay.blds.stream(), lay.lotBlds.stream()).toList()) {
            boolean lot = lay.lotBlds.contains(bl);
            if (bl.x() + bl.ex() - 1 < x0 || bl.x() > x0 + 15 || bl.z() + bl.ez() - 1 < z0 || bl.z() > z0 + 15) continue;
            if (!lot) net.indcomplex.world.Arch.landmark((px, py, pz, st) -> {
                if (px < x0 || px > x0 + 15 || pz < z0 || pz > z0 + 15 || skip[(px - x0) * 16 + (pz - z0)] || py < minY || py > maxY) return;
                lv.setBlock(new BlockPos(px, py, pz), st, 18);
            }, bl.nation(), bl.name(), bl.x(), a.g(), bl.z(), bl.front());
            int li = 0;
            for (var lb : bl.pl().labels()) {
                li++;
                int lx = (int) Math.floor(lb.x()), lz = (int) Math.floor(lb.z());
                if ((lx >> 4) != cx || (lz >> 4) != cz) continue;
                String key = "lbl:" + a.id + ":" + bl.name() + (lot ? "@" + bl.x() + "," + bl.z() : "") + ":" + li;
                if (d.done.contains(key)) continue;
                d.done.add(key);
                String text = lb.text().replace("$TOWN", a.town);
                if (lazy(a)) { if (!text.contains("AIRPORT")) continue; text = a.name.toUpperCase(java.util.Locale.ROOT); }
                net.indcomplex.world.Sites.label(lv, lb.x(), lb.y(), lb.z(), lb.facing(), lb.scale(), text, lb.color());
            }
        }
        // singular things: counters, signs, pumps, clerks, parked planes
        int idx = 0;
        for (AirLayout.Sp s : lay.sp) {
            idx++;
            BlockPos p = s.p();
            if ((p.getX() >> 4) != cx || (p.getZ() >> 4) != cz || skip[(p.getX() - x0) * 16 + (p.getZ() - z0)]) continue;
            try { special(lv, d, a, s, idx); } catch (Exception ex) { IndComplex.LOG.warn("[air] {} special {} failed: {}", a.id, s.k(), ex.toString()); }
        }
        sweep(lv, a, lay, cx, cz);
        d.of(a.id).add(ChunkPos.asLong(cx, cz));
        d.swept.computeIfAbsent(a.id, k -> new LongOpenHashSet()).add(ChunkPos.asLong(cx, cz));
        d.setDirty();
    }

    private static boolean nearCentre(Ap a, int x, int z) {
        for (int i = 0; i + 1 < a.link.length; i++) {
            int[] p = a.link[i], q = a.link[i + 1];
            double vx = q[0] - p[0], vz = q[1] - p[1], len2 = vx * vx + vz * vz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - p[0]) * vx + (z - p[1]) * vz) / len2));
            if (Math.hypot(x - (p[0] + vx * t), z - (p[1] + vz * t)) < 0.7) return true;
        }
        return false;
    }

    private static void special(ServerLevel lv, AirData d, Ap a, AirLayout.Sp s, int idx) {
        BlockPos p = s.p();
        switch (s.k()) {
            case "counter" -> lv.setBlock(p, Travel.COUNTER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, s.f()), 2);
            case "pump" -> lv.setBlock(p, net.indcomplex.vehicles2.Vehicles2.FUEL_PUMP.get().defaultBlockState()
                    .setValue(net.indcomplex.vehicles2.FuelPumpBlock.AVIATION, true).setValue(HorizontalDirectionalBlock.FACING, s.f()), 2);
            case "sign" -> {
                lv.setBlock(p, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, s.f()), 2);
                String[] lines = new String[4]; Arrays.fill(lines, "");
                if (s.a().length > 0 && s.a()[0].equals("DEPARTURES")) {
                    lines[0] = "DEPARTURES";
                    List<Ap> o = new ArrayList<>(all()); o.remove(a); o.removeIf(Ap::isPark);
                    o.sort(Comparator.comparingDouble(q -> Math.hypot(q.cx() - a.cx(), q.cz() - a.cz())));
                    for (int i = 0; i < 3 && i < o.size(); i++) lines[i + 1] = clip(o.get(i).town, 15);
                } else for (int i = 0; i < 4 && i < s.a().length; i++) lines[i] = clip(s.a()[i], 15);
                if (lv.getBlockEntity(p) instanceof SignBlockEntity sb) {
                    Component[] m = new Component[4]; for (int i = 0; i < 4; i++) m[i] = Component.literal(lines[i]);
                    sb.setText(new SignText(m, m, DyeColor.WHITE, false), true);
                    sb.setWaxed(true); sb.setChanged();
                }
            }
            case "npc" -> {
                String key = "npc:" + a.id + ":" + idx;
                if (d.done.contains(key)) return;
                d.done.add(key);
                Entity e = Hooks.spawnNpc.spawn(lv, p, s.a()[0], s.a()[1]);
                if (e != null) {
                    float yaw = s.f().toYRot();
                    e.moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, yaw, 0f); e.setYHeadRot(yaw); e.setYBodyRot(yaw);
                    if (e instanceof Mob mob) { mob.setNoAi(true); mob.setPersistenceRequired(); }
                    e.addTag("indc_clerk");
                }
            }
            case "plane" -> {
                String key = "plane:" + a.id + ":" + idx;
                if (d.done.contains(key)) return;
                d.done.add(key);
                AirCraft.spawn(s.a()[0], lv, p, s.f().toYRot());
            }
            case "atc_tower" -> {
                String key = "atc:" + a.id + ":" + idx;
                if (d.done.contains(key)) return;
                d.done.add(key);
                boolean compact = s.a().length > 0 && "compact".equals(s.a()[0]);
                AtcTower.build(lv, p, s.f(), a.nation, a.name, compact);
            }
            case "atc_npc" -> {
                String key = "atc_npc:" + a.id + ":" + idx;
                if (d.done.contains(key)) return;
                d.done.add(key);
                AtcTower.furnishExistingTower(lv, p, s.f(), a.nation, a.name);
            }
            default -> { }
        }
    }
    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    static void reset() { planned = null; AirPark.clear(); registered = false; loaded = false; check = null; WANTS.clear(); FORCED.clear(); active = List.of(); LAY.clear(); CHUNKS.clear(); BLEND.clear(); }
}
