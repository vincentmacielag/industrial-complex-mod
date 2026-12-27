/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.world;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Registry of buildable sites (worldgen structures + the town) and the shared place/spawn logic. */
public final class Sites {
    private Sites() {}
    public record Site(String id, String name, int sx, int sz, int height, Consumer<Canvas> build) {}
    public static final Map<String, Site> ALL = new LinkedHashMap<>();
    private static void add(String id, String name, int sx, int sz, int h, Consumer<Canvas> b) { ALL.put(id, new Site(id, name, sx, sz, h, b)); }
    static {
        add("steel_mill", "Steel Mill", 104, 84, 62, Heavy::steelMill);
        add("aluminum_smelter", "Aluminum Smelter", 100, 76, 40, Heavy::aluminumSmelter);
        add("titanium_works", "Titanium Works", 92, 78, 44, Heavy::titaniumWorks);
        add("superalloy_foundry", "Superalloy Foundry", 90, 72, 52, Heavy::foundry);
        add("defense_hq", "Defense Contractor HQ", 88, 80, 56, Defense::hq);
        add("military_base", "Military Base", 108, 96, 36, Defense::militaryBase);
        add("launch_facility", "Launch Facility", 108, 96, 70, Defense::launchFacility);
        add("scrapyard", "Scrapyard", 84, 70, 30, Defense::scrapyard);
        add("fence_hideout", "Hidden Fence Hideout", 34, 30, 12, Town::hideout);
        add("industrial_exchange", "Industrial Exchange", 112, 104, 40, Town::build);
        add("north_district", "North District", NorthDistrict.WD, NorthDistrict.D, 40, NorthDistrict::build);
    }
    public static Site get(String id) { return ALL.get(id); }

    public static boolean isTown(String id) { return id.equals("industrial_exchange"); }

    /** Build a site from a chunk-clipped canvas (worldgen) or fully (clip = big box). */
    public static Canvas build(WorldGenLevel lv, BoundingBox clip, Site s, int x0, int baseY, int z0, Rotation rot, long seed) {
        Canvas c = new Canvas(lv, clip, x0, baseY, z0, s.sx(), s.sz(), rot, seed);
        if (c.isEmpty()) return c;
        c.skin = s.id().equals("industrial_exchange") ? "spawn" : s.id().matches("steel_mill|aluminum_smelter|titanium_works|superalloy_foundry") ? "industry" : null;
        s.build().accept(c);
        c.finish();
        ParkedJets.spawn(lv, c);   // 043 jets
        return c;
    }

    public static void spawnNpcs(WorldGenLevel lv, Canvas c) {
        if (c.isEmpty()) return;
        for (Canvas.NpcSpawn n : c.npcs) {
            IndustrialNpc e = World.NPC.get().create(lv.getLevel());
            if (e == null) continue;
            float yaw = n.face() != null ? n.face().toYRot() : (c.hash(n.pos().getX(), 1, n.pos().getZ()) % 4) * 90f;
            e.moveTo(n.pos().getX() + 0.5, n.pos().getY(), n.pos().getZ() + 0.5, yaw, 0);
            e.setYHeadRot(yaw); e.setYBodyRot(yaw);
            e.setup(n.company(), n.role(), n.skin(), null, n.pos());
            lv.addFreshEntityWithPassengers(e);
        }
    }

    /** Building lettering: a text display that faces one way, readable from far. */
    public static void label(ServerLevel level, double x, double y, double z, net.minecraft.core.Direction facing, float scale, String text, int color) {
        try {
            var e = net.minecraft.world.entity.EntityType.TEXT_DISPLAY.create(level);
            if (e == null) return;
            String json = "{\"text\":\"" + text.replace("\"", "'") + "\",\"bold\":true,\"color\":\"" + String.format("#%06X", color & 0xFFFFFF) + "\"}";
            var t = net.minecraft.nbt.TagParser.parseTag("{background:" + ((color & net.indcomplex.world.arch.Tpl.BOARD) != 0 ? 0xF01C1610 : 0) + ",billboard:\"fixed\",alignment:\"center\",shadow:1b,line_width:400,view_range:3f,brightness:{sky:15,block:15},"
                    + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + scale + "f," + scale + "f," + scale + "f]}}");
            t.putString("text", json);
            e.load(t);
            e.moveTo(x, y, z, facing.toYRot(), 0f);
            level.addFreshEntity(e);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("label failed: {}", text, ex); }
    }

