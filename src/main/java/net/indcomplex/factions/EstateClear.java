/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.indcomplex.IndComplex;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.SafeSwap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/**
 * Estate quarters after they stand: a taiga boulder (mossy cobblestone) is not terrain to the builder, so it stayed lying in the walled
 * lots. Once per estate, unsold lots only.
 */
public final class EstateClear {
    private EstateClear() {}
    private static final int VERSION = 1;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 100 == 40) scan(e.getServer()); });
    }

    private static final Set<String> FAILED = new HashSet<>();

    /** One estate per look: the lots say where its pad lies; its chunks must be there. */
    private static void scan(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        PropertyData d = PropertyData.get(lv);
        estates:
        for (Claim f : d.exts) {
            if (!f.key.endsWith("_0") || !f.lotKind.equals("factory") || f.region.isEmpty() || !Estate.has(f.region)) continue;
            String base = f.key.substring(0, f.key.length() - 2), key = "estatemoss_" + base;
            if (SafeSwap.version(lv, key) >= VERSION || FAILED.contains(server.hashCode() + key)) continue;
            Claim w = null;
            for (Claim q : d.exts) if (q.key.equals(base + "_1") && q.lotKind.equals("workshop")) w = q;
            if (w == null) continue;
            for (Rotation rot : Rotation.values()) {
                // the lots as Estate.draw lays them out (core cells + 16): factory 2,4..33,29 and workshop 38,3..68,30
                int[] a = turned(rot, 18, 20, 49, 45), b = turned(rot, 54, 19, 84, 46);
                int x0 = f.x0 - a[0], z0 = f.z0 - a[1];
                if (f.x1 != x0 + a[2] || f.z1 != z0 + a[3] || w.x0 != x0 + b[0] || w.x1 != x0 + b[2] || w.z0 != z0 + b[1] || w.z1 != z0 + b[3]) continue;
                BoundingBox pad = new BoundingBox(x0, f.y0, z0, x0 + Estate.PAD - 1, f.y0 + 90, z0 + Estate.PAD - 1);
                for (int cx = pad.minX() >> 4; cx <= pad.maxX() >> 4; cx++) for (int cz = pad.minZ() >> 4; cz <= pad.maxZ() >> 4; cz++)
                    if (lv.getChunkSource().getChunkNow(cx, cz) == null || !lv.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) continue estates;   // an estate far away must not hold up the others
                try { if (!run(lv, base, f.region, pad, rot)) continue estates; SafeSwap.done(lv, key, VERSION); }
                catch (Exception ex) { FAILED.add(server.hashCode() + key); IndComplex.LOG.error("estate clear: {} failed, tried again at the next start", base, ex); }
                return;
            }
        }
    }

    private static int[] turned(Rotation rot, int x1, int z1, int x2, int z2) {
        int p = Estate.PAD - 1;
        int ax = switch (rot) { case NONE -> x1; case CLOCKWISE_90 -> p - z1; case CLOCKWISE_180 -> p - x1; case COUNTERCLOCKWISE_90 -> z1; };
        int az = switch (rot) { case NONE -> z1; case CLOCKWISE_90 -> x1; case CLOCKWISE_180 -> p - z1; case COUNTERCLOCKWISE_90 -> p - x1; };
        int bx = switch (rot) { case NONE -> x2; case CLOCKWISE_90 -> p - z2; case CLOCKWISE_180 -> p - x2; case COUNTERCLOCKWISE_90 -> z2; };
        int bz = switch (rot) { case NONE -> z2; case CLOCKWISE_90 -> x2; case CLOCKWISE_180 -> p - z2; case COUNTERCLOCKWISE_90 -> p - x2; };
        return new int[]{Math.min(ax, bx), Math.min(az, bz), Math.max(ax, bx), Math.max(az, bz)};
    }

    /** False = the estate itself is not standing yet (still being built): look again later. */
    private static boolean run(ServerLevel lv, String base, String nation, BoundingBox pad, Rotation rot) {
        int x0 = pad.minX(), y = pad.minY(), z0 = pad.minZ();
        Canvas e = Estate.record(lv, nation, x0, y, z0, rot);
        Estate.draw(e, nation, Estate.landAround(lv, x0, z0));
        Map<BlockPos, BlockState> estate = Estate.cells(e, y + 1);
        int want = 0, have = 0;
        for (var c : estate.entrySet()) if (c.getValue().canOcclude()) { want++; if (same(lv.getBlockState(c.getKey()), c.getValue())) have++; }
        if (have < want * 7 / 10) { IndComplex.LOG.debug("estate clear: {} not standing yet ({} of {})", base, have, want); return false; }
        int rocks = 0;
        for (Claim c : PropertyData.get(lv).exts) {
            if (!c.key.startsWith(base + "_") || c.owner != null) continue;
            int in = c.lotKind.equals("workshop") ? 1 : 0;   // the workshop's boundary wall stands one block outside its lot
            for (BlockPos p : BlockPos.betweenClosed(c.x0 - in, y + 1, c.z0 - in, c.x1 + in, y + 4, c.z1 + in)) {
                if (!lv.getBlockState(p).is(Blocks.MOSSY_COBBLESTONE)) continue;
                BlockState keep = estate.get(p);
                if (keep != null && keep.is(Blocks.MOSSY_COBBLESTONE)) continue;
                lv.setBlock(p, keep != null ? keep : Blocks.AIR.defaultBlockState(), 2);
                rocks++;
            }
        }
        if (rocks > 0) IndComplex.LOG.info("estate clear: {}: {} loose mossy cobblestones removed from the lots", base, rocks);
        return true;
    }

    private static boolean same(BlockState a, BlockState b) {
        return net.indcomplex.routines.Switcher.plain(a.getBlock()) == net.indcomplex.routines.Switcher.plain(b.getBlock());
    }
}
