/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.*;

public final class Boards {
    private Boards() {}

    public static class BoardBlock extends BaseEntityBlock {
        public static final MapCodec<BoardBlock> CODEC = simpleCodec(BoardBlock::new);
        public BoardBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HorizontalDirectionalBlock.FACING); }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new BoardEntity(p, s); }
        @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState s) { return net.minecraft.world.level.block.RenderShape.MODEL; }
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) { return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, c.getHorizontalDirection().getOpposite()); }
    }

    public static class BoardEntity extends BlockEntity {
        public String name = ""; public final List<String> rows = new ArrayList<>();
        public BoardEntity(BlockPos p, BlockState s) { super(BE.get(), p, s); }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { t.putString("name", name); t.putString("rows", String.join("\n", rows)); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { name = t.getString("name"); rows.clear(); String s = t.getString("rows"); if (!s.isEmpty()) rows.addAll(Arrays.asList(s.split("\n"))); }
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); saveAdditional(t, r); return t; }
        @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        boolean set(String n, List<String> r) {
            if (n.equals(name) && r.equals(rows)) return false;
            name = n; rows.clear(); rows.addAll(r); setChanged();
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            return true;
        }
    }

    public static final DeferredBlock<BoardBlock> BOARD = Reg.BLOCKS.register("departure_board", () -> new BoardBlock(BlockBehaviour.Properties.of()
            .strength(-1f, 3600000f).sound(SoundType.METAL).lightLevel(s -> 12).noLootTable()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BoardEntity>> BE = Reg.BLOCK_ENTITIES.register("departure_board",
            () -> BlockEntityType.Builder.of(BoardEntity::new, BOARD.get()).build(null));
    static void items() { Reg.item("departure_board", p -> new BlockItem(BOARD.get(), p), Reg.Tab.ECONOMY); }

    // ------------------------------------------------------------------ placing and feeding
    static final int A0 = 22, A1 = 34, L = 9, H = 5;

    /** world cell of local (a along the platform, l to the platform side) of a station */
    static BlockPos at(RailNet.Station s, int a, int l, int y) {
        int lx = -s.uz * s.side, lz = s.ux * s.side;
        return new BlockPos(s.x + s.ux * a + lx * l, y, s.z + s.uz * a + lz * l);
    }
    /** the board block's cell: middle of the panel */
    public static BlockPos pos(RailNet.Station s) { return at(s, (A0 + A1) / 2, L, s.y - 1 + 3); }
    /** the way the panel looks: toward the track */
    public static Direction facing(RailNet.Station s) {
        int lx = -s.uz * s.side, lz = s.ux * s.side;
        Direction d = Direction.fromDelta(-lx, 0, -lz); return d == null ? Direction.NORTH : d;
    }

    static void build(ServerLevel lv, RailNet.Station s) {
        int g = s.y - 1;
        BlockState face = Blocks.BLACK_CONCRETE.defaultBlockState(), trim = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), steel = Blocks.IRON_BLOCK.defaultBlockState();
        for (int a = A0; a <= A1; a++) for (int y = 1; y <= H; y++) {
            boolean edge = a == A0 || a == A1 || y == 1 || y == H;
            lv.setBlock(at(s, a, L, g + y), edge ? trim : face, 3);
            lv.setBlock(at(s, a, L + 1, g + y), a == A0 || a == A1 || y == H ? trim : Blocks.DEEPSLATE_TILES.defaultBlockState(), 3);
        }
        for (int a = A0; a <= A1; a++) lv.setBlock(at(s, a, L, g + H + 1), Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState(), 3);
        // two steel feet
        for (int a : new int[]{A0 + 2, A1 - 2}) { lv.setBlock(at(s, a, L - 1, g + 1), steel, 3); }
        lv.setBlock(pos(s), BOARD.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing(s)), 3);
    }

    static void tick(ServerLevel lv, RailNet n, long gt) {
        for (RailNet.Station s : n.stations.values()) {
            if (!s.built) continue;
            boolean near = false; for (ServerPlayer p : lv.players()) if (Math.hypot(p.getX() - s.x, p.getZ() - s.z) < 150) { near = true; break; }
            if (!near) continue;
            Trains.TrainsData td = Trains.TrainsData.get(lv);
            BlockPos bp = td.boards.get(s.id);
            if (bp == null) {
                bp = pos(s);
                BlockPos c1 = at(s, A0 - 1, L - 1, 0), c2 = at(s, A1 + 1, L + 2, 0);
                if (!ChunkGate.ready(lv, Math.min(c1.getX(), c2.getX()), Math.min(c1.getZ(), c2.getZ()), Math.max(c1.getX(), c2.getX()), Math.max(c1.getZ(), c2.getZ()))) continue;
                if (lv.getBlockState(bp).getBlock() != BOARD.get()) build(lv, s);
                td.boards.put(s.id, bp); td.setDirty();
            }
            if (!net.indcomplex.core.ChunkGate.has(lv, bp) || !(lv.getBlockEntity(bp) instanceof BoardEntity be)) continue;
            List<String> rows = new ArrayList<>();
            for (Timetable.Row r : Timetable.rows(lv, n, s, 6))
                rows.add(Timetable.fmt(r.minute()) + "|" + r.dest().replace(" Terminal", "") + "|" + r.plat() + "|" + r.status() + "|" + r.colour() + "|" + (r.freight() ? 1 : 0));
            be.set(s.name, rows);
        }
    }
}
