/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.regions;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Arrays;
import java.util.Optional;

/** One worldgen structure type for every regional place; the "place" field picks the builder. */
public class RStructure extends Structure {
    public static final MapCodec<RStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Structure.settingsCodec(i), Codec.STRING.fieldOf("place").forGetter(s -> s.place)).apply(i, RStructure::new));
    private final String place;

    public RStructure(StructureSettings settings, String place) { super(settings); this.place = place; }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        Places.Place pl = Places.get(place);
        if (pl == null) return Optional.empty();
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        // keep clear of the spawn town (>= 600 blocks) and the property module's park
        long dx = cx - Regions.townX, dz = cz - Regions.townZ;
        if (dx * dx + dz * dz < 600L * 600L) return Optional.empty();
        if (cx >= 120 && cx <= 480 && Math.abs(cz) <= 230) return Optional.empty();
        int sea = ctx.chunkGenerator().getSeaLevel();
        Rotation best = null; int bestScore = Integer.MIN_VALUE; int bestBase = 0;
        Rotation[] cands = pl.coastal() ? Rotation.values() : new Rotation[]{Rotation.getRandom(ctx.random())};
        for (Rotation rot : cands) {
            boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
            int w = sw ? pl.sz() : pl.sx(), d = sw ? pl.sx() : pl.sz();
            int x0 = cx - w / 2, z0 = cz - d / 2;
            int[] hs = new int[25]; int i = 0, wet = 0, farWet = 0, nearDry = 0;
            for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++) {
                int x = x0 + (w - 1) * a / 4, z = z0 + (d - 1) * b / 4;
                int top = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
                int floor = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                boolean isWet = top - floor >= 2 || top <= sea;
                if (isWet) wet++;
                // local +z side of the site (after rotation) = far side; rotation maps local +z to world dir
                boolean far = switch (rot) { case NONE -> b >= 3; case CLOCKWISE_180 -> b <= 1; case CLOCKWISE_90 -> a <= 1; default -> a >= 3; };
                if (far && isWet) farWet++;
                if (!far && !isWet && ((switch (rot) { case NONE -> b <= 1; case CLOCKWISE_180 -> b >= 3; case CLOCKWISE_90 -> a >= 3; default -> a <= 1; }))) nearDry++;
                hs[i++] = isWet ? Integer.MIN_VALUE : floor;
            }
            if (pl.coastal()) {
                if (farWet < 4 || nearDry < 4) continue;
                int score = farWet * 10 + nearDry;
                if (score > bestScore) { bestScore = score; best = rot; bestBase = sea; }
                continue;
            }
            if (wet > 4) return Optional.empty();
            int[] dry = Arrays.stream(hs).filter(h -> h != Integer.MIN_VALUE).sorted().toArray();
            if (dry.length < 18) return Optional.empty();
            int spread = dry[dry.length - 1] - dry[0];
            if (spread > (pl.id().equals("quarry_works") ? 34 : 14)) return Optional.empty();
            best = rot; bestBase = dry[dry.length / 2] - 1; bestScore = 0;
        }
        if (best == null) return Optional.empty();
        final Rotation rot = best; int baseY = bestBase;
        if (pl.coastal()) baseY = sea + 1; // the quay sits one above sea level
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? pl.sz() : pl.sx(), d = sw ? pl.sx() : pl.sz();
        int x0 = cx - w / 2, z0 = cz - d / 2;
        // nations map: never on the line of a map road or highway, the road could not be built there
        if (ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && net.indcomplex.world.IndStructure.roadNear(cx, cz, Math.hypot(w, d) / 2 + 6)) return Optional.empty();
        long seed = ctx.seed() ^ ((long) cx * 341873128712L + (long) cz * 132897987541L);
        final int by = baseY;
        return Optional.of(new GenerationStub(new BlockPos(cx, by, cz), b -> b.addPiece(new RPiece(place, rot, x0, by, z0, seed))));
    }

    @Override public StructureType<?> type() { return Regions.STRUCTURE_TYPE.get(); }
}
