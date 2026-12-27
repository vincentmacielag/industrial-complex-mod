/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class AirBigBlock extends HorizontalDirectionalBlock implements EntityBlock, AirTypes.ManyCells {
    public enum What { ARRAY(3, 4, 10), BATTERY(3, 4, 11), STOLB_RADAR(3, 4, 10), STOLB(3, 4, 11), STATION(2, 2, 1), WALL(13, 6, 1), CHAIR(1, 1, 1), CABINET(1, 2, 1);
        final int w, h, d; What(int w, int h, int d) { this.w = w; this.h = h; this.d = d; }
        public AirTypes.Unit unit() {
            return switch (this) { case ARRAY -> AirTypes.Unit.ARRAY; case BATTERY -> AirTypes.Unit.BATTERY; case STOLB_RADAR -> AirTypes.Unit.STOLB_RADAR; case STOLB -> AirTypes.Unit.STOLB; default -> null; };
        }
    }
    public final What what;
    public AirBigBlock(What what, Properties p) { super(p); this.what = what; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override public int w() { return what.w; }
    @Override public int h() { return what.h; }
    @Override public int d() { return what.d; }
    /** A radar or launcher that stood somewhere comes back used, as the dish and the SAM do: orders do not take it. */
    @Override protected java.util.List<ItemStack> getDrops(BlockState s, net.minecraft.world.level.storage.loot.LootParams.Builder b) {
        java.util.List<ItemStack> l = super.getDrops(s, b);
        String origin = "";
        BlockEntity be = b.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
        if (be instanceof AirUnitBE u) origin = u.defenseOrigin;
        if (what.unit() != null) for (ItemStack i : l) if (i.is(asItem())) {
            AirDef.used(i);
            if (!origin.isEmpty()) net.indcomplex.defense.industry.DefenseOrigin.stamp(i, origin);
        }
        return l;
    }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return MapCodec.unit(() -> this); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
    @Override protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos p) { return 1f; }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) {
        return what == What.WALL ? new WallDisplayBE(p, s) : what.unit() != null ? new AirUnitBE(p, s) : new AirPropBE(p, s);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        if (what == What.WALL && !l.isClientSide) return (lv, p, st, be) -> { if (be instanceof WallDisplayBE w) w.serverTick((ServerLevel) lv); };
        if (what == What.STATION && !l.isClientSide) return (lv, p, st, be) -> { if (be instanceof AirPropBE a) a.serverTick((ServerLevel) lv); };
        if (what.unit() != null) return (lv, p, st, be) -> { if (be instanceof AirUnitBE u) u.tick(); };
        return null;
    }

    // ------------------------------------------------------------------ shapes
    /** Solid boxes in pixels: x across, y up, z toward the front; 0, 0, 0 = middle of the cells on the ground. The raised box and the array face turn, so only their feet are solid. */
    private static double[][] solids(What w) {
        return switch (w) {
            case ARRAY, STOLB_RADAR -> new double[][]{{-22, 6, -78, 22, 28, 80}, {-21, 28, 46, 21, 57, 78}, {-20, 28, 9, 20, 51, 43}, {-22, 28, -48, 22, 35, -12}, {-13, 35, -43, 13, 64, -17}};
            case BATTERY, STOLB -> new double[][]{{-22, 6, -86, 22, 28, 88}, {-21, 28, 54, 21, 57, 86}, {-20, 28, 34, 20, 55, 52}, {-16, 28, -76, 16, 38, -14}, {-23, 38, -78, 23, 62, -48}};
            case STATION -> new double[][]{{-16, 11, -8, 16, 12.5, 8}, {-16, 0, -7.5, -14, 11, 6.5}, {7, 0, -7.5, 16, 11, 6.5}, {-14, 2, -7.5, 7, 11, -6}, {-15.5, 12.5, -7.5, 15.5, 16, -1}, {-16, 16, -8, 16, 27, -2}};
            case CHAIR -> new double[][]{{-5, 6, -5, 5, 9, 5}, {-1.5, 0, -1.5, 1.5, 6, 1.5}, {-5, 9, -7, 5, 16, -3}};
            case CABINET -> new double[][]{{-8, 0, -8, 8, 32, 8}};
            case WALL -> new double[][]{{-104, 0, -8, 104, 96, 0}};
        };
    }
    private static final java.util.Map<Integer, VoxelShape[]> SHAPES = new java.util.concurrent.ConcurrentHashMap<>();
    /** The part of the thing inside the cell that lies off from its origin. */
    static VoxelShape cellShape(BlockState s, BlockPos off) {
        if (!(s.getBlock() instanceof AirBigBlock b)) return Shapes.block();
        Direction f = s.getValue(FACING);
        boolean ns = f.getAxis() == Direction.Axis.Z;
        int nx = ns ? b.w() : b.d(), nz = ns ? b.d() : b.w(), ny = b.h();
        if (off.getX() < 0 || off.getY() < 0 || off.getZ() < 0 || off.getX() >= nx || off.getY() >= ny || off.getZ() >= nz) return Shapes.block();
        return SHAPES.computeIfAbsent(b.what.ordinal() * 8 + f.ordinal(), k -> build(b.what, f, nx, ny, nz))[(off.getY() * nz + off.getZ()) * nx + off.getX()];
    }
    private static VoxelShape[] build(What w, Direction f, int nx, int ny, int nz) {
        VoxelShape[] out = new VoxelShape[nx * ny * nz];
        java.util.Arrays.fill(out, Shapes.empty());
        for (double[] q : solids(w)) {
            double x0 = q[0], x1 = q[3], z0 = q[2], z1 = q[5];
            double[] r = switch (f) {      // front = south as typed
                case NORTH -> new double[]{-x1, -z1, -x0, -z0};
                case EAST -> new double[]{z0, -x1, z1, -x0};
                case WEST -> new double[]{-z1, x0, -z0, x1};
                default -> new double[]{x0, z0, x1, z1};
            };
            for (int i = 0; i < 4; i++) r[i] = r[i] / 16 + (i % 2 == 0 ? nx : nz) / 2.0;
            for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
                double ax = Math.max(0, r[0] - x), az = Math.max(0, r[1] - z), ay = Math.max(0, q[1] / 16 - y), bx = Math.min(1, r[2] - x), bz = Math.min(1, r[3] - z), by = Math.min(1, q[4] / 16 - y);
                if (bx - ax < 0.01 || by - ay < 0.01 || bz - az < 0.01) continue;
                int i = (y * nz + z) * nx + x;
                out[i] = Shapes.or(out[i], Shapes.box(ax, ay, az, bx, by, bz));
            }
        }
        return out;
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return cellShape(s, BlockPos.ZERO); }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }

    // ------------------------------------------------------------------ where the crew sits
    /** Where somebody working at this station sits: on the chair in front of it, else in front of its middle. Null when there is no station. Face the crew by {@link #seatYaw}. */
    public static Vec3 seat(BlockGetter l, BlockPos station) {
        BlockState s = l.getBlockState(station);
        if (!(s.getBlock() instanceof AirBigBlock b) || b.what != What.STATION) return null;
        Direction f = s.getValue(FACING);
        double x = 0, z = 0; int n = 0;
        for (BlockPos c : b.cells(station, f)) {
            if (c.getY() != station.getY()) continue;
            BlockPos q = c.relative(f);
            x += q.getX() + 0.5; z += q.getZ() + 0.5; n++;
            if (l.getBlockState(q).getBlock() instanceof AirBigBlock h && h.what == What.CHAIR) return new Vec3(q.getX() + 0.5, q.getY() + SEAT, q.getZ() + 0.5);
        }
        return new Vec3(x / n, station.getY() + SEAT, z / n);
    }
    /** Height of the cushion over the floor. */
    public static final double SEAT = 9 / 16.0;
    public static float seatYaw(BlockState station) { return station.getValue(FACING).getOpposite().toYRot(); }

    public String blocked(Level l, BlockPos origin, Direction facing) {
        for (BlockPos c : cells(origin, facing)) {
            BlockState s = l.getBlockState(c);
            if (!l.isInWorldBounds(c) || !l.getWorldBorder().isWithinBounds(c)) return "It does not fit in the world there.";
            if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) return s.getBlock().getName().getString() + " at " + c.toShortString() + " is in the way.";
        }
        return "";
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        BlockState s = defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
        String why = blocked(c.getLevel(), c.getClickedPos(), s.getValue(FACING));
        if (why.isEmpty() && c.getLevel() instanceof ServerLevel lv) {
            if (c.getPlayer() != null) for (BlockPos q : cells(c.getClickedPos(), s.getValue(FACING)))
                if (!net.indcomplex.property.Protection.canBuild(c.getPlayer(), q)) { why = "It would reach onto land where you may not build."; break; }
            if (why.isEmpty() && what.unit() != null) why = AirDefServer.mayPlace(lv, c.getClickedPos(), what.unit(), c.getPlayer());
        }
        if (why.isEmpty()) return s;
        if (c.getPlayer() instanceof ServerPlayer p) p.displayClientMessage(net.minecraft.network.chat.Component.literal(why), true);
        return null;
    }
    @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, LivingEntity by, ItemStack st) {
        if (l.isClientSide) return;
        for (BlockPos c : cells(p, s.getValue(FACING))) if (!c.equals(p)) {
            BlockState now = l.getBlockState(c);
            if (!now.isAir() && !now.canBeReplaced()) continue;   // callers ask blocked() first; still never overwrite
            l.setBlock(c, AirDefBlocks.FILLER.get().defaultBlockState(), 3);
            if (l.getBlockEntity(c) instanceof AirFillerBlock.BE f) f.setController(p);
        }
        if (what.unit() != null) {
            if (l.getBlockEntity(p) instanceof AirUnitBE u) {
                u.defenseOrigin = net.indcomplex.defense.industry.DefenseOrigin.originOf(st);
                u.setChanged();
            }
            AirDefServer.added((ServerLevel) l, p, what.unit());
        }
    }
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState now, boolean moved) {
        boolean gone = !s.is(now.getBlock());
        if (gone && !l.isClientSide && what.unit() != null) AirDefServer.removed(l, p);
        super.onRemove(s, l, p, now, moved);
        if (gone && !l.isClientSide) for (BlockPos c : cells(p, s.getValue(FACING)))
            if (l.getBlockEntity(c) instanceof AirFillerBlock.BE f && p.equals(f.controller())) l.removeBlock(c, false);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player by, BlockHitResult hit) {
        if (what != What.STATION && what.unit() == null) return InteractionResult.PASS;
        if (by instanceof ServerPlayer sp) { if (what == What.STATION) AirDefServer.openStation(sp, p); else AirDefServer.useUnit(sp, p); }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
}
