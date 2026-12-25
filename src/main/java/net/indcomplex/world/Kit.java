/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;

/** Reusable industrial pieces. All coordinates local to the Canvas; y=0 is the floor layer. */
final class Kit {
    private Kit() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    // ------------------------------------------------------------- ground
    /** Level and pave a rectangle (foundation + floor y=0). */
    static void pad(Canvas c, int x1, int z1, int x2, int z2, BlockState... surf) {
        c.foundation(x1, z1, x2, z2, B.DIRT, 90);
        c.fillPick(x1, 0, z1, x2, 0, z2, surf);
    }
    static void road(Canvas c, int x1, int z1, int x2, int z2, boolean alongX) {
        c.fill(x1, 0, z1, x2, 0, z2, B.CBK);
        int cx = (x1 + x2) / 2, cz = (z1 + z2) / 2;
        if (alongX) { for (int x = x1 + 1; x <= x2 - 1; x += 4) c.fill(x, 0, cz, x + 1, 0, cz, B.CY); c.fill(x1, 0, z1, x2, 0, z1, B.CLG); c.fill(x1, 0, z2, x2, 0, z2, B.CLG); }
        else { for (int z = z1 + 1; z <= z2 - 1; z += 4) c.fill(cx, 0, z, cx, 0, z + 1, B.CY); c.fill(x1, 0, z1, x1, 0, z2, B.CLG); c.fill(x2, 0, z1, x2, 0, z2, B.CLG); }
    }
    static void hazardEdge(Canvas c, int x1, int z1, int x2, int z2, int y) {
        c.shape(x1, y, z1, x2, y, z2, (x, yy, z) -> ((x + z) & 1) == 0 ? B.CY : B.CBK);
    }
    static BlockState railX() { return Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST); }
    static void railLineX(Canvas c, int x1, int x2, int y, int z) {
        for (int x = x1; x <= x2; x++) { c.set(x, y - 1, z, (x & 1) == 0 ? B.DEEP_BR : B.GRAVEL); c.set(x, y, z, railX()); }
    }
    static void railLineZ(Canvas c, int z1, int z2, int y, int x) {
        for (int z = z1; z <= z2; z++) { c.set(x, y - 1, z, (z & 1) == 0 ? B.DEEP_BR : B.GRAVEL); c.set(x, y, z, Blocks.RAIL.defaultBlockState()); }
    }

    // ------------------------------------------------------------- posts, lamps, fences
    static void lamp(Canvas c, int x, int z, int h) {
        street((p, s) -> c.set(x, 1 + p.getY(), z, s), BlockPos.ZERO);
    }
    /** The mod street light, shortened to 5 high: block light falls 1 per block, so a 7-high head lit only the cell under it (measured). */
    static void street(java.util.function.BiConsumer<BlockPos, net.minecraft.world.level.block.state.BlockState> set, BlockPos base) {
        Lamps.street((p, s) -> { int y = p.getY(); if (y >= 3 && y < 5) return; set.accept(y >= 5 ? p.below(2) : p, s); }, base, Direction.NORTH);
    }
    static void fence(Canvas c, int x1, int z1, int x2, int z2, int h, int gapX1, int gapX2, boolean gapSouth) {
        for (int x = x1; x <= x2; x++) for (int z : new int[]{z1, z2}) {
            if (gapSouth && z == z2 && x >= gapX1 && x <= gapX2) continue;
            c.fill(x, 1, z, x, h, z, ((x - x1) % 6 == 0) ? B.DEEP_WALL : B.IRON_BARS);
        }
        for (int z = z1; z <= z2; z++) for (int x : new int[]{x1, x2}) c.fill(x, 1, z, x, h, z, ((z - z1) % 6 == 0) ? B.DEEP_WALL : B.IRON_BARS);
        // top rail
        c.fill(x1, h + 1, z1, x2, h + 1, z1, B.DEEP_WALL.setValue(WallBlock.UP, true));
    }
    static void fenceBox(Canvas c, int x1, int z1, int x2, int z2, int h) {
        c.walls(x1, 1, z1, x2, h, z2, B.IRON_BARS);
        for (int x : new int[]{x1, x2}) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, h + 1, z, B.DEEP_WALL);
    }
    static void barrel(Canvas c, int x, int y, int z) { c.set(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP)); }
    static void crate(Canvas c, int x, int y, int z) { c.set(x, y, z, Blocks.SPRUCE_PLANKS.defaultBlockState()); }
    /** Noisy mound of mixed blocks. */
    static void pile(Canvas c, int cx, int cz, double r, double h, int salt, BlockState... mix) {
        int ri = (int) Math.ceil(r) + 1;
        c.shape(cx - ri, 1, cz - ri, cx + ri, (int) h + 3, cz + ri, (x, y, z) -> {
            double d = Canvas.dist(x - cx, z - cz) / r;
            if (d >= 1) return null;
            double ht = h * Math.pow(1 - d, 1.15) * (0.7 + 0.6 * c.noise(x, z, 4.0, salt));
            return y <= ht ? c.pick(x, y, z, mix) : null; });
    }

    // ------------------------------------------------------------- tall round things
    /** Banded chimney with ladder and smoking campfire. */
    static void chimney(Canvas c, int cx, int cz, double r, int h, BlockState a, BlockState b, int band, boolean smoke) {
        int ri = (int) Math.ceil(r);
        c.cyl(cx, cz, r + 1.2, 1, 2, B.CG);
        c.hollowCyl(cx, cz, r + 1.2, 3, 3, B.CLG, B.CLG);
        c.tubeFn(cx, cz, r, 3, h, (x, y, z) -> {
            if (y >= h - 1) return B.CBK;
            return ((y - 3) / band) % 2 == 0 ? a : b; });
        // taper: ring at the top
        c.tube(cx, cz, r + 1, h - 1, h - 1, B.CG);
        c.cyl(cx, cz, r - 1, h - 3, h - 3, B.CBK);
        if (smoke) c.set(cx, h - 2, cz, B.CAMPFIRE);
        // service ladder + platform rings
        c.ladder(cx, 2, h - 3, cz + ri + 1, S);
        for (int y = 14; y < h - 4; y += 14) c.tube(cx, cz, r + 1, y, y, B.IRON_BARS);
        c.set(cx, h - 3, cz + ri + 2, B.IRON_BARS);
    }
    static void tank(Canvas c, int cx, int cz, double r, int y1, int h, BlockState wall, BlockState cap) {
        c.hollowCyl(cx, cz, r, y1, y1 + h, wall, B.AIR);
        c.cyl(cx, cz, r, y1, y1, cap);
        c.cyl(cx, cz, r, y1 + h, y1 + h, cap);
        c.dome(cx, y1 + h, cz, r, cap);
        c.ladder(cx, y1, y1 + h, cz + (int) Math.ceil(r) + 1, S);
    }
    static void sphereTank(Canvas c, int cx, int cz, int r, int legH, BlockState shell, BlockState band) {
        int cy = legH + r;
        c.shape(cx - r - 1, cy - r - 1, cz - r - 1, cx + r + 1, cy + r + 1, cz + r + 1, (x, y, z) -> {
            double d = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy) + (z - cz) * (z - cz));
            if (d > r + 0.4 || d <= r - 0.9) return null;
            return Math.abs(y - cy) <= 0 ? band : shell; });
        for (int sx : new int[]{-1, 1}) for (int sz : new int[]{-1, 1}) {
            int lx = cx + sx * (int) Math.round(r * 0.72), lz = cz + sz * (int) Math.round(r * 0.72);
            c.fill(lx, 1, lz, lx, cy - (int) Math.round(r * 0.55), lz, B.IRON);
        }
        c.cyl(cx, cz, r * 0.7, 1, 1, B.CG);
        c.ladder(cx, 1, legH + 1, cz + r + 1, S);
        c.set(cx, cy + r + 1, cz, B.LIGHTNING_ROD);
    }
    /** Cooling tower (hyperbolic-ish). */
    static void coolingTower(Canvas c, int cx, int cz, double rBase, double rWaist, int h, BlockState wall) {
        for (int y = 1; y <= h; y++) {
            double t = (double) y / h;
            double r = rWaist + (rBase - rWaist) * Math.pow(Math.abs(1 - 2 * Math.min(1, t * 1.15)), 2) * (t < 0.87 ? 1 : 0.8);
            c.tube(cx, cz, r, y, y, y % 8 == 0 ? B.CG : wall);
        }
        c.tube(cx, cz, rBase + 1, 1, 1, B.CG);
    }

    // ------------------------------------------------------------- buildings
    /** Hall shell: walls with a base course, pilasters, window band, floor; no roof. */
    static void hall(Canvas c, int x1, int z1, int x2, int z2, int h, BlockState wall, BlockState base, BlockState pilaster, BlockState window, int winY1, int winY2) {
        c.clear(x1 + 1, 1, z1 + 1, x2 - 1, 2, z2 - 1);                          // no plants left standing where the floor goes (they dropped as items)
        c.fill(x1, 0, z1, x2, 0, z2, B.AND_P);
        c.walls(x1, 1, z1, x2, h, z2, wall);
        c.walls(x1, 1, z1, x2, 2, z2, base);
        for (int x = x1; x <= x2; x += 6) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, h, z, pilaster);
        for (int z = z1; z <= z2; z += 6) for (int x : new int[]{x1, x2}) c.fill(x, 1, z, x, h, z, pilaster);
        for (int x : new int[]{x1, x2}) for (int z : new int[]{z1, z2}) c.fill(x, 1, z, x, h, z, pilaster);
        if (window != null) {
            for (int x = x1 + 1; x < x2; x++) for (int z : new int[]{z1, z2}) if ((x - x1) % 6 != 0) c.fill(x, winY1, z, x, winY2, z, window);
            for (int z = z1 + 1; z < z2; z++) for (int x : new int[]{x1, x2}) if ((z - z1) % 6 != 0) c.fill(x, winY1, z, x, winY2, z, window);
        }
    }
    /** Gable roof, ridge along x. Stairs rise toward the ridge. Gable ends filled with endWall. */
    static void gableX(Canvas c, int x1, int z1, int x2, int z2, int y, Block stair, BlockState ridge, BlockState endWall, BlockState under) {
        int half = (z2 - z1) / 2;
        for (int k = 0; k <= half; k++) {
            int zn = z1 + k, zs = z2 - k;
            if (zn >= zs) { c.fill(x1 - 1, y + k, zn, x2 + 1, y + k, zs, ridge); break; }
            c.shape(x1 - 1, y + k, zn, x2 + 1, y + k, zn, (x, yy, z) -> stair.defaultBlockState().setValue(StairBlock.FACING, S));
            c.shape(x1 - 1, y + k, zs, x2 + 1, y + k, zs, (x, yy, z) -> stair.defaultBlockState().setValue(StairBlock.FACING, N));
            if (zn + 1 <= zs - 1) {
                c.fill(x1, y + k, zn + 1, x1, y + k, zs - 1, endWall);
                c.fill(x2, y + k, zn + 1, x2, y + k, zs - 1, endWall);
                if (under != null) c.fill(x1 + 1, y + k - 1, zn, x2 - 1, y + k - 1, zn, under); // eave course
            }
        }
        // ceiling hides the underside of the ridge area? leave open (exposed roof)
    }
    /** Sawtooth / flat roof slab with parapet. */
    static void flatRoof(Canvas c, int x1, int z1, int x2, int z2, int y, BlockState slab, BlockState parapet) {
        c.fill(x1, y, z1, x2, y, z2, slab);
        c.walls(x1, y + 1, z1, x2, y + 1, z2, parapet);
    }
    /** Open big door frame cut into a wall at z (south/north wall), x range, with yellow trim. */
    static void bigDoorZ(Canvas c, int xa, int xb, int z, int h) {
        c.clear(xa, 1, z, xb, h, z);
        c.fill(xa - 1, 1, z, xa - 1, h + 1, z, B.CY); c.fill(xb + 1, 1, z, xb + 1, h + 1, z, B.CY); c.fill(xa - 1, h + 1, z, xb + 1, h + 1, z, B.CY);
        c.fill(xa, 0, z, xb, 0, z, B.CLG);
    }
    static void bigDoorX(Canvas c, int za, int zb, int x, int h) {
        c.clear(x, 1, za, x, h, zb);
        c.fill(x, 1, za - 1, x, h + 1, za - 1, B.CY); c.fill(x, 1, zb + 1, x, h + 1, zb + 1, B.CY); c.fill(x, h + 1, za - 1, x, h + 1, zb + 1, B.CY);
        c.fill(x, 0, za, x, 0, zb, B.CLG);
    }

    // ------------------------------------------------------------- pipes, catwalks
    static void pipe(Canvas c, int x1, int y1, int z1, int x2, int y2, int z2, BlockState pipe, BlockState joint) {
        int n = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(y2 - y1), Math.abs(z2 - z1)));
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : (double) i / n;
            c.set((int) Math.round(x1 + (x2 - x1) * t), (int) Math.round(y1 + (y2 - y1) * t), (int) Math.round(z1 + (z2 - z1) * t), i % 6 == 3 ? joint : pipe);
        }
    }
    /** Pipe rack: columns every 'step', beam at y, three pipes on top, running along x. */
    static void pipeRackX(Canvas c, int x1, int x2, int z, int y, int step) {
        for (int x = x1; x <= x2; x += step) {
            c.fill(x, 1, z - 2, x, y, z - 2, B.IRON); c.fill(x, 1, z + 2, x, y, z + 2, B.IRON);
            c.fill(x, y, z - 2, x, y, z + 2, B.IRON);
        }
        c.fill(x1, y + 1, z - 1, x2, y + 1, z - 1, B.WEA_COPPER);
        c.fill(x1, y + 1, z, x2, y + 1, z, B.CLG);
        c.fill(x1, y + 1, z + 1, x2, y + 1, z + 1, B.CR);
        for (int x = x1 + 3; x <= x2; x += 9) { c.fill(x, y + 1, z - 1, x, y + 1, z + 1, B.IRON); }
        c.fill(x1, y, z - 2, x2, y, z - 2, B.IRON); c.fill(x1, y, z + 2, x2, y, z + 2, B.IRON);
    }
    static void pipeRackZ(Canvas c, int z1, int z2, int x, int y, int step) {
        for (int z = z1; z <= z2; z += step) {
            c.fill(x - 2, 1, z, x - 2, y, z, B.IRON); c.fill(x + 2, 1, z, x + 2, y, z, B.IRON);
            c.fill(x - 2, y, z, x + 2, y, z, B.IRON);
        }
        c.fill(x - 1, y + 1, z1, x - 1, y + 1, z2, B.WEA_COPPER);
        c.fill(x, y + 1, z1, x, y + 1, z2, B.CLG);
        c.fill(x + 1, y + 1, z1, x + 1, y + 1, z2, B.CR);
        c.fill(x - 2, y, z1, x - 2, y, z2, B.IRON); c.fill(x + 2, y, z1, x + 2, y, z2, B.IRON);
    }
    /** Round catwalk ring with railing. */
    static void ringWalk(Canvas c, int cx, int cz, double r, int y) {
        c.tube(cx, cz, r, y, y, B.SMOOTH);
        c.tube(cx, cz, r + 1, y, y, B.SMOOTH);
        c.tube(cx, cz, r + 1, y + 1, y + 1, B.IRON_BARS);
    }
    /** Steel lattice tower: four corner legs with cross braces. */
    static void lattice(Canvas c, int x, int z, int w, int h, BlockState leg, BlockState brace) {
        for (int dx : new int[]{0, w}) for (int dz : new int[]{0, w}) c.fill(x + dx, 1, z + dz, x + dx, h, z + dz, leg);
        for (int y = 3; y <= h; y += 4) {
            c.fill(x, y, z, x + w, y, z, brace); c.fill(x, y, z + w, x + w, y, z + w, brace);
            c.fill(x, y, z, x, y, z + w, brace); c.fill(x + w, y, z, x + w, y, z + w, brace);
            c.line(x, y - 3, z, x + w, y, z, brace); c.line(x + w, y - 3, z + w, x, y, z + w, brace);
            c.line(x, y - 3, z + w, x, y, z, brace); c.line(x + w, y - 3, z, x + w, y, z + w, brace);
        }
    }
    /** Bridge crane inside a hall: rails along x at both z sides, a yellow bridge across, trolley + hook. */
    static void bridgeCrane(Canvas c, int x1, int x2, int zA, int zB, int y, int bridgeX) {
        c.fill(x1, y, zA, x2, y, zA, B.IRON); c.fill(x1, y, zB, x2, y, zB, B.IRON);
        c.fill(bridgeX, y + 1, zA, bridgeX + 2, y + 1, zB, B.CY);
        c.fill(bridgeX, y + 2, zA, bridgeX + 2, y + 2, zA, B.CBK); c.fill(bridgeX, y + 2, zB, bridgeX + 2, y + 2, zB, B.CBK);
        int mid = (zA + zB) / 2;
        c.fill(bridgeX, y + 2, mid - 1, bridgeX + 2, y + 3, mid + 1, B.CBK);
        c.set(bridgeX + 1, y + 4, mid, B.CY);
        c.fill(bridgeX + 1, y - 4, mid, bridgeX + 1, y, mid, B.CHAIN);
        c.set(bridgeX + 1, y - 5, mid, B.IRON);
    }
    static void ladleLava(Canvas c, int x, int z, int w, int d) {
        c.fill(x, 1, z, x + w - 1, 3, z + d - 1, B.CBK);
        c.fill(x + 1, 3, z + 1, x + w - 2, 3, z + d - 2, B.LAVA);
        c.fill(x, 4, z, x + w - 1, 4, z, B.IRON_BARS);
    }
    static void tree(Canvas c, int x, int z, int h) {
        BlockState log = Blocks.OAK_LOG.defaultBlockState(), lf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        c.fill(x, 1, z, x, h, z, log);
        c.sphere(x, h, z, 2.6, lf, false);
        c.set(x, h, z, log);
    }
    static void bush(Canvas c, int x, int z) {
        c.fill(x, 1, z, x, 1, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
    }
    static void flowers(Canvas c, int x1, int z1, int x2, int z2) {
        c.fill(x1, 0, z1, x2, 0, z2, B.GRASS);
        c.shape(x1, 1, z1, x2, 1, z2, (x, y, z) -> {
            int h = c.hash(x, 7, z) % 9;
            return switch (h) { case 0 -> Blocks.POPPY.defaultBlockState(); case 1 -> Blocks.DANDELION.defaultBlockState(); case 2 -> Blocks.CORNFLOWER.defaultBlockState();
                case 3 -> Blocks.SHORT_GRASS.defaultBlockState(); case 4 -> Blocks.AZURE_BLUET.defaultBlockState(); default -> null; }; });
    }
}