    static void placeGuards(ServerLevel level, Canvas c) {
        for (Canvas.GuardSpawn g : c.guards) {
            try { if (Hooks.spawnGuard != null) Hooks.spawnGuard.spawn(level, g.pos(), null, g.post()); } catch (Exception ex) { /* security module absent */ }
        }
    }

    static void placeMachines(ServerLevel level, Canvas c) {
        for (Canvas.MachineSpawn m : c.machines) {
            try {
                net.indcomplex.machine.MachineType t = net.indcomplex.machine.MachineType.valueOf(m.type().toUpperCase());
                var holder = net.indcomplex.machine.Machines.PRODUCTION.get(t);
                if (holder == null) continue;
                for (BlockPos p : net.indcomplex.machine.Multiblock.cells(m.pos(), m.facing(), t)) level.removeBlock(p, false);
                var st = holder.get().defaultBlockState().setValue(net.indcomplex.machine.MultiblockControllerBlock.FACING, m.facing());
                level.setBlock(m.pos(), st, 3);
                holder.get().setPlacedBy(level, m.pos(), st, null, net.minecraft.world.item.ItemStack.EMPTY);
            } catch (Exception ex) { /* unknown machine: skip */ }
        }
    }

    /** Generate every chunk touching the box so height lookups are real (getHeight on an unloaded chunk returns the world bottom). */
    static void forceLoad(ServerLevel level, int x1, int z1, int x2, int z2) {
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) level.getChunk(cx, cz);
    }

    public static void placeSliced(ServerLevel level, Site s, int cx, int cz, Rotation rot, long seed, Integer forcedBaseY, Consumer<BlockPos> done) {
        int ww = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sz() : s.sx();
        int wd = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sx() : s.sz();
        int x0 = cx - ww / 2, z0 = cz - wd / 2;
        int baseY;
        if (forcedBaseY != null) baseY = forcedBaseY;
        else {
            int[] h = new int[25]; int i = 0;
            for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++)
                h[i++] = net.indcomplex.core.ChunkGate.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + ww * a / 4 - (a == 4 ? 1 : 0), z0 + wd * b / 4 - (b == 4 ? 1 : 0));
            java.util.Arrays.sort(h);
            baseY = h[12] - 1;
        }
        final int by = baseY;
        int m = net.indcomplex.core.Ground.MARGIN;
        BoundingBox clip = new BoundingBox(x0 - 1 - m, level.getMinBuildHeight(), z0 - 1 - m, x0 + ww + m, level.getMaxBuildHeight() - 1, z0 + wd + m);
        Canvas c = new Canvas(level, clip, x0, by, z0, s.sx(), s.sz(), rot, seed).defer();
        net.indcomplex.factions.BuildSlices.record(level, clip, () -> { s.build().accept(c); c.finish(); }, ok -> {
            if (!ok) { done.accept(null); return; }
            c.commit(() -> {
                for (var it : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(x0 - 4, by - 4, z0 - 4, x0 + ww + 4, by + 70, z0 + wd + 4))) it.discard();
                spawnNpcs(level, c); placeMachines(level, c); placeGuards(level, c); ParkedJets.spawn(level, c);   // 043 jets
                for (Canvas.Label l : c.labels) label(level, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
                // wild trees (from neighbour chunks decorated later) must not stand on or over the site: sweep now and again after 20 s
                sweepTrees(level, c, x0, z0, ww, wd, by); doorAprons(level, x0 - 6, z0 - 6, x0 + ww + 6, z0 + wd + 6, by - 1, by + 12);
                final long again = System.nanoTime() + 20_000_000_000L;
                SpawnRoads.poll(() -> { if (System.nanoTime() < again) return false; sweepTrees(level, c, x0, z0, ww, wd, by); return true; });
                done.accept(new BlockPos(cx, by, cz));
            });
        });
    }

    /** Doors that open into natural ground (dirt, grass, gravel, sand, stone), found by the door audit: dig the two cells in front of and behind every door
     *  free and floor them. Only natural blocks are removed, so no wall of a building is touched. */
    static void doorAprons(ServerLevel level, int xa, int za, int xb, int zb, int ya, int yb) {
        final int[] col = {0}; final int w = xb - xa + 1, total = w * (zb - za + 1);
        SpawnRoads.poll(() -> {
            long end = System.nanoTime() + 8_000_000L; BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            while (col[0] < total) {
                int x = xa + col[0] % w, z = za + col[0] / w; col[0]++;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                for (int y = ya; y <= yb; y++) {
                    p.set(x, y, z); var st = level.getBlockState(p);
                    if (!(st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) || st.getValue(net.minecraft.world.level.block.DoorBlock.HALF) != net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) continue;
                    net.minecraft.core.Direction f = st.getValue(net.minecraft.world.level.block.DoorBlock.FACING);
                    BlockPos door = p.immutable();
                    for (net.minecraft.core.Direction d : new net.minecraft.core.Direction[]{f, f.getOpposite()}) for (int k = 1; k <= 2; k++) {
                        BlockPos q = door.relative(d, k);
                        for (int dy = 0; dy <= 1; dy++) { BlockPos r = q.above(dy); var b = level.getBlockState(r);
                            if (b.is(net.minecraft.tags.BlockTags.DIRT) || b.is(net.minecraft.tags.BlockTags.SAND) || b.is(net.minecraft.world.level.block.Blocks.GRAVEL) || b.is(net.minecraft.world.level.block.Blocks.STONE) || b.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK))
                                level.setBlock(r, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); }
                        var below = level.getBlockState(q.below());
                        if (below.isAir() || !below.getFluidState().isEmpty()) level.setBlock(q.below(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
                    }
                }
                if ((col[0] & 31) == 0 && System.nanoTime() > end) return false;
            }
            return true;
        });
    }
    static void sweepTrees(ServerLevel level, Canvas c, int x0, int z0, int ww, int wd, int by) {
        final int xa = x0 - 6, xb = x0 + ww + 6, za = z0 - 6, zb = z0 + wd + 6;
        final int[] col = {0}; final int w = xb - xa + 1, total = w * (zb - za + 1);
        SpawnRoads.poll(() -> {
            long end = System.nanoTime() + 8_000_000L; BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            while (col[0] < total) {
                int x = xa + col[0] % w, z = za + col[0] / w; col[0]++;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                for (int y = by - 2; y <= by + 40; y++) {
                    p.set(x, y, z); var st = level.getBlockState(p);
                    if ((st.is(net.minecraft.tags.BlockTags.LEAVES) || st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.world.level.block.Blocks.VINE)) && !c.recorded(p.immutable()))
                        level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                }
                if ((col[0] & 31) == 0 && System.nanoTime() > end) return false;
            }
            return true;
        });
    }

    /** Full build on a loaded/loadable ServerLevel (dev command and the town builder). baseY = ground block level. */
    public static BlockPos placeLive(ServerLevel level, Site s, int cx, int cz, Rotation rot, long seed, Integer forcedBaseY) {
        int ww = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sz() : s.sx();
        int wd = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90 ? s.sx() : s.sz();
        int x0 = cx - ww / 2, z0 = cz - wd / 2;
        forceLoad(level, x0 - 2 - net.indcomplex.core.Ground.MARGIN, z0 - 2 - net.indcomplex.core.Ground.MARGIN, x0 + ww + 2 + net.indcomplex.core.Ground.MARGIN, z0 + wd + 2 + net.indcomplex.core.Ground.MARGIN);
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
        Canvas c = build(level, clip, s, x0, baseY, z0, rot, seed);
        // plants that lost their ground while the site was painted drop as items: sweep them (they used to lie on the floors)
        for (var it : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(x0 - 4, baseY - 4, z0 - 4, x0 + ww + 4, baseY + 70, z0 + wd + 4))) it.discard();
        spawnNpcs(level, c);
        placeMachines(level, c);
        placeGuards(level, c);
        for (Canvas.Label l : c.labels) label(level, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
        return new BlockPos(cx, baseY, cz);
    }
}
