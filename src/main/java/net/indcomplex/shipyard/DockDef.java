/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One drydock site (data/indcomplex/drydocks.json): the gate of the graving dock sits at (x, z) on the quay line, "dir" points out to sea,
 * the assembly hall stands on the +v side (v = clockwise of dir; mirrored when "mirror" is set). Local coordinates: u = along dir (sea is +u),
 * v = sideways, y = 0 is the dock deck (walking surface), the basin floor is DEPTH blocks lower.
 */
public final class DockDef {
    public static final int DEPTH = 10;
    /** size -> {basin length L, basin half width hw, hall length, hall width, max welders} */
    public static final Map<String, int[]> SIZES = Map.of("small", new int[]{100, 11, 60, 34, 6}, "medium", new int[]{124, 14, 80, 40, 10}, "large", new int[]{156, 17, 100, 46, 16});

    public final String id, site, nation, name, size;
    public final Direction dir; public Direction vdir; public boolean mirror; public final long price;
    /** true for player-built coastal shipyards (not prebuilt from drydocks.json). */
    public boolean dynamic;
    /** Optional explicit deck Y for player-built coastal shipyards (Integer.MIN_VALUE = use ChunkGate.sea(lv) + 2). */
    public int deckYOverride = Integer.MIN_VALUE;
    /** drydocks.json: mirror, and new_mirror for the moved spot (same = not turned over). */
    private boolean oldMirror, newMirror;
    /** drydocks.json "clear": {x0, y0, z0, x1, y1, z1} natural forest rocks on the land, taken away before the land check. Only rock goes. */
    List<int[]> clear = new ArrayList<>();
    public final int L, hw, HL, HW, maxWelders;
    /** Where the dock stands in this world: {@link #settle} picks it once per world. Everything about the dock is measured from here. */
    public int x, z;
    /** drydocks.json: x/z, and new_x/new_z for worlds that had not built the dock when it moved (same as x/z = never moved). */
    private int oldX, oldZ, newX, newZ;

    public DockDef(String id, String site, String nation, String name, String size, int x, int z, Direction dir, boolean mirror, long price) {
        this.id = id; this.site = site; this.nation = nation; this.name = name; this.size = size; this.x = x; this.z = z; this.dir = dir; this.mirror = mirror; this.price = price;
        this.oldX = x; this.oldZ = z; this.newX = x; this.newZ = z; this.oldMirror = mirror; this.newMirror = mirror;
        Direction c = dir.getClockWise();
        this.vdir = mirror ? c.getOpposite() : c;
        int[] s = SIZES.get(size);
        L = s[0]; hw = s[1]; HL = s[2]; HW = s[3]; maxWelders = s[4];
    }

    /** Effective deck Y for this dock (prebuilt docks use world sea level + 2; player coastal yards keep their surveyed shoreline deck Y). */
    public int deckY(ServerLevel lv) { return deckYOverride != Integer.MIN_VALUE ? deckYOverride : net.indcomplex.core.ChunkGate.sea(lv) + 2; }
    /** Effective water surface Y for this dock (always deckY - 2). */
    public int seaY(ServerLevel lv) { return deckY(lv) - 2; }

    private void mirror(boolean m) { mirror = m; vdir = m ? dir.getClockWise().getOpposite() : dir.getClockWise(); }

    /** footprint on the quay: back end of the pump house, sides of the hall. */
    public int u0() { return -(L + 22); }
    public int v0() { return -(hw + 14); }
    public int v1() { return hw + HW + 14; }
    public int floorOff() { return -DEPTH; }
    public int hallU1() { return -8; }
    public int hallU0() { return hallU1() - HL + 1; }
    public int hallV0() { return hw + 10; }
    public int hallV1() { return hallV0() + HW - 1; }

    public BlockPos at(int u, int v, int y) {
        return new BlockPos(x + dir.getStepX() * u + vdir.getStepX() * v, y, z + dir.getStepZ() * u + vdir.getStepZ() * v);
    }
    /** World direction of a local step (du, dv). */
    public Direction w(int du, int dv) {
        if (du > 0) return dir; if (du < 0) return dir.getOpposite(); if (dv > 0) return vdir; return vdir.getOpposite();
    }
    /** Local u of a world position. */
    public int uOf(BlockPos p) { return (p.getX() - x) * dir.getStepX() + (p.getZ() - z) * dir.getStepZ(); }
    public int vOf(BlockPos p) { return (p.getX() - x) * vdir.getStepX() + (p.getZ() - z) * vdir.getStepZ(); }

