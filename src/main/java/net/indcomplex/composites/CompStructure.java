/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Arrays;
import java.util.Optional;

/** Worldgen structure for the Aerolite plant: only 1500+ blocks from the world origin (spawn), flat dry ground. */
public class CompStructure extends Structure {
    public static final MapCodec<CompStructure> CODEC = Structure.simpleCodec(CompStructure::new);
    public static final int MIN_DIST = 1500;

    public CompStructure(StructureSettings settings) { super(settings); }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        if ((long) cx * cx + (long) cz * cz < (long) MIN_DIST * MIN_DIST) return Optional.empty();
        var s = CompPlant.SITE;
        Rotation rot = Rotation.getRandom(ctx.random());
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? s.sz() : s.sx(), d = sw ? s.sx() : s.sz();
        int x0 = cx - w / 2, z0 = cz - d / 2;
        // nations map: never on the line of a map road or highway, the road could not be built there
        if (ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && net.indcomplex.world.IndStructure.roadNear(cx, cz, Math.hypot(w, d) / 2 + 6)) return Optional.empty();
        int[] hs = new int[25]; int wet = 0, i = 0;
        for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++) {
            int x = x0 + (w - 1) * a / 4, z = z0 + (d - 1) * b / 4;
            int top = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
            int floor = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
            if (top - floor >= 2 || top <= ctx.chunkGenerator().getSeaLevel()) wet++;
            hs[i++] = floor;
        }
        Arrays.sort(hs);
        if (wet > 3 || hs[24] - hs[0] > 20) return Optional.empty();
        int baseY = hs[12] - 1;
        long seed = ctx.seed() ^ ((long) cx * 341873128712L + (long) cz * 132897987541L);
        return Optional.of(new GenerationStub(new BlockPos(cx, baseY, cz), b -> b.addPiece(new CompPiece(rot, x0, baseY, z0, seed))));
    }

    @Override public StructureType<?> type() { return CompWorld.STRUCTURE_TYPE.get(); }
}
