/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.moon2.Moon2;
import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.ModulePlans;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.moonbase.PartBlock;
import net.indcomplex.space.lab.Lab;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;
import net.indcomplex.space.moon.terrain.MoonTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.Random;

/**
 * Builds one place in one go. Only on ground that is exactly as the Moon was made: every column's surface has to be at the
 * generated height and of moon ground, so nothing a player dug, built or landed is ever touched.
 */
final class PlaceBuilder {
    static final int WAIT = 0, BUILT = 1, NO_ROOM = 2;
    private static final int[][] TRIES = {{0, 0}, {24, 0}, {-24, 0}, {0, 24}, {0, -24}, {30, 30}, {-30, -30}, {30, -30}, {-30, 30}};

    private final ServerLevel lv;
    private final int cx, cz, cy;
    private final Random r;

    private final BlockState soil;
    /** what the place remembers of itself: log pads, crates, and the boxes (six numbers each) that still hold air */
    private final java.util.List<Long> logs = new java.util.ArrayList<>(), crates = new java.util.ArrayList<>();
    private final java.util.List<Integer> air = new java.util.ArrayList<>();

    private PlaceBuilder(ServerLevel lv, int x, int z, long seed) {
        this.lv = lv; cx = x; cz = z; cy = h(0, 0); r = new Random(seed);
        soil = lv.getBlockState(new BlockPos(x, cy - 2, z)).is(Science.BASALT.get()) ? Science.BASALT.get().defaultBlockState() : MoonTerrain.REGOLITH.get().defaultBlockState();
    }

    static boolean ground(BlockState s) {
        return s.is(MoonTerrain.REGOLITH.get()) || s.is(MoonTerrain.ROCK.get()) || s.is(Science.BASALT.get()) || s.is(Moon2.ICE.get());
    }
    static int radius(Places.Kind k) {
        return switch (k) { case TUBE, OUTPOST -> 17; case PROBE -> 16; case METEOR -> 15; case BOULDERS, ICE -> 14; case LANDING, DRILL -> 12; };
    }

