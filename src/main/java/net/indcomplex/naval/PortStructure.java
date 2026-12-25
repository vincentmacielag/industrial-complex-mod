/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/** Coastal Port: needs shore at the start chunk and open deep water seaward. */
public class PortStructure extends Structure {
    public static final MapCodec<PortStructure> CODEC = simpleCodec(PortStructure::new);
    public PortStructure(StructureSettings s) { super(s); }
    @Override public StructureType<?> type() { return Naval.PORT_TYPE.get(); }

    private static boolean water(GenerationContext c, int x, int z, int sea) {
        int h = c.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, c.heightAccessor(), c.randomState());
        return h <= sea - 3;
    }
    private static int floor(GenerationContext c, int x, int z) {
        return c.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, c.heightAccessor(), c.randomState());
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        int sea = ctx.chunkGenerator().getSeaLevel();
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        Direction best = null; int bestU0 = 0, bestScore = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Direction l = d.getClockWise();
            int u0 = Integer.MIN_VALUE;
            for (int u = -12; u <= 40; u += 4) {
                if (water(ctx, cx + d.getStepX() * u, cz + d.getStepZ() * u, sea)) { u0 = u; break; }
            }
            if (u0 == Integer.MIN_VALUE || u0 < -8) continue;
            // land behind the shore
            int landH = floor(ctx, cx + d.getStepX() * (u0 - 14), cz + d.getStepZ() * (u0 - 14));
            if (landH < sea - 1 || landH > sea + 6) continue;
            int wet = 0, total = 0;
            for (int u = u0 + 8; u <= u0 + 90; u += 8) for (int v = -64; v <= 64; v += 16) {
                total++;
                if (water(ctx, cx + d.getStepX() * u + l.getStepX() * v, cz + d.getStepZ() * u + l.getStepZ() * v, sea)) wet++;
            }
            int score = wet * 100 / total;
            // the whole 124-long quay front needs water, and land (not sea) must lie behind it at both ends
            boolean room = true;
            for (int v = -62; v <= 62 && room; v += 14) {
                int fl = floor(ctx, cx + d.getStepX() * (u0 - 10) + l.getStepX() * v, cz + d.getStepZ() * (u0 - 10) + l.getStepZ() * v);
                if (fl < sea - 2) room = false;
            }
            if (room && score >= 85 && score > bestScore) { best = d; bestU0 = u0; bestScore = score; }
        }
        if (best == null) return Optional.empty();
        final Direction dir = best;
        BlockPos origin = new BlockPos(cx + dir.getStepX() * (bestU0 - 2), sea, cz + dir.getStepZ() * (bestU0 - 2));
        // nations map: never on the line of a map road or highway, the road could not be built there
        if (ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && net.indcomplex.world.IndStructure.roadNear(origin.getX(), origin.getZ(), 80)) return Optional.empty();
        return Optional.of(new GenerationStub(origin, builder -> builder.addPiece(new PortPiece(origin, dir, sea))));
    }
}
