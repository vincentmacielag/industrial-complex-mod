/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.composites;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.*;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Plant worldgen registration, live placement (dev command), machine placement and the structure finder. */
public final class CompWorld {
    private CompWorld() {}
    public static final DeferredHolder<StructureType<?>, StructureType<CompStructure>> STRUCTURE_TYPE =
            Reg.STRUCTURE_TYPES.register("aerolite_plant", () -> () -> CompStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            Reg.STRUCTURE_PIECES.register("aerolite_plant", () -> (StructurePieceType.ContextlessType) CompPiece::new);

    static final ConcurrentLinkedQueue<Canvas.MachineSpawn> PENDING_MACHINES = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<BlockPos> PENDING_PLANTS = new ConcurrentLinkedQueue<>();

    static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(CompWorld::onTick);
        // "Aerolite Composites plant at x, z (N m)" for the recon tablet / GPS / rumors
        Hooks.structureFinders.add((level, from, radius) -> {
            List<String> out = new ArrayList<>();
            try {
                for (BlockPos p : CompData.get(level.getServer().overworld()).plants) {
                    double dist = Math.sqrt((double) (p.getX() - from.getX()) * (p.getX() - from.getX()) + (double) (p.getZ() - from.getZ()) * (p.getZ() - from.getZ()));
                    if (dist <= radius) out.add("Aerolite Composites plant at " + p.getX() + ", " + p.getZ() + " (" + Math.round(dist) + " m)");
                }
            } catch (Exception ignored) {}
            return out;
        });
    }

    private static int tick;
    private static void onTick(ServerTickEvent.Post e) {
        if (++tick % 40 != 0) return;
        ServerLevel ow = e.getServer().overworld();
        BlockPos p;
        if (!PENDING_PLANTS.isEmpty()) {
            CompData d = CompData.get(ow);
            while ((p = PENDING_PLANTS.poll()) != null) d.add(p);
        }
        int n = PENDING_MACHINES.size();
        for (int i = 0; i < n; i++) {
            Canvas.MachineSpawn m = PENDING_MACHINES.poll();
            if (m == null) break;
            if (!placeMachine(ow, m)) PENDING_MACHINES.add(m);   // chunks not ready yet: retry later
        }
    }

    /** Place a production machine; returns false when its chunks are not loaded yet. */
    static boolean placeMachine(ServerLevel level, Canvas.MachineSpawn m) {
        try {
            MachineType t = MachineType.valueOf(m.type().toUpperCase());
            for (BlockPos p : Multiblock.cells(m.pos(), m.facing(), t)) if (!net.indcomplex.core.ChunkGate.has(level, p)) return false;
            net.indcomplex.dev.DevCommands.place(level, m.pos(), m.facing(), t);
        } catch (Exception ex) { /* unknown machine: skip */ }
        return true;
    }

    /** Build the plant right now (dev command). cx, cz = centre; returns the ground position. */
    public static BlockPos buildLive(ServerLevel level, int cx, int cz, Rotation rot, Integer forcedBaseY) {
        var s = CompPlant.SITE;
        int ww = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sz() : s.sx();
        int wd = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sx() : s.sz();
        int x0 = cx - ww / 2, z0 = cz - wd / 2;
        for (int a = (x0 - 2 - net.indcomplex.core.Ground.MARGIN) >> 4; a <= (x0 + ww + 2 + net.indcomplex.core.Ground.MARGIN) >> 4; a++) for (int b = (z0 - 2 - net.indcomplex.core.Ground.MARGIN) >> 4; b <= (z0 + wd + 2 + net.indcomplex.core.Ground.MARGIN) >> 4; b++) level.getChunk(a, b);
        int baseY;
        if (forcedBaseY != null) baseY = forcedBaseY;
        else {
            int[] h = new int[25]; int i = 0;
            for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++)
                h[i++] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + ww * a / 4 - (a == 4 ? 1 : 0), z0 + wd * b / 4 - (b == 4 ? 1 : 0));
            java.util.Arrays.sort(h);
            baseY = h[12] - 1;
        }
        BoundingBox clip = new BoundingBox(x0 - 1 - net.indcomplex.core.Ground.MARGIN, level.getMinBuildHeight(), z0 - 1 - net.indcomplex.core.Ground.MARGIN, x0 + ww + net.indcomplex.core.Ground.MARGIN, level.getMaxBuildHeight() - 1, z0 + wd + net.indcomplex.core.Ground.MARGIN);
        Canvas c = Sites.build(level, clip, s, x0, baseY, z0, rot, level.getSeed() ^ 0xAE20L);
        // NPCs through the hook (guarded: world module provides it)
        for (Canvas.NpcSpawn n : c.npcs) {
            try { Hooks.spawnNpc.spawn(level, n.pos(), n.company(), n.role()); } catch (Exception ignored) {}
        }
        for (Canvas.MachineSpawn m : c.machines) placeMachine(level, m);
        BlockPos anchor = new BlockPos(cx, baseY, cz);
        CompData.get(level.getServer().overworld()).add(anchor);
        return anchor;
    }
}
