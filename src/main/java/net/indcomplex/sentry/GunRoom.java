/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 043: the cells a gun turret fills and whether they are free. A turret only ever goes into air, plants and snow; it never moves a block. */
public final class GunRoom {
    private GunRoom() {}

    /** Shapes of the cells round the turret's own block, in pixels from the middle of the ring; r = cells to each side. */
    public enum Form implements StringRepresentable {
        FIFTY("fifty", 1, 3, 0, new double[][]{{-15, 0, -15, 15, 6, 15}, {-20, 6, -14, 20, 30, 14}, {-14, 6, -20, 14, 30, 20}, {-17, 6, -17, 17, 30, 17}, {-14, 30, -14, 14, 38, 14}, {-13, 38, -13, 13, 47, 13}}),
        RAISED("raised", 1, 4, 16, FIFTY.box),
        FIVE("five", 2, 4, 0, new double[][]{{-39, 0, -39, 39, .9, 39}, {-22, .8, -22, 22, 9, 22}, {23, .8, -7, 32, 8.2, 3}, {-27, 9, -27, 27, 18, 27}, {-36, 18, -20, 36, 50, 20}, {-20, 18, -36, 20, 50, 36}, {-30, 18, -30, 30, 50, 30},
                {-26, 50, -26, 26, 58, 26}, {-20, 58, -20, 20, 64, 20}});
        final String id; public final int r, h; final int lift; final double[][] box;
        private VoxelShape[] cells;
        Form(String id, int r, int h, int lift, double[][] box) { this.id = id; this.r = r; this.h = h; this.lift = lift; this.box = box; }
        @Override public String getSerializedName() { return id; }
        /** Shape of the cell x, y, z away from the turret's own block; empty = the turret does not touch it. */
        public VoxelShape cell(int x, int y, int z) {
            if (Math.abs(x) > r || Math.abs(z) > r || y < 0 || y >= h) return Shapes.empty();
            if (cells == null) {
                int w = 2 * r + 1;
                VoxelShape[] a = new VoxelShape[w * w * h];
                for (int i = 0; i < a.length; i++) a[i] = make(i % w - r, i / w / w, i / w % w - r);
                cells = a;
            }
            int w = 2 * r + 1;
            return cells[(y * w + z + r) * w + x + r];
        }
        private VoxelShape make(int x, int y, int z) {
            VoxelShape s = lift > 0 && x == 0 && y == 0 && z == 0 ? Shapes.box(.02, 0, .02, .98, 1, .98) : Shapes.empty();
            for (double[] b : box) {
                double x0 = cut(b[0], x, .5), x1 = cut(b[3], x, .5), y0 = cut(b[1] + lift, y, 0), y1 = cut(b[4] + lift, y, 0), z0 = cut(b[2], z, .5), z1 = cut(b[5], z, .5);
                if (x1 - x0 > .01 && y1 - y0 > .01 && z1 - z0 > .01) s = Shapes.or(s, Shapes.box(x0, y0, z0, x1, y1, z1));
            }
            return s.optimize();
        }
        private static double cut(double px, int cell, double mid) { return Math.max(0, Math.min(1, px / 16 + mid - cell)); }
        List<BlockPos> cells(BlockPos core) {
            List<BlockPos> out = new ArrayList<>();
            for (int y = 0; y < h; y++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++)
                if ((x != 0 || y != 0 || z != 0) && !cell(x, y, z).isEmpty()) out.add(core.offset(x, y, z));
            return out;
        }
        AABB bounds(BlockPos core) { return new AABB(core.getX() - r, core.getY(), core.getZ() - r, core.getX() + r + 1, core.getY() + h, core.getZ() + r + 1); }
    }

    public static Form form(Sentry.Kind k, GunFit f) { return !k.gun() || f == GunFit.SMALL ? null : k.isFive() ? Form.FIVE : f == GunFit.RAISED ? Form.RAISED : Form.FIFTY; }

    /** Why the full 5-inch turret cannot stand with its middle on this cell; "" = it can. The mount pages ask this before they take money. */
    public static String five(ServerLevel lv, BlockPos core, UUID owner) { return why(lv, core, Form.FIVE, owner, true); }

