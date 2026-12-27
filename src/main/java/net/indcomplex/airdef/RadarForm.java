/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public enum RadarForm implements StringRepresentable {
    PYRAMID("pyramid", "Radar Station: Two Faces"), ONEFACE("oneface", "Radar Station: One Face");

    public final String id, label;
    RadarForm(String id, String label) { this.id = id; this.label = label; }
    @Override public String getSerializedName() { return id; }
    /** what the Builders app calls it; its plan is hall_radar_NAME.json */
    public String piece() { return "radar_" + id; }
    public static RadarForm ofPiece(String what) { for (RadarForm f : values()) if (f.piece().equals(what)) return f; return null; }
    public static RadarForm ofHalf(int half) { for (RadarForm f : values()) if (f.data().half == half) return f; return PYRAMID; }

    /** One piece of the operations room: lowest corner and size in cells. */
    public record Furniture(String block, int x, int y, int z, Direction facing, int w, int h, int d) {}
    public static final class Data {
        /** core cell and eye in the mesh's own blocks; its zero is the middle of the building on the floor */
        public int coreX, coreY, coreZ, sizeX, sizeZ, half;
        public Vec3 eye;
        /** the outside is drawn in courses while the crew builds: tops in blocks above the floor */
        public int[] bands;
        public final Map<String, Vec3> rooms = new HashMap<>();
        public final Long2LongOpenHashMap cells = new Long2LongOpenHashMap();
        public final List<List<BlockPos>> tops = new ArrayList<>();
        public final List<Furniture> furniture = new ArrayList<>();
    }
    private volatile Data data;
    public Data data() {
        Data d = data;
        if (d != null) return d;
        synchronized (this) { return data != null ? data : (data = load()); }
    }
    private static Vec3 vec(JsonArray a) { return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()); }
    private Data load() {
        Data d = new Data();
        d.bands = new int[0]; d.eye = new Vec3(0, 30, 0); d.half = this == PYRAMID ? 120 : 60;
        try (var r = new InputStreamReader(RadarForm.class.getClassLoader().getResourceAsStream("data/indcomplex/radar/" + id + ".json"), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
            JsonArray c = o.getAsJsonArray("core"), s = o.getAsJsonArray("size"), b = o.getAsJsonArray("bands"), m = o.getAsJsonArray("masks"), l = o.getAsJsonArray("cells");
            d.coreX = c.get(0).getAsInt(); d.coreY = c.get(1).getAsInt(); d.coreZ = c.get(2).getAsInt();
            d.sizeX = s.get(0).getAsInt(); d.sizeZ = s.get(1).getAsInt(); d.half = o.get("sector").getAsInt(); d.eye = vec(o.getAsJsonArray("eye"));
            d.bands = new int[b.size()];
            for (int i = 0; i < d.bands.length; i++) d.bands[i] = b.get(i).getAsInt();
            for (var e : o.getAsJsonObject("rooms").entrySet()) d.rooms.put(e.getKey(), vec(e.getValue().getAsJsonArray()));
            long[] masks = new long[m.size()];
            for (int i = 0; i < masks.length; i++) masks[i] = Long.parseUnsignedLong(m.get(i).getAsString(), 16);
            for (int i = 0; i + 3 < l.size(); i += 4) d.cells.put(BlockPos.asLong(l.get(i).getAsInt(), l.get(i + 1).getAsInt(), l.get(i + 2).getAsInt()), masks[l.get(i + 3).getAsInt()]);
            for (int i = 0, low = 0; i < d.bands.length; low = d.bands[i++]) {   // the highest cells of each course: when they stand, the course is done
                int best = Integer.MIN_VALUE;
                List<BlockPos> top = new ArrayList<>();
                for (long k : d.cells.keySet()) {
                    int y = BlockPos.getY(k);
                    if (y < low || y >= d.bands[i] || y < best) continue;
                    if (y > best) { best = y; top.clear(); }
                    top.add(BlockPos.of(k));
                }
                d.tops.add(top);
            }
            for (var e : o.getAsJsonArray("furniture")) {
                JsonArray f = e.getAsJsonArray();
                d.furniture.add(new Furniture(f.get(0).getAsString(), f.get(1).getAsInt(), f.get(2).getAsInt(), f.get(3).getAsInt(), Direction.byName(f.get(4).getAsString()), f.get(5).getAsInt(), f.get(6).getAsInt(), f.get(7).getAsInt()));
            }
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.error("airdef: the radar station {} failed to load", id, e); }
        return d;
    }

    // ------------------------------------------------------------------ turning
    /** From the plan (front = south) to a station that looks to f. */
    public static Rotation turn(Direction f) {
        return switch (f) { case WEST -> Rotation.CLOCKWISE_90; case NORTH -> Rotation.CLOCKWISE_180; case EAST -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
    }
    private static Rotation back(Direction f) {
        return switch (f) { case WEST -> Rotation.COUNTERCLOCKWISE_90; case NORTH -> Rotation.CLOCKWISE_180; case EAST -> Rotation.CLOCKWISE_90; default -> Rotation.NONE; };
    }
    /** A place in the mesh's blocks as a place in the world. */
    public Vec3 world(BlockPos core, Direction f, double x, double y, double z) {
        Data d = data();
        double dx = x - d.coreX, dz = z - d.coreZ;
        double wx = switch (f) { case WEST -> -dz; case NORTH -> -dx; case EAST -> dz; default -> dx; }, wz = switch (f) { case WEST -> dx; case NORTH -> -dz; case EAST -> -dx; default -> dz; };
        return new Vec3(core.getX() + 0.5 + wx, core.getY() - (d.coreY - 1) + y, core.getZ() + 0.5 + wz);
    }
    /** x0, z0, x1, z1 of the whole plot with its fence. */
    public int[] plot(BlockPos core, Direction f) {
        Data d = data();
        Vec3 a = world(core, f, -(d.sizeX / 2), 0, this == PYRAMID ? -20 : -28), b = world(core, f, d.sizeX / 2, 0, this == PYRAMID ? 22 : 30);
        return new int[]{(int) Math.floor(Math.min(a.x, b.x)), (int) Math.floor(Math.min(a.z, b.z)), (int) Math.floor(Math.max(a.x, b.x)), (int) Math.floor(Math.max(a.z, b.z))};
    }

    // ------------------------------------------------------------------ which shell cell belongs to whom
    /** One standing core. */
    public record Stand(BlockPos core, RadarForm form, Direction facing) {
        /** the bits of this cell, or 0 when it is not part of this station */
        long mask(BlockPos p) {
            int x = p.getX() - core.getX(), z = p.getZ() - core.getZ();
            if (Math.abs(x) > 40 || Math.abs(z) > 40) return 0;
            return form.data().cells.get(new BlockPos(x, p.getY() - core.getY(), z).rotate(back(facing)).asLong());
        }
        public BlockPos cell(BlockPos off) { return core.offset(off.rotate(turn(facing))); }
    }
    private static final Map<Level, List<Stand>> STANDS = new ConcurrentHashMap<>();
    static void stands(Level l, Stand s) {
        List<Stand> all = STANDS.computeIfAbsent(l, k -> new CopyOnWriteArrayList<>());
        all.removeIf(o -> o.core.equals(s.core));
        all.add(s);
    }
    static void gone(Level l, BlockPos core) { List<Stand> all = STANDS.get(l); if (all != null) all.removeIf(o -> o.core.equals(core)); }
    static void forget(Level l) { STANDS.remove(l); }
    /** The station this cell belongs to, null = none that is loaded. */
    static Stand at(Level l, BlockPos p) {
        List<Stand> all = STANDS.get(l);
        if (all != null) for (Stand s : all) if (s.mask(p) != 0) return s;
        return null;
    }

    private record Key(long mask, Rotation r) {}
    private static final Map<Key, VoxelShape> SHAPES = new ConcurrentHashMap<>();
    static VoxelShape shape(BlockGetter g, BlockPos p) {
        Level l = g instanceof Level x ? x : g instanceof LevelChunk c ? c.getLevel() : null;
        Stand s = l == null ? null : at(l, p);
        return s == null ? Shapes.block() : SHAPES.computeIfAbsent(new Key(s.mask(p), turn(s.facing)), k -> build(k.mask, k.r));
    }
    private static VoxelShape build(long mask, Rotation r) {
        if (mask == -1L) return Shapes.block();
        boolean[][][] on = new boolean[4][4][4];
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) if ((mask >>> (y * 16 + z * 4 + x) & 1) != 0) {
            int i = x, k = z;
            switch (r) { case CLOCKWISE_90 -> { i = 3 - z; k = x; } case CLOCKWISE_180 -> { i = 3 - x; k = 3 - z; } case COUNTERCLOCKWISE_90 -> { i = z; k = 3 - x; } default -> {} }
            on[y][k][i] = true;
        }
        VoxelShape out = Shapes.empty();
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) if (on[y][z][x]) {   // the biggest box from here, then the next one
            int x1 = x, z1 = z, y1 = y;
            while (x1 < 3 && full(on, x1 + 1, x1 + 1, y, y, z, z)) x1++;
            while (z1 < 3 && full(on, x, x1, y, y, z1 + 1, z1 + 1)) z1++;
            while (y1 < 3 && full(on, x, x1, y1 + 1, y1 + 1, z, z1)) y1++;
            for (int b = y; b <= y1; b++) for (int c = z; c <= z1; c++) for (int a = x; a <= x1; a++) on[b][c][a] = false;
            out = Shapes.joinUnoptimized(out, Shapes.box(x / 4.0, y / 4.0, z / 4.0, (x1 + 1) / 4.0, (y1 + 1) / 4.0, (z1 + 1) / 4.0), BooleanOp.OR);
        }
        return out.optimize();
    }
    private static boolean full(boolean[][][] on, int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) if (!on[y][z][x]) return false;
        return true;
    }
}
