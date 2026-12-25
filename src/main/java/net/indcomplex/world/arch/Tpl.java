/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Hand-built structure templates written by tools/archkit.py (save()). Index: data/indcomplex/arch/NATION.json (array of entries
 * {name,use,file,w,d,floors,height,origin[x,y,z],front,labels,marks,corner,weight,sample}), files data/indcomplex/structure/arch/FILE.
 * Template frame: front = SOUTH (+z), x = east, lot x 0..w-1, z 0..d-1, front wall at z = d-1, blocks may lie outside the lot (origin < 0 or >= w/d).
 * Palette names lamp:ceiling|tube|highbay|wall|flood|neon|street are the mod's electric lamps (Lamps.java), not blocks.
 */
public final class Tpl {
    private Tpl() {}
    public record Mark(String kind, BlockPos pos, Direction facing, double radius) {}
    record Lbl(double x, double y, double z, Direction facing, float scale, String text, int color) {}
    record MarkT(String kind, int x, int y, int z, Direction facing, double radius) {}
    record Entry(String name, String use, String file, int w, int d, int floors, int h, int ox, int oy, int oz, boolean corner, double weight, String sample,
                 List<Lbl> labels, List<MarkT> marks, Map<String, List<String>> swaps) {}
    /** parsed file: position arrays and palette indices (palette entry: BlockState or Lamp) */
    static final class Data { int sx, sy, sz; int[] px, py, pz, ps; Object[] pal; }
    record Lamp(String kind, Direction facing, boolean alongX) {}

    static final Map<String, List<Entry>> INDEX = new ConcurrentHashMap<>();
    static final Map<String, Data> CACHE = new ConcurrentHashMap<>();
    static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    public static void reset() { INDEX.clear(); CACHE.clear(); WARNED.clear(); }
    static void warn(String m) { if (WARNED.add(m)) System.err.println("[arch] " + m); }

    static InputStream open(String path) { return Tpl.class.getClassLoader().getResourceAsStream(path); }
    static Direction dir(String s) { Direction d = Direction.byName(s); return d == null ? Direction.SOUTH : d; }
    static int colorOf(String c) { try { return c == null ? 0xFFFFFF : Integer.parseInt(c.startsWith("#") ? c.substring(1) : c, 16); } catch (Exception e) { return 0xFFFFFF; } }

    static List<Entry> index(String nation) {
        return INDEX.computeIfAbsent(nation, n -> {
            List<Entry> out = new ArrayList<>();
            try (InputStream in = open("data/indcomplex/arch/" + n + ".json")) {
                if (in == null) return out;
                JsonElement root = JsonParser.parseReader(new InputStreamReader(in));
                JsonArray arr = root.isJsonArray() ? root.getAsJsonArray() : root.getAsJsonObject().getAsJsonArray("templates");
                for (JsonElement e : arr) {
                    JsonObject t = e.getAsJsonObject(); String name = t.get("name").getAsString(), use = t.get("use").getAsString();
                    int w = t.has("w") ? t.get("w").getAsInt() : t.get("width").getAsInt(), d = t.has("d") ? t.get("d").getAsInt() : t.get("depth").getAsInt();
                    int[] o = {0, 0, 0}; if (t.has("origin")) { JsonArray a = t.getAsJsonArray("origin"); for (int i = 0; i < 3; i++) o[i] = a.get(i).getAsInt(); }
                    List<Lbl> ls = new ArrayList<>(); if (t.has("labels")) for (JsonElement x : t.getAsJsonArray("labels")) { JsonObject l = x.getAsJsonObject(); ls.add(new Lbl(l.get("x").getAsDouble(), l.get("y").getAsDouble(), l.get("z").getAsDouble(), dir(l.get("facing").getAsString()), l.get("scale").getAsFloat(), l.get("text").getAsString(), colorOf(l.has("color") ? l.get("color").getAsString() : null))); }
                    List<MarkT> ms = new ArrayList<>(); if (t.has("marks")) for (JsonElement x : t.getAsJsonArray("marks")) { JsonObject m = x.getAsJsonObject(); ms.add(new MarkT(m.get("kind").getAsString(), m.get("x").getAsInt(), m.get("y").getAsInt(), m.get("z").getAsInt(), dir(m.has("facing") ? m.get("facing").getAsString() : "south"), m.has("radius") ? m.get("radius").getAsDouble() : 0)); }
                    Map<String, List<String>> sw = new HashMap<>(); if (t.has("swaps")) for (var en : t.getAsJsonObject("swaps").entrySet()) { List<String> l = new ArrayList<>(); for (JsonElement x : en.getValue().getAsJsonArray()) l.add(x.getAsString()); sw.put(en.getKey(), l); }
                    String file = t.has("file") ? t.get("file").getAsString() : n + "/" + use + "/" + name + ".nbt";
                    out.add(new Entry(name, use, file, w, d, t.has("floors") ? t.get("floors").getAsInt() : 1, t.has("height") ? t.get("height").getAsInt() : 0, o[0], o[1], o[2],
                            t.has("corner") && t.get("corner").getAsBoolean(), t.has("weight") ? t.get("weight").getAsDouble() : 1.0, t.has("sample") ? t.get("sample").getAsString() : "", ls, ms, sw));
                }
            } catch (Exception ex) { System.err.println("[arch] bad index " + n + ": " + ex); }
            return out;
        });
    }

