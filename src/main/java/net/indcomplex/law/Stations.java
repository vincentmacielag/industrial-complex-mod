/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.law;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.TownData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

public final class Stations {
    private Stations() {}
    private static final Deque<Runnable> TASKS = new ArrayDeque<>();
    private static long nextTask, nextRestock, spawnTownAt = -1;

    // ------------------------------------------------------------------ lookup
    public static LawData.Station byId(LawData d, int id) { for (var s : d.stations) if (s.id == id) return s; return null; }
    public static LawData.Station nearest(LawData d, BlockPos p) {
        LawData.Station best = null; double bd = Double.MAX_VALUE;
        for (var s : d.stations) { if (s.cells.isEmpty() || s.front == null) continue; double dd = s.front.distSqr(p); if (dd < bd) { bd = dd; best = s; } }
        return best;
    }
    /** Station that takes this arrest: nearest real one; an emergency cell is built on the spot when none exists. */
    public static LawData.Station stationFor(ServerLevel ow, ServerPlayer p) {
        LawData d = LawData.get(ow.getServer());
        LawData.Station s = nearest(d, p.blockPosition());
        return s != null ? s : emergency(ow, d, p.blockPosition());
    }
    static int nextId(LawData d) { int m = 0; for (var s : d.stations) m = Math.max(m, s.id); return m + 1; }

