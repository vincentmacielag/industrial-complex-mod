/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.indcomplex.world.WorldConfig;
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

/** The whole Aerolite plant, painted by CompPlant and replayed (clipped) for every chunk it overlaps. */
public class CompPiece extends StructurePiece {
    private final Rotation rot; private final int x0, baseY, z0; private final long seed;

    public CompPiece(Rotation rot, int x0, int baseY, int z0, long seed) {
        super(CompWorld.PIECE.get(), 0, box(rot, x0, baseY, z0));
        this.rot = rot; this.x0 = x0; this.baseY = baseY; this.z0 = z0; this.seed = seed;
    }
    public CompPiece(CompoundTag t) {
        super(CompWorld.PIECE.get(), t);
        rot = Rotation.values()[t.getInt("Rot")]; x0 = t.getInt("X0"); baseY = t.getInt("BY"); z0 = t.getInt("Z0"); seed = t.getLong("Seed");
    }
    static BoundingBox box(Rotation rot, int x0, int baseY, int z0) {
        var s = CompPlant.SITE;
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? s.sz() : s.sx(), d = sw ? s.sx() : s.sz();
        return new BoundingBox(x0 - net.indcomplex.core.Ground.MARGIN, baseY - 1, z0 - net.indcomplex.core.Ground.MARGIN, x0 + w - 1 + net.indcomplex.core.Ground.MARGIN, baseY + s.height() + 8, z0 + d - 1 + net.indcomplex.core.Ground.MARGIN);
    }
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putInt("Rot", rot.ordinal()); t.putInt("X0", x0); t.putInt("BY", baseY); t.putInt("Z0", z0); t.putLong("Seed", seed);
    }
    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        Canvas c = Sites.build(level, box, CompPlant.SITE, x0, baseY, z0, rot, seed);
        if (c.isEmpty()) { c.skirt(); return; }
        if (WorldConfig.STRUCTURES_NPCS.get()) Sites.spawnNpcs(level, c);
        for (Canvas.MachineSpawn m : c.machines) if (box.isInside(m.pos())) CompWorld.PENDING_MACHINES.add(m);
        BoundingBox bb = getBoundingBox();
        BlockPos anchor = new BlockPos(bb.minX() + (bb.maxX() - bb.minX()) / 2, baseY, bb.minZ() + (bb.maxZ() - bb.minZ()) / 2);
        if (box.isInside(anchor)) CompWorld.PENDING_PLANTS.add(anchor);
    }
}
