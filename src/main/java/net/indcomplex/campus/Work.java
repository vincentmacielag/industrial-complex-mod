/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

final class Work {
    private Work() {}
    static final int FLAGS = 2 | 16;

    // ------------------------------------------------------------------ ground
    static int index(Order o, int x, int z) { return (z - o.z0) * (o.x1 - o.x0 + 1) + (x - o.x0); }
    static boolean inBox(Order o, int x, int z) { return x >= o.x0 && x <= o.x1 && z >= o.z0 && z <= o.z1; }
    static boolean kept(Order o, int i) { return o.hard.get(i) || (!o.removeTall && o.tall.get(i)); }
    static int gen(Order o, int x, int z) { return inBox(o, x, z) && o.gen.length > 0 ? o.gen[index(o, x, z)] : o.floorY; }

    /** The height the ground is brought to: the floor, sloping back to the generator's ground over the outer blocks. */
    static int target(Order o, int x, int z) {
        int band = o.preset.isEmpty() ? 3 : CrewRates.SLOPE;
        int d = Math.min(Math.min(x - o.x0, o.x1 - x), Math.min(z - o.z0, o.z1 - z));
        if (d >= band) return o.floorY;
        double t = Math.max(0, d) / (double) band;
        return (int) Math.round(gen(o, x, z) * (1 - t) + o.floorY * t);
    }