    static String why(Level lv, BlockPos core, Form f, UUID owner, boolean bodies) {
        String size = (2 * f.r + 1) + " x " + (2 * f.r + 1) + " blocks, " + f.h + " high";
        for (BlockPos q : f.cells(core)) {
            if (!lv.isLoaded(q)) return "Too far away";
            BlockState s = lv.getBlockState(q);
            if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return "It needs " + size + " free";
        }
        for (int x = -f.r; x <= f.r; x++) for (int z = -f.r; z <= f.r; z++) for (int y = 1; y <= 2; y++) {   // never on top of a way up
            BlockState s = lv.getBlockState(core.offset(x, -y, z));
            if (s.is(BlockTags.CLIMBABLE) || s.getBlock() instanceof TrapDoorBlock) return "It would close a ladder or hatch";
        }
        for (int x = -f.r - 1; x <= f.r + 1; x++) for (int z = -f.r - 1; z <= f.r + 1; z++) if (Math.abs(x) > f.r != Math.abs(z) > f.r) for (int y = -1; y <= 1; y++) {   // nor right in front of a door
            BlockState s = lv.getBlockState(core.offset(x, y, z));
            if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock) return "It would close the way through a door";
        }
        if (f == Form.FIVE) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            BlockPos q = core.offset(x, -1, z);
            BlockState s = lv.getBlockState(q);
            boolean flat = s.isFaceSturdy(lv, q, Direction.UP), deep = lv.getBlockState(q.below()).isFaceSturdy(lv, q.below(), Direction.UP);
            if (!flat || !deep && s.getDestroySpeed(lv, q) >= 0 && s.getDestroySpeed(lv, q) < 1.5f) return "It needs solid ground or a strong roof (stone, concrete, steel) under its middle 3 x 3 blocks";
        }
        if (lv instanceof ServerLevel sl) {
            if (lv.dimension() == Level.OVERWORLD) {
                PropertyData pd = PropertyData.get(sl.getServer().overworld());
                Claim mine = pd.claimAt(core.getX(), core.getZ());
                for (int x = -f.r; x <= f.r; x++) for (int z = -f.r; z <= f.r; z++) {
                    Claim c = pd.claimAt(core.getX() + x, core.getZ() + z);
                    if (c == null ? mine != null : c != mine && (owner == null || !c.isMember(owner))) return c == null ? "It would stand partly outside your land" : "It would stand partly on other land";
                }
            }
            if (bodies) for (Entity e : sl.getEntities((Entity) null, f.bounds(core), x -> !x.isSpectator() && (x instanceof LivingEntity || x.isPickable() || x.canBeCollidedWith())))
                return "Somebody or something stands in the way. It needs " + size;
            if (onPost(sl, core, f, owner)) return POST;
        }
        return "";
    }

    static final String POST = "A guard post or weapon spot is beside it";
    private static boolean onPost(ServerLevel lv, BlockPos core, Form f, UUID owner) {
        if (owner == null || lv.dimension() != Level.OVERWORLD || !net.indcomplex.milbase.MilBase.on()) return false;
        var site = net.indcomplex.garrison.GuardSites.at(lv.getServer(), owner, core);
        if (site == null) return false;
        AABB b = f.bounds(core);
        for (var s : net.indcomplex.milbase.BaseSpots.of(lv.getServer(), site)) if (!s.at().equals(core) && b.contains(s.at().getCenter())) return true;
        return false;
    }
    /** How many cells a device reaches out to each side of its own block; 0 = it is one block. */
    public static int side(Level lv, BlockPos p) {
        BlockState s = lv.getBlockState(p);
        Form f = s.getBlock() instanceof SentryBlock b ? form(b.kind, s.getValue(SentryBlock.FIT)) : null;
        return f == null ? 0 : f.r;
    }
    /** How a turret's block is put back by a repair: small, it takes its room again by itself. */
    public static BlockState repaired(BlockState s) { return s.getBlock() instanceof SentryBlock ? s.setValue(SentryBlock.FIT, GunFit.SMALL) : s; }

    static void build(ServerLevel lv, BlockPos core, Form f) {
        BlockState me = lv.getBlockState(core);
        for (BlockPos q : f.cells(core)) lv.setBlock(q, GunPart.state(f, q.subtract(core)), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        lv.setBlock(core, me.setValue(SentryBlock.FIT, f == Form.RAISED ? GunFit.RAISED : GunFit.FULL), 3);
    }
    /** Takes away the cells of a turret whose own block is gone. */
    static void clear(Level lv, BlockPos core, Form f) {
        for (BlockPos q : f.cells(core)) if (lv.getBlockState(q) == GunPart.state(f, q.subtract(core))) lv.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
    }
}
