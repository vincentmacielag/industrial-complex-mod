/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** One whole regional place, painted by its builder and replayed (clipped) for every chunk it overlaps. */
public class RPiece extends StructurePiece {
    private final String place; private final Rotation rot; private final int x0, baseY, z0; private final long seed;

    public RPiece(String place, Rotation rot, int x0, int baseY, int z0, long seed) {
        super(Regions.PIECE.get(), 0, box(Places.get(place), rot, x0, baseY, z0));
        this.place = place; this.rot = rot; this.x0 = x0; this.baseY = baseY; this.z0 = z0; this.seed = seed;
    }
    public RPiece(CompoundTag t) {
        super(Regions.PIECE.get(), t);
        place = t.getString("Place"); rot = Rotation.values()[t.getInt("Rot")]; x0 = t.getInt("X0"); baseY = t.getInt("BY"); z0 = t.getInt("Z0"); seed = t.getLong("Seed");
    }
    static BoundingBox box(Places.Place s, Rotation rot, int x0, int baseY, int z0) {
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? s.sz() : s.sx(), d = sw ? s.sx() : s.sz();
        return new BoundingBox(x0 - net.indcomplex.core.Ground.MARGIN, baseY - s.depth() - 1, z0 - net.indcomplex.core.Ground.MARGIN, x0 + w - 1 + net.indcomplex.core.Ground.MARGIN, baseY + s.height(), z0 + d - 1 + net.indcomplex.core.Ground.MARGIN);
    }
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putString("Place", place); t.putInt("Rot", rot.ordinal()); t.putInt("X0", x0); t.putInt("BY", baseY); t.putInt("Z0", z0); t.putLong("Seed", seed);
    }
    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        Places.Place s = Places.get(place);
        if (s == null) return;
        Canvas c = new Canvas(level, box, x0, baseY, z0, s.sx(), s.sz(), rot, seed);
        if (c.isEmpty()) { c.skirt(); return; }
        s.build().accept(c);
        c.finish();
        for (Canvas.NpcSpawn n : c.npcs) Regions.NPC_QUEUE.add(n);
        BoundingBox bb = getBoundingBox();
        BlockPos anchor = new BlockPos(bb.minX() + (bb.maxX() - bb.minX()) / 2, baseY, bb.minZ() + (bb.maxZ() - bb.minZ()) / 2);
        if (box.isInside(anchor)) Regions.PENDING.add(new RegData.Entry(place, anchor.getX(), anchor.getZ()));
    }
}