    // ------------------------------------------------------------------ emergency holding cell (no station built yet)
    static LawData.Station emergency(ServerLevel ow, LawData d, BlockPos at) {
        int gy = Law.groundY(ow, at.getX(), at.getZ(), at.getY() + 4);
        if (gy == Integer.MIN_VALUE) gy = at.getY();
        int x0 = at.getX() - 2, z0 = at.getZ() - 2, y0 = gy;   // floor y0, room 5x5, 4 high; door in the south wall
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState();
        for (int x = x0 - 1; x <= x0 + 5; x++) for (int z = z0 - 1; z <= z0 + 6; z++) for (int y = y0; y <= y0 + 5; y++) {
            boolean wall = x == x0 - 1 || x == x0 + 5 || z == z0 - 1 || z == z0 + 6 || y == y0 || y == y0 + 5;
            ow.setBlock(new BlockPos(x, y, z), wall ? brick : Blocks.AIR.defaultBlockState(), 2);
        }
        BlockPos door = new BlockPos(x0 + 2, y0 + 1, z0 + 6);
        placeCellDoor(ow, door, Direction.NORTH);
        for (int x = x0 + 1; x <= x0 + 3; x++) { ow.setBlock(new BlockPos(x, y0 + 1, z0 + 6), Blocks.IRON_BARS.defaultBlockState(), 2); }
        ow.setBlock(door, LawBlocks.CELL_DOOR.get().defaultBlockState().setValue(LawBlocks.CellDoorBlock.FACING, Direction.NORTH), 2);
        ow.setBlock(door.above(), LawBlocks.CELL_DOOR.get().defaultBlockState().setValue(LawBlocks.CellDoorBlock.FACING, Direction.NORTH).setValue(LawBlocks.CellDoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
        ow.setBlock(new BlockPos(x0 + 1, y0 + 1, z0 + 6).above(), Blocks.IRON_BARS.defaultBlockState(), 2);
        ow.setBlock(new BlockPos(x0 + 2, y0 + 3, z0 + 6), Blocks.IRON_BARS.defaultBlockState(), 2);
        ow.setBlock(new BlockPos(x0 + 3, y0 + 2, z0 + 6), Blocks.IRON_BARS.defaultBlockState(), 2);
        ow.setBlock(new BlockPos(x0 + 2, y0 + 3, z0 + 3), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, false), 2);
        ow.setBlock(new BlockPos(x0 + 2, y0 + 4, z0 + 3), Blocks.SEA_LANTERN.defaultBlockState(), 2);
        ow.setBlock(new BlockPos(x0 + 1, y0 + 1, z0 + 4), Blocks.LIGHT_BLUE_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH), 2);
        ow.setBlock(new BlockPos(x0 + 1, y0 + 1, z0 + 5), Blocks.LIGHT_BLUE_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH).setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2);
        ow.setBlock(new BlockPos(x0 + 3, y0 + 2, z0 + 5), LawBlocks.INTERCOM.get().defaultBlockState().setValue(LawBlocks.IntercomBlock.FACING, Direction.NORTH), 2);
        LawData.Station s = new LawData.Station();
        s.id = nextId(d); s.name = "Field Holding Cell"; s.temp = true;
        s.front = new BlockPos(x0 + 2, y0 + 1, z0 + 9);
        s.tempMin = new BlockPos(x0 - 1, y0, z0 - 1); s.tempMax = new BlockPos(x0 + 5, y0 + 5, z0 + 6);
        LawData.Cell c = new LawData.Cell(); c.spawn = new BlockPos(x0 + 2, y0 + 1, z0 + 3); c.doors.add(door); c.intercom = new BlockPos(x0 + 3, y0 + 2, z0 + 5);
        s.cells.add(c);
        d.stations.add(s); d.setDirty();
        return s;
    }
    private static void placeCellDoor(ServerLevel ow, BlockPos low, Direction f) {}
    static void removeTemp(ServerLevel ow, LawData d, LawData.Station s) {
        if (s.tempMin != null) for (BlockPos p : BlockPos.betweenClosed(s.tempMin, s.tempMax)) ow.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        d.stations.remove(s); d.setDirty();
    }

    /** Dev: build a station with its origin at 'at' (front toward local north, rot 0..3). */
    public static void devBuild(ServerLevel lv, BlockPos at, int rot, boolean spawnNow) {
        StationTask t = new StationTask(lv, at, null, 60);
        t.pend = at; t.forcedRot = rot & 3; TASKS.add(t);
    }
    public static int pendingTasks() { return TASKS.size(); }

    // ------------------------------------------------------------------ settlements -> stations + boards
    public static void onSettlement(ServerLevel lv, BlockPos center, String nation, String kind, int radius) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        LawData d = LawData.get(lv.getServer());
        String key = "st" + center.getX() + "_" + center.getZ();
        if (kind.equals("capital") && !d.flag(key)) { d.setFlag(key); TASKS.add(new StationTask(lv, center, nation, Math.max(60, (int) (radius * 0.6)))); }
        String bk = "bd" + center.getX() + "_" + center.getZ();
        if (!d.flag(bk)) { d.setFlag(bk); TASKS.add(new BoardTask(lv, center, 600)); }
    }

    static void reset() { TASKS.clear(); nextTask = 0; nextRestock = 0; spawnTownAt = -1; }

    public static void tick(MinecraftServer srv) {
        ServerLevel ow = srv.overworld(); long gt = ow.getGameTime();
        if (gt >= nextTask && !TASKS.isEmpty()) { nextTask = gt + 4; Runnable r = TASKS.poll(); try { r.run(); } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("law task failed", e); } }
        if (gt % 40 == 11 && spawnTownAt < 0 && !srv.getPlayerList().getPlayers().isEmpty()) spawnTownAt = gt + 900;
        if (spawnTownAt > 0 && gt >= spawnTownAt) {
            spawnTownAt = Long.MAX_VALUE;
            LawData d = LawData.get(srv);
            BlockPos c = Hooks.townCenter.get(ow);
            if (c != null && !d.flag("spawn_station")) {
                d.setFlag("spawn_station");
                TASKS.add(new StationTask(ow, c, null, 70));
                TASKS.add(new BoardTask(ow, c, 0));
            }
        }
        if (gt >= nextRestock) { nextRestock = gt + 600; restock(srv, ow); }
    }

    // ------------------------------------------------------------------ restock parked cars + heli (only near players)
    static void restock(MinecraftServer srv, ServerLevel ow) {
        LawData d = LawData.get(srv);
        if (d.stations.isEmpty() || !LawConfig.police()) return;
        for (LawData.Station s : d.stations) {
            if (s.temp || s.front == null) continue;
            boolean near = false;
            for (ServerPlayer p : ow.players()) if (p.blockPosition().distSqr(s.front) < 110 * 110) { near = true; break; }
            if (!near || !net.indcomplex.core.ChunkGate.has(ow, s.front)) continue;
            int spawned = 0;
            for (int i = 0; i < s.bays.size() && spawned < 2; i++) {
                BlockPos b = s.bays.get(i);
                if (!net.indcomplex.core.ChunkGate.has(ow, b)) continue;
                boolean has = false;
                for (Entity u : Law.UNITS) if (u instanceof PoliceCar c && c.stationId == s.id && c.distanceToSqr(b.getX() + .5, b.getY(), b.getZ() + .5) < 16) { has = true; break; }
                if (has) { net.indcomplex.rules.Rules.noteAlive(ow, b, "police"); continue; }
                if (!net.indcomplex.rules.Rules.respawnReady(ow, b, "police")) continue;
                PoliceCar c = PoliceCar.spawn(ow, b.getX() + 0.5, b.getY(), b.getZ() + 0.5, s.bayYaw.get(i), (i == s.bays.size() - 1) ? 1 : 0, PoliceCar.PARKED);
                if (c != null) { c.stationId = s.id; spawned++; }
            }
            if (s.pad != null && net.indcomplex.core.ChunkGate.has(ow, s.pad)) {
                boolean has = false;
                for (Entity u : Law.UNITS) if (u instanceof PoliceHeli h && h.stationId == s.id && !h.isRemoved()) { has = true; break; }
                if (has) net.indcomplex.rules.Rules.noteAlive(ow, s.pad, "police");
                if (!has && net.indcomplex.rules.Rules.respawnReady(ow, s.pad, "police")) { PoliceHeli h = PoliceHeli.spawn(ow, s.pad.getX() + 0.5, s.pad.getY(), s.pad.getZ() + 0.5, s.padYaw(), false); if (h != null) h.stationId = s.id; }
            }
            // front desk officer
            if (s.desk != null && net.indcomplex.core.ChunkGate.has(ow, s.desk)) {
                boolean has = false;
                for (Entity u : Law.UNITS) if (u instanceof PoliceOfficer o && o.role() == PoliceOfficer.DESK && o.distanceToSqr(s.desk.getX() + .5, s.desk.getY(), s.desk.getZ() + .5) < 36) { has = true; break; }
                if (has) net.indcomplex.rules.Rules.noteAlive(ow, s.desk, "police");
                if (!has && net.indcomplex.rules.Rules.respawnReady(ow, s.desk, "police")) PoliceOfficer.spawn(ow, s.desk.getX() + 0.5, s.desk.getY(), s.desk.getZ() + 0.5, PoliceOfficer.DESK);
            }
        }
    }

    // ------------------------------------------------------------------ site search (same approach as the Ledger fronts: no chunk loading, ChunkGate before the real check)
    static boolean quickSite(ServerLevel lv, int x1, int z1, int x2, int z2, int maxSlope) {
        BoundingBox box = new BoundingBox(x1, -64, z1, x2, 320, z2);
        if (Hooks.reserved(box) || TownData.get(lv).overlaps(box) || net.indcomplex.core.Planned.taken(lv, box)) return false;
        var cs = lv.getChunkSource();
        int sea = ChunkGate.sea(lv), lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
            int x = x1 + (x2 - x1) * a / 2, z = z1 + (z2 - z1) * b / 2, g;
            if (cs.getChunkNow(x >> 4, z >> 4) != null) {
                g = Builder.ground(lv, x, z);
                if (g == Integer.MIN_VALUE) return false;
            } else {
                int h = cs.getGenerator().getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, lv, cs.randomState());
                if (h < sea) return false;
                g = h - 1;
            }
            lo = Math.min(lo, g); hi = Math.max(hi, g);
            if (hi - lo > maxSlope + 2) return false;
        }
        return true;
    }
    static int rotFor(BlockPos at, BlockPos center) {
        int dx = at.getX() - center.getX(), dz = at.getZ() - center.getZ();
        return Math.abs(dz) >= Math.abs(dx) ? (dz > 0 ? 0 : 2) : (dx < 0 ? 1 : 3);
    }
    /** Lot (49 x 26) plus a 7-block skirt and the front yard, as a world box. */
    static BoundingBox lotBox(ServerLevel lv, BlockPos at, int rot, int margin) {
        Plot probe = new Plot(lv, at.getX(), 0, at.getZ(), rot, 1);
        int[] a = {probe.wx(-margin, -margin - 3), probe.wz(-margin, -margin - 3)}, b = {probe.wx(StationBuilder.W + margin, StationBuilder.D + margin), probe.wz(StationBuilder.W + margin, StationBuilder.D + margin)};
        return new BoundingBox(Math.min(a[0], b[0]), -64, Math.min(a[1], b[1]), Math.max(a[0], b[0]), 320, Math.max(a[1], b[1]));
    }

    /** A built police station's lot, worked out from its saved record (front and desk give the turn): the only thing about it that survives a restart. */
    public record Lot(int id, int ox, int baseY, int oz, int rot, BoundingBox box, net.minecraft.core.Direction street) {}

    public static java.util.List<Lot> lots(ServerLevel lv) {
        java.util.List<Lot> out = new java.util.ArrayList<>();
        for (LawData.Station st : LawData.get(lv.getServer()).stations) {
            if (st.temp || st.front == null || st.desk == null) continue;
            int dx = st.front.getX() - st.desk.getX(), dz = st.front.getZ() - st.desk.getZ(), rot;
            if (dx == 1 && dz == -9) rot = 0; else if (dx == 9 && dz == 1) rot = 1; else if (dx == -1 && dz == 9) rot = 2; else if (dx == -9 && dz == -1) rot = 3; else continue;
            Plot probe = new Plot(lv, 0, 0, 0, rot, 1);
            int ox = st.front.getX() - probe.wx(8, 2), oz = st.front.getZ() - probe.wz(8, 2);
            Plot at = new Plot(lv, ox, 0, oz, rot, 1);
            int ax = at.wx(0, 0), az = at.wz(0, 0), bx = at.wx(StationBuilder.W - 1, StationBuilder.D - 1), bz = at.wz(StationBuilder.W - 1, StationBuilder.D - 1);
            out.add(new Lot(st.id, ox, st.front.getY() - 1, oz, rot, new BoundingBox(Math.min(ax, bx), -64, Math.min(az, bz), Math.max(ax, bx), 320, Math.max(az, bz)), probe.wd(net.minecraft.core.Direction.NORTH)));
        }
        return out;
    }
    /** The station as the builder draws it, on its lot (nothing is placed). */
    public static Plot drawing(ServerLevel lv, Lot l) {
        Plot p = new Plot(lv, l.ox(), l.baseY(), l.oz(), l.rot(), l.ox() * 31L + l.oz());
        StationBuilder.layout(p, new LawData.Station());
        p.fixDoors();
        return p;
    }

    public static void snapshot(net.minecraft.nbt.ListTag out) {
        for (Runnable r : TASKS) {
            if (r instanceof StationTask s && s.forcedRot < 0) {
                net.minecraft.nbt.CompoundTag t = net.indcomplex.townlife.Unfinished.site("station", s.c, s.nation);
                t.putInt("base", s.base); out.add(t);
            } else if (r instanceof BoardTask b) {
                net.minecraft.nbt.CompoundTag t = net.indcomplex.townlife.Unfinished.site("board", b.c, null);
                t.putLong("delay", b.delay); out.add(t);
            }
        }
    }
    public static void resume(ServerLevel lv, net.minecraft.nbt.CompoundTag t) {
        BlockPos c = BlockPos.of(t.getLong("c"));
        if (t.getString("t").equals("station")) TASKS.add(new StationTask(lv, c, net.indcomplex.townlife.Unfinished.nation(t), t.getInt("base")));
        else TASKS.add(new BoardTask(lv, c, t.getLong("delay")));
    }
    public static net.indcomplex.townlife.Plot plot(ServerLevel lv, net.minecraft.nbt.CompoundTag spec) { return StationBuilder.plot(lv, spec); }

    static final class StationTask implements Runnable {
        final ServerLevel lv; final BlockPos c; final String nation; final int base; int tries = 0, waits = 0, extra = 0; BlockPos pend; int forcedRot = -1;
        static final int MAX_TRIES = 480;
        StationTask(ServerLevel lv, BlockPos c, String nation, int base) { this.lv = lv; this.c = c; this.nation = nation; this.base = base; }
        public void run() {
            if (pend == null) {
                for (int k = 0; k < 6 && pend == null && tries < MAX_TRIES; k++) {
                    Random r = new Random(c.asLong() * 5 + tries * 7919L);
                    double ang = r.nextDouble() * Math.PI * 2; int dist = base + (tries / 40) * 25 + r.nextInt(30);
                    int x = c.getX() + (int) (Math.cos(ang) * dist), z = c.getZ() + (int) (Math.sin(ang) * dist);
                    extra = tries < 120 ? 0 : tries < 280 ? 2 : 4;
                    tries++;
                    BlockPos at = new BlockPos(x, 0, z);
                    BoundingBox box = lotBox(lv, at, rotFor(at, c), 6);
                    if (!net.indcomplex.core.Planned.hits(lv, box, c) && quickSite(lv, box.minX(), box.minZ(), box.maxX(), box.maxZ(), 4 + extra)) { pend = at; waits = 0; }
                }
                if (pend == null) { requeue(); return; }
            }
            int rot = forcedRot >= 0 ? forcedRot : rotFor(pend, c);
            BoundingBox box = lotBox(lv, pend, rot, 6);
            if (!ChunkGate.ready(lv, box.minX() - 40, box.minZ() - 40, box.maxX() + 40, box.maxZ() + 40) && ++waits < 500) { TASKS.add(this); return; }
            BlockPos at = pend; pend = null;
            if (waits < 500 && StationBuilder.build(lv, at, rot, c, nation, extra)) return;
            requeue();
        }
        void requeue() { if (forcedRot >= 0) { net.indcomplex.IndComplex.LOG.warn("law: dev station site at {} not usable (claimed/slope/water)", c); return; } if (tries < MAX_TRIES) TASKS.add(this); else net.indcomplex.IndComplex.LOG.warn("law: no police station site near {}", c); }
    }

    static final class BoardTask implements Runnable {
        final ServerLevel lv; final BlockPos c; final long delay; long due = -1; int tries;
        BoardTask(ServerLevel lv, BlockPos c, long delay) { this.lv = lv; this.c = c; this.delay = delay; }
        public void run() {
            long gt = lv.getGameTime();
            if (due < 0) due = gt + delay;
            if (gt < due) { TASKS.add(this); return; }
            Random r = new Random(c.asLong() + 77 + tries * 13L);
            for (int k = 0; k < 12; k++) {
                double ang = r.nextDouble() * Math.PI * 2; int dist = 8 + r.nextInt(24);
                int x = c.getX() + (int) (Math.cos(ang) * dist), z = c.getZ() + (int) (Math.sin(ang) * dist);
                if (lv.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                int g = Builder.ground(lv, x, z);
                if (g == Integer.MIN_VALUE) continue;
                BlockPos p = new BlockPos(x, g + 1, z);
                if (!lv.getBlockState(p).isAir() || !lv.getBlockState(p.above()).isAir() || !lv.getBlockState(p.above(2)).isAir()) continue;
                BoundingBox bb = new BoundingBox(x - 1, g - 3, z - 1, x + 1, g + 6, z + 1);
                if (TownData.get(lv).overlaps(bb) && !Law.isRoad(lv.getBlockState(new BlockPos(x, g, z)))) { /* near buildings: fine, but not inside one */ }
                Direction f = Direction.from2DDataValue(r.nextInt(4));
                lv.setBlock(p, LawBlocks.BOARD.get().defaultBlockState().setValue(LawBlocks.WantedBoardBlock.FACING, f), 3);
                return;
            }
            if (++tries < 6) { due = gt + 400; TASKS.add(this); }
        }
    }
}
