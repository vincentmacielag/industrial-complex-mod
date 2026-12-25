/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LandClear {
    private LandClear() {}

    static final String CLEAR = "indc_clear_land.txt", UNDO = "indc_undo_land.txt", STATE = "indc_clear.state", USED = "indc_clear_used.txt", REPORT = "indc_clear_report.txt";
    private static final String[] KINDS = {"region", "entities", "poi"};
    private static final Pattern MCA = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca"), MCC = Pattern.compile("c\\.(-?\\d+)\\.(-?\\d+)\\.mcc");

    private record Job(String id, Set<Long> keep, Set<String> wake, Set<Long> drop) {}

    private static Job job;          // the clear that FreshLand is resetting right now
    private static String stamp;

    /** First thing at a start: begin, go on with or undo a clear. Returns with indc_fresh.marker written when the records are next. */
    static void before(Path world) throws Exception {
        job = null;
        Path state = world.resolve(STATE);
        if (Files.exists(state)) {
            Map<String, String> s = new HashMap<>();
            Set<Long> keep = new HashSet<>(), drop = new HashSet<>();
            for (String l : Files.readAllLines(state)) {
                String[] p = l.split(" ");
                if (p[0].equals("region")) keep.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                else if (p[0].equals("chunk")) drop.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
                else s.put(p[0], p[1]);
            }
            Job j = new Job(s.get("id"), keep, Set.of(), drop);
            stamp = s.get("stamp");
            IndComplex.LOG.warn("land clear {}: going on after a stop (step {})", j.id, s.get("phase"));
            if (s.get("phase").startsWith("undo")) undo(world, j, s.get("phase"));
            else { job = j; if (s.get("phase").equals("move")) move(world, j); else resetNext(world, j); }
            return;
        }
        if (Files.exists(world.resolve(UNDO))) startUndo(world);
        else if (Files.exists(world.resolve(CLEAR))) startClear(world);
    }

    /** After FreshLand has reset the records: put the backups away under this id, so no later reset or undo takes them for its own. */
    static void after(Path world) throws Exception {
        if (job == null || Files.exists(world.resolve(FreshLand.MARKER))) return;
        Path done = world.resolve("indc_fresh.done"), old = keepDir(world, job.id).resolve("indc_fresh.done");
        if (Files.exists(old)) {
            List<String> now = new ArrayList<>(Files.readAllLines(done));
            for (String l : Files.readAllLines(old)) if (l.startsWith("keeproad ") && !now.contains(l)) now.add(l);
            Files.write(done, now);
        }
        aside(world.resolve("data_before_fresh"), world.resolve("data_before_fresh_" + stamp + "_" + job.id));
        aside(world.resolve("playerdata_before_fresh"), world.resolve("playerdata_before_fresh_" + stamp + "_" + job.id));
        used(world, "cleared " + job.id);
        Files.deleteIfExists(world.resolve(STATE));
        rename(world, CLEAR, "indc_clear_land.done");
        IndComplex.LOG.info("land clear {}: finished. Old files are in {}", job.id, removed(world, job.id));
        job = null;
    }

    /** A reset done by hand (tools/fresh_land.py --apply) also puts its data copy away. */
    static void afterByHand(Path world) throws Exception {
        if (job == null) aside(world.resolve("data_before_fresh"), world.resolve("data_before_fresh_" + now() + "_manual"));
    }

    // ------------------------------------------------------------------ clear
    private static void startClear(Path world) throws Exception {
        Job j;
        List<String> bad;
        try {
            j = read(world.resolve(CLEAR), true);
            if (wasUsed(world, j.id)) { IndComplex.LOG.warn("land clear: id {} already ran and never runs again; nothing done", j.id); rename(world, CLEAR, "indc_clear_land.used"); return; }
            int kept = 0;
            for (Path f : regionFiles(world)) if (j.keep.contains(regionOf(f))) kept++;
            if (kept == 0) bad = List.of("no region file of the kept zone is here: wrong regions in the marker?");
            else bad = outside(world, j);
        } catch (Exception ex) {
            IndComplex.LOG.error("land clear: could not check this world", ex);
            j = null; bad = List.of("could not check: " + ex);
        }
        if (!bad.isEmpty()) {
            for (String b : bad) IndComplex.LOG.error("land clear REFUSED: {}", b);
            IndComplex.LOG.error("land clear REFUSED: {} reasons, nothing was removed, the world starts with the old land (see {})", bad.size(), REPORT);
            Files.write(world.resolve(REPORT), bad);
            rename(world, CLEAR, "indc_clear_land.refused");
            return;
        }
        stamp = now();
        // leftovers of an earlier reset must not be read as this one's copy
        aside(world.resolve("data_before_fresh"), world.resolve("data_before_fresh_old_" + stamp));
        aside(world.resolve("data_before_fresh.tmp"), world.resolve("data_before_fresh_old_" + stamp + "_tmp"));
        aside(world.resolve("playerdata_before_fresh"), world.resolve("playerdata_before_fresh_old_" + stamp));
        Path keepDir = keepDir(world, j.id);
        Files.createDirectories(keepDir);
        for (String n : new String[]{"indc_fresh.done", FreshLand.SEAM})
            if (Files.exists(world.resolve(n))) Files.copy(world.resolve(n), keepDir.resolve(n), StandardCopyOption.REPLACE_EXISTING);
        if (Files.isDirectory(world.resolve("playerdata"))) copyDir(world.resolve("playerdata"), world.resolve("playerdata_before_fresh"));
        List<String> seam = edge(world, j.keep, j.drop);
        write(world.resolve(FreshLand.SEAM), seam);
        IndComplex.LOG.info("land clear {}: checks passed, {} edge points", j.id, seam.size());
        state(world, j, "move");
        job = j;
        move(world, j);
    }

    private static void move(Path world, Job j) throws Exception {
        int n = 0;
        for (Path f : regionFiles(world)) {
            if (j.keep.contains(regionOf(f))) continue;
            Path to = removed(world, j.id).resolve(f.getParent().getFileName().toString()).resolve(f.getFileName().toString());
            Files.createDirectories(to.getParent());
            Files.move(f, to);
            IndComplex.LOG.info("land clear: moved {}/{}", f.getParent().getFileName(), f.getFileName());
            if (++n == 3 && "move".equals(System.getenv("INDC_CLEAR_HALF"))) throw new IllegalStateException("test: stopped halfway through the move");
        }
        IndComplex.LOG.info("land clear {}: {} files moved", j.id, n);
        cutOut(world, j);
        resetNext(world, j);
    }

    /** Takes the "chunk" lines' chunks out of the kept files, each file copied to partial/ before it is touched. */
    private static void cutOut(Path world, Job j) throws Exception {
        int n = 0;
        for (Path f : regionFiles(world)) {
            String name = f.getFileName().toString();
            Matcher m = MCA.matcher(name);
            if (!m.matches() || Files.size(f) < 8192) continue;
            int rx = Integer.parseInt(m.group(1)), rz = Integer.parseInt(m.group(2));
            List<Long> here = j.drop.stream().filter(d -> (int) (long) d >> 5 == rx && (int) (d >>> 32) >> 5 == rz).toList();
            if (here.isEmpty()) continue;
            Path copy = removed(world, j.id).resolve("partial").resolve(f.getParent().getFileName().toString()).resolve(name);
            if (!Files.exists(copy)) {
                Files.createDirectories(copy.getParent());
                Path tmp = copy.resolveSibling(name + ".tmp");
                Files.copy(f, tmp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp, copy, StandardCopyOption.ATOMIC_MOVE);
            }
            byte[] b = Files.readAllBytes(f);
            for (long d : here) {
                int i = 4 * (((int) d & 31) + ((int) (d >>> 32) & 31) * 32);
                Arrays.fill(b, i, i + 4, (byte) 0);
                Arrays.fill(b, 4096 + i, 4096 + i + 4, (byte) 0);
            }
            Path tmp = f.resolveSibling(name + ".tmp");
            Files.write(tmp, b);
            Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            n++;
        }
        if (n > 0) IndComplex.LOG.info("land clear {}: {} chunks taken out of {} kept files", j.id, j.drop.size(), n);
    }

    private static void resetNext(Path world, Job j) throws Exception {
        // an indc_fresh.done from before this run (kept aside above) would stop a halfway reset from starting over
        boolean moving = Files.readAllLines(world.resolve(STATE)).contains("phase move");
        if (moving) Files.deleteIfExists(world.resolve("indc_fresh.done"));
        if (moving || !Files.exists(world.resolve("indc_fresh.done"))) {
            List<String> out = new ArrayList<>();
            for (long r : j.keep) out.add("region " + (int) r + " " + (int) (r >>> 32));
            for (long d : j.drop) out.add("chunk " + (int) d + " " + (int) (d >>> 32));
            write(world.resolve(FreshLand.MARKER), out);
        }
        state(world, j, "reset");
    }

    // ------------------------------------------------------------------ undo
    private static void startUndo(Path world) throws Exception {
        Job j;
        try { j = read(world.resolve(UNDO), false); }
        catch (Exception ex) { IndComplex.LOG.error("land undo: bad marker, nothing done: {}", ex.toString()); rename(world, UNDO, "indc_undo_land.refused"); return; }
        Path data = backup(world, "data_before_fresh_", j.id);
        List<String> used = Files.exists(world.resolve(USED)) ? Files.readAllLines(world.resolve(USED)) : List.of();
        String last = null;   // only the newest clear that still stands can be undone
        for (String l : used) { String[] p = l.split(" "); if (p[0].equals("cleared")) last = p[1]; else if (p[1].equals(last)) last = null; }
        if (!j.id.equals(last) || data == null) {
            IndComplex.LOG.error("land undo REFUSED: id {} is not the newest clear of this world, was undone already, or its data copy is gone; nothing done", j.id);
            rename(world, UNDO, "indc_undo_land.refused");
            return;
        }
        // the reset keeps the regions it was given in indc_fresh.done
        Set<Long> keep = new HashSet<>();
        for (String l : Files.readAllLines(world.resolve("indc_fresh.done"))) {
            String[] p = l.split(" ");
            if (p[0].equals("region")) keep.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
        if (keep.isEmpty()) throw new IllegalStateException("indc_fresh.done lists no kept region");
        j = new Job(j.id, keep, Set.of(), Set.of());
        stamp = now();
        state(world, j, "undo1");
        undo(world, j, "undo1");
    }

    private static void undo(Path world, Job j, String phase) throws Exception {
        Path old = removed(world, j.id);
        if (phase.equals("undo1")) {   // the land made since goes aside
            for (Path f : regionFiles(world)) {
                if (j.keep.contains(regionOf(f))) continue;
                Path to = old.resolve("new_land_" + stamp).resolve(f.getParent().getFileName().toString()).resolve(f.getFileName().toString());
                Files.createDirectories(to.getParent());
                Files.move(f, to);
            }
            state(world, j, phase = "undo2");
        }
        if (phase.equals("undo2")) {
            int n = 0;
            for (Path f : regionFiles(old)) {
                Path to = world.resolve(f.getParent().getFileName().toString()).resolve(f.getFileName().toString());
                Files.createDirectories(to.getParent());
                Files.move(f, to);
                if (++n == 3 && "undo".equals(System.getenv("INDC_CLEAR_HALF"))) throw new IllegalStateException("test: stopped halfway through the undo");
            }
            for (Path f : regionFiles(old.resolve("partial"))) {   // the kept files some chunks were taken out of
                String kind = f.getParent().getFileName().toString(), name = f.getFileName().toString();
                Path to = world.resolve(kind).resolve(name), since = old.resolve("new_land_" + stamp).resolve("partial").resolve(kind).resolve(name);
                Files.createDirectories(since.getParent());
                if (Files.exists(to) && !Files.exists(since)) Files.move(to, since);
                Files.move(f, to, StandardCopyOption.REPLACE_EXISTING);
                n++;
            }
            IndComplex.LOG.info("land undo {}: {} files back", j.id, n);
            state(world, j, phase = "undo3");
        }
        Path data = world.resolve("data"), was = backup(world, "data_before_fresh_", j.id), players = backup(world, "playerdata_before_fresh_", j.id);
        Path now = world.resolve("data_before_undo_" + stamp + "_" + j.id);
        if (!Files.exists(now)) copyDir(data, now);
        try (var s = Files.newDirectoryStream(data)) { for (Path f : s) if (Files.isRegularFile(f) && !Files.exists(was.resolve(f.getFileName()))) Files.delete(f); }
        try (var s = Files.newDirectoryStream(was)) { for (Path f : s) Files.copy(f, data.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        if (players != null) {
            Path pnow = world.resolve("playerdata_before_undo_" + stamp + "_" + j.id);
            if (!Files.exists(pnow)) copyDir(world.resolve("playerdata"), pnow);
            try (var s = Files.newDirectoryStream(players)) { for (Path f : s) Files.copy(f, world.resolve("playerdata").resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        }
        for (String n : new String[]{"indc_fresh.done", FreshLand.SEAM}) {
            Path before = keepDir(world, j.id).resolve(n);
            if (Files.exists(before)) Files.copy(before, world.resolve(n), StandardCopyOption.REPLACE_EXISTING);
            else Files.deleteIfExists(world.resolve(n));
        }
        Files.deleteIfExists(world.resolve(FreshLand.MARKER));
        used(world, "undone " + j.id);
        Files.deleteIfExists(world.resolve(STATE));
        rename(world, UNDO, "indc_undo_land.done");
        IndComplex.LOG.info("land undo {}: finished, the old land and saved data are back", j.id);
    }

    // ------------------------------------------------------------------ what forbids a clear (same as tools/fresh_land.py)
    private static List<String> outside(Path world, Job j) throws Exception {
        List<String> bad = new ArrayList<>();
        Map<String, String> players = new TreeMap<>();   // uuid -> name
        Path pd = world.resolve("playerdata");
        Map<String, CompoundTag> saves = new TreeMap<>();
        if (Files.isDirectory(pd)) try (var s = Files.newDirectoryStream(pd, "*.dat")) {
            for (Path f : s) {
                String id = f.getFileName().toString().replace(".dat", "");
                CompoundTag p = NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap());
                saves.put(id, p);
                players.put(id, p.getCompound("bukkit").getString("lastKnownName"));
            }
        }
        Path prop = world.resolve("data/indcomplex_property.dat");
        if (Files.exists(prop)) {
            CompoundTag d = NbtIo.readCompressed(prop, NbtAccounter.unlimitedHeap()).getCompound("data");
            for (String k : new String[]{"lots", "exts", "deeds"}) for (Tag t : d.getList(k, Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                if (c.hasUUID("owner") && players.containsKey(c.getUUID("owner").toString())) players.put(c.getUUID("owner").toString(), c.getString("ownerName"));
                if ((c.contains("owner") || !c.getString("ownerName").isEmpty())
                        && !(in(j, c.getInt("x0"), c.getInt("z0")) && in(j, c.getInt("x1"), c.getInt("z1")) && in(j, c.getInt("x0"), c.getInt("z1")) && in(j, c.getInt("x1"), c.getInt("z0"))))
                    bad.add("owned lot " + (c.contains("key") ? c.getString("key") : String.valueOf(c.get("id"))) + " of " + c.getString("ownerName") + " at " + c.getInt("x0") + " " + c.getInt("z0") + ".." + c.getInt("x1") + " " + c.getInt("z1"));
            }
        }
        Path shop = world.resolve("data/indc_shop.dat");
        if (Files.exists(shop)) for (Tag t : NbtIo.readCompressed(shop, NbtAccounter.unlimitedHeap()).getCompound("data").getList("recs", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            BlockPos p = BlockPos.of(r.getLong("pos"));
            if (r.getString("dim").endsWith("overworld") && !in(j, p.getX(), p.getZ())) bad.add("a player machine at " + p.getX() + " " + p.getZ());
        }
        for (var e : saves.entrySet()) {
            CompoundTag p = e.getValue();
            String who = e.getKey().substring(0, Math.min(8, e.getKey().length())), name = players.get(e.getKey());
            if (p.contains("SpawnX") && (!p.contains("SpawnDimension") || p.getString("SpawnDimension").endsWith("overworld")) && !in(j, p.getInt("SpawnX"), p.getInt("SpawnZ")))
                bad.add("the bed or spawn point of player " + who + " " + name + " at " + p.getInt("SpawnX") + " " + p.getInt("SpawnZ"));
            ListTag pos = p.getList("Pos", Tag.TAG_DOUBLE);
            if (pos.size() == 3 && p.getString("Dimension").equals("minecraft:overworld")) {
                int x = (int) Math.floor(pos.getDouble(0)), z = (int) Math.floor(pos.getDouble(2));
                if (!in(j, x, z) && !(j.wake.contains("all") || j.wake.contains(e.getKey()) || j.wake.contains(name)))
                    bad.add("player " + who + " " + name + " is logged out at " + x + " " + z + " (add \"wake " + e.getKey() + "\" to the marker to move them with their vehicle)");
            }
        }
        Path data = world.resolve("data");
        if (Files.isDirectory(data)) {
            List<Path> files = new ArrayList<>();
            try (var s = Files.newDirectoryStream(data, "indc*.dat")) { s.forEach(files::add); }
            Collections.sort(files);
            for (Path f : files) {
                String n = f.getFileName().toString();
                if (n.equals("indcomplex_property.dat") || n.equals("indc_shop.dat")) continue;
                records(j, players, n, NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()).getCompound("data"), false, bad);
            }
        }
        for (Path f : regionFiles(world)) {
            String kind = f.getParent().getFileName().toString();
            Matcher m = MCA.matcher(f.getFileName().toString());
            if (kind.equals("poi") || !m.matches()) continue;
            boolean kept = j.keep.contains(regionOf(f));
            int rx = Integer.parseInt(m.group(1)), rz = Integer.parseInt(m.group(2));
            for (int i = 0; i < 1024; i++) {
                if (kept && !j.drop.contains(key(rx * 32 + i % 32, rz * 32 + i / 32))) continue;
                CompoundTag c = chunk(f, i);
                if (c == null) continue;
                if (kind.equals("region")) for (Tag t : c.getList("block_entities", Tag.TAG_COMPOUND)) {
                    CompoundTag b = (CompoundTag) t;
                    String at = b.getString("id") + " at " + b.getInt("x") + " " + b.getInt("y") + " " + b.getInt("z");
                    String owner = owner(b, players);
                    if (owner != null) bad.add("block " + at + " of " + owner);
                    else if ((!kept || c.getLong("InhabitedTime") > 0) && !b.contains("LootTable") && !NOT_STORAGE.contains(b.getString("id")) && items(b) && !untouched(b, c)) bad.add("container with items: " + at);
                }
                else for (Tag t : c.getList("Entities", Tag.TAG_COMPOUND)) entity(players, (CompoundTag) t, bad);
            }
        }
        return bad;
    }

    private static final Set<String> NOT_STORAGE = Set.of("minecraft:vault", "minecraft:trial_spawner", "minecraft:mob_spawner");
    private static final Set<String> CARGO = Set.of("steel_ingot aluminum_ingot titanium_ingot nickel_ingot inconel_ingot steel_plate aluminum_plate titanium_plate circuit_board wiring_harness battery_pack carbide_insert precision_kit spring_kit bracket gear cash_bundle".split(" "));

    /** Filled by world generation and not changed since: vanilla structure containers nobody has been near, and crime camp chests exactly as Camp.fillLoot made them. */
    private static boolean untouched(CompoundTag b, CompoundTag chunk) {
        String id = b.getString("id");
        List<CompoundTag> its = new ArrayList<>();
        for (Tag t : b.getList("Items", Tag.TAG_COMPOUND)) its.add((CompoundTag) t);
        if (b.contains("item", Tag.TAG_COMPOUND)) its.add(b.getCompound("item"));
        Set<String> ids = new HashSet<>();
        for (CompoundTag i : its) ids.add(i.getString("id"));
        CompoundTag refs = chunk.getCompound("structures").getCompound("References");
        if (chunk.getLong("InhabitedTime") < 1200) {
            boolean trial = refs.contains("minecraft:trial_chambers"), deep = b.getInt("y") < 0;
            if (trial && deep && id.equals("minecraft:decorated_pot") && Set.of("minecraft:arrow", "minecraft:emerald", "minecraft:iron_ingot", "minecraft:string", "minecraft:trial_key", "minecraft:music_disc_creator_music_box").containsAll(ids)) return true;
            if (trial && id.equals("minecraft:dispenser") && Set.of("minecraft:water_bucket").containsAll(ids)) return true;
            if (trial && deep && id.equals("minecraft:chest") && ids.equals(Set.of("minecraft:cake", "minecraft:diamond", "minecraft:iron_block"))) return true;
            if (refs.contains("minecraft:igloo") && id.equals("minecraft:brewing_stand") && Set.of("minecraft:splash_potion").containsAll(ids)) return true;
        }
        int n = its.size();
        if (!id.equals("minecraft:chest") || n < 9 || n > 12) return false;
        Random r = new Random(BlockPos.asLong(b.getInt("x"), b.getInt("y"), b.getInt("z")));
        for (int k = 0; k < n; k++) {
            CompoundTag i = its.get(k);
            String name = i.getString("id").replace("indcomplex:", "");
            if (i.getByte("Slot") != k) return false;
            if (k < n - 5) { if (!CARGO.contains(name)) return false; }
            else if (k < n - 2) { if (!name.equals("cash_bundle") || i.getCompound("components").getAllKeys().stream().noneMatch(x -> x.equals("indcomplex:loot_value")) || i.getCompound("components").getLong("indcomplex:loot_value") != 400 + r.nextInt(900)) return false; }
            else if (k == n - 2) { if (!name.equals("jewel_watch") || i.getInt("count") != 1 + r.nextInt(2)) return false; }
            else if (!name.equals("jewel_necklace") || i.getInt("count") != 1) return false;
        }
        return true;
    }

    private static void entity(Map<String, String> players, CompoundTag e, List<String> bad) {
        ListTag pos = e.getList("Pos", Tag.TAG_DOUBLE);
        int x = (int) Math.floor(pos.getDouble(0)), y = (int) Math.floor(pos.getDouble(1)), z = (int) Math.floor(pos.getDouble(2));
        String id = e.getString("id"), at = id + " at " + x + " " + y + " " + z;
        if (id.equals("minecraft:item") && Math.abs(x - 2067) <= 16 && Math.abs(z - 2094) <= 16) return;   // known dropped items, allowed to go
        CompoundTag own = e.copy();
        own.remove("Passengers");
        String owner = owner(own, players);
        if (owner != null) bad.add("entity " + at + " of " + owner);
        else if (e.contains("Items", Tag.TAG_LIST) && !e.getList("Items", Tag.TAG_COMPOUND).isEmpty() && !e.contains("LootTable")) bad.add("container with items: " + at);
        for (Tag t : e.getList("Passengers", Tag.TAG_COMPOUND)) entity(players, (CompoundTag) t, bad);
    }

    /** Tags that name a player without making the thing theirs (villager gossip, anger, attribute ids). */
    private static final Set<String> NOT_OWNER = Set.of("Gossips", "Brain", "attributes", "Attributes", "AngryAt", "LoveCause", "angry_at", "anger");

    private static String player(String key, Tag v, Map<String, String> players) {
        if (v instanceof IntArrayTag a && a.getAsIntArray().length == 4) {
            String u = NbtUtils.loadUUID(a).toString();
            return players.containsKey(u) ? players.get(u) + " " + u : null;
        }
        if (v instanceof StringTag s) {
            for (var p : players.entrySet()) if (s.getAsString().contains(p.getKey())) return p.getValue() + " " + p.getKey();
            if (key.equals("ownerName") && !s.getAsString().isEmpty()) return s.getAsString();
        }
        return null;
    }

    /** The first player anywhere inside this saved thing, or null. */
    private static String owner(Tag t, Map<String, String> players) {
        if (t instanceof CompoundTag c) {
            for (String k : new TreeSet<>(c.getAllKeys())) {
                if (NOT_OWNER.contains(k)) continue;
                String o = player(k, c.get(k), players);
                if (o == null) o = owner(c.get(k), players);
                if (o != null) return o;
            }
        } else if (t instanceof ListTag l) {
            for (Tag x : l) {
                String o = player("", x, players);
                if (o == null) o = owner(x, players);
                if (o != null) return o;
            }
        }
        return null;
    }

    private static boolean items(Tag t) {
        if (t instanceof CompoundTag c) {
            if (c.contains("id", Tag.TAG_STRING) && (c.contains("count", Tag.TAG_ANY_NUMERIC) || c.contains("Count", Tag.TAG_ANY_NUMERIC))) return true;
            for (String k : c.getAllKeys()) if (!k.equals("components") && items(c.get(k))) return true;
        } else if (t instanceof ListTag l) {
            for (Tag x : l) if (items(x)) return true;
        }
        return false;
    }

    private static final String[] PLACES = {"pos", "p", "dest", "pad", "door", "block", "core", "anchor", "at"};

    /** Saved records that hold a player and a place (shipments, landing pads, parcels, hauls, staff, sites): the place must be inside. */
    private static void records(Job j, Map<String, String> players, String file, Tag t, boolean keyed, List<String> bad) {
        if (t instanceof ListTag l) { for (Tag x : l) records(j, players, file, x, false, bad); return; }
        if (!(t instanceof CompoundTag c)) return;
        String who = keyed ? "a player" : null;
        for (String k : new TreeSet<>(c.getAllKeys())) if (who == null && !(c.get(k) instanceof ListTag)) who = player(k, c.get(k), players);
        if (who != null && (!c.contains("dim") || c.getString("dim").endsWith("overworld"))) {
            for (String k : PLACES) {
                if (c.get(k) instanceof LongTag v && Math.abs(v.getAsLong()) >= 1L << 32) place(j, file, k, who, BlockPos.getX(v.getAsLong()), BlockPos.getZ(v.getAsLong()), bad);
                if (c.get(k) instanceof IntArrayTag a && a.getAsIntArray().length == 3) place(j, file, k, who, a.getAsIntArray()[0], a.getAsIntArray()[2], bad);
            }
            for (String[] k : new String[][]{{"x", "z"}, {"x0", "z0"}, {"x1", "z1"}, {"tx", "tz"}})
                if (c.contains(k[0], Tag.TAG_ANY_NUMERIC) && c.contains(k[1], Tag.TAG_ANY_NUMERIC)) place(j, file, k[0], who, (int) Math.floor(c.getDouble(k[0])), (int) Math.floor(c.getDouble(k[1])), bad);
        }
        for (String k : new TreeSet<>(c.getAllKeys())) records(j, players, file, c.get(k), players.containsKey(k), bad);
    }
    private static void place(Job j, String file, String key, String who, int x, int z, List<String> bad) {
        if (!in(j, x, z)) bad.add("record in " + file + " (" + key + ") of " + who + " at " + x + " " + z);
    }

    // ------------------------------------------------------------------ edge of the old land (same as edge() in tools/fresh_land.py)
    private static final Set<String> NATURAL = Set.of(("grass_block dirt coarse_dirt podzol rooted_dirt mud sand red_sand gravel clay stone granite diorite andesite "
            + "deepslate tuff calcite snow_block sandstone red_sandstone mycelium moss_block packed_ice terracotta white_terracotta orange_terracotta "
            + "yellow_terracotta brown_terracotta red_terracotta light_gray_terracotta").split(" "));
    private static final Set<String> HAS_LAND = Set.of("noise", "surface", "carvers", "features", "initialize_light", "light", "spawn", "full");

    private static final class Land {
        final Path world; final Set<Long> keep, drop;
        final Map<Long, Optional<Map<Integer, CompoundTag>>> chunks = new HashMap<>();
        Land(Path world, Set<Long> keep, Set<Long> drop) { this.world = world; this.keep = keep; this.drop = drop; }

        Map<Integer, CompoundTag> get(int cx, int cz) {
            return chunks.computeIfAbsent(key(cx, cz), k -> {
                if (!keep.contains(key(cx >> 5, cz >> 5)) || drop.contains(k)) return Optional.empty();
                try {
                    CompoundTag c = chunk(world.resolve("region/r." + (cx >> 5) + "." + (cz >> 5) + ".mca"), (cx & 31) + (cz & 31) * 32);
                    if (c == null) return Optional.empty();
                    String st = c.getString("Status");
                    if (!HAS_LAND.contains(st.substring(st.indexOf(':') + 1))) return Optional.empty();
                    Map<Integer, CompoundTag> out = new TreeMap<>(Comparator.reverseOrder());
                    for (Tag t : c.getList("sections", Tag.TAG_COMPOUND)) if (((CompoundTag) t).contains("block_states")) out.put((int) ((CompoundTag) t).getByte("Y"), ((CompoundTag) t).getCompound("block_states"));
                    return Optional.of(out);
                } catch (IOException ex) { throw new UncheckedIOException(ex); }
            }).orElse(null);
        }

        /** first block above the highest natural ground, or null */
        Integer ground(int x, int z) {
            for (var s : get(x >> 4, z >> 4).entrySet()) {
                ListTag pal = s.getValue().getList("palette", Tag.TAG_COMPOUND);
                long[] d = s.getValue().getLongArray("data");
                int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(pal.size() - 1)), per = 64 / bits;
                for (int y = 15; y >= 0; y--) {
                    int i = y * 256 + (z & 15) * 16 + (x & 15);
                    int v = pal.size() == 1 ? 0 : (int) ((d[i / per] >>> (i % per * bits)) & ((1L << bits) - 1));
                    String n = pal.getCompound(v).getString("Name");
                    if (n.startsWith("minecraft:") && NATURAL.contains(n.substring(10))) return s.getKey() * 16 + y + 1;
                }
            }
            return null;
        }
    }

    private static List<String> edge(Path world, Set<Long> keep, Set<Long> drop) {
        Land land = new Land(world, keep, drop);
        TreeMap<Long, Integer> pts = new TreeMap<>();
        for (long r : keep) {
            int rx = (int) r, rz = (int) (r >>> 32);
            for (int cz = rz * 32; cz < rz * 32 + 32; cz++) for (int cx = rx * 32; cx < rx * 32 + 32; cx++) {
                if (land.get(cx, cz) == null) continue;
                for (int[] side : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                    if (land.get(cx + side[0], cz + side[1]) != null) continue;
                    for (int i = 1; i < 16; i += 4) {
                        int x = cx * 16 + (side[0] < 0 ? 0 : side[0] > 0 ? 15 : i), z = cz * 16 + (side[1] < 0 ? 0 : side[1] > 0 ? 15 : i);
                        Integer y = land.ground(x, z);
                        if (y != null) pts.put(order(x, z), y);
                    }
                }
            }
        }
        List<String> out = new ArrayList<>();
        for (long at : pts.keySet()) {
            int x = (int) (at >> 32), z = (int) at ^ Integer.MIN_VALUE;
            List<Integer> near = new ArrayList<>();
            for (int i = -8; i <= 8; i++) for (int k = -8; k <= 8; k++) { Integer y = pts.get(order(x + i, z + k)); if (y != null) near.add(y); }
            Collections.sort(near);
            out.add(x + " " + z + " " + near.get(near.size() / 2));
        }
        return out;
    }
    private static long order(int x, int z) { return (long) x << 32 | ((z ^ Integer.MIN_VALUE) & 0xffffffffL); }

    // ------------------------------------------------------------------ files
    /** one chunk of a region file, read only */
    private static CompoundTag chunk(Path f, int index) throws IOException {
        if (!Files.exists(f) || Files.size(f) < 8192) return null;
        try (RandomAccessFile r = new RandomAccessFile(f.toFile(), "r")) {
            r.seek(4L * index);
            int loc = r.readInt(), off = loc >>> 8;
            if (off == 0) return null;
            r.seek(off * 4096L);
            int len = r.readInt(), comp = r.readUnsignedByte();
            byte[] data;
            if ((comp & 128) != 0) {
                Matcher m = MCA.matcher(f.getFileName().toString());
                if (!m.matches()) return null;
                int cx = Integer.parseInt(m.group(1)) * 32 + index % 32, cz = Integer.parseInt(m.group(2)) * 32 + index / 32;
                data = Files.readAllBytes(f.resolveSibling("c." + cx + "." + cz + ".mcc"));
            } else { data = new byte[len - 1]; r.readFully(data); }
            RegionFileVersion v = RegionFileVersion.fromId(comp & 127);
            if (v == null) throw new IOException("unknown compression " + comp + " in " + f);
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(v.wrap(new ByteArrayInputStream(data))))) {
                return NbtIo.read(in, NbtAccounter.unlimitedHeap());
            }
        }
    }

    private static List<Path> regionFiles(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        for (String kind : KINDS) {
            Path d = root.resolve(kind);
            if (!Files.isDirectory(d)) continue;
            List<Path> l = new ArrayList<>();
            try (var s = Files.newDirectoryStream(d)) { for (Path f : s) if (regionOf(f) != null) l.add(f); }
            Collections.sort(l);
            out.addAll(l);
        }
        return out;
    }
    private static Long regionOf(Path f) {
        String n = f.getFileName().toString();
        Matcher m = MCA.matcher(n), c = MCC.matcher(n);
        if (m.matches()) return key(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
        if (c.matches()) return key(Integer.parseInt(c.group(1)) >> 5, Integer.parseInt(c.group(2)) >> 5);
        return null;
    }
    private static long key(int x, int z) { return x & 0xffffffffL | (long) z << 32; }
    private static boolean in(Job j, int x, int z) { return j.keep.contains(key(x >> 9, z >> 9)) && !j.drop.contains(key(x >> 4, z >> 4)); }

    private static Job read(Path f, boolean needRegions) throws IOException {
        String id = null;
        Set<Long> keep = new HashSet<>();
        Set<String> wake = new HashSet<>();
        Set<Long> drop = new HashSet<>();
        for (String line : Files.readAllLines(f)) {
            String[] p = line.replace("\uFEFF", "").trim().split("\\s+");
            if (p[0].isEmpty() || p[0].startsWith("#")) continue;
            if (p[0].equals("id") && p.length == 2 && p[1].matches("[A-Za-z0-9_-]+")) id = p[1];
            else if (p[0].equals("region") && p.length == 3) keep.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            else if (p[0].equals("wake") && p.length == 2) wake.add(p[1]);
            else if (p[0].equals("chunk") && p.length == 3) drop.add(key(Integer.parseInt(p[1]), Integer.parseInt(p[2])));
            else throw new IOException("line not understood: " + line);
        }
        if (id == null) throw new IOException("no \"id NAME\" line");
        if (needRegions && keep.isEmpty()) throw new IOException("no \"region rx rz\" line");
        for (long d : drop) if (!keep.contains(key((int) d >> 5, (int) (d >>> 32) >> 5))) throw new IOException("a \"chunk\" line lies outside the kept regions");
        return new Job(id, keep, wake, drop);
    }

    private static Path removed(Path world, String id) { return world.resolveSibling(world.getFileName() + "_removed_land").resolve(id); }
    private static Path keepDir(Path world, String id) { return removed(world, id).resolve("before"); }
    private static String now() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")); }

    private static void state(Path world, Job j, String phase) throws IOException {
        List<String> out = new ArrayList<>(List.of("id " + j.id, "stamp " + stamp, "phase " + phase));
        for (long r : j.keep) out.add("region " + (int) r + " " + (int) (r >>> 32));
        for (long d : j.drop) out.add("chunk " + (int) d + " " + (int) (d >>> 32));
        write(world.resolve(STATE), out);
    }
    private static void write(Path f, List<String> lines) throws IOException {
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, lines);
        Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
    private static boolean wasUsed(Path world, String id) throws IOException {
        Path f = world.resolve(USED);
        return Files.exists(f) && Files.readAllLines(f).stream().anyMatch(l -> l.endsWith(" " + id));
    }
    private static void used(Path world, String line) throws IOException {
        Path f = world.resolve(USED);
        List<String> l = Files.exists(f) ? new ArrayList<>(Files.readAllLines(f)) : new ArrayList<>();
        if (!l.contains(line)) l.add(line);
        write(f, l);
    }
    private static void rename(Path world, String from, String to) throws IOException {
        if (Files.exists(world.resolve(from))) Files.move(world.resolve(from), world.resolve(to), StandardCopyOption.REPLACE_EXISTING);
    }
    private static void aside(Path from, Path to) throws IOException { if (Files.exists(from)) Files.move(from, to); }
    private static void copyDir(Path from, Path to) throws IOException {
        Path tmp = to.resolveSibling(to.getFileName() + ".tmp");
        Files.createDirectories(tmp);
        try (var s = Files.newDirectoryStream(from)) { for (Path f : s) if (Files.isRegularFile(f)) Files.copy(f, tmp.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING); }
        Files.move(tmp, to, StandardCopyOption.ATOMIC_MOVE);
    }
    private static Path backup(Path world, String prefix, String id) throws IOException {
        try (var s = Files.newDirectoryStream(world)) {
            for (Path f : s) {
                String n = f.getFileName().toString();
                if (n.startsWith(prefix) && !n.startsWith(prefix + "old_") && n.endsWith("_" + id)) return f;
            }
        }
        return null;
    }
}
