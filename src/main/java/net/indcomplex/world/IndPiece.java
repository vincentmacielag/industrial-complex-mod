/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.world;

import net.indcomplex.core.Reg;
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

/** One whole industrial site, painted by its Sites builder, replayed (and clipped) for every chunk it overlaps. */
public class IndPiece extends StructurePiece {
    private final String site; private final Rotation rot; private final int x0, baseY, z0; private final long seed;

    public IndPiece(String site, Rotation rot, int x0, int baseY, int z0, long seed) {
        super(World.PIECE.get(), 0, box(Sites.get(site), rot, x0, baseY, z0));
        this.site = site; this.rot = rot; this.x0 = x0; this.baseY = baseY; this.z0 = z0; this.seed = seed;
    }
    public IndPiece(CompoundTag t) {
        super(World.PIECE.get(), t);
        site = t.getString("Site"); rot = Rotation.values()[t.getInt("Rot")]; x0 = t.getInt("X0"); baseY = t.getInt("BY"); z0 = t.getInt("Z0"); seed = t.getLong("Seed");
    }
    // 043 jets: below
    String site() { return site; }
    Rotation rot() { return rot; }
    int x0() { return x0; }
    int baseY() { return baseY; }
    int z0() { return z0; }
    static BoundingBox box(Sites.Site s, Rotation rot, int x0, int baseY, int z0) {
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? s.sz() : s.sx(), d = sw ? s.sx() : s.sz();
        return new BoundingBox(x0 - net.indcomplex.core.Ground.MARGIN, baseY - 1, z0 - net.indcomplex.core.Ground.MARGIN, x0 + w - 1 + net.indcomplex.core.Ground.MARGIN, baseY + s.height(), z0 + d - 1 + net.indcomplex.core.Ground.MARGIN);
    }
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putString("Site", site); t.putInt("Rot", rot.ordinal()); t.putInt("X0", x0); t.putInt("BY", baseY); t.putInt("Z0", z0); t.putLong("Seed", seed);
    }
    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box, ChunkPos chunkPos, BlockPos pos) {
        Sites.Site s = Sites.get(site);
        if (s == null) return;
        Canvas c = Sites.build(level, box, s, x0, baseY, z0, rot, seed);
        if (c.isEmpty()) { c.skirt(); return; }
        if (WorldConfig.STRUCTURES_NPCS.get()) Sites.spawnNpcs(level, c);
        BoundingBox bb = getBoundingBox();
        BlockPos anchor = new BlockPos(bb.minX() + (bb.maxX() - bb.minX()) / 2, baseY, bb.minZ() + (bb.maxZ() - bb.minZ()) / 2);
        if (box.isInside(anchor)) World.PENDING.add(new WorldData.Entry(site, s.name(), anchor.getX(), anchor.getZ()));
    }
}