    /**
     * For the build's lot check (no game, no registries): how many blocks other than air the template <nation>/<use>/<name> puts down, found through
     * the same index and file path the game loads. -1 = no such entry or no file.
     */
    public static int filled(String nation, String use, String name) {
        for (Entry e : index(nation)) {
            if (!e.use().equals(use) || !e.name().equals(name)) continue;
            try (InputStream in = open("data/indcomplex/structure/arch/" + e.file())) {
                if (in == null) return -1;
                CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                ListTag pal = root.getList("palette", Tag.TAG_COMPOUND), bl = root.getList("blocks", Tag.TAG_COMPOUND);
                boolean[] air = new boolean[pal.size()];
                for (int i = 0; i < air.length; i++) { String n = pal.getCompound(i).getString("Name"); air[i] = n.equals("minecraft:air") || n.equals("minecraft:structure_void"); }
                int n = 0;
                for (int i = 0; i < bl.size(); i++) if (!air[bl.getCompound(i).getInt("state")]) n++;
                return n;
            } catch (Exception ex) { warn("cannot read " + e.file() + ": " + ex); return -1; }
        }
        return -1;
    }

    static Block blockOf(String name) {
        String id = name.contains(":") ? name : "minecraft:" + name;
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElse(null);
        if (b != null && b != Blocks.AIR || name.equals("air") || name.equals("minecraft:air")) return b == null ? Blocks.AIR : b;
        String n = id.substring(id.indexOf(':') + 1); String sub = null;
        if (n.contains("snow_roof")) sub = n.endsWith("_stairs") ? "smooth_quartz_stairs" : n.endsWith("_slab") ? "smooth_quartz_slab" : "snow_block";
        else if (n.startsWith("roof_slate") || n.startsWith("roof_tile")) sub = n.endsWith("_stairs") ? "deepslate_tile_stairs" : n.endsWith("_slab") ? "deepslate_tile_slab" : "deepslate_tiles";
        else if (n.startsWith("wall_white")) sub = n.endsWith("_stairs") ? "smooth_quartz_stairs" : n.endsWith("_slab") ? "smooth_quartz_slab" : "white_concrete";
        else if (n.startsWith("wall_terracotta")) sub = n.endsWith("_stairs") ? "brick_stairs" : n.endsWith("_slab") ? "brick_slab" : "terracotta";
        else if (n.startsWith("wood_dark")) sub = n.endsWith("_stairs") ? "dark_oak_stairs" : n.endsWith("_slab") ? "dark_oak_slab" : "dark_oak_planks";
        else if (n.endsWith("_stairs")) sub = "stone_brick_stairs"; else if (n.endsWith("_slab")) sub = "stone_brick_slab"; else if (n.endsWith("_wall")) sub = "stone_brick_wall";
        else sub = "stone_bricks";
        warn("unknown block " + id + " -> " + sub);
        return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(sub));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState readState(String name, CompoundTag props) {
        BlockState s = blockOf(name).defaultBlockState();
        if (props != null) for (String k : props.getAllKeys()) { Property p = s.getBlock().getStateDefinition().getProperty(k); if (p == null) continue; Optional v = p.getValue(props.getString(k)); if (v.isPresent()) s = s.setValue(p, (Comparable) v.get()); }
        return s;
    }

    public static String oldFolder;
    public static boolean hasOld(String folder, String file) { return Tpl.class.getClassLoader().getResource("data/indcomplex/structure/" + folder + "/" + file) != null; }

