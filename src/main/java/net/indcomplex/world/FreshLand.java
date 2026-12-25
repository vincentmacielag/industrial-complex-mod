/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.indcomplex.IndComplex;
import net.indcomplex.aviation.Airports;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Fresh land" update day (map join): tools/fresh_land.py removes the region files outside a kept zone while the server is stopped and
 * leaves indc_fresh.marker in the world folder. Before anything is read, this forgets "already built" for the places outside the zone
 * (ownership, money, orders, open/closed and prices stay). indc_fresh_seam.txt stays for good: it makes new chunks meet the old ones.
 */
public final class FreshLand {
    private FreshLand() {}

    public static final String MARKER = "indc_fresh.marker", SEAM = "indc_fresh_seam.txt", WAKE = "indc_fresh_wake";
    private static volatile Long2FloatOpenHashMap seam;
    private static final Set<String> keepRoads = new HashSet<>();
    private static final Set<Long> keptRegions = new HashSet<>();
    private static final Set<Long> dropped = new HashSet<>();   // chunks of kept regions that were made again too (buildings the edge cut)

    public static boolean any() { return !keptRegions.isEmpty(); }

    /** This spot lies on land that was made again. */
    public static boolean isFresh(int x, int z) {
        return any() && (!keptRegions.contains(ChunkPos.asLong(x >> 9, z >> 9)) || dropped.contains(ChunkPos.asLong(x >> 4, z >> 4)));
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, FreshLand::aboutToStart);
        NeoForge.EVENT_BUS.addListener(FreshLand::login);
    }

    /** Blocks to add to the map's ground height at (x, z); 0 away from the edge of the old land. Called by world generation threads. */
    public static double seamOffset(int x, int z) {
        Long2FloatOpenHashMap m = seam;
        return m == null ? 0 : m.get(ChunkPos.asLong(x >> 2, z >> 2));
    }

    /** True when this map road was built before the reset and the spot is in the kept zone: the road there stays as it is. */
    public static boolean keepRoad(String jobKey, int x, int z) {
        if (keepRoads.isEmpty() || isFresh(x, z)) return false;
        for (String p : jobKey.split("\\|")) if (keepRoads.contains(p)) return true;
        return false;
    }

    private static void aboutToStart(ServerAboutToStartEvent e) {
        seam = null; keepRoads.clear(); keptRegions.clear(); dropped.clear(); Fresh.forget();
        Path world = e.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        try {
            LandClear.before(world);
            Path marker = world.resolve(MARKER);
            if (Files.exists(marker)) { run(world, marker); LandClear.afterByHand(world); }
            LandClear.after(world);
            loadKept(world);
            loadSeam(world);
        } catch (Exception ex) {
            throw new IllegalStateException("fresh land: could not prepare " + world + " (the marker is kept, nothing is lost; fix and start again)", ex);
        }
    }

    // ------------------------------------------------------------------ seam
    private static void loadSeam(Path world) throws Exception {
        Path f = world.resolve(SEAM);
        if (!Files.exists(f)) return;
        NationMap map = NationMap.get();
        Long2FloatOpenHashMap near = new Long2FloatOpenHashMap(), sum = new Long2FloatOpenHashMap(), wt = new Long2FloatOpenHashMap();
        near.defaultReturnValue(1e9f);
        int n = 0;
        for (String line : Files.readAllLines(f)) {
            String[] p = line.trim().split(" ");
            if (p.length != 3) continue;
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            double off = Math.max(-40, Math.min(40, Integer.parseInt(p[2]) - map.heightAt(x, z)));
            n++;
            int w = width(off), r = (w >> 2) + 1;
            for (int i = -r; i <= r; i++) for (int k = -r; k <= r; k++) {
                int cx = (x >> 2) + i, cz = (z >> 2) + k;
                double dx = (cx << 2) + 2 - x, dz = (cz << 2) + 2 - z, d = Math.sqrt(dx * dx + dz * dz);
                if (d > w) continue;
                long key = ChunkPos.asLong(cx, cz);
                float g = (float) (1 / (d * d * d * d + 64));
                if (d < near.get(key)) near.put(key, (float) d);
                sum.addTo(key, (float) off * g); wt.addTo(key, g);
            }
        }
        Long2FloatOpenHashMap out = new Long2FloatOpenHashMap();
        for (var en : wt.long2FloatEntrySet()) {
            long key = en.getLongKey();
            double off = sum.get(key) / en.getFloatValue(), t = 1 - Math.max(0, near.get(key) - 3) / width(off);
            if (t <= 0) continue;
            double v = off * t * t * (3 - 2 * t);
            if (Math.abs(v) >= 0.25) out.put(key, (float) v);
        }
        seam = out;
        IndComplex.LOG.info("fresh land: edge of the old land {} points, {} cells blended", n, out.size());
    }
    private static int width(double off) { return (int) Math.max(24, Math.min(128, 6 * Math.abs(off))); }

    private static void loadKept(Path world) throws Exception {
        Path done = world.resolve("indc_fresh.done");
        if (!Files.exists(done)) return;
        for (String line : Files.readAllLines(done)) {
            String[] p = line.split(" ");
            if (p[0].equals("region")) keptRegions.add(ChunkPos.asLong(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            if (p[0].equals("keeproad")) keepRoads.add(p[1]);
            if (p[0].equals("chunk")) dropped.add(ChunkPos.asLong(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
    }

    // ------------------------------------------------------------------ the one-time reset
    private static final class Ctx {
        Path data;
        final Set<Long> regions = new HashSet<>();
        final Set<Long> drops = new HashSet<>();
        final List<int[]> again = new ArrayList<>();   // boxes of built places the edge of the zone cuts through: built again whole
        final Map<String, NationMap.Site> sites = new HashMap<>();
        final Set<String> gone = new HashSet<>();      // ids of map sites and airports that are built again
        final List<String> log = new ArrayList<>(), keepRoads = new ArrayList<>();
        final Map<String, Integer> count = new LinkedHashMap<>();
        boolean gone(int x, int z) {
            if (!regions.contains(ChunkPos.asLong(x >> 9, z >> 9)) || drops.contains(ChunkPos.asLong(x >> 4, z >> 4))) return true;
            for (int[] b : again) if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) return true;
            return false;
        }
        boolean gone(long pos) { BlockPos p = BlockPos.of(pos); return gone(p.getX(), p.getZ()); }
        boolean goneChunk(long c) { return gone((ChunkPos.getX(c) << 4) + 8, (ChunkPos.getZ(c) << 4) + 8); }
        /** true when any part of the box lies outside the kept regions */
        boolean leaves(int x0, int z0, int x1, int z1) {
            for (int rx = x0 >> 9; rx <= x1 >> 9; rx++) for (int rz = z0 >> 9; rz <= z1 >> 9; rz++) if (!regions.contains(ChunkPos.asLong(rx, rz))) return true;
            for (long d : drops) { int cx = ChunkPos.getX(d) << 4, cz = ChunkPos.getZ(d) << 4; if (cx <= x1 && cx + 15 >= x0 && cz <= z1 && cz + 15 >= z0) return true; }
            return false;
        }
        void add(String what, int n) { if (n > 0) count.merge(what, n, Integer::sum); }
    }

    private static final Pattern XZ = Pattern.compile("(-?\\d+)[_,](-?\\d+)"), LONG = Pattern.compile("-?\\d{11,}");

    /** A saved key that names a place: a map site or airport id, "x_z" / "x,z", or a packed block position. Unknown keys stay. */
    private static boolean goneKey(Ctx c, String key) {
        for (String id : c.sites.keySet()) {
            int i = key.indexOf(id);
            if (i >= 0 && (i + id.length() == key.length() || !Character.isDigit(key.charAt(i + id.length())))) return c.gone.contains(id);
        }
        for (var a : Airports.all()) if (key.contains(a.id)) return c.gone.contains(a.id);
        Matcher l = LONG.matcher(key);
        if (l.find()) return c.gone(Long.parseLong(l.group()));
        Matcher m = XZ.matcher(key);
        return m.find() && c.gone(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
    }

    private static void run(Path world, Path marker) throws Exception {
        Ctx c = new Ctx();
        c.data = world.resolve("data");
        List<String> head = Files.readAllLines(marker);
        for (String line : head) {
            String[] p = line.split(" ");
            if (p[0].equals("region")) c.regions.add(ChunkPos.asLong(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            if (p[0].equals("chunk")) c.drops.add(ChunkPos.asLong(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
        if (c.regions.isEmpty()) throw new IllegalStateException(MARKER + " lists no kept region");
        for (String dir : new String[]{"region", "entities", "poi"}) {
            Path d = world.resolve(dir);
            if (!Files.isDirectory(d)) continue;
            try (var s = Files.newDirectoryStream(d, "r.*.mca")) {
                for (Path f : s) {
                    String[] p = f.getFileName().toString().split("\\.");
                    if (!c.regions.contains(ChunkPos.asLong(Integer.parseInt(p[1]), Integer.parseInt(p[2]))))
                        throw new IllegalStateException(dir + "/" + f.getFileName() + " is outside the kept zone and still there: run tools/fresh_land.py --apply to the end first");
                }
            }
        }
        Path backup = world.resolve("data_before_fresh");
        if (!Files.exists(backup)) {
            Path tmp = world.resolve("data_before_fresh.tmp");
            Files.createDirectories(tmp);
            try (var s = Files.newDirectoryStream(c.data)) { for (Path f : s) if (Files.isRegularFile(f)) Files.copy(f, tmp.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
            Files.move(tmp, backup, StandardCopyOption.ATOMIC_MOVE);
        }
        Path players = world.resolve("playerdata"), kept = world.resolve("playerdata_before_fresh");
        if (Files.isDirectory(players) && !Files.exists(kept)) {
            Path tmp = world.resolve("playerdata_before_fresh.tmp");
            Files.createDirectories(tmp);
            try (var s = Files.newDirectoryStream(players)) { for (Path f : s) if (Files.isRegularFile(f)) Files.copy(f, tmp.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
            Files.move(tmp, kept, StandardCopyOption.ATOMIC_MOVE);
        }
        if (!Files.exists(world.resolve("indc_fresh.done")))
            try (var s = Files.newDirectoryStream(backup)) { for (Path f : s) Files.copy(f, c.data.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        for (NationMap.Site s : NationMap.get().sites) c.sites.put(s.id(), s);
        mapSites(c);
        airports(c);
        if (System.getenv("INDC_FRESH_HALF") != null) throw new IllegalStateException("test: stopped halfway through the reset");
        records(c);
        rail(c);
        edit(c, "indc_routines", d -> longs(c, d, "done", "routine marks", c::goneChunk));
        property(c);
        players(c, world);
        // the report and what later starts need; written before the marker goes, so a stop here runs the whole step again
        List<String> out = new ArrayList<>();
        for (long r : c.regions) out.add("region " + ChunkPos.getX(r) + " " + ChunkPos.getZ(r));
        Path done = world.resolve("indc_fresh.done");
        if (Files.exists(done)) for (String l : Files.readAllLines(done)) if (l.startsWith("keeproad ") && !c.keepRoads.contains(l.substring(9))) c.keepRoads.add(l.substring(9));
        for (String r : c.keepRoads) out.add("keeproad " + r);
        for (long d : c.drops) out.add("chunk " + ChunkPos.getX(d) + " " + ChunkPos.getZ(d));
        c.count.forEach((k, v) -> out.add("reset " + v + " " + k));
        out.addAll(c.log);
        Files.write(done, out);
        Files.delete(marker);
        c.count.forEach((k, v) -> IndComplex.LOG.info("fresh land: reset {} {}", v, k));
        for (String l : c.log) IndComplex.LOG.info("fresh land: {}", l);
        IndComplex.LOG.info("fresh land: done, {} kept regions", c.regions.size());
    }

    /** Change one saved data file in place (temp file, then an atomic move). A file that is not there is skipped. */
    private static void edit(Ctx c, String name, Consumer<CompoundTag> f) {
        Path p = c.data.resolve(name + ".dat");
        if (!Files.exists(p)) return;
        try {
            CompoundTag root = NbtIo.readCompressed(p, NbtAccounter.unlimitedHeap());
            f.accept(root.getCompound("data"));
            write(root, p);
        } catch (Exception ex) { throw new IllegalStateException("saved data " + name, ex); }
    }
    private static void write(CompoundTag root, Path p) throws Exception {
        Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
        NbtIo.writeCompressed(root, tmp);
        Files.move(tmp, p, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    /** drop the entries of a list that match */
    private static void drop(Ctx c, CompoundTag d, String key, String what, java.util.function.Predicate<Tag> goes) {
        if (!(d.get(key) instanceof ListTag l)) return;
        int n = 0;
        for (int i = l.size() - 1; i >= 0; i--) if (goes.test(l.get(i))) { l.remove(i); n++; }
        c.add(what, n);
    }
    private static void longs(Ctx c, CompoundTag d, String key, String what, java.util.function.LongPredicate goes) {
        if (!d.contains(key, Tag.TAG_LONG_ARRAY)) return;
        long[] a = d.getLongArray(key), b = Arrays.stream(a).filter(v -> !goes.test(v)).toArray();
        d.putLongArray(key, b); c.add(what, a.length - b.length);
    }
    private static CompoundTag tag(Tag t) { return (CompoundTag) t; }

    private static void mapSites(Ctx c) {
        edit(c, "indcomplex_nations_map", d -> {
            ListTag l = d.getList("built", Tag.TAG_STRING);
            Set<String> built = new LinkedHashSet<>();
            for (int i = 0; i < l.size(); i++) built.add(l.getString(i));
            Set<String> drop = new LinkedHashSet<>(), add = new LinkedHashSet<>();
            for (NationMap.Site s : NationMap.get().sites) {
                int h = s.size() / 2 + 8, x0 = s.x() - h, z0 = s.z() - h, x1 = s.x() + h, z1 = s.z() + h;
                if (!c.leaves(x0, z0, x1, z1)) continue;
                c.gone.add(s.id());
                if (!built.contains(s.id())) continue;
                drop.add(s.id()); c.log.add("site " + s.id() + " builds again");
                if (!c.gone(x0, z0) || !c.gone(x1, z1) || !c.gone(x0, z1) || !c.gone(x1, z0)) { c.again.add(new int[]{x0, z0, x1, z1}); add.add("again|" + s.id()); c.log.add("site " + s.id() + " is cut by the edge of the kept zone"); }
            }
            for (NationMap.Line r : NationMap.get().roads) {
                if (!built.contains(r.id())) continue;
                int[][] q = r.pts();
                boolean out = false, in = false;
                for (int i = 0; i + 1 < q.length; i++) {
                    int n = Math.max(1, (int) Math.hypot(q[i + 1][0] - q[i][0], q[i + 1][1] - q[i][1]) / 8);
                    for (int k = 0; k <= n; k++) {
                        int x = q[i][0] + (q[i + 1][0] - q[i][0]) * k / n, z = q[i][1] + (q[i + 1][1] - q[i][1]) * k / n;
                        if (c.gone(x, z)) out = true; else in = true;
                    }
                }
                if (!out) continue;
                drop.add(r.id()); if (in) c.keepRoads.add(r.id());
                if (!built.contains("rd|close|" + r.id())) add.add("rd|open|" + r.id());
            }
            for (String s : built) if (s.startsWith("fix1|")) for (String id : drop) if (s.equals("fix1|" + id) || s.startsWith("fix1|" + id + "|") || s.endsWith("|" + id)) add.remove(s);
            c.add("built sites and roads", drop.size());
            built.removeIf(s -> drop.contains(s) || s.startsWith("fix1|") && drop.stream().anyMatch(id -> s.equals("fix1|" + id) || s.startsWith("fix1|" + id + "|") || s.endsWith("|" + id)));
            built.addAll(add);
            ListTag out = new ListTag();
            for (String s : built) out.add(StringTag.valueOf(s));
            d.put("built", out);
        });
    }

    private static void airports(Ctx c) {
        edit(c, "indc_air", d -> {
            ListTag l = d.getList("built", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag a = l.getCompound(i);
                long[] was = a.getLongArray("c");
                longs(c, a, "c", "airport chunks", c::goneChunk);
                if (a.getLongArray("c").length < was.length) { c.gone.add(a.getString("id")); c.log.add("airfield " + a.getString("id") + " builds again"); }
            }
            drop(c, d, "done", "airport marks (planes, people, lots)", t -> {
                String[] p = t.getAsString().split(":");
                return p.length > 1 && Set.of("blend", "plane", "npc", "lbl", "lots").contains(p[0]) && c.gone.contains(p[1]);
            });
        });
        edit(c, "indc_blend", d -> {
            Set<String> cut = new HashSet<>();
            for (String pass : new String[]{"p1", "p2"}) {
                CompoundTag m = d.getCompound(pass);
                for (String id : new ArrayList<>(m.getAllKeys())) {
                    int n = m.getLongArray(id).length;
                    longs(c, m, id, "graded chunks", c::goneChunk);
                    if (m.getLongArray(id).length < n) cut.add(id);
                }
            }
            CompoundTag cand = d.getCompound("cand");
            for (String id : new ArrayList<>(cand.getAllKeys())) if (cut.contains(id) || goneKey(c, id)) cand.remove(id);
            drop(c, d, "complete", "finished grading", t -> cut.contains(t.getAsString()) || goneKey(c, t.getAsString()));
        });
    }

    private static void records(Ctx c) {
        edit(c, "indc_nation_factories", d -> {
            ListTag picked = d.getList("picked", Tag.TAG_STRING);
            drop(c, d, "built", "finished NPC lots (ordered again)", t -> {
                if (!goneKey(c, t.getAsString())) return false;
                picked.add(StringTag.valueOf(t.getAsString())); return true;
            });
            d.put("picked", picked);
        });
        edit(c, "indc_plot_districts", d -> {
            for (String k : new String[]{"complete", "passed", "marked"}) drop(c, d, k, "plot districts", t -> goneKey(c, t.getAsString()));
            CompoundTag done = d.getCompound("done");
            for (String id : new ArrayList<>(done.getAllKeys())) if (goneKey(c, id)) done.remove(id);
        });
        edit(c, "indc_swaps", d -> { for (String k : new ArrayList<>(d.getAllKeys())) if (goneKey(c, k)) { d.remove(k); c.add("one-time place changes", 1); } });
        edit(c, "indc_crime", d -> {
            drop(c, d, "shops", "robbable shops", t -> c.gone(tag(t).getLong("f")));
            drop(c, d, "camps", "crime camps", t -> c.gone(tag(t).getLong("c")));
        });
        edit(c, "indc_heists", d -> {
            drop(c, d, "sites", "banks and casinos", t -> c.gone(tag(t).getLong("pos")));
            drop(c, d, "posts", "guard posts", t -> c.gone(tag(t).getLong("pos")));
            drop(c, d, "restock", "vault restocks", t -> c.gone(tag(t).getLong("p")));
            drop(c, d, "keys", "heist place keys", t -> goneKey(c, tag(t).getString("k")));
        });
        edit(c, "indc_oil", d -> {
            drop(c, d, "sites", "oil sites", t -> { int[] p = tag(t).getIntArray("pos"); return p.length == 3 && c.gone(p[0], p[2]); });
            longs(c, d, "signs", "oil signs", c::gone);
            drop(c, d, "keys", "oil place keys", t -> goneKey(c, tag(t).getString("k")));
        });
        edit(c, "indc_underworld", d -> {
            drop(c, d, "sites", "gang places", t -> c.gone(tag(t).getLong("c")));
            drop(c, d, "retro", "gang place keys", t -> goneKey(c, tag(t).getString("k")));
        });
        edit(c, "indc_stores", d -> drop(c, d, "stores", "town stores", t -> c.gone(tag(t).getLong("door"))));
        edit(c, "indc_law", d -> {
            drop(c, d, "stations", "police stations", t -> c.gone(tag(t).getLong("pad")));
            drop(c, d, "flags", "police flags", t -> goneKey(c, t.getAsString()));
        });
        edit(c, "indc_desert", d -> {
            drop(c, d, "sites", "desert camps", t -> c.gone(tag(t).getLong("pos")));
            if (d.getList("sites", Tag.TAG_COMPOUND).isEmpty()) d.putBoolean("fb", false);
        });
        edit(c, "indcomplex_military", d -> drop(c, d, "sites", "military bases", t -> c.gone(tag(t).getLong("c"))));
        edit(c, "indc_townlife", d -> {
            drop(c, d, "boxes", "town boxes", t -> { int[] r = tag(t).getIntArray("r"); return r.length == 4 && c.gone((r[0] + r[2]) / 2, (r[1] + r[3]) / 2); });
            drop(c, d, "flags", "town life flags", t -> goneKey(c, t.getAsString()));
            longs(c, d, "bars", "bars", c::gone);
        });
        edit(c, "indc_townlife_ledger", d -> drop(c, d, "locs", "street contacts", t -> c.gone(tag(t).getLong("p"))));
        edit(c, "indcomplex_lights", d -> { longs(c, d, "l", "lamps", c::gone); longs(c, d, "c", "street lamps", c::gone); });
        edit(c, "indcomplex_glow", d -> {
            long[] k = d.getLongArray("k"); byte[] v = d.getByteArray("v");
            if (k.length != v.length) return;
            int n = 0;
            for (int i = 0; i < k.length; i++) if (!c.goneChunk(k[i])) { k[n] = k[i]; v[n] = v[i]; n++; }
            c.add("lit chunks", k.length - n);
            d.putLongArray("k", Arrays.copyOf(k, n)); d.putByteArray("v", Arrays.copyOf(v, n));
        });
        edit(c, "indcomplex_towngrid", d -> drop(c, d, "subs", "substations", t -> c.gone(tag(t).getLong("p"))));
        edit(c, "indcomplex_roadnet", d -> drop(c, d, "roads", "street records", t -> { int[] p = tag(t).getIntArray("p"); return p.length >= 2 && c.gone(p[0], p[1]); }));
        edit(c, "indc_parked_cars", d -> drop(c, d, "spots", "parked town cars", t -> c.gone((int) Math.floor(tag(t).getDouble("x")), (int) Math.floor(tag(t).getDouble("z")))));
        edit(c, "indcomplex_world", d -> drop(c, d, "structures", "landmark records", t -> c.gone(tag(t).getInt("x"), tag(t).getInt("z"))));
        for (String n : new String[]{"indc_living_roads", "indc_living_piers", "indc_areas"}) edit(c, n, d -> longs(c, d, "chunks", "living map chunks", c::goneChunk));
        edit(c, "indcomplex_mine_build", d -> {
            drop(c, d, "complete", "finished mines", t -> goneKey(c, t.getAsString()));
            CompoundTag done = d.getCompound("done");
            for (String id : new ArrayList<>(done.getAllKeys())) longs(c, done, id, "mine chunks", c::goneChunk);
        });
    }

    private static void rail(Ctx c) {
        edit(c, "indcomplex_rail", d -> {
            ListTag lines = d.getList("lines", Tag.TAG_COMPOUND);
            for (int i = 0; i < lines.size(); i++) {
                CompoundTag l = lines.getCompound(i);
                var b = java.nio.ByteBuffer.wrap(l.getByteArray("track"));
                for (int k = 0; k < b.capacity() / 13; k++) {
                    if (!c.gone((int) Math.floor(b.getFloat(k * 13)), (int) Math.floor(b.getFloat(k * 13 + 8)))) continue;
                    if (l.getBoolean("built") || l.getInt("builtTo") > k) {
                        l.putBoolean("built", false); l.putInt("builtTo", Math.min(l.getInt("builtTo"), Math.max(0, k - 16)));
                        c.add("rail lines (laid again from the edge)", 1);
                    }
                    break;
                }
            }
            ListTag st = d.getList("stations", Tag.TAG_COMPOUND);
            for (int i = 0; i < st.size(); i++) {
                CompoundTag s = st.getCompound(i);
                int[] p = s.getIntArray("p");
                if (s.getBoolean("built") && p.length >= 3 && c.gone(p[0], p[2])) { s.putBoolean("built", false); c.add("rail stations", 1); }
            }
        });
    }

    /** For-sale lots outside that nobody owns are listed again by whoever builds them (same key, same price rule); owned lots are never touched. */
    private static void property(Ctx c) {
        Set<String> ordered = new HashSet<>();
        edit(c, "indc_nation_factories", d -> { for (Tag t : d.getList("picked", Tag.TAG_STRING)) ordered.add(t.getAsString()); });
        edit(c, "indcomplex_property", d -> drop(c, d, "exts", "unsold lots (listed again when built)", t -> {
            CompoundTag x = tag(t);
            if (x.hasUUID("owner") || !x.getString("ownerName").isEmpty() || !x.getString("biz").isEmpty() || !x.getString("business").isEmpty() || ordered.contains(x.getString("key"))) return false;
            return c.gone((x.getInt("x0") + x.getInt("x1")) / 2, (x.getInt("z0") + x.getInt("z1")) / 2);
        }));
    }

    private static void players(Ctx c, Path world) throws Exception {
        Path dir = world.resolve("playerdata");
        if (!Files.isDirectory(dir)) return;
        try (var s = Files.newDirectoryStream(dir, "*.dat")) {
            for (Path f : s) {
                CompoundTag p = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
                ListTag pos = p.getList("Pos", Tag.TAG_DOUBLE);
                String dim = p.getString("Dimension");
                if (pos.size() != 3 || !dim.equals("minecraft:overworld") || !c.gone((int) Math.floor(pos.getDouble(0)), (int) Math.floor(pos.getDouble(2)))) continue;
                CompoundTag nd = p.getCompound("NeoForgeData");
                nd.putBoolean(WAKE, true); p.put("NeoForgeData", nd);
                write(p, f);
                c.log.add("player " + f.getFileName() + " logged out outside the zone at " + (int) pos.getDouble(0) + " " + (int) pos.getDouble(2) + ": wakes on the ground there");
            }
        }
    }

    /** A player who logged out on land that was made again stands on the new ground (solid, or on the water) at the same x and z. */
    private static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) wake(p);
    }

    static void wake(ServerPlayer p) {
        if (!p.getPersistentData().getBoolean(WAKE)) return;
        var lv = p.serverLevel();
        int x = p.getBlockX(), z = p.getBlockZ();
        lv.getChunk(x >> 4, z >> 4);
        int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockPos floor = new BlockPos(x, y - 1, z);
        var under = lv.getBlockState(floor);
        if (lv.getFluidState(floor).is(net.minecraft.tags.FluidTags.LAVA) || under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || under.is(net.minecraft.world.level.block.Blocks.CACTUS) || under.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW))
            lv.setBlockAndUpdate(floor, net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState());
        var ride = p.getRootVehicle();
        if (ride == p) { p.moveTo(x + 0.5, y + 0.1, z + 0.5); p.teleportTo(x + 0.5, y + 0.1, z + 0.5); }
        else { ride.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); ride.teleportTo(x + 0.5, y + 0.1, z + 0.5); ride.fallDistance = 0; p.connection.resetPosition(); }
        p.fallDistance = 0;
        p.getPersistentData().remove(WAKE);
        IndComplex.LOG.info("fresh land: {} woke on the new ground at {} {} {}", p.getScoreboardName(), x, y, z);
    }
}
