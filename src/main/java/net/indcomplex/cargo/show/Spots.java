/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.show;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;

/**
 * Where a show piece fits: a driveway for a truck, flat room for a plane, water for a ship. The server asks it for the desk
 * note, the client for where to draw, so both say the same. Reads loaded ground only and changes nothing.
 */
public final class Spots {
    private Spots() {}

    /** The blocks around, so the check can use a made-up ground. */
    public interface Ground {
        boolean solid(int x, int y, int z);
        boolean water(int x, int y, int z);
        boolean loaded(int x, int z);
    }

    public static Ground of(Level lv) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        return new Ground() {
            public boolean solid(int x, int y, int z) { return !lv.getBlockState(m.set(x, y, z)).getCollisionShape(lv, m).isEmpty(); }
            public boolean water(int x, int y, int z) { return lv.getFluidState(m.set(x, y, z)).is(FluidTags.WATER); }
            public boolean loaded(int x, int z) { return lv.hasChunkAt(m.set(x, 64, z)); }
        };
    }

    /** A strip for a truck: its back stands at x/z, it drives in and out along dir. y = the air block above the road. */
    public record Drive(int x, int y, int z, Direction dir, int clear) {}

    /** Shortest strip a truck is shown on, and the longest run it drives. */
    public static final int NEED = 10, LONG = 40;

    /** Flat floor, 3 wide, 5 high of air: how many blocks in a row from x/z along d (starting at step 0). */
    public static int run(Ground g, int x, int y, int z, Direction d, int max) {
        Direction side = d.getClockWise();
        for (int k = 0; k < max; k++) {
            for (int w = -1; w <= 1; w++) {
                int cx = x + d.getStepX() * k + side.getStepX() * w, cz = z + d.getStepZ() * k + side.getStepZ() * w;
                if (!g.loaded(cx, cz) || !g.solid(cx, y - 1, cz)) return k;
                for (int h = 0; h < 5; h++) if (g.solid(cx, y + h, cz) || g.water(cx, y + h, cz)) return k;
            }
        }
        return max;
    }

    /** Is there nothing above the first blocks (a truck is not shown inside a building)? */
    private static boolean openSky(Ground g, Drive d) {
        for (int k = 1; k < NEED; k += 3)
            for (int h = 5; h < 14; h++)
                if (g.solid(d.x + d.dir.getStepX() * k, d.y + h, d.z + d.dir.getStepZ() * k)) return false;
        return true;
    }

    /** The driveway of a Loading Bay: the longest straight strip leading away from it, or null. */
    public static Drive driveway(Ground g, BlockPos bay) {
        Drive best = null;
        for (Direction d : Direction.Plane.HORIZONTAL)
            for (int dy = 0; dy >= -1; dy--) {
                int x = bay.getX() + d.getStepX() * 3, z = bay.getZ() + d.getStepZ() * 3, y = bay.getY() + dy;
                int len = run(g, x, y, z, d, LONG);
                if (len < NEED || (best != null && len <= best.clear)) continue;
                Drive c = new Drive(x, y, z, d, len);
                if (openSky(g, c)) best = c;
            }
        return best;
    }

    /** The air block above the ground at x/z (from a heightmap). */
    public interface Height { int at(int x, int z); }

    /** A strip near a yard, port or airport: the closest to the middle that is long enough. */
    public static Drive strip(Ground g, Height h, int cx, int cz) {
        for (int r = 0; r <= 40; r += 4)
            for (int dx = -r; dx <= r; dx += 4)
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !g.loaded(cx + dx, cz + dz)) continue;
                    int x = cx + dx, z = cz + dz, y = h.at(x, z);
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        int len = run(g, x, y, z, d, LONG);
                        if (len < NEED + 4) continue;
                        Drive c = new Drive(x, y, z, d, len);
                        if (openSky(g, c)) return c;
                    }
                }
        return null;
    }

    /** Flat open room for a plane: its middle, or null. */
    public static BlockPos apron(Ground g, Height h, int cx, int cz) {
        for (int r = 0; r <= 56; r += 7)
            for (int dx = -r; dx <= r; dx += 7)
                for (int dz = -r; dz <= r; dz += 7) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !g.loaded(cx + dx, cz + dz)) continue;
                    int x = cx + dx, z = cz + dz, y = h.at(x, z);
                    if (flat(g, x, y, z, 9)) return new BlockPos(x, y, z);
                }
        return null;
    }

    private static boolean flat(Ground g, int x, int y, int z, int half) {
        for (int dx = -half; dx <= half; dx += 3)
            for (int dz = -half; dz <= half; dz += 3)
                if (!g.loaded(x + dx, z + dz) || !g.solid(x + dx, y - 1, z + dz) || g.solid(x + dx, y + 1, z + dz) || g.solid(x + dx, y + 5, z + dz)) return false;
        return true;
    }

    /**
     * A ship's place: middle of the hull, y = water surface, dir = where the bow points; ahead/astern = open water beyond the
     * hull (for sailing out and in). quay and shed are the land spots the crates go between, null when no land is near.
     */
    public record Berth(double x, int y, double z, Direction dir, int ahead, int astern, BlockPos quay, BlockPos shed) {}

    public static Berth berth(Ground g, Height h, int cx, int cz, int sea, int len, int wid) {
        Berth fallback = null;
        for (int r = 0; r <= 80; r += 4)
            for (int dx = -r; dx <= r; dx += 4)
                for (int dz = -r; dz <= r; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = cx + dx, z = cz + dz;
                    for (Direction axis : new Direction[]{Direction.SOUTH, Direction.EAST}) {
                        if (!hull(g, x, sea, z, axis, len, wid)) continue;
                        Direction side = axis.getClockWise();
                        BlockPos quay = null, shed = null;
                        for (int s = -1; s <= 1 && quay == null; s += 2)
                            for (int d = wid / 2 + 1; d <= wid / 2 + 9; d++) {
                                int qx = x + side.getStepX() * d * s, qz = z + side.getStepZ() * d * s;
                                BlockPos q = land(g, h, qx, qz, sea);
                                if (q == null) continue;
                                quay = q;
                                shed = land(g, h, qx + side.getStepX() * 7 * s, qz + side.getStepZ() * 7 * s, sea);
                                if (shed == null) shed = land(g, h, qx + axis.getStepX() * 7, qz + axis.getStepZ() * 7, sea);
                                break;
                            }
                        int ahead = open(g, x, sea, z, axis, len), astern = open(g, x, sea, z, axis.getOpposite(), len);
                        Direction dir = ahead >= astern ? axis : axis.getOpposite();
                        Berth b = new Berth(x + 0.5, sea, z + 0.5, dir, Math.max(ahead, astern), Math.min(ahead, astern), quay, shed);
                        if (quay != null && shed != null) return b;
                        if (fallback == null) fallback = b;
                    }
                }
        return fallback;
    }

    private static boolean hull(Ground g, int x, int sea, int z, Direction axis, int len, int wid) {
        Direction side = axis.getClockWise();
        for (int a = -len / 2; a <= len / 2; a += 4)
            for (int s = -wid / 2; s <= wid / 2; s += Math.max(1, wid / 2)) {
                int px = x + axis.getStepX() * a + side.getStepX() * s, pz = z + axis.getStepZ() * a + side.getStepZ() * s;
                if (!g.loaded(px, pz) || !g.water(px, sea - 1, pz) || g.solid(px, sea, pz)) return false;
            }
        return true;
    }

    private static int open(Ground g, int x, int sea, int z, Direction d, int len) {
        int n = 0;
        while (n < 48) {
            int px = x + d.getStepX() * (len / 2 + n + 4), pz = z + d.getStepZ() * (len / 2 + n + 4);
            if (!g.loaded(px, pz) || !g.water(px, sea - 1, pz) || g.solid(px, sea, pz)) break;
            n += 4;
        }
        return n;
    }

    private static BlockPos land(Ground g, Height h, int x, int z, int sea) {
        if (!g.loaded(x, z)) return null;
        int y = h.at(x, z);
        return y >= sea && y <= sea + 5 && g.solid(x, y - 1, z) ? new BlockPos(x, y, z) : null;
    }
}
