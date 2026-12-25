/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.area;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.map.MapLayers;
import net.indcomplex.map.NationMap;
import net.indcomplex.ship.Travel;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

public final class AreaSites {
    private AreaSites() {}

    /** How near a player must be to a chunk's middle for it to be built. */
    private static final int NEAR = 192;
    private static final int FLAGS = 2 | 16;
    private static boolean stops;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(AreaSites::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> stops = false);
        marks();
    }

    static final class Done extends SavedData {
        final LongOpenHashSet chunks = new LongOpenHashSet();
        static Done of(MinecraftServer sv) {
            return sv.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Done::new, Done::load), "indc_areas");
        }
        static Done load(CompoundTag t, HolderLookup.Provider r) {
            Done d = new Done();
            for (long k : t.getLongArray("chunks")) d.chunks.add(k);
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            t.putLongArray("chunks", chunks.toLongArray());
            return t;
        }
    }

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        int tc = sv.getTickCount();
        if (!NationMap.mapMode || tc < 220 || tc % 2 != 1) return;
        ServerLevel lv = sv.overworld();
        try {
            if (!stops) { stops = true; harbours(lv); }
            step(lv);
        } catch (Exception ex) { IndComplex.LOG.error("[area] build step failed", ex); }
    }

    /** Passenger harbours of the new areas, on the quay. */
    private static void harbours(ServerLevel lv) {
        for (AreaData.Zone a : AreaData.all()) {
            if (a.harbour() == null) continue;
            Travel.addStop(lv, harbourSpot(a), a.title() + " harbour", a.nation(), "harbour");
        }
    }
    static BlockPos harbourSpot(AreaData.Zone a) {
        int in = 8;
        int x = a.harbour()[0] + (a.dir() == 1 ? -in : a.dir() == 3 ? in : 0), z = a.harbour()[1] + (a.dir() == 0 ? in : a.dir() == 2 ? -in : 0);
        return new BlockPos(x, a.y(), z);
    }

    /** At most one chunk per call: the loaded, unbuilt one nearest to a player, so what a player stands on is finished first. */
    private static void step(ServerLevel lv) {
        if (lv.players().isEmpty()) return;
        Done done = Done.of(lv.getServer());
        for (ServerPlayer p : lv.players()) {
            AreaData.Zone best = null;
            int bx = 0, bz = 0;
            long bd = Long.MAX_VALUE;
            for (AreaData.Zone a : AreaData.all()) {
                for (int[] box : AreaLayout.boxes(a)) {
                    if (away(box, p.getBlockX(), p.getBlockZ()) > NEAR) continue;
                    int cx0 = Math.max(box[0] >> 4, (p.getBlockX() - NEAR) >> 4), cx1 = Math.min((box[2] - 1) >> 4, (p.getBlockX() + NEAR) >> 4);
                    int cz0 = Math.max(box[1] >> 4, (p.getBlockZ() - NEAR) >> 4), cz1 = Math.min((box[3] - 1) >> 4, (p.getBlockZ() + NEAR) >> 4);
                    for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
                        long dx = cx * 16 + 8 - p.getBlockX(), dz = cz * 16 + 8 - p.getBlockZ(), d = dx * dx + dz * dz;
                        if (d >= bd || done.chunks.contains(ChunkPos.asLong(cx, cz)) || !ChunkGate.hasChunk(lv, cx, cz)) continue;
                        best = a; bx = cx; bz = cz; bd = d;
                    }
                }
            }
            if (best == null) continue;
            build(lv, best, bx, bz);
            done.chunks.add(ChunkPos.asLong(bx, bz));
            done.setDirty();
            return;
        }
    }
    private static int away(int[] r, int x, int z) {
        return Math.max(Math.max(Math.max(r[0] - x, x - r[2]), 0), Math.max(Math.max(r[1] - z, z - r[3]), 0));
    }

    static void build(ServerLevel lv, AreaData.Zone a, int cx, int cz) {
        int level = a.y() - 1;   // the ground block: the map's height is the first air block above it
        List<int[]> hs = new ArrayList<>();
        List<String[]> what = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            int x = cx * 16 + dx, z = cz * 16 + dz;
            hs.clear();
            what.clear();
            if (!AreaLayout.column(a, x, z, (h, block, detail) -> { hs.add(new int[]{h}); what.add(new String[]{block, detail}); })) continue;
            if (claimed(lv, x, z)) {   // sold land may already be built on: only add into empty space, never clear, fill or replace
                for (int i = 0; i < hs.size(); i++) gently(lv, pos, x, z, level, hs.get(i)[0], what.get(i)[0], what.get(i)[1]);
                continue;
            }
            boolean ground = false, wall = false;
            for (int[] h : hs) { if (h[0] == 0) ground = true; if (h[0] < 0) wall = true; }
            if (ground && !flatten(lv, pos, x, z, level) && !wall) continue;   // the quay wall goes down into the water whatever is there
            for (int i = 0; i < hs.size(); i++) put(lv, pos.set(x, level + hs.get(i)[0], z), what.get(i)[0], what.get(i)[1]);
        }
    }

    private static boolean claimed(ServerLevel lv, int x, int z) {
        for (var c : net.indcomplex.property.PropertyData.get(lv).deeds) if (c.contains(x, z)) return true;
        return false;
    }

    /** One block on sold land: above ground only into air or grass tufts, the ground only where it is still the bare natural surface. */
    private static void gently(ServerLevel lv, BlockPos.MutableBlockPos pos, int x, int z, int level, int h, String block, String detail) {
        if (h < 0) return;
        BlockState s = lv.getBlockState(pos.set(x, level + h, z));
        if (h == 0) {
            if (!(s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.SNOW_BLOCK))) return;
            BlockState over = lv.getBlockState(pos.set(x, level + 1, z));
            if (!(over.isAir() || over.canBeReplaced())) return;
        } else if (!(s.isAir() || (s.canBeReplaced() && s.getFluidState().isEmpty()))) return;
        put(lv, pos.set(x, level + h, z), block, detail);
    }

    /** Trees and bumps off, holes filled, so the ground block is at level. False when the ground is nowhere near it: leave the column. */
    private static boolean flatten(ServerLevel lv, BlockPos.MutableBlockPos pos, int x, int z, int level) {
        int top = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        int t = top;
        while (t > level - 12) {
            BlockState s = lv.getBlockState(pos.set(x, t, z));
            if (!(s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced())) break;
            t--;
        }
        if (Math.abs(t - level) > 8) return false;
        int clear = Math.max(lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, t);
        for (int y = level + 1; y <= Math.min(clear, level + 24); y++) {
            pos.set(x, y, z);
            if (!lv.getBlockState(pos).isAir() && lv.getBlockEntity(pos) == null) lv.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        for (int y = Math.max(t + 1, level - 8); y < level; y++) lv.setBlock(pos.set(x, y, z), Blocks.DIRT.defaultBlockState(), FLAGS);
        return true;
    }

    private static void put(ServerLevel lv, BlockPos p, String block, String detail) {
        if (block.equals("lamp")) {
            net.minecraft.core.Direction dir = net.minecraft.core.Direction.byName(detail);
            Lamps.street((q, s) -> lv.setBlock(q, s, FLAGS), p.immutable(), dir);
            return;
        }
        if (block.equals("sign")) { sign(lv, p.immutable(), detail); return; }
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block));
        if (b == Blocks.AIR) return;
        BlockState s = b.defaultBlockState();
        for (Property<?> prop : s.getProperties()) {
            String name = prop.getName();
            if (detail.contains("=")) { for (String kv : detail.split(",")) if (kv.startsWith(name + "=")) s = with(s, prop, kv.substring(name.length() + 1)); }
            else if ((name.equals("north") || name.equals("south") || name.equals("east") || name.equals("west")))
                s = with(s, prop, detail.contains(name.substring(0, 1)) ? "true" : "false");
        }
        lv.setBlock(p, s, FLAGS);
    }
    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> prop, String value) {
        return prop.getValue(value).map(v -> s.setValue(prop, v)).orElse(s);
    }

    private static void sign(ServerLevel lv, BlockPos p, String text) {
        lv.setBlock(p, Blocks.OAK_SIGN.defaultBlockState(), FLAGS);
        if (!(lv.getBlockEntity(p) instanceof SignBlockEntity be)) return;
        SignText t = new SignText();
        String[] lines = text.split("\\|", -1);
        for (int i = 0; i < lines.length && i < 4; i++) t = t.setMessage(i, Component.literal(lines[i]));
        be.setText(t, true);
        be.setText(t, false);
        be.setChanged();
        lv.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
    }

    /** Map marks of the new areas. Reads only the areas file, never a chunk. Airports mark themselves. */
    private static void marks() {
        MapLayers.add(MapLayers.PORTS, (p, out) -> {
            for (AreaData.Zone a : AreaData.all()) if (a.harbour() != null)
                out.accept(MapLayers.Mark.at("area_port_" + a.id(), a.title() + " harbour", a.harbour()[0], a.harbour()[1]).text("Harbour and quay"));
        });
        MapLayers.add(MapLayers.LAUNCH, (p, out) -> {
            for (AreaData.Zone a : AreaData.all()) for (int i = 0; i < a.launch().size(); i++) {
                int[] r = a.launch().get(i);
                out.accept(MapLayers.Mark.at("area_launch_" + a.id() + i, a.title() + " launch ground " + (i + 1), (r[0] + r[2]) / 2, (r[1] + r[3]) / 2)
                        .text("Flat ground for launches").area(r[2] - r[0], r[3] - r[1]));
            }
        });
        MapLayers.add(MapLayers.LAND_SALE, (p, out) -> {
            if (!Lanes.on("parks")) return;
            for (AreaData.Zone a : AreaData.all()) for (int i = 0; i < a.plots().size(); i++) {
                AreaData.Plot plot = a.plots().get(i);
                if (Parks.owned(p.server, plot.id()) != null) continue;
                int[] r = plot.r();
                out.accept(MapLayers.Mark.at("area_" + plot.id(), a.title() + " plot " + (i + 1), (r[0] + r[2]) / 2, (r[1] + r[3]) / 2)
                        .text("Industrial park plot, " + Parks.money(Parks.price(p, a, plot))).area(r[2] - r[0], r[3] - r[1]));
            }
        });
    }
}
