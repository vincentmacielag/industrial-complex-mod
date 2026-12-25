/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

public class PortPiece extends StructurePiece {
    private final BlockPos origin;
    private final Direction dir;
    private final int deckY;

    public PortPiece(BlockPos origin, Direction dir, int deckY) {
        super(Naval.PORT_PIECE.get(), 0, PortBuilder.blendBounds(origin, dir, deckY));
        this.origin = origin; this.dir = dir; this.deckY = deckY;
    }
    public PortPiece(CompoundTag t) {
        super(Naval.PORT_PIECE.get(), t);
        this.origin = BlockPos.of(t.getLong("Origin"));
        this.dir = Direction.from2DDataValue(t.getInt("Dir"));
        this.deckY = t.getInt("DeckY");
    }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putLong("Origin", origin.asLong()); t.putInt("Dir", dir.get2DDataValue()); t.putInt("DeckY", deckY);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource rnd, BoundingBox chunkBB, ChunkPos cp, BlockPos pivot) {
        new PortBuilder(level, chunkBB, origin, dir, deckY).build((kind, pos) -> PortBuilder.spawnNpc(level, kind, pos));
        PortBuilder.blendLand(level, chunkBB, origin, dir, deckY);
        if (chunkBB.isInside(origin)) NavalData.PENDING.add(new long[]{origin.asLong(), dir.get2DDataValue(), deckY});
    }
}