    static Data load(String file) {
        String folder = oldFolder != null && hasOld(oldFolder, file) ? oldFolder : "arch", key = folder + "/" + file;
        Data c = CACHE.get(key); if (c != null) return c;
        String path = "data/indcomplex/structure/" + key;
        try (InputStream in = open(path)) {
            if (in == null) { warn("template file missing: " + path); return null; }
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()); Data d = new Data();
            ListTag size = root.getList("size", Tag.TAG_INT); d.sx = size.getInt(0); d.sy = size.getInt(1); d.sz = size.getInt(2);
            ListTag pal = root.getList("palette", Tag.TAG_COMPOUND); d.pal = new Object[pal.size()];
            for (int i = 0; i < d.pal.length; i++) {
                CompoundTag p = pal.getCompound(i); String nm = p.getString("Name"); CompoundTag pr = p.contains("Properties") ? p.getCompound("Properties") : null;
                if (nm.startsWith("minecraft:lamp:") || nm.startsWith("lamp:")) { String k = nm.substring(nm.indexOf("lamp:") + 5); d.pal[i] = new Lamp(k, pr != null && pr.contains("facing") ? dir(pr.getString("facing")) : Direction.SOUTH, pr == null || !pr.contains("axis") || pr.getString("axis").equals("x")); }
                else d.pal[i] = readState(nm, pr);
            }
            ListTag bl = root.getList("blocks", Tag.TAG_COMPOUND); int n = bl.size(); d.px = new int[n]; d.py = new int[n]; d.pz = new int[n]; d.ps = new int[n];
            for (int i = 0; i < n; i++) { CompoundTag b = bl.getCompound(i); ListTag p = b.getList("pos", Tag.TAG_INT); d.px[i] = p.getInt(0); d.py[i] = p.getInt(1); d.pz[i] = p.getInt(2); d.ps[i] = b.getInt("state"); }
            CACHE.put(key, d); return d;
        } catch (Exception ex) { warn("cannot read " + path + ": " + ex); return null; }
    }

    // ------------------------------------------------------------------ geometry
    /** canonical lot (u along the front, v inward, front row v=0) -> world, for a lot with lw x ld and the given front; same maths as Buf.flush */
    static final class Xf {
        final int n, ox, oz; final Direction F, U; final Rotation rot;
        Xf(Direction front, int x, int z, int lw, int ld) {
            n = switch (front) { case SOUTH -> 0; case WEST -> 1; case NORTH -> 2; default -> 3; };
            rot = switch (n) { case 0 -> Rotation.NONE; case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; default -> Rotation.COUNTERCLOCKWISE_90; };
            F = front; Direction u = Direction.EAST; for (int i = 0; i < n; i++) u = u.getClockWise(); U = u;
            boolean ns = n % 2 == 0; int ex = ns ? lw : ld, ez = ns ? ld : lw;
            ox = (F.getStepX() > 0 || U.getStepX() < 0) ? x + ex - 1 : x; oz = (F.getStepZ() > 0 || U.getStepZ() < 0) ? z + ez - 1 : z;
        }
        int wx(int u, int v) { return ox + u * U.getStepX() - v * F.getStepX(); }
        int wz(int u, int v) { return oz + u * U.getStepZ() - v * F.getStepZ(); }
        double wxc(double uc, double vc) { return ox + 0.5 + (uc - 0.5) * U.getStepX() - (vc - 0.5) * F.getStepX(); }
        double wzc(double uc, double vc) { return oz + 0.5 + (uc - 0.5) * U.getStepZ() - (vc - 0.5) * F.getStepZ(); }
        Direction dirOf(Direction d, boolean mirror) { if (d.getAxis().isVertical()) return d; if (mirror && d.getAxis() == Direction.Axis.X) d = d.getOpposite(); Direction r = d; for (int i = 0; i < n; i++) r = r.getClockWise(); return r; }
    }

    // ------------------------------------------------------------------ picking
    static Entry pick(String nation, String use, boolean corner, int w, int d, int floors, long seed) {
        List<Entry> fit = new ArrayList<>(); int best = 0;
        for (Entry e : index(nation)) { if (!e.use().equals(use) || e.corner() != corner || e.w() > w || e.d() > d) continue; fit.add(e); best = Math.max(best, e.w() * e.d()); }
        if (fit.isEmpty()) return null;
        List<Entry> cand = new ArrayList<>(); for (Entry e : fit) if (e.w() * e.d() * 10 >= best * 6) cand.add(e);
        List<Entry> exact = new ArrayList<>(); for (Entry e : cand) if (e.floors() == floors) exact.add(e); if (!exact.isEmpty()) cand = exact;
        double tot = 0; for (Entry e : cand) tot += e.weight(); Random r = new Random(seed * 0x9E3779B97F4A7C15L + 17); double x = r.nextDouble() * tot;
        for (Entry e : cand) { x -= e.weight(); if (x <= 0) return e; } return cand.get(cand.size() - 1);
    }
    public static final Map<String, Integer> MISSES = new java.util.concurrent.ConcurrentSkipListMap<>();
    public static List<Arch.Choice> choices(String nation, String use) { List<Arch.Choice> o = new ArrayList<>(); for (Entry e : index(nation)) if (e.use().equals(use) && !e.corner()) o.add(new Arch.Choice(use, e.name(), e.w(), e.d(), e.h(), e.floors())); return o; }
    public static Arch.Placed named(Arch.Put put, String nation, Arch.Choice c, int x, int y, int z, Direction front, long seed, String shopName) {
        Entry e = find(nation, c.use(), c.name()); return e == null ? null : place(put, nation, e, x, y, z, e.w(), e.d(), front, seed, true, true, shopName);
    }
    public static List<Arch.Slot> row(String nation, List<String> must, List<String> fill, int length, int maxDepth, long seed) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + 5); List<Arch.Choice> got = new ArrayList<>(); int used = 0; Map<String, Integer> count = new HashMap<>();
        for (String m : must) { List<Arch.Choice> l = new ArrayList<>(); for (Arch.Choice c : choices(nation, m)) if (c.d() <= maxDepth && used + c.w() <= length) l.add(c);
            if (l.isEmpty()) { MISSES.merge(nation + "/" + m + " row " + length + "x" + maxDepth, 1, Integer::sum); continue; } Arch.Choice c = l.get(r.nextInt(l.size())); got.add(c); used += c.w(); count.merge(c.name(), 1, Integer::sum); }
        List<Arch.Choice> pool = new ArrayList<>(); for (String f : fill) for (Arch.Choice c : choices(nation, f)) if (c.d() <= maxDepth) pool.add(c);
        while (true) { List<Arch.Choice> l = new ArrayList<>(); int least = Integer.MAX_VALUE; for (Arch.Choice c : pool) if (used + c.w() <= length) least = Math.min(least, count.getOrDefault(c.name(), 0));
            for (Arch.Choice c : pool) if (used + c.w() <= length && count.getOrDefault(c.name(), 0) == least) l.add(c);
            if (l.isEmpty()) break; Arch.Choice c = l.get(r.nextInt(l.size())); got.add(c); used += c.w(); count.merge(c.name(), 1, Integer::sum); }
        Collections.shuffle(got, r);
        for (int i = 1; i < got.size(); i++) if (got.get(i).name().equals(got.get(i - 1).name())) for (int k = 0; k < got.size(); k++) {   // no twins side by side
            if (Math.abs(k - i) < 2 || got.get(k).name().equals(got.get(i).name())) continue; Collections.swap(got, i, k); break; }
        List<Arch.Slot> out = new ArrayList<>(); int gaps = Math.max(1, got.size() - 1), left = length - used, at = got.size() == 1 ? left / 2 : 0;
        for (int i = 0; i < got.size(); i++) { out.add(new Arch.Slot(got.get(i), at)); at += got.get(i).w() + (i < gaps ? left / gaps + (i < left % gaps ? 1 : 0) : 0); }
        return out;
    }
    static Entry find(String nation, String use, String name) { for (Entry e : index(nation)) if (e.use().equals(use) && e.name().equals(name)) return e; return null; }

    // ------------------------------------------------------------------ placing
    /** Place one entry on the lot lw x ld (x,z = lowest world corner of the lot box, y = ground block). */
    static Arch.Placed place(Arch.Put put, String nation, Entry e, int x, int y, int z, int lw, int ld, Direction front, long seed, boolean foundation, boolean allowMirror, String shopName) {
        boolean mirror = allowMirror && !e.corner() && new Random(seed * 31 + e.name().hashCode()).nextBoolean();
        return placed(put, e, x, y, z, lw, ld, front, seed, foundation, mirror, shopName);
    }
    private static Arch.Placed placed(Arch.Put put, Entry e, int x, int y, int z, int lw, int ld, Direction front, long seed, boolean foundation, boolean mirror, String shopName) {
        Data t = load(e.file()); if (t == null) return null;
        Xf xf = new Xf(front, x, z, lw, ld);
        int offX = Math.max(0, (lw - e.w()) / 2);
        // palette -> world states for this orientation (once per palette entry)
        Object[] wp = new Object[t.pal.length];
        for (int i = 0; i < wp.length; i++) {
            Object o = t.pal[i];
            if (o instanceof BlockState s) { if (mirror) s = s.mirror(Mirror.FRONT_BACK); wp[i] = xf.n == 0 ? s : s.rotate(xf.rot); }
            else { Lamp l = (Lamp) o; wp[i] = new Lamp(l.kind(), xf.dirOf(l.facing(), mirror), xf.n % 2 == 0 ? l.alongX() : !l.alongX()); }
        }
        Map<Long, Boolean> firstSolid = foundation ? new HashMap<>() : null;
        int doorV = Integer.MAX_VALUE, doorY = Integer.MAX_VALUE; BlockPos door = null;
        for (int i = 0; i < t.px.length; i++) {
            int lx = e.ox() + t.px[i], lz = e.oz() + t.pz[i], ly = e.oy() + t.py[i];
            int u = offX + (mirror ? e.w() - 1 - lx : lx), v = e.d() - 1 - lz;
            int wx = xf.wx(u, v), wz = xf.wz(u, v), wy = y + ly; Object o = wp[t.ps[i]];
            if (o instanceof BlockState s) {
                put.set(wx, wy, wz, s);
                if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && (ly < doorY || ly == doorY && v < doorV)) { doorY = ly; doorV = v; door = new BlockPos(wx, wy, wz); }
                if (foundation && ly == e.oy() && !s.isAir() && s.canOcclude()) for (int dy = 1; dy <= 3; dy++) put.set(wx, wy - dy, wz, Blocks.STONE_BRICKS.defaultBlockState());
            } else {
                Lamp l = (Lamp) o;
                switch (l.kind()) {
                    case "ceiling" -> put.set(wx, wy, wz, Lamps.ceiling()); case "tube" -> put.set(wx, wy, wz, Lamps.tube(l.alongX())); case "highbay" -> put.set(wx, wy, wz, Lamps.highbay());
                    case "wall" -> put.set(wx, wy, wz, Lamps.wall(l.facing())); case "flood" -> put.set(wx, wy, wz, Lamps.flood(l.facing())); case "neon" -> put.set(wx, wy, wz, Lamps.neon(l.facing(), false));
                    case "street" -> Lamps.street((p, s) -> put.set(p.getX(), p.getY(), p.getZ(), s), new BlockPos(wx, wy, wz), l.facing());
                    default -> warn("unknown lamp " + l.kind());
                }
            }
        }
        // labels and marks
        String nm = shopName == null || shopName.isEmpty() ? e.sample() : shopName;
        List<Canvas.Label> labels = new ArrayList<>(); List<Mark> marks = new ArrayList<>();
        for (Lbl l : e.labels()) {
            String text = l.text().replace("$NAME", nm);
            Lbl g = grown(e, t, l, text);
            double uc = offX + (mirror ? e.w() - g.x() : g.x()), vc = e.d() - g.z();
            labels.add(new Canvas.Label(xf.wxc(uc, vc), y + g.y(), xf.wzc(uc, vc), xf.dirOf(g.facing(), mirror), g.scale(), text, g.color()));
        }
        for (MarkT m : e.marks()) { int u = offX + (mirror ? e.w() - 1 - m.x() : m.x()), v = e.d() - 1 - m.z();
            marks.add(new Mark(m.kind(), new BlockPos(xf.wx(u, v), y + m.y(), xf.wz(u, v)), xf.dirOf(m.facing(), mirror), m.radius())); }
        if (door == null) door = new BlockPos(xf.wx(offX + e.w() / 2, 0), y + 1, xf.wz(offX + e.w() / 2, 0));
        return new Arch.Placed(e.h(), door, marks, labels, true);
    }

    // ------------------------------------------------------------------ front names big enough to read from the street
    /** Width of bold default-font text in font pixels (the server has no font, so by letter class). */
    public static int px(String text) {
        int n = 0;
        for (char ch : text.toCharArray()) n += "i.,:;!|'".indexOf(ch) >= 0 ? 3 : ch == 'l' ? 4 : "It []".indexOf(ch) >= 0 ? 5 : "fk<>\"()*".indexOf(ch) >= 0 ? 6 : 7;
        return Math.max(n, 1);
    }
    /**
     * A small front name (scale 0.4 to 1.5) grown on the free wall round it: full blocks behind the letters, two empty cells in front, one block row
     * high (capitals at most 0.9), at most the building less 2 wide, centred on the front when that fits. Anything else comes back unchanged.
     */
    private static Lbl grown(Entry e, Data t, Lbl l, String text) {
        if (e.file().startsWith("factories/") || e.file().startsWith("warehouses/"))   // designed lettering: the main name only, and only on its own board
            return smallNames || l != e.labels().get(0) || l.facing() != Direction.SOUTH ? l : onBoard(e, t, l, text);
        if (smallNames || l.facing() != Direction.SOUTH || l.scale() < 0.39f || l.scale() > 1.51f || e.name().startsWith("dealer") || e.name().startsWith("market_hall") || text.contains("$")) return l;
        int z0 = (int) Math.floor(l.z() - 0.03);
        Map<Long, BlockState> solid = new HashMap<>(); Set<Long> filled = new HashSet<>(), glass = new HashSet<>();
        for (int i = 0; i < t.px.length; i++) {
            int x = e.ox() + t.px[i], y = e.oy() + t.py[i], z = e.oz() + t.pz[i];
            Object o = t.pal[t.ps[i]];
            if (z < z0 - 2 || z > z0 + 3 || o instanceof BlockState s && s.isAir()) continue;
            filled.add(BlockPos.asLong(x, y, z));
            if (o instanceof BlockState s && BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains("glass")) glass.add(BlockPos.asLong(x, y, z));
            if (o instanceof BlockState s && s.canOcclude() && !(s.getBlock() instanceof StairBlock) && !(s.getBlock() instanceof SlabBlock)) solid.put(BlockPos.asLong(x, y, z), s);
        }
        int row0 = (int) Math.floor(l.y() + 0.14 * l.scale()), col = (int) Math.floor(l.x()), px = px(text);
        double best = 0, bestX = 0, mid = e.w() / 2.0; int bestRow = 0, bestZ = z0;
        // the wall the name is on first, then the one behind a porch, then a band that sticks out
        // second try for buyable fronts that stay small: lettering on the windows (glass behind the letters counts as wall)
        boolean buyable = e.use().equals("house") || e.use().equals("shop") || e.use().equals("office"), onGlass = false;
        for (int pass = 0; pass < 2; pass++) {
        if (pass == 1 && (!buyable || best >= 2.86)) break;   // 2.86 = capitals half a block
        boolean windows = pass == 1;
        double found = 0, foundX = 0; int foundRow = 0, foundZ = z0;
        for (int dz : new int[]{0, -1, 1, -2}) for (int dr : new int[]{0, 1, -1, 2}) {
            int wz = z0 + dz, row = row0 + dr;
            if (row < 2) continue;
            java.util.function.IntPredicate free = x -> (solid.containsKey(BlockPos.asLong(x, row, wz)) || windows && glass.contains(BlockPos.asLong(x, row, wz))) && !filled.contains(BlockPos.asLong(x, row, wz + 1)) && !filled.contains(BlockPos.asLong(x, row, wz + 2));
            for (int a = col - 24; a <= col + 3; a++) {
                if (!free.test(a) || free.test(a - 1)) continue;
                int b = a + 1;
                while (b < a + 48 && free.test(b)) b++;
                if (b < col - 2) continue;   // a piece of wall somewhere else
                double lo = a, hi = b;
                for (Lbl o : e.labels()) if (o != l && o.facing() == l.facing() && Math.abs(o.z() - l.z()) < 0.6 && Math.abs(o.y() - l.y()) < 0.9 && o.x() != l.x()) {
                    if (o.x() < l.x()) lo = Math.max(lo, (o.x() + l.x()) / 2); else hi = Math.min(hi, (o.x() + l.x()) / 2);
                }
                double max = Math.max(1, e.w() - 2), run = Math.min(hi - lo, max), centred = Math.min(2 * Math.min(mid - lo, hi - mid), max);
                double want = Math.min(px * 0.025 * 5.1 + 0.25, run);
                boolean middle = centred >= want - 0.01;
                double width = middle ? centred : run, x = middle ? mid : hi - lo > max ? Math.max(lo + max / 2, Math.min(hi - max / 2, l.x())) : (lo + hi) / 2;
                double s = Math.min(5.1, (width - 0.25) / (px * 0.025));
                if (s > found + (found >= 3.4 ? 99 : 0.01)) { found = s; foundX = x; foundRow = row; foundZ = wz; }
            }
        }
        if (!windows || found >= 2.86) { best = found; bestX = foundX; bestRow = foundRow; bestZ = foundZ; onGlass = windows; }
        }
        if (best <= l.scale() * 1.15) return l;
        BlockState behind = solid.get(BlockPos.asLong((int) Math.floor(bestX), bestRow, bestZ));
        int color = l.color();
        if (onGlass) color = 0xF4F1E4;
        else if (behind != null) {
            double bg = wallLum(behind.getBlock());
            if (Math.abs(bg - lum(color)) < 90) color = bg > 128 ? 0x2B2118 : 0xF4F1E4;
        }
        // letters across a striped awning cannot be read in any one colour: such a name gets its own dark board
        Set<Block> wool = new HashSet<>();
        double half = px * 0.025 * best / 2;
        for (int x = (int) Math.floor(bestX - half); x <= (int) Math.floor(bestX + half); x++) {
            BlockState s = solid.get(BlockPos.asLong(x, bestRow, bestZ));
            if (s != null && s.is(net.minecraft.tags.BlockTags.WOOL)) wool.add(s.getBlock());
        }
        int flags = GROWN;
        if (wool.size() > 1) { color = 0xF4F1E4; flags |= BOARD; }
        return new Lbl(bestX, bestRow + 0.5 - 0.14 * best, bestZ == z0 ? l.z() : bestZ + 1.02, l.facing(), (float) best, l.text(), color & 0xFFFFFF | flags);
    }
    /**
     * A factory's or warehouse's main name as large as its board takes it, capitals at most 0.9. The board is the unbroken run of the block behind the
     * letters in the name's own row, with two empty cells in front; the name keeps its centre and never leaves that run. A wall too striped for that
     * (posts through the row) gets the name on a dark board of its own. The designer's colour stays: designed boards are dark, and a block's map
     * colour says nothing about that (dark prismarine is bright cyan on a map).
     */
    private static Lbl onBoard(Entry e, Data t, Lbl l, String text) {
        int z = (int) Math.floor(l.z() - 0.03), row = (int) Math.floor(l.y() + 0.14 * l.scale()), col = (int) Math.floor(l.x());
        Map<Long, BlockState> wall = new HashMap<>(); Set<Long> front = new HashSet<>();
        for (int i = 0; i < t.px.length; i++) {
            int x = e.ox() + t.px[i], y = e.oy() + t.py[i], at = e.oz() + t.pz[i];
            Object o = t.pal[t.ps[i]];
            if (y != row || at < z || at > z + 2 || o instanceof BlockState s && s.isAir()) continue;
            if (at > z) front.add(BlockPos.asLong(x, y, z));
            else if (o instanceof BlockState s) wall.put(BlockPos.asLong(x, y, z), s);
        }
        BlockState board = wall.get(BlockPos.asLong(col, row, z));
        if (board == null) return l;
        double s = boardScale(e, l, text, col, x -> {
            long at = BlockPos.asLong(x, row, z); BlockState b = wall.get(at);
            return b != null && b.getBlock() == board.getBlock() && !front.contains(at);
        });
        int flags = GROWN;
        if (s < 3.4) {   // capitals under 0.6 on the one material
            s = boardScale(e, l, text, col, x -> wall.containsKey(BlockPos.asLong(x, row, z)) && !front.contains(BlockPos.asLong(x, row, z)));
            flags |= BOARD;
        }
        if (s <= l.scale() * 1.15) return l;
        return new Lbl(l.x(), row + 0.5 - 0.14 * s, l.z(), l.facing(), (float) s, l.text(), l.color() & 0xFFFFFF | flags);
    }
    /** The scale the run of free cells round the name's own column takes, the name staying centred where it was drawn; 0 = its column is not free. */
    private static double boardScale(Entry e, Lbl l, String text, int col, java.util.function.IntPredicate free) {
        if (!free.test(col)) return 0;
        int a = col, b = col + 1;
        while (free.test(a - 1)) a--;
        while (free.test(b)) b++;
        double lo = a, hi = b;
        for (Lbl o : e.labels()) if (o != l && o.facing() == l.facing() && Math.abs(o.z() - l.z()) < 0.6 && Math.abs(o.y() - l.y()) < 0.9 && o.x() != l.x()) {
            if (o.x() < l.x()) lo = Math.max(lo, (o.x() + l.x()) / 2); else hi = Math.min(hi, (o.x() + l.x()) / 2);
        }
        double width = Math.min(2 * Math.min(l.x() - lo, hi - l.x()), e.w() - 2);
        return Math.min(5.1, (width - 0.25) / (px(text) * 0.025));
    }
    /** Marks a grown name in the unused top byte of its colour: its cells are already free, nothing may be cleared for it. */
    public static final int GROWN = 0x01000000;
    /** Same byte: the sign is drawn with a dark board behind the letters. */
    public static final int BOARD = 0x02000000;
    public static boolean smallNames;
    private static Map<String, Integer> wallLums;
    /**
     * How bright a wall block looks, 0 to 255: the average of its texture (arch/wall_lum.txt, made from the game's textures). The map colour
     * says nothing about that (dark prismarine is bright cyan on a map) and is only the fallback for a block not in the list.
     */
    public static double wallLum(Block b) {
        if (wallLums == null) {
            Map<String, Integer> m = new HashMap<>();
            try (InputStream in = open("data/indcomplex/arch/wall_lum.txt")) {
                for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII).split("\n")) {
                    String[] a = line.trim().split(" ");
                    if (a.length == 2) m.put(a[0], Integer.parseInt(a[1]));
                }
            } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("wall_lum.txt not read", e); }
            wallLums = m;
        }
        Integer v = wallLums.get(BuiltInRegistries.BLOCK.getKey(b).toString());
        return v != null ? v : lum(b.defaultMapColor().col);
    }
    private static double lum(int c) { return 0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255); }

    /** House from a template, or null so the fallback generator runs. */
    public static Arch.Placed house(Arch.Put put, String nation, String useIn, int x, int y, int z, int width, int depth, int floors, Direction front, long seed, String shopName) {
        if (index(nation).isEmpty()) return null;
        boolean corner = useIn.endsWith("_corner"); String use = corner ? useIn.substring(0, useIn.length() - 7) : useIn;
        Entry e = pick(nation, use, corner, width, depth, floors, seed);
        if (e == null) { MISSES.merge(nation + "/" + useIn + " " + width + "x" + depth, 1, Integer::sum); return null; }
        return place(put, nation, e, x, y, z, width, depth, front, seed, true, true, shopName);
    }

    public static Arch.Placed landmark(Arch.Put put, String nation, String name, int x, int y, int z, Direction front) {
        Entry e = find(nation, "landmark", name); if (e == null) return null;
        return place(put, nation, e, x, y, z, e.w(), e.d(), front, 1, true, false, null);
    }
    /** A landmark as drawn or mirrored; sign (may be null) is its name instead of the template's: "$NAME", else the first front lettering. */
    public static Arch.Placed landmark(Arch.Put put, String nation, String name, int x, int y, int z, Direction front, boolean mirror, String sign) {
        Entry e = find(nation, "landmark", name); if (e == null) return null;
        if (sign != null && !e.labels().isEmpty() && e.labels().stream().noneMatch(l -> l.text().contains("$NAME"))) {
            List<Lbl> ls = new ArrayList<>(e.labels()); Lbl a = ls.get(0);
            ls.set(0, new Lbl(a.x(), a.y(), a.z(), a.facing(), a.scale(), "$NAME", a.color()));
            e = new Entry(e.name(), e.use(), e.file(), e.w(), e.d(), e.floors(), e.h(), e.ox(), e.oy(), e.oz(), e.corner(), e.weight(), e.sample(), ls, e.marks(), e.swaps());
        }
        return placed(put, e, x, y, z, e.w(), e.d(), front, 1, true, mirror, sign);
    }
    /** For the build's lot check (no game, no registries): {x, y, z} of every block other than air, in template box cells, and its id. */
    public record Cells(List<int[]> at, List<String> id) {}
    public static Cells cells(String nation, String name) {
        Entry e = find(nation, "landmark", name); if (e == null) return null;
        try (InputStream in = open("data/indcomplex/structure/arch/" + e.file())) {
            if (in == null) return null;
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag pal = root.getList("palette", Tag.TAG_COMPOUND), bl = root.getList("blocks", Tag.TAG_COMPOUND);
            Cells out = new Cells(new ArrayList<>(), new ArrayList<>());
            for (int i = 0; i < bl.size(); i++) {
                CompoundTag b = bl.getCompound(i); String id = pal.getCompound(b.getInt("state")).getString("Name");
                if (id.equals("minecraft:air") || id.equals("minecraft:structure_void")) continue;
                ListTag p = b.getList("pos", Tag.TAG_INT);
                out.at().add(new int[]{e.ox() + p.getInt(0), e.oy() + p.getInt(1), e.oz() + p.getInt(2)});
                out.id().add(id);
            }
            return out;
        } catch (Exception ex) { warn("cannot read " + e.file() + ": " + ex); return null; }
    }
    /** {x, y, z} of a landmark's first lettering in template box cells, or null. */
    public static double[] label(String nation, String name) {
        Entry e = find(nation, "landmark", name);
        return e == null || e.labels().isEmpty() ? null : new double[]{e.labels().get(0).x(), e.labels().get(0).y(), e.labels().get(0).z()};
    }
    public static int[] landmarkSize(String nation, String name) { Entry e = find(nation, "landmark", name); return e == null ? null : new int[]{e.w(), e.d()}; }

    public static boolean prop(Arch.Put put, String nation, String kind, int x, int y, int z, Direction front, long seed) {
        List<Entry> l = new ArrayList<>(); for (Entry e : index(nation)) if (e.use().equals("props") && e.name().startsWith(kind) && (e.name().equals(kind) || e.name().startsWith(kind + "_"))) l.add(e); if (l.isEmpty()) return false;
        Entry e = l.get((int) Math.floorMod(seed, (long) l.size())); int[] s = Props.size(kind);
        return place(put, nation, e, x, y, z, Math.max(s[0], e.w()), Math.max(s[1], e.d()), front, seed, false, false, null) != null;
    }

    public static String[] names(String nation, String use) { List<String> o = new ArrayList<>(); for (Entry e : index(nation)) if (e.use().equals(use)) o.add(e.name()); return o.toArray(new String[0]); }
    public static Arch.Placed placeNamed(Arch.Put put, String nation, String use, String name, int x, int y, int z, Direction front, boolean mirror) {
        Entry e = find(nation, use, name); if (e == null) return null;
        long seed = 0; for (; seed < 200; seed++) { Random r = new Random(seed * 31 + e.name().hashCode()); if (r.nextBoolean() == mirror) break; }
        return place(put, nation, e, x, y, z, e.w(), e.d(), front, seed, false, true, null);
    }
}
