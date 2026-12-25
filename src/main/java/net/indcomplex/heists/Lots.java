/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.*;

/** Finds a flat natural lot near a settlement centre, facing the road (or the centre). */
public final class Lots {
    private Lots() {}
    public record Lot(int wx, int wz, int baseY, Direction front, BoundingBox box) {}

    static boolean passable(BlockState s) {
        Block b = s.getBlock();
        return s.isAir() || b instanceof BushBlock || b instanceof LeavesBlock || s.is(BlockTags.LOGS) || b instanceof SnowLayerBlock || b instanceof VineBlock
                || b instanceof CactusBlock || b instanceof SugarCaneBlock || b instanceof BambooStalkBlock || b instanceof BambooSaplingBlock || b instanceof MushroomBlock;
    }
    static boolean natural(BlockState s) {
        Block b = s.getBlock();
        if (!s.getFluidState().isEmpty()) return false;
        if (b.builtInRegistryHolder().key().location().getNamespace().equals("indcomplex")) return false;
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || b == Blocks.SANDSTONE || b == Blocks.RED_SANDSTONE
                || b == Blocks.SNOW_BLOCK || b == Blocks.GRAVEL || b == Blocks.CLAY || b == Blocks.MUD || b == Blocks.COARSE_DIRT || b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL
                || b == Blocks.MYCELIUM || b == Blocks.MOSS_BLOCK || b == Blocks.TUFF || b == Blocks.CALCITE;
    }
    /** y of the natural top block at (x,z), MIN_VALUE if water/built, MAX_VALUE if built but dry (paving etc.). */
    static int ground(ServerLevel lv, int x, int z, boolean[] built) {
        int y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, y, z);
        for (int g = 0; g < 40 && y > lv.getMinBuildHeight() + 2; g++) {
            m.setY(y);
            BlockState s = lv.getBlockState(m);
            if (!s.getFluidState().isEmpty()) return Integer.MIN_VALUE;
            if (passable(s)) { y--; continue; }
            if (natural(s)) return y;
            if (built != null) built[0] = true;
            return Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    /** Median ground y of a rectangle, or Integer.MIN_VALUE if any column is unsuitable or the slope exceeds maxSlope. */
    static int checkRect(ServerLevel lv, int x1, int z1, int x2, int z2, int maxSlope, Map<Long, Integer> cache) {
        int[] ys = new int[((x2 - x1) / 4 + 2) * ((z2 - z1) / 4 + 2) + 4];
        int n = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = x1; x <= x2 + 3; x += 4) for (int z = z1; z <= z2 + 3; z += 4) {
            int xx = Math.min(x, x2), zz = Math.min(z, z2);
            long key = BlockPos.asLong(xx, 0, zz);
            Integer g = cache.get(key);
            if (g == null) { g = ground(lv, xx, zz, null); cache.put(key, g); }
            if (g == Integer.MIN_VALUE) return Integer.MIN_VALUE;
            ys[n++] = g; lo = Math.min(lo, g); hi = Math.max(hi, g);
        }
        if (hi - lo > maxSlope) return Integer.MIN_VALUE;
        int[] a = Arrays.copyOf(ys, n); Arrays.sort(a);
        return a[n / 2];
    }

    static boolean blocked(BoundingBox b, BoundingBox own, List<BoundingBox> claimed) {
        for (BoundingBox r : Hooks.reservedAreas) {
            if (own != null && r.minX() == own.minX() && r.minZ() == own.minZ() && r.maxX() == own.maxX() && r.maxZ() == own.maxZ()) continue;
            if (r.intersects(b)) return true;
        }
        for (BoundingBox r : claimed) if (r.intersects(b)) return true;
        return false;
    }

    /** Nearest lot of w x d (world, unrotated) around centre within maxR; ownBox = the settlement's own reserved box, ignored. */
    public static Lot find(ServerLevel lv, BlockPos centre, int w, int d, int minR, int maxR, List<BoundingBox> claimed, int maxSlope) {
        return find(lv, centre, w, d, minR, maxR, claimed, maxSlope, true);
    }

    static boolean edgeOk(ServerLevel lv, int x1, int z1, int x2, int z2, int y, Map<Long, Integer> cache) {
        for (int ring = 7; ring <= 15; ring += 8)
            for (int x = x1 - ring; x <= x2 + ring; x += 6) for (int z = z1 - ring; z <= z2 + ring; z += 6) {
                if (x > x1 - ring && x < x2 + ring && z > z1 - ring && z < z2 + ring) continue;   // ring only
                boolean[] built = {false};
                int g = ground(lv, x, z, built);
                if (g == Integer.MIN_VALUE) { if (!built[0]) return false; continue; }   // water / unreadable = shore
                if (Math.abs(g - y) > 8) return false;                                    // sheer drop or wall
            }
        return true;
    }