    /** Horizontal bounds of everything built (land part + the dredged channel). */
    public int[] bounds() {
        int[][] c = {{u0(), v0()}, {u0(), v1()}, {46, v0()}, {46, v1()}};
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] q : c) { BlockPos p = at(q[0], q[1], 0); x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX()); z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ()); }
        return new int[]{x0, z0, x1, z1};
    }
    /** bounds() at the spot a new world uses (for the structure reserve, which is listed before {@link #settle}). */
    public int[] newWorldBounds() {
        boolean was = mirror;
        mirror(newMirror);
        int[] b = bounds();
        mirror(was);
        return new int[]{b[0] + newX - x, b[1] + newZ - z, b[2] + newX - x, b[3] + newZ - z};
    }
    public BlockPos center(int y) { return at(-(L / 2), (hw + HW / 2 + 10) / 2, y); }
    public BlockPos basinCentre(int y) { return at(-(L / 2) - 2, 0, y); }
    public BoundingBox box(int y0, int y1) { int[] b = bounds(); return new BoundingBox(b[0], y0, b[1], b[2], y1, b[3]); }
    public String sizeLabel() { return size.substring(0, 1).toUpperCase() + size.substring(1); }

    // ------------------------------------------------------------------ registry
    static Map<String, DockDef> ALL;
    public static synchronized Map<String, DockDef> all() {
        if (ALL != null) return ALL;
        Map<String, DockDef> m = new LinkedHashMap<>();
        try (var in = DockDef.class.getResourceAsStream("/data/indcomplex/drydocks.json")) {
            JsonObject o = new Gson().fromJson(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
            JsonArray a = o.getAsJsonArray("docks");
            for (var e : a) {
                JsonObject d = e.getAsJsonObject();
                Direction dir = switch (d.get("dir").getAsString()) { case "N" -> Direction.NORTH; case "E" -> Direction.EAST; case "S" -> Direction.SOUTH; default -> Direction.WEST; };
                DockDef k = new DockDef(d.get("id").getAsString(), d.get("site").getAsString(), d.get("nation").getAsString(), d.get("name").getAsString(), d.get("size").getAsString(),
                        d.get("x").getAsInt(), d.get("z").getAsInt(), dir, d.get("mirror").getAsBoolean(), d.get("price").getAsLong());
                k.oldX = k.x; k.oldZ = k.z;
                k.newX = d.has("new_x") ? d.get("new_x").getAsInt() : k.x;
                k.newZ = d.has("new_z") ? d.get("new_z").getAsInt() : k.z;
                k.oldMirror = k.mirror;
                k.newMirror = d.has("new_mirror") ? d.get("new_mirror").getAsBoolean() : k.mirror;
                if (d.has("clear")) for (var c : d.getAsJsonArray("clear")) {
                    int[] q = new int[6];
                    for (int i = 0; i < 6; i++) q[i] = c.getAsJsonArray().get(i).getAsInt();
                    k.clear.add(q);
                }
                m.put(k.id, k);
            }
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("drydocks.json failed", ex); }
        return ALL = m;
    }
    /** At server start, before anything reads a position: a dock that moved keeps the spot saved for this world. No saved spot yet:
     *  the old one where the dock is built or its lot exists, else the new one. Saved, so it never jumps later. */
    static void settle(ServerLevel ow) {
        all().values().removeIf(d -> d.dynamic);
        DockData data = DockData.get(ow);
        for (DockDef d : all().values()) {
            if (d.dynamic) continue;
            d.x = d.oldX; d.z = d.oldZ; d.mirror(d.oldMirror);
            if (d.newX == d.oldX && d.newZ == d.oldZ) continue;
            int[] at = data.spots.get(d.id);
            DockData.State st = data.docks.get(d.id);
            boolean stands = st != null && (st.built || st.registered || st.checked && !st.skipped) || DockBuilder.claimOf(ow, d) != null;
            // a spot saved by an older build (a town has grown over it) moves on too, while nothing of the yard stands
            if (at == null || !stands && (at[0] != d.newX || at[1] != d.newZ)) {
                at = stands ? new int[]{d.oldX, d.oldZ} : new int[]{d.newX, d.newZ};
                // a yard that was refused at the old spot gets its look again at the new one
                if (!stands && st != null && st.skipped) { st.skipped = false; st.checked = false; }
                data.spots.put(d.id, at); data.setDirty();
                net.indcomplex.IndComplex.LOG.info("drydock {}: this world uses the spot {} {}", d.id, at[0], at[1]);
            }
            d.x = at[0]; d.z = at[1];
            d.mirror(at[0] == d.newX && at[1] == d.newZ ? d.newMirror : d.oldMirror);
        }
    }
    public static synchronized void registerDynamic(DockDef d) {
        d.dynamic = true;
        all().put(d.id, d);
    }
    public static synchronized void unregisterDynamic(String id) {
        DockDef cur = all().get(id);
        if (cur != null && cur.dynamic) all().remove(id);
    }
    public static DockDef get(String id) { return all().get(id); }
    public static List<DockDef> list() { return new ArrayList<>(all().values()); }
}