    /** Is something in this column that is not the crew's to remove? Marks it, so the column is left alone from then on. */
    static boolean theirs(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z, int from, boolean markOursAtTarget) {
        int i = index(o, x, z), g = gen(o, x, z), t = target(o, x, z);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y >= from; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (Ground.soft(s)) continue;
            if (!s.hasBlockEntity()) {
                if (s.is(BlockTags.LOGS) && logs.contains(q.asLong())) continue;
                if (markOursAtTarget && y == t && Ground.OURS.contains(s.getBlock())) continue;
                if (Ground.earth(s)) {
                    if (y <= g || o.removeTall) continue;
                    o.tall.set(i);
                    return true;
                }
            }
            o.hard.set(i);
            return true;
        }
        return false;
    }

    /** Columns of a ground slot, chunk by chunk. A fence slot only has the columns of its ring. */
    static List<int[]> columns(Slot s) {
        List<int[]> out = new ArrayList<>();
        boolean ring = s.kind.equals("fence");
        for (int cx = s.x0 >> 4; cx <= s.x1 >> 4; cx++) for (int cz = s.z0 >> 4; cz <= s.z1 >> 4; cz++)
            for (int x = Math.max(s.x0, cx << 4); x <= Math.min(s.x1, (cx << 4) + 15); x++)
                for (int z = Math.max(s.z0, cz << 4); z <= Math.min(s.z1, (cz << 4) + 15); z++)
                    if (!ring || x == s.x0 || x == s.x1 || z == s.z0 || z == s.z1) out.add(new int[]{x, z});
        return out;
    }

    /** Trees and plants above the ground go; the ground itself stays. Returns the blocks changed. */
    static int clear(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, gen(o, x, z) + 1, false)) return 0;
        int n = 0, g = gen(o, x, z);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y > g; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.isAir() || s.hasBlockEntity()) continue;
            lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
            n++;
        }
        return n;
    }

    /** Cuts and fills one column to its target height. */
    static int level(ServerLevel lv, Order o, LongOpenHashSet logs, int x, int z) {
        int t = target(o, x, z);
        if (kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, Math.min(t, gen(o, x, z)) - 12, false)) return 0;
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = Ground.top(lv, x, z); y > t; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (s.isAir() || s.hasBlockEntity()) continue;
            lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
            n++;
        }
        n += fill(lv, x, t, z);
        if (lv.getBlockState(q.set(x, t, z)).is(Blocks.DIRT)) { lv.setBlock(q, Blocks.GRASS_BLOCK.defaultBlockState(), FLAGS); n++; }
        return n;
    }

    private static int fill(ServerLevel lv, int x, int t, int z) {
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int y = t; y >= t - 12; y--) {
            BlockState s = lv.getBlockState(q.set(x, y, z));
            if (!(s.isAir() || s.canBeReplaced()) || s.hasBlockEntity()) break;
            lv.setBlock(q, (y == t ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), FLAGS);
            n++;
        }
        return n;
    }

    /** Road, parking, power yard or fence on one column. gate = cells that open and shut, filled for a fence. */
    static int surface(ServerLevel lv, Order o, LongOpenHashSet logs, Slot s, int x, int z) {
        int t = target(o, x, z);
        if (!inBox(o, x, z) || kept(o, index(o, x, z)) || theirs(lv, o, logs, x, z, t - 4, true)) return 0;
        int n = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        if (!s.kind.equals("fence")) {
            for (int y = Ground.top(lv, x, z); y > t; y--) {
                BlockState was = lv.getBlockState(q.set(x, y, z));
                if (!was.isAir() && !was.hasBlockEntity()) { lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS); n++; }
            }
            n += fill(lv, x, t - 1, z);
        }
        for (var e : pieces(o, s, x, z)) {
            BlockPos at = new BlockPos(x, t + e.getKey(), z);
            BlockState now = lv.getBlockState(at);
            if (now.hasBlockEntity() || now.getBlock() == e.getValue().getBlock()) continue;
            if (e.getKey() > 0 && !Ground.soft(now)) continue;
            lv.setBlock(at, e.getValue(), FLAGS);
            n++;
        }
        return n;
    }

    /** The blocks of a road / parking / power / fence column: height over the target ground -> state. */
    static List<Map.Entry<Integer, BlockState>> pieces(Order o, Slot s, int x, int z) {
        List<Map.Entry<Integer, BlockState>> out = new ArrayList<>(4);
        switch (s.kind) {
            case "road" -> {
                boolean alongZ = s.z1 - s.z0 >= s.x1 - s.x0;
                boolean line = alongZ ? x == (s.x0 + s.x1) / 2 && Math.floorMod(z, 6) < 3 : z == (s.z0 + s.z1) / 2 && Math.floorMod(x, 6) < 3;
                out.add(Map.entry(0, (line ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE).defaultBlockState()));
            }
            case "parking" -> {
                int mid = (s.z0 + s.z1) / 2;
                boolean line = (x - s.x0) % 4 == 0 && Math.abs(z - mid) > 3;
                out.add(Map.entry(0, (line ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState()));
            }
            case "power" -> {
                out.add(Map.entry(0, Blocks.SMOOTH_STONE.defaultBlockState()));
                boolean edge = x == s.x0 || x == s.x1 || z == s.z0 || z == s.z1;
                if (edge && !(z == s.z1 && Math.abs(x - (s.x0 + s.x1) / 2) <= 1)) out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
            }
            case "fence" -> {
                if (gate(o, s, x, z)) {
                    out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
                    out.add(Map.entry(2, Blocks.IRON_BARS.defaultBlockState()));
                } else if (Math.floorMod(x - s.x0 + z - s.z0, 6) == 0) {
                    for (int k = 1; k <= 3; k++) out.add(Map.entry(k, Blocks.ANDESITE_WALL.defaultBlockState()));
                    if (Math.floorMod(x - s.x0 + z - s.z0, 12) == 0) out.add(Map.entry(4, Blocks.LANTERN.defaultBlockState()));
                } else {
                    out.add(Map.entry(1, Blocks.IRON_BARS.defaultBlockState()));
                    out.add(Map.entry(2, Blocks.IRON_BARS.defaultBlockState()));
                }
            }
            default -> {}
        }
        return out;
    }

    /** Gate cells of a fence: where a road crosses the gate side, else its middle. The side is kept in the slot's rot (0 south, then clockwise). */
    static boolean gate(Order o, Slot s, int x, int z) {
        boolean onSide = switch (s.rot) { case 1 -> x == s.x0; case 2 -> z == s.z0; case 3 -> x == s.x1; default -> z == s.z1; };
        if (!onSide) return false;
        boolean alongX = (s.rot & 1) == 0;
        boolean road = false;
        for (Slot r : o.slots) {
            if (!r.kind.equals("road")) continue;
            boolean crosses = alongX ? r.z0 <= z && r.z1 >= z : r.x0 <= x && r.x1 >= x;
            if (!crosses) continue;
            road = true;
            if (alongX ? x >= r.x0 && x <= r.x1 : z >= r.z0 && z <= r.z1) return true;
        }
        return !road && (alongX ? Math.abs(x - (s.x0 + s.x1) / 2) <= 2 : Math.abs(z - (s.z0 + s.z1) / 2) <= 2);
    }

    // ------------------------------------------------------------------ buildings
    /** One cell of a building. footing = dirt under it, placed only where there is nothing. */
    record Cell(BlockPos pos, BlockState want, boolean footing) {}

    private static int phase(BlockState s) {
        Block b = s.getBlock();
        if (s.isAir()) return 0;
        return b instanceof LadderBlock || b instanceof LanternBlock || b instanceof TorchBlock || b instanceof WallSignBlock || b instanceof CarpetBlock
                || b instanceof DoorBlock || b instanceof ButtonBlock || b instanceof LeverBlock ? 2 : 1;
    }

    static List<Cell> cells(Plans.Plan plan, boolean foundation, boolean dock) {
        List<Cell> out = new ArrayList<>();
        for (var e : plan.blocks.entrySet()) {
            boolean low = e.getKey().getY() <= plan.floorY;
            if (low == foundation && !(foundation && e.getValue().isAir())) out.add(new Cell(e.getKey(), e.getValue(), false));
        }
        if (foundation && !dock) {
            Map<BlockPos, Integer> lowest = new HashMap<>();
            for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir()) lowest.merge(e.getKey().atY(0), e.getKey().getY(), Math::min);
            for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++) lowest.merge(new BlockPos(x, 0, z), plan.floorY + 1, Math::min);
            lowest.forEach((col, low) -> {
                if (low > plan.floorY + 1) return;
                for (int y = low - 1; y >= plan.floorY - 5; y--)
                    out.add(new Cell(col.atY(y), (y == plan.floorY ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), true));
            });
        }
        out.sort(Comparator.<Cell>comparingInt(c -> c.pos.getX() >> 4).thenComparingInt(c -> c.pos.getZ() >> 4)
                .thenComparingInt(c -> c.footing ? -1 : phase(c.want))
                .thenComparingInt(c -> c.footing || c.want.isAir() ? -c.pos.getY() : c.pos.getY())
                .thenComparingInt(c -> c.pos.getX()).thenComparingInt(c -> c.pos.getZ()));
        return out;
    }

    /** A number that changes when the building's design changes. */
    static int version(Plans.Plan plan) {
        int h = 0;
        for (var e : plan.blocks.entrySet()) {
            BlockPos q = e.getKey();
            h += (q.getX() * 31 * 31 + (q.getY() - plan.floorY) * 31 + q.getZ()) * 1000003 ^ BuiltInRegistries.BLOCK.getKey(e.getValue().getBlock()).toString().hashCode();
        }
        return h == 0 ? 1 : h;
    }

    /** May the building put something else where this block stands now? */
    static boolean removable(Order o, LongOpenHashSet logs, BlockPos q, BlockState now) {
        if (now.hasBlockEntity()) return false;
        if (Ground.soft(now)) return true;
        if (now.is(BlockTags.LOGS)) return logs.contains(q.asLong());
        int x = q.getX(), z = q.getZ();
        if (!inBox(o, x, z)) return false;
        if (o.claimKind == net.indcomplex.property.Claim.Kind.EXT && q.getY() == o.floorY) return Ground.DECK.contains(now.getBlock());
        if (o.hard.get(index(o, x, z))) return false;
        if (Ground.OURS.contains(now.getBlock())) return q.getY() <= o.floorY;
        if (!Ground.earth(now)) return false;
        return o.removeTall || q.getY() <= gen(o, x, z) || (q.getY() <= target(o, x, z) && !o.tall.get(index(o, x, z)));
    }

    static boolean blocked(ServerLevel lv, Order o, LongOpenHashSet logs, Cell c) {
        if (c.footing || !ChunkGate.has(lv, c.pos)) return false;
        BlockState now = lv.getBlockState(c.pos);
        return now.getBlock() != c.want.getBlock() && !(c.want.isAir() && now.isAir()) && !removable(o, logs, c.pos, now);
    }

    /** Places one cell. Returns true when a block changed. */
    static boolean place(ServerLevel lv, Order o, LongOpenHashSet logs, Cell c) {
        BlockState now = lv.getBlockState(c.pos);
        if (now.getBlock() == c.want.getBlock() || now.hasBlockEntity()) return false;
        if (c.footing ? !(now.isAir() || now.canBeReplaced()) : !removable(o, logs, c.pos, now)) return false;
        if (now.isAir() && c.want.isAir()) return false;
        lv.setBlock(c.pos, c.want, FLAGS);
        return true;
    }

    /** Joins bars, fences and walls once everything stands. */
    static void join(ServerLevel lv, Iterable<BlockPos> at) {
        for (BlockPos q : at) {
            if (!ChunkGate.around(lv, q)) continue;
            BlockState b = lv.getBlockState(q);
            if (!(b.getBlock() instanceof IronBarsBlock || b.getBlock() instanceof FenceBlock || b.getBlock() instanceof WallBlock)) continue;
            BlockState joined = Block.updateFromNeighbourShapes(b, lv, q);
            if (!joined.isAir() && joined != b) lv.setBlock(q, joined, FLAGS);
        }
    }
}