    /** Heist and oil sites: never on ground the mod is going to use later (core/Planned). */
    public static Lot find(ServerLevel lv, BlockPos centre, int w, int d, int minR, int maxR, List<BoundingBox> claimed, int maxSlope, boolean edge) {
        return search(lv, centre, w, d, minR, maxR, claimed, maxSlope, edge, true);
    }

    /** The same search without the planned footprints (pharma lots). */
    public static Lot findAnywhere(ServerLevel lv, BlockPos centre, int w, int d, int minR, int maxR, List<BoundingBox> claimed, int maxSlope, boolean edge) {
        return search(lv, centre, w, d, minR, maxR, claimed, maxSlope, edge, false);
    }

    private static Lot search(ServerLevel lv, BlockPos centre, int w, int d, int minR, int maxR, List<BoundingBox> claimed, int maxSlope, boolean edge, boolean planned) {
        BoundingBox own = null;
        for (BoundingBox r : Hooks.reservedAreas) if (r.isInside(centre)) { if (own == null || r.getXSpan() < own.getXSpan()) own = r; }
        List<int[]> pts = new ArrayList<>();
        for (int dx = -maxR; dx <= maxR; dx += 4) for (int dz = -maxR; dz <= maxR; dz += 4) {
            double r = Math.sqrt((double) dx * dx + dz * dz);
            if (r < minR || r > maxR) continue;
            pts.add(new int[]{dx, dz, (int) (r * 100)});
        }
        pts.sort(Comparator.comparingInt(p -> p[2]));
        Map<Long, Integer> cache = new HashMap<>();
        for (int[] p : pts) {
            int x1 = centre.getX() + p[0] - w / 2, z1 = centre.getZ() + p[1] - d / 2, x2 = x1 + w - 1, z2 = z1 + d - 1;
            BoundingBox box = new BoundingBox(x1 - 2, lv.getMinBuildHeight(), z1 - 2, x2 + 2, lv.getMaxBuildHeight() - 1, z2 + 2);
            if (blocked(box, own, claimed) || net.indcomplex.core.Hooks.claimed.test(box)) continue;
            if (planned && net.indcomplex.core.Planned.hits(lv, box, centre) || net.indcomplex.core.Planned.taken(lv, box)) continue;
            int y = checkRect(lv, x1, z1, x2, z2, maxSlope, cache);
            if (y == Integer.MIN_VALUE) continue;
            int sea = net.indcomplex.core.ChunkGate.sea(lv);
            if (y < sea && centre.getY() > sea + 1) continue;   // the dry bed of a harbour basin that is flooded later
            if (edge && !edgeOk(lv, x1, z1, x2, z2, y, cache)) continue;
            return new Lot(x1, z1, y, front(lv, x1, z1, x2, z2, centre), new BoundingBox(x1, y - 8, z1, x2, y + 40, z2));
        }
        return null;
    }

    /** Side with the most paving next to it, else the side facing the centre. */
    static Direction front(ServerLevel lv, int x1, int z1, int x2, int z2, BlockPos centre) {
        int best = -1; Direction bd = null;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int n = 0;
            if (dir.getAxis() == Direction.Axis.Z) {
                int z = dir == Direction.SOUTH ? z2 + 3 : z1 - 3;
                for (int x = x1; x <= x2; x += 3) { boolean[] b = {false}; ground(lv, x, z, b); if (b[0]) n++; }
            } else {
                int x = dir == Direction.EAST ? x2 + 3 : x1 - 3;
                for (int z = z1; z <= z2; z += 3) { boolean[] b = {false}; ground(lv, x, z, b); if (b[0]) n++; }
            }
            if (n > best) { best = n; bd = dir; }
        }
        if (best >= 2) return bd;
        double dx = centre.getX() - (x1 + x2) / 2.0, dz = centre.getZ() - (z1 + z2) / 2.0;
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }

    public static Rotation rotFor(Direction front) {
        return switch (front) { case SOUTH -> Rotation.NONE; case WEST -> Rotation.CLOCKWISE_90; case NORTH -> Rotation.CLOCKWISE_180; default -> Rotation.COUNTERCLOCKWISE_90; };
    }
}
