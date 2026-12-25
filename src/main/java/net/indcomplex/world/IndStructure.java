/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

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

public class IndStructure extends Structure {
    public static final MapCodec<IndStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Structure.settingsCodec(i), Codec.STRING.fieldOf("site").forGetter(s -> s.site)).apply(i, IndStructure::new));
    private final String site;

    public IndStructure(StructureSettings settings, String site) { super(settings); this.site = site; }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        Sites.Site s = Sites.get(site);
        Rotation rot = Rotation.getRandom(ctx.random());
        int px = ctx.chunkPos().getMiddleBlockX(), pz = ctx.chunkPos().getMiddleBlockZ();
        if (World.inReservedZone(px, pz)) return Optional.empty();
        if ((site.equals("defense_hq") || site.equals("military_base") || site.equals("launch_facility")) && (long) px * px + (long) pz * pz < 800L * 800L) return Optional.empty();
        if (site.equals("fence_hideout") && (long) px * px + (long) pz * pz < 250L * 250L) return Optional.empty();
        if (site.equals("fence_hideout") && ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && net.indcomplex.underworld.KeepOut.nearSaleLand(px, pz, 20)) return Optional.empty();
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        int w = sw ? s.sz() : s.sx(), d = sw ? s.sx() : s.sz();
        if (ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && nearMap(px, pz, Math.max(w, d) / 2)) return Optional.empty();
        if (ctx.biomeSource() instanceof net.indcomplex.map.NationsBiomeSource && net.indcomplex.core.KeepOut.on() && stacked(site, ctx.seed(), ctx.chunkPos())) return Optional.empty();
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        int x0 = cx - w / 2, z0 = cz - d / 2;
        int[] hs = new int[25]; int wet = 0, i = 0;
        for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++) {
            int x = x0 + (w - 1) * a / 4, z = z0 + (d - 1) * b / 4;
            int top = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
            int floor = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
            if (top - floor >= 2 || top <= ctx.chunkGenerator().getSeaLevel()) wet++;
            hs[i++] = floor;
        }
        Arrays.sort(hs);
        if (wet > 3 || hs[24] - hs[0] > 22) return Optional.empty();
        int baseY = hs[12] - 1;
        long seed = ctx.seed() ^ ((long) cx * 341873128712L + (long) cz * 132897987541L);
        return Optional.of(new GenerationStub(new BlockPos(cx, baseY, cz), b -> b.addPiece(new IndPiece(site, rot, x0, baseY, z0, seed))));
    }

    private record Loose(String site, int half, net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement at) {}
    private static volatile java.util.List<Loose> loose;

    /** Every industrial_site structure set, biggest first. */
    private static java.util.List<Loose> loose() {
        java.util.List<Loose> l = loose;
        if (l != null) return l;
        l = new java.util.ArrayList<>();
        for (String id : Sites.ALL.keySet()) {
            try (var in = IndStructure.class.getResourceAsStream("/data/indcomplex/worldgen/structure_set/" + id + ".json")) {
                if (in == null) continue;
                var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("placement");
                Sites.Site s = Sites.get(id);
                l.add(new Loose(id, Math.max(s.sx(), s.sz()) / 2, new net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement(o.get("spacing").getAsInt(),
                        o.get("separation").getAsInt(), net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType.LINEAR, o.get("salt").getAsInt())));
            } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("fit: structure set {} not read: {}", id, ex.toString()); }
        }
        l.sort(java.util.Comparator.<Loose>comparingInt(a -> -a.half()).thenComparing(Loose::site));
        return loose = l;
    }

    /** Would a bigger industrial site (by its place in the list) start so close that the two stand on each other? */
    static boolean stacked(String site, long seed, net.minecraft.world.level.ChunkPos here) {
        var all = loose();
        int me = 0;
        while (me < all.size() && !all.get(me).site().equals(site)) me++;
        if (me == all.size()) return false;
        for (int i = 0; i < me; i++) {
            Loose o = all.get(i);
            int reach = o.half() + all.get(me).half() + 8, sp = o.at().spacing();
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                var c = o.at().getPotentialStructureChunk(seed, here.x + a * sp, here.z + b * sp);
                if (Math.abs(c.x - here.x) * 16 < reach && Math.abs(c.z - here.z) * 16 < reach) return true;
            }
        }
        return false;
    }

    /** True when a structure of half-size {@code half} centred at x,z would touch a map site (plus 24 blocks) or lie within 16 blocks of a map road. */
    static boolean nearMap(int x, int z, int half) {
        net.indcomplex.map.NationMap m;
        try { m = net.indcomplex.map.NationMap.get(); } catch (Exception ex) { return false; }
        if (m == null) return false;
        for (var st : m.sites) {
            int r = Math.max(st.size(), Math.max(st.w(), st.d())) / 2 + half + 24;
            if (Math.abs(st.x() - x) <= r && Math.abs(st.z() - z) <= r) return true;
        }
        return roadNear(x, z, half + 16.0);
    }

    /** True when a map road passes within {@code lim} blocks of x,z. */
    public static boolean roadNear(int x, int z, double lim) {
        net.indcomplex.map.NationMap m;
        try { m = net.indcomplex.map.NationMap.get(); } catch (Exception ex) { return false; }
        if (m == null) return false;
        var all = new java.util.ArrayList<>(m.roads); all.addAll(net.indcomplex.living.road.LivingRoads.lines());
        for (var ln : all) {
            int[][] q = ln.pts();
            for (int i = 0; i + 1 < q.length; i++) {
                double ax = q[i][0], az = q[i][1], bx = q[i + 1][0], bz = q[i + 1][1], vx = bx - ax, vz = bz - az, len = vx * vx + vz * vz;
                double t = len == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len));
                double ex = ax + t * vx - x, ez = az + t * vz - z;
                if (ex * ex + ez * ez <= lim * lim) return true;
            }
        }
        return false;
    }

    @Override public StructureType<?> type() { return World.STRUCTURE_TYPE.get(); }
}