    /** untouched moon ground all over a square, and nobody standing in it */
    static boolean untouched(ServerLevel lv, int x, int z, int rad, int down) {
        if (Places.baseGround(x, z) || !Base.ownerNear(lv.getServer(), new BlockPos(x, 64, z)).isEmpty()) return false;
        // nothing built or dug anywhere in the chunks it touches
        for (int i = (x - rad) >> 4 << 4; i <= (x + rad | 15); i++) for (int j = (z - rad) >> 4 << 4; j <= (z + rad | 15); j++)
            if (lv.getHeight(Heightmap.Types.WORLD_SURFACE, i, j) - 1 != MoonChunkGenerator.height(i, j)) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = x - rad; i <= x + rad; i++) for (int j = z - rad; j <= z + rad; j++) {
            int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, i, j) - 1;
            for (int d = 0; d <= down; d++) if (!ground(lv.getBlockState(p.set(i, top - d, j)))) return false;
        }
        int y = MoonChunkGenerator.height(x, z);
        return lv.getEntitiesOfClass(Entity.class, new AABB(x - rad, y - down - 2, z - rad, x + rad + 1, y + 24, z + rad + 1)).isEmpty();
    }

    static int tryBuild(ServerLevel lv, CompoundTag t) {
        Places.Kind k = Places.kind(t);
        int rad = radius(k);
        for (int[] o : TRIES) {
            int x = t.getInt("x") + o[0], z = t.getInt("z") + o[1];
            if (!lv.hasChunksAt(x - rad, z - rad, x + rad, z + rad)) return WAIT;
            if (!untouched(lv, x, z, rad, k == Places.Kind.TUBE ? 20 : 6)) continue;
            PlaceBuilder b = build(lv, k, x, z, t.getInt("id") * 7919L + t.getInt("n"), t.getInt("n"));
            t.putLongArray("logs", b.logs);
            if (b.crates.size() > 1) t.putLongArray("more", b.crates.subList(1, b.crates.size()));
            if (!b.air.isEmpty()) t.putIntArray("air", b.air);
            t.putInt("x", x);
            t.putInt("z", z);
            t.putInt("y", MoonChunkGenerator.height(x, z) + 1);
            t.putBoolean("built", true);
            net.indcomplex.IndComplex.LOG.info("moonmis: built {} at {} {} {}", k, x, t.getInt("y"), z);
            return BUILT;
        }
        return NO_ROOM;
    }
    static PlaceBuilder build(ServerLevel lv, Places.Kind k, int x, int z, long seed, int n) {
        PlaceBuilder b = new PlaceBuilder(lv, x, z, seed);
        switch (k) {
            case LANDING -> b.landing();
            case PROBE -> b.probe();
            case TUBE -> b.tube();
            case ICE -> b.ice();
            case METEOR -> b.meteor(8, 4, 1.5);
            case BOULDERS -> b.boulders();
            case OUTPOST -> b.outpost(n);
            case DRILL -> b.drill();
        }
        return b;
    }
    /** a new meteorite: a small crater, the same rules */
    static boolean fresh(ServerLevel lv, int x, int z) {
        if (!untouched(lv, x, z, 5, 5)) return false;
        new PlaceBuilder(lv, x, z, x * 31L + z).meteor(3.6, 2, 0.9);
        return true;
    }

    private int h(int dx, int dz) { return MoonChunkGenerator.height(cx + dx, cz + dz); }
    private BlockPos at(int dx, int y, int dz) { return new BlockPos(cx + dx, y, cz + dz); }
    private BlockState get(int dx, int y, int dz) { return lv.getBlockState(at(dx, y, dz)); }
    private void set(int dx, int y, int dz, BlockState s) { lv.setBlock(at(dx, y, dz), s, 2); }
    private void set(int dx, int y, int dz, net.neoforged.neoforge.registries.DeferredBlock<? extends Block> b) { set(dx, y, dz, b.get().defaultBlockState()); }
    private void air(int dx, int y, int dz) { set(dx, y, dz, Blocks.AIR.defaultBlockState()); }
    private static BlockState rock() { return MoonTerrain.ROCK.get().defaultBlockState(); }
    private static BlockState basalt() { return Science.BASALT.get().defaultBlockState(); }
    /** the top layer here: basalt on the dark plains, else dust */
    private BlockState soil() { return soil; }
    private void scene(int dx, int y, int dz, SceneBlock.Kind k, Direction to) { set(dx, y, dz, Science.scene(k, to)); }
    private void outfit(int dx, int y, int dz, PartBlock.Outfit.Kind k, Direction to) {
        set(dx, y, dz, Moonbase.OUTFIT.get().defaultBlockState().setValue(PartBlock.Outfit.KIND, k).setValue(PartBlock.FACING, to));
    }

    /** the first free height over the ground as it is now, or -1 where something stands */
    private int top(int dx, int dz) {
        for (int y = cy + 14; y > cy - 24; y--) {
            BlockState s = get(dx, y, dz);
            if (!s.isAir()) return ground(s) || s.is(Lab.TILE.get()) || s.is(Moonbase.SHELL.get()) ? y + 1 : -1;
        }
        return -1;
    }
    private void put(int dx, int dz, RelicBlock.Kind k) { int y = top(dx, dz); if (y > 0) relic(dx, y, dz, k); }
    private void put(int dx, int dz, SceneBlock.Kind k, Direction to) { int y = top(dx, dz); if (y > 0) scene(dx, y, dz, k, to); }
    private void relic(int dx, int y, int dz, RelicBlock.Kind k) {
        set(dx, y, dz, Science.relic(k));
        if (k == RelicBlock.Kind.LOG) logs.add(at(dx, y, dz).asLong());
        if (k == RelicBlock.Kind.CRATE) crates.add(at(dx, y, dz).asLong());
    }
    /** boot prints or wheel tracks: along x first, then along z */
    private void path(int ax, int az, int bx, int bz, SceneBlock.Kind k) {
        int sx = Integer.signum(bx - ax), sz = Integer.signum(bz - az);
        for (int x = ax; x != bx; x += sx) put(x, az, k, sx > 0 ? Direction.EAST : Direction.WEST);
        for (int z = az; z != bz; z += sz) put(bx, z, k, sz > 0 ? Direction.SOUTH : Direction.NORTH);
    }
    private void prints(int ax, int az, int bx, int bz) { path(ax, az, bx, bz, SceneBlock.Kind.PRINTS); }

    /** a flat floor at the centre's height; over so many blocks around it the ground runs out into what was there */
    private void flat(int x0, int x1, int z0, int z1, int soft, boolean round) {
        for (int x = x0 - soft; x <= x1 + soft; x++) for (int z = z0 - soft; z <= z1 + soft; z++) {
            double out = round ? Math.max(0, Math.hypot(x, z) - x1) : Math.hypot(Math.max(0, Math.max(x0 - x, x - x1)), Math.max(0, Math.max(z0 - z, z - z1)));
            if (out > soft) continue;
            int top = h(x, z), want = (int) Math.round(cy + (top - cy) * out / (soft + 1));
            for (int y = top; y > want; y--) air(x, y, z);
            for (int y = top + 1; y <= want; y++) set(x, y, z, soil());
            if (top > want) set(x, want, z, soil());
        }
    }
    private void debris(int n, double from, double to) {
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = from + r.nextDouble() * (to - from);
            put((int) Math.round(Math.cos(a) * d), (int) Math.round(Math.sin(a) * d), RelicBlock.Kind.DEBRIS);
        }
    }

    /** the lander stands open: up the ladder, through the hatch, and there is the cabin */
    private void landing() {
        flat(-7, 7, -7, 7, 4, true);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (Math.hypot(x, z) < 2.4 + r.nextDouble()) set(x, cy, z, r.nextInt(3) == 0 ? basalt() : rock());      // scorched by the engine
        SceneBlock.Kind foil = SceneBlock.Kind.FOIL, dark = SceneBlock.Kind.FOIL_DARK;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2, wall = Math.abs(x) == 2 || Math.abs(z) == 2;
            if (!corner) { scene(x, cy + 3, z, dark, Direction.NORTH); scene(x, cy + 4, z, foil, Direction.NORTH); }
            if (corner || !wall) continue;
            boolean hatch = x == 0 && z == -2;
            for (int y = 5; y <= 6 && !hatch; y++) set(x, cy + y, z, y == 6 && (Math.abs(x) == 2 && z == 0 || z == -2) ? Moonbase.WINDOW : Moonbase.HULL);
        }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) set(x, cy + 7, z, x == 0 && z == 0 ? Moonbase.LAMP : Moonbase.HULL);
        set(0, cy + 7, -2, Moonbase.HULL);
        for (Direction d : new Direction[] {Direction.EAST, Direction.WEST, Direction.SOUTH}) {
            scene(d.getStepX() * 3, cy + 1, d.getStepZ() * 3, SceneBlock.Kind.LEG, d);
            scene(d.getStepX() * 2, cy + 2, d.getStepZ() * 2, dark, Direction.NORTH);
        }
        scene(0, cy + 1, 0, SceneBlock.Kind.BELL, Direction.NORTH);
        for (int y = 1; y <= 4; y++) {
            scene(0, cy + y, -3, dark, Direction.NORTH);
            set(0, cy + y, -4, Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.NORTH));
        }
        // the cabin: a desk under the window, two bunks, the suits, the log
        outfit(-1, cy + 5, -1, PartBlock.Outfit.Kind.DESK, Direction.SOUTH);
        outfit(-1, cy + 5, 1, PartBlock.Outfit.Kind.BUNKS, Direction.EAST);
        outfit(1, cy + 5, 1, PartBlock.Outfit.Kind.SUIT, Direction.WEST);
        outfit(1, cy + 5, -1, PartBlock.Outfit.Kind.LOCKERS, Direction.WEST);
        relic(0, cy + 5, 1, RelicBlock.Kind.LOG);
        outfit(1, cy + 8, 1, PartBlock.Outfit.Kind.DISH, Direction.NORTH);
        outfit(-1, cy + 8, 1, PartBlock.Outfit.Kind.MAST, Direction.NORTH);
        outfit(-1, cy + 9, 1, PartBlock.Outfit.Kind.MAST_TOP, Direction.NORTH);
        // what the crew set up, and how they walked there
        put(8, 2, SceneBlock.Kind.SEISMO, Direction.NORTH);
        put(8, -5, SceneBlock.Kind.REFLECTOR, Direction.EAST);
        put(-5, -5, RelicBlock.Kind.FLAG);
        put(4, -6, RelicBlock.Kind.CRATE);
        put(5, 5, SceneBlock.Kind.BOXES, Direction.WEST);
        put(-7, 3, SceneBlock.Kind.ROVER, Direction.WEST);
        put(-3, 7, SceneBlock.Kind.CORES, Direction.NORTH);
        prints(0, -5, 8, 1); prints(0, -6, -5, -4); prints(1, -7, 8, -6); prints(-1, -5, -5, 3); prints(-4, 4, -3, 6);
        path(-10, 3, -11, -9, SceneBlock.Kind.WHEELS); path(-11, -9, 10, -9, SceneBlock.Kind.WHEELS); path(10, -9, 10, 8, SceneBlock.Kind.WHEELS); path(10, 8, 2, 10, SceneBlock.Kind.WHEELS);
        debris(3, 7, 12);
    }
    /** it touched once, flew on, dug a trench that grows deeper and wider, and stopped in the bank it had pushed up */
    private void probe() {
        for (int x = -15; x <= 3; x++) {
            if (x >= -12 && x <= -11) continue;                                  // where it bounced
            double p = (x + 15) / 18.0;
            int w = p < 0.35 ? 0 : p < 0.72 ? 1 : 2, deep = 1 + (int) (p * 2.4);
            for (int z = -w - 1; z <= w + 1; z++) {
                int top = h(x, z);
                if (Math.abs(z) > w) {                                           // thrown up on both sides
                    if (r.nextInt(10) < 7) { set(x, top + 1, z, r.nextInt(4) == 0 ? rock() : soil()); if (p > 0.6 && r.nextInt(3) == 0) set(x, top + 2, z, soil()); }
                    continue;
                }
                int floor = top - deep + (w > 0 && Math.abs(z) == w ? 1 : 0);
                for (int y = top; y > floor; y--) air(x, y, z);
                set(x, floor, z, r.nextInt(3) == 0 ? basalt() : rock());
            }
        }
        for (int x = 4; x <= 9; x++) for (int z = -4; z <= 4; z++) {
            int up = (int) Math.round(3.2 - Math.hypot((x - 5) * 0.8, z * 0.8) + r.nextDouble() * 0.6);
            for (int i = 1; i <= up; i++) set(x, h(x, z) + i, z, r.nextInt(5) == 0 ? rock() : soil());
        }
        put(2, 0, RelicBlock.Kind.PROBE);
        put(-3, 6, SceneBlock.Kind.WING, Direction.EAST);
        put(6, -8, SceneBlock.Kind.WING, Direction.NORTH);
        put(-8, -5, SceneBlock.Kind.HULLPART, Direction.WEST);
        put(1, 8, SceneBlock.Kind.HULLPART, Direction.SOUTH);
        put(10, 6, SceneBlock.Kind.BELL, Direction.EAST);
        put(-5, -8, SceneBlock.Kind.FOIL, Direction.EAST);
        put(-10, 8, SceneBlock.Kind.FOIL_DARK, Direction.EAST);
        put(-10, 4, RelicBlock.Kind.LOG);                                         // the flight recorder
        put(9, 1, RelicBlock.Kind.BEACON);
        debris(20, 4, 15.4);
    }

    /** a ramp under the ground to a great hall with a hole in its roof, a cave of crystals and the camp of whoever was first */
    private void tube() {
        int start = h(-17, 0), low = start - 12;
        for (int x = -17; x <= -5; x++) {
            int floor = Math.max(low, start - (x + 17));
            for (int z = -1; z <= 1; z++) for (int y = floor + 1; y <= floor + 5; y++) air(x, y, z);
        }
        hall(0, low, 0, 8, 6, 6);
        hall(10, low, 8, 7, 5, 6);
        hall(8, low, -10, 6, 6, 6);
        tunnel(3, 2, 9, 7, low);
        tunnel(3, -2, 7, -9, low);
        for (int y = low + 5; y <= h(1, 0) + 1; y++) for (int x = -1; x <= 2; x++) for (int z = -1; z <= 1; z++)          // the sky light
            if (Math.hypot(x - 0.5, z) < 1.7) air(x, y, z);
        // fallen rock under the hole, columns, and stone teeth from the roof
        for (int x = -1; x <= 2; x++) for (int z = -2; z <= 1; z++) if (r.nextInt(3) == 0) set(x, low + 1, z, r.nextBoolean() ? rock() : soil());
        for (int[] c : new int[][] {{-4, 4}, {3, -4}, {-3, -4}, {13, 4}, {4, 5}}) for (int y = low + 1; y <= low + 7; y++) if (get(c[0], y, c[1]).isAir()) set(c[0], y, c[1], y % 3 == 0 ? basalt() : rock());
        for (int i = 0; i < 26; i++) {
            int x = -7 + r.nextInt(24), z = -15 + r.nextInt(29);
            for (int y = low + 3; y <= low + 7; y++) if (get(x, y, z).isAir() && ground(get(x, y + 1, z)) && y < h(x, z) - 1) { scene(x, y, z, SceneBlock.Kind.SPIKE, Direction.NORTH); break; }
        }
        int small = 0;
        for (int x = -7; x <= 16; x++) for (int z = -16; z <= 14; z++) {
            if (!get(x, low + 1, z).isAir() || !ground(get(x, low, z))) continue;
            boolean cave = z < -5 && x > 1;
            if (cave && r.nextInt(9) == 0) scene(x, low + 1, z, SceneBlock.Kind.BIG_CRYSTAL, Direction.from2DDataValue(r.nextInt(4)));
            else if (small < 22 && (cave ? r.nextInt(4) == 0 : Math.abs(z) > 2 && z < 4 && r.nextInt(9) == 0)) { set(x, low + 1, z, Science.CRYSTAL); small++; }
            else if (r.nextInt(4) == 0) set(x, low, z, basalt());
        }
        // the old camp
        set(8, low + 1, 10, Blocks.AIR.defaultBlockState());
        for (int[] c : new int[][] {{8, 9}, {8, 10}, {8, 11}, {13, 10}, {13, 7}, {11, 5}, {6, 6}, {12, 12}, {10, 7}, {10, 6}, {9, 12}}) if (get(c[0], low + 1, c[1]).getBlock() != Blocks.AIR && !ground(get(c[0], low + 1, c[1]))) air(c[0], low + 1, c[1]);
        put2(8, low, 10, SceneBlock.Kind.TENT, Direction.EAST);
        put2(7, low, 10, SceneBlock.Kind.COT, Direction.NORTH);
        put2(13, low, 9, SceneBlock.Kind.CORES, Direction.EAST);
        put2(12, low, 5, SceneBlock.Kind.LIGHT, Direction.EAST);
        put2(6, low, 6, SceneBlock.Kind.LIGHT, Direction.NORTH);
        put2(12, low, 12, SceneBlock.Kind.BOXES, Direction.NORTH);
        relic(11, low + 1, 8, RelicBlock.Kind.LOG);
        relic(10, low + 1, 12, RelicBlock.Kind.CRATE);
        relic(-2, low + 1, 3, RelicBlock.Kind.BEACON);
        relic(6, low + 1, -9, RelicBlock.Kind.LOG);
        put(-17, 3, RelicBlock.Kind.BEACON);                                      // the mouth can be seen from outside
        put(-15, -3, SceneBlock.Kind.LIGHT, Direction.NORTH);
        put(-17, -4, SceneBlock.Kind.BOXES, Direction.EAST);
    }
    private void put2(int x, int floor, int z, SceneBlock.Kind k, Direction to) {
        if (!get(x, floor + 1, z).isAir() && ground(get(x, floor + 1, z))) return;
        scene(x, floor + 1, z, k, to);
    }
    private void hall(int x0, int floor, int z0, int rx, int ry, int rz) {
        for (int x = -rx; x <= rx; x++) for (int z = -rz; z <= rz; z++) for (int y = 1; y <= ry; y++) {
            double k = sq(x / (rx + 0.3)) + sq(z / (rz + 0.3)) + sq((y - 1) / (double) ry);
            if (k <= 1 && Math.abs(x0 + x) <= 17 && Math.abs(z0 + z) <= 17 && floor + y < h(x0 + x, z0 + z) - 2) air(x0 + x, floor + y, z0 + z);
        }
    }
    private void tunnel(int ax, int az, int bx, int bz, int floor) {
        for (int i = 0; i <= 12; i++) {
            int x = Math.round(ax + (bx - ax) * i / 12f), z = Math.round(az + (bz - az) * i / 12f);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y <= 4 - Math.abs(dx * dz); y++) air(x + dx, floor + y, z + dz);
        }
    }
    private static double sq(double v) { return v * v; }

    /** a deep bowl with a frozen lake, ice needles, a terrace around it and the camp of the drillers */
    private void ice() {
        BlockState ice = Moon2.ICE.get().defaultBlockState();
        for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) {
            double d = Math.hypot(x, z) / 13;
            if (d >= 1) continue;
            int top = h(x, z), step = d > 0.78 ? 2 : d > 0.62 ? 4 : 6;
            int floor = Math.min(top, cy - step + (d > 0.62 ? 0 : r.nextInt(9) == 0 ? 1 : 0));
            if (d > 0.92) floor = Math.min(top, cy - 1);
            for (int y = top; y > floor; y--) air(x, y, z);
            set(x, floor, z, d < 0.46 ? ice : d < 0.62 && r.nextInt(3) == 0 ? ice : r.nextInt(5) == 0 ? basalt() : rock());
        }
        for (int[] c : new int[][] {{-3, -4, 4}, {-5, -3, 3}, {-1, -6, 3}, {3, -6, 2}, {5, -4, 3}, {-6, 0, 2}}) for (int y = 1; y <= c[2]; y++) { int t = top(c[0], c[1]); if (t > 0) set(c[0], t, c[1], ice); }
        // the way down: three broad steps in the south
        for (int z = 6; z <= 14; z++) for (int x = -1; x <= 1; x++) {
            int want = Math.min(h(x, z), cy - 6 + Math.max(0, z - 7));
            for (int y = Math.max(h(x, z), cy); y > want; y--) air(x, y, z);
            if (get(x, want, z).isAir()) for (int y = want; y > cy - 8 && get(x, y, z).isAir(); y--) set(x, y, z, rock());
        }
        for (int x = 2; x <= 6; x++) for (int z = 0; z <= 4; z++) { int f = cy - 6; for (int y = f + 1; y <= f + 2; y++) air(x, y, z); set(x, f, z, Lab.TILE); }
        relic(4, cy - 5, 2, RelicBlock.Kind.DRILL);
        relic(4, cy - 2, 2, RelicBlock.Kind.MAST);
        put(0, 0, RelicBlock.Kind.BEACON);
        put(-5, 4, SceneBlock.Kind.TENT, Direction.NORTH);
        put(-5, 5, SceneBlock.Kind.COT, Direction.NORTH);
        put(7, 0, SceneBlock.Kind.CORES, Direction.EAST);
        put(2, 6, SceneBlock.Kind.LIGHT, Direction.NORTH);
        put(-2, 3, SceneBlock.Kind.LIGHT, Direction.EAST);
        put(2, -1, SceneBlock.Kind.BOXES, Direction.NORTH);
        put(-2, 1, RelicBlock.Kind.LOG);
        put(6, 5, RelicBlock.Kind.CRATE);
        int y = top(7, 3); if (y > 0) outfit(7, y, 3, PartBlock.Outfit.Kind.BATTERY, Direction.WEST);
        y = top(-7, 2); if (y > 0) outfit(-7, y, 2, PartBlock.Outfit.Kind.TANK, Direction.EAST);
        put(4, 13, RelicBlock.Kind.FLAG);
        put(-4, 13, SceneBlock.Kind.ROVER, Direction.EAST);
        prints(0, 14, 0, 7); prints(0, 6, -4, 1);
    }
    /** the first free block over the ground as it is now */
    private BlockPos floorAt(int dx, int dz) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(cx + dx, h(dx, dz) + 2, cz + dz);
        while (p.getY() > 5 && lv.getBlockState(p.below()).isAir()) p.move(0, -1, 0);
        return p.immutable();
    }
    private void meteor(double rad, int deep, double lump) {
        int n = (int) Math.ceil(rad * 1.3);
        boolean big = rad > 5;
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) {
            double d = Math.hypot(x, z) / rad;
            if (d >= 1.25) continue;
            int top = h(x, z);
            if (d >= 1) {                                                          // the rim
                if (r.nextInt(3) > 0) { set(x, top + 1, z, soil()); if (big && d < 1.12 && r.nextInt(3) > 0) set(x, top + 2, z, r.nextInt(3) == 0 ? rock() : soil()); }
                continue;
            }
            int floor = (int) Math.round(Math.min(top, cy + (top - cy) * d - deep * (1 - d * d)));
            for (int y = top; y > floor; y--) air(x, y, z);
            set(x, floor, z, big && d < 0.55 && r.nextInt(3) == 0 ? Blocks.BLACK_STAINED_GLASS.defaultBlockState() : r.nextInt(3) == 0 ? basalt() : rock());
        }
        int base = cy - deep;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= 2; y++)
            if (Math.sqrt(x * x + z * z + y * y * 1.2) <= lump + r.nextDouble() * 0.35) set(x, base + y, z, Science.METEORITE.get().defaultBlockState());
        if (!big) return;
        // rays of thrown-out rock, thinner the further they went
        for (int ray = 0; ray < 9; ray++) {
            double a = ray * 0.698 + r.nextDouble() * 0.3, len = rad * 1.25 + 3 + r.nextDouble() * 4.5;
            for (double d = rad * 1.25; d < len; d += 0.8) {
                int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d);
                if (Math.abs(x) > 15 || Math.abs(z) > 15) break;
                set(x, h(x, z), z, r.nextInt(3) == 0 ? basalt() : rock());
                if (r.nextInt(4) == 0) set(x, h(x, z) + 1, z, rock());
            }
        }
        // the two who measured it were gone before the dust had settled
        put(3, 3, RelicBlock.Kind.LOG);
        put(-4, 2, SceneBlock.Kind.LIGHT, Direction.EAST);
        put(11, 3, SceneBlock.Kind.SEISMO, Direction.EAST);
        put(-11, 4, SceneBlock.Kind.TENT, Direction.NORTH);
        put(-11, 5, SceneBlock.Kind.COT, Direction.NORTH);
        put(-12, -1, SceneBlock.Kind.BOXES, Direction.EAST);
        put(-11, 9, RelicBlock.Kind.CRATE);
        put(0, 12, SceneBlock.Kind.REFLECTOR, Direction.NORTH);
        prints(-11, 2, -9, -5); prints(-10, 7, 0, 11);
        debris(3, 10, 14);
    }
    private void boulders() {
        double turn = r.nextDouble() * 6;
        for (int i = 0; i < 13; i++) {
            double a = turn + i * 2.399, d = 3.8 + i * 0.66, size = i == 6 ? 2.7 : i == 9 ? 3.1 : 0.8 + r.nextDouble() * 1.6;
            int x = (int) Math.round(Math.cos(a) * d), z = (int) Math.round(Math.sin(a) * d), y0 = h(x, z) + (int) (size * 0.6);
            int n = (int) Math.ceil(size);
            for (int dx = -n; dx <= n; dx++) for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) {
                double q = Math.sqrt(dx * dx + dy * dy * 1.25 + dz * dz);
                if (q > size + r.nextDouble() * 0.3 || Math.abs(x + dx) > 14 || Math.abs(z + dz) > 14) continue;
                BlockPos p = new BlockPos(cx + x + dx, y0 + dy, cz + z + dz);
                if (lv.getBlockState(p).isAir()) lv.setBlock(p, r.nextInt(6) == 0 ? basalt() : rock(), 2);
            }
            if (i == 6) {     // the hollow one: open to the middle, a crystal inside
                lv.setBlock(new BlockPos(cx + x, y0, cz + z), Science.scene(SceneBlock.Kind.BIG_CRYSTAL, Direction.NORTH), 2);
                int sx = (int) -Math.signum(x), sz = Math.abs(x) >= Math.abs(z) ? 0 : (int) -Math.signum(z);
                if (sz != 0) sx = 0;
                for (int k = 1; k <= 3; k++) for (int y = 0; y <= 1; y++) {
                    BlockPos p = new BlockPos(cx + x + sx * k, y0 + y, cz + z + sz * k);
                    if (lv.getBlockState(p).is(MoonTerrain.ROCK.get()) || lv.getBlockState(p).is(Science.BASALT.get())) lv.removeBlock(p, false);
                }
            }
            // the big one still lies at the end of the groove it rolled
            if (i == 9) for (double k = size + 1; k < 14; k += 0.7) {
                int gx = (int) Math.round(x - Math.sin(a) * k), gz = (int) Math.round(z + Math.cos(a) * k);
                if (Math.abs(gx) > 13 || Math.abs(gz) > 13) break;
                if (Math.hypot(gx, gz) > 3 && get(gx, h(gx, gz) + 1, gz).isAir() && ground(get(gx, h(gx, gz), gz))) { air(gx, h(gx, gz), gz); set(gx, h(gx, gz) - 1, gz, rock()); }
            }
        }
        // the cairn in the middle, with a light on top
        int y = floorAt(0, 0).getY();
        for (int[] c : new int[][] {{0, 0, 3}, {1, 0, 1}, {-1, 0, 2}, {0, 1, 2}, {0, -1, 1}}) for (int k = 0; k < c[2]; k++) set(c[0], y + k, c[1], k % 2 == 0 ? rock() : basalt());
        relic(0, y + 3, 0, RelicBlock.Kind.BEACON);
        BlockPos p = floorAt(2, 1);
        relic(2, p.getY(), 1, RelicBlock.Kind.CRATE);
        p = floorAt(-2, 1);
        relic(-2, p.getY(), 1, RelicBlock.Kind.LOG);
        put(3, -2, SceneBlock.Kind.BOXES, Direction.NORTH);
        put(-3, -2, SceneBlock.Kind.LIGHT, Direction.EAST);
        put(6, 10, SceneBlock.Kind.SEISMO, Direction.NORTH);
        put(-8, -10, SceneBlock.Kind.REFLECTOR, Direction.EAST);
        prints(-13, 2, -4, 0); prints(3, 1, 6, 9); prints(-1, -3, -8, -9);
    }

    /** a finished module of the base kits set down here; its console makes way for something of the outpost's own */
    private void module(String type, int dx, int dz) {
        for (ModulePlans.Piece pc : ModulePlans.pieces(ModulePlans.type(type), at(dx, cy, dz)))
            if (!pc.state().is(Moonbase.CONSOLE.get())) lv.setBlock(pc.at(), pc.state(), 2);
    }
    private void breathe(int x0, int y0, int z0, int x1, int y1, int z1) { for (int v : new int[] {cx + x0, y0, cz + z0, cx + x1, y1, cz + z1}) air.add(v); }

    /** three pressurised rooms (living quarters, a second module, an airlock), the solar field, a printed hut for batteries and stores */
    private void outpost(int n) {
        flat(-12, 12, -13, 11, 4, false);
        module("hab", -6, 2);
        module(n == 1 ? "lab" : "quarters", 6, 2);
        module("power", 0, -9);
        net.indcomplex.moonbase.Tubes.join(lv, at(-2, cy, 2), at(2, cy, 2));
        breathe(-9, cy + 1, -1, -3, cy + 3, 5); breathe(3, cy + 1, -1, 9, cy + 3, 5); breathe(-2, cy + 1, 2, 2, cy + 2, 2); breathe(-7, cy + 1, 6, -5, cy + 2, 9);
        relic(-4, cy + 1, 5, RelicBlock.Kind.TERMINAL);
        relic(-6, cy + 1, -1, RelicBlock.Kind.LOG);
        relic(6, cy + 1, -1, RelicBlock.Kind.LOG);
        relic(4, cy + 1, 5, RelicBlock.Kind.CRATE);
        // the airlock
        BlockState shell = Moonbase.SHELL.get().defaultBlockState(), door = Moonbase.AIRLOCK.get().defaultBlockState();
        for (int x = -8; x <= -4; x++) for (int z = 7; z <= 10; z++) for (int y = 0; y <= 3; y++) {
            boolean in = x > -8 && x < -4 && z < 10;
            if (y > 0 && y < 3 && in) { air(x, cy + y, z); continue; }
            Direction out = x == -8 ? Direction.WEST : x == -4 ? Direction.EAST : Direction.SOUTH;
            if (y > 0 && y < 3 && x == -6) { set(x, cy + y, z, door); continue; }
            set(x, cy + y, z, shell.setValue(PartBlock.FACING, out).setValue(PartBlock.Shell.PART, in ? y == 0 ? PartBlock.Shell.Part.FLOOR : x == -6 && z == 8 ? PartBlock.Shell.Part.CEILING_LAMP : PartBlock.Shell.Part.CEILING
                    : y == 0 ? PartBlock.Shell.Part.WALL : y == 1 ? PartBlock.Shell.Part.WALL_LOW : y == 2 ? PartBlock.Shell.Part.WALL : PartBlock.Shell.Part.WALL_HIGH));
        }
        for (int z = 7; z <= 8; z++) outfit(-7, cy + 1, z, PartBlock.Outfit.Kind.SUIT, Direction.EAST);
        outfit(-5, cy + 1, 7, PartBlock.Outfit.Kind.LOCKERS, Direction.WEST);
        outfit(-5, cy + 1, 8, PartBlock.Outfit.Kind.TOOLS, Direction.WEST);
        // the hut: walls printed out of moon dust, batteries, tanks and stores, open to the south
        for (int x = 7; x <= 11; x++) for (int z = -12; z <= -8; z++) for (int y = 0; y <= 4; y++) {
            boolean wall = x == 7 || x == 11 || z == -12 || z == -8;
            if (y == 0) { set(x, cy, z, Lab.TILE); continue; }
            if (y == 4) { set(x, cy + 4, z, wall ? Lab.SLAB : Lab.LAYERS); continue; }
            if (!wall || z == -8 && x >= 8 && x <= 10 && y <= 2) continue;
            set(x, cy + y, z, (x == 7 || x == 11) && (z == -12 || z == -8) ? Lab.LAYERS : y == 2 && z == -10 ? Moonbase.WINDOW : Lab.BRICK);
        }
        outfit(8, cy + 1, -11, PartBlock.Outfit.Kind.BATTERY, Direction.SOUTH);
        outfit(9, cy + 1, -11, PartBlock.Outfit.Kind.BATTERY, Direction.SOUTH);
        outfit(10, cy + 1, -11, PartBlock.Outfit.Kind.TANK, Direction.SOUTH);
        outfit(10, cy + 1, -10, PartBlock.Outfit.Kind.SHELF, Direction.WEST);
        set(9, cy + 4, -10, Moonbase.LAMP);
        relic(8, cy + 1, -10, RelicBlock.Kind.CRATE);
        relic(12, cy + 1, -7, RelicBlock.Kind.LOG);
        // outside
        relic(-11, cy + 1, 9, RelicBlock.Kind.FLAG);
        scene(8, cy + 1, 10, SceneBlock.Kind.ROVER, Direction.EAST);
        scene(-1, cy + 1, 9, SceneBlock.Kind.LIGHT, Direction.NORTH);
        scene(5, cy + 1, -7, SceneBlock.Kind.LIGHT, Direction.EAST);
        scene(1, cy + 1, 6, SceneBlock.Kind.BOXES, Direction.NORTH);
        scene(-11, cy + 1, -4, SceneBlock.Kind.CORES, Direction.EAST);
        scene(-10, cy + 1, -10, SceneBlock.Kind.SEISMO, Direction.NORTH);
        for (int x = 3; x <= 10; x++) if (r.nextInt(3) > 0) set(x, cy + 1, 7, soil());      // dust that has drifted against the wall
        set(11, cy + 1, 4, soil()); set(11, cy + 1, 3, soil()); set(11, cy + 1, -1, soil());
        prints(-6, 11, 0, 8); prints(0, 8, 9, -6); prints(-7, 12, -10, 10);
        path(5, 10, 1, 13, SceneBlock.Kind.WHEELS); path(1, 13, -14, 13, SceneBlock.Kind.WHEELS);
        debris(4, 13, 16);
    }
    /** the rig on its floor, the tent, racks of cores nobody fetched, and the heap of what came out of the hole */
    private void drill() {
        flat(-8, 8, -8, 8, 4, true);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) set(x, cy, z, Math.abs(x) == 2 || Math.abs(z) == 2 ? Lab.LAYERS : Lab.TILE);
        relic(0, cy + 1, 0, RelicBlock.Kind.DRILL);
        relic(0, cy + 4, 0, RelicBlock.Kind.MAST);
        relic(4, cy + 1, 2, RelicBlock.Kind.CRATE);
        relic(-3, cy + 1, 3, RelicBlock.Kind.LOG);
        scene(-6, cy + 1, 4, SceneBlock.Kind.TENT, Direction.EAST);
        scene(-7, cy + 1, 4, SceneBlock.Kind.COT, Direction.EAST);
        for (int z = -3; z <= 3; z += 3) scene(6, cy + 1, z, SceneBlock.Kind.CORES, Direction.EAST);
        scene(3, cy + 1, -3, SceneBlock.Kind.LIGHT, Direction.SOUTH);
        scene(-3, cy + 1, -1, SceneBlock.Kind.LIGHT, Direction.EAST);
        scene(2, cy + 1, 6, SceneBlock.Kind.BOXES, Direction.NORTH);
        scene(-1, cy + 1, 8, SceneBlock.Kind.ROVER, Direction.EAST);
        outfit(3, cy + 1, -1, PartBlock.Outfit.Kind.BATTERY, Direction.WEST);
        outfit(3, cy + 1, 0, PartBlock.Outfit.Kind.TANK, Direction.WEST);
        for (int x = -2; x <= 0; x++) outfit(x, cy + 1, -6, PartBlock.Outfit.Kind.TRUSS, Direction.NORTH);      // drill pipe on the ground
        outfit(1, cy + 1, -5, PartBlock.Outfit.Kind.REEL, Direction.NORTH);
        for (int x = -9; x <= -3; x++) for (int z = -9; z <= -3; z++) {
            int up = (int) Math.round(3.4 - Math.hypot(x + 6, z + 6) * 0.95 + r.nextDouble() * 0.5);
            for (int y = 1; y <= up; y++) set(x, cy + y, z, r.nextInt(3) == 0 ? rock() : basalt());
        }
        prints(-4, 4, 0, 3); prints(3, 3, 5, 1); prints(3, 4, 2, 5);
        path(-4, 8, -11, 9, SceneBlock.Kind.WHEELS); path(1, 8, 9, 5, SceneBlock.Kind.WHEELS);
        debris(3, 8, 11);
    }
}
