/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The warehouse building of a site: one of four looks, picked by whoever bought access there first. It goes only where nothing of anybody
 * stands or is owned (and, on land that has been around, nobody has spent a minute). Once a look is picked, the lot is levelled and the
 * whole building put up in one go, after one more look at the land in that same tick: nothing set down in between is ever overwritten.
 */
public final class MineShed {
    private MineShed() {}

    public static final String[] LOOKS = {"timber", "steel", "sawtooth", "arch"};
    public static final String[] LOOK_NAMES = {"Timber barn", "Steel shed", "Sawtooth brick works", "Arched hut"};
    private static final int W = 29, D = 23, HIGH = 16;
    static final long OLD_LAND_TICKS = 1200;

    /** floor level + 1 of the warehouse: the counter stands here */
    static int y(MineSites.Site s) { return s.quarry() ? s.rim : s.y; }

    private static Rotation rotation(MineSites.Site s) {
        Direction[] u = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};   // world direction of +u per rot
        Direction front = s.quarry() ? u[s.rot & 3].getOpposite() : u[s.rot & 3];
        return switch (front) { case SOUTH -> Rotation.NONE; case WEST -> Rotation.CLOCKWISE_90; case NORTH -> Rotation.CLOCKWISE_180; default -> Rotation.COUNTERCLOCKWISE_90; };
    }

    private static BlockPos origin(MineSites.Site s) {
        int[] w = OreApi.warehouse(s);
        return new BlockPos(w[0], y(s), w[1]).subtract(StructureTemplate.transform(new BlockPos(14, 1, 11), Mirror.NONE, rotation(s), BlockPos.ZERO));
    }

    /** World position of a point of the building's plan (x across the front, z from the back wall to the apron), at walking height. */
    static BlockPos world(MineSites.Site s, int x, int z) {
        return origin(s).offset(StructureTemplate.transform(new BlockPos(x, 1, z), Mirror.NONE, rotation(s), BlockPos.ZERO));
    }

    /** {x0,z0,x1,z1} of the building */
    static int[] footprint(MineSites.Site s) {
        BlockPos a = world(s, 0, 0), b = world(s, W - 1, D - 1);
        return new int[]{Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ())};
    }

    /** the lot in site coordinates {u0,u1,v0,v1}: the building, room round it and the apron toward the site */
    private static int[] lotUV(MineSites.Site s) {
        return s.quarry() ? new int[]{s.a + 53, s.a + 90, -18, 18} : new int[]{-90, -51, -18, 18};   // clear of the site's own ground
    }

    static int[] lot(MineSites.Site s) {
        int[] l = lotUV(s), p = s.w(l[0], l[2]), q = s.w(l[1], l[3]);
        return new int[]{Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.max(p[0], q[0]), Math.max(p[1], q[1])};
    }

    static boolean inShed(MineSites.Site s, BlockPos p) {
        int[] f = footprint(s);
        return p.getX() >= f[0] && p.getX() <= f[2] && p.getZ() >= f[1] && p.getZ() <= f[3] && p.getY() >= y(s) - 1 && p.getY() < y(s) + HIGH;
    }

    static void tick(MinecraftServer server) {
        if (!OreApi.on() || server.getTickCount() % 40 != 23) return;
        ServerLevel ow = server.overworld();
        try {
            OreData d = OreData.get(server);
            for (MineSites.Site s : MineSites.all()) {
                if (d.shedRefused.contains(s.id)) continue;
                boolean near = false;
                for (ServerPlayer p : ow.players()) { double dx = p.getX() - s.x, dz = p.getZ() - s.z; if (dx * dx + dz * dz < 400.0 * 400.0) { near = true; break; } }
                if (near) work(ow, d, s);
            }
        } catch (Exception e) { IndComplex.LOG.warn("mining: warehouse tick failed", e); }
    }

    static Boolean verdict(ServerLevel ow, OreData d, MineSites.Site s) {
        if (d.shedRefused.contains(s.id)) return false;
        if (d.shedLots.contains(s.id)) return true;
        int[] b = ringed(s);
        if (!ChunkGate.ready(ow, b[0], b[1], b[2], b[3])) return null;
        String no = test(ow, s, b);
        if (no != null) {
            d.shedRefused.add(s.id); d.setDirty();
            IndComplex.LOG.warn("mining: no warehouse building at {}, {}: nothing changed there", s.id, no);
            return false;
        }
        d.shedLots.add(s.id); d.setDirty();
        return true;
    }

    /** the lot and the ring round it that levelling blends into the land */
    private static int[] ringed(MineSites.Site s) {
        int[] b = lot(s);
        return new int[]{b[0] - 6, b[1] - 6, b[2] + 6, b[3] + 6};
    }

    private static final Map<String, Long> WAITING = new HashMap<>();

    static void work(ServerLevel ow, OreData d, MineSites.Site s) {
        String done = s.id + "|done";
        if (d.shedChunks.contains(done) || verdict(ow, d, s) != Boolean.TRUE) return;
        Integer look = d.looks.get(s.id);
        if (look == null) {
            if (!d.hasAnyAccess(s.id)) return;
            look = Math.floorMod(s.id.hashCode(), LOOKS.length);
            d.looks.put(s.id, look); d.setDirty();   // the same look for good, and no later buyer is offered another
        }
        int[] r = ringed(s);
        if (!ChunkGate.ready(ow, r[0] - 16, r[1] - 16, r[2] + 16, r[3] + 16)) return;
        Long next = WAITING.get(s.id);
        if (next != null && next > ow.getGameTime() && next - ow.getGameTime() <= 200) return;
        String no = against(ow, s, r);
        if (no != null) {   // something was set down since the first look: wait, never build over it
            if (next == null) for (ServerPlayer p : ow.players()) if (d.hasAccess(p.getUUID().toString(), s.id) || companyHas(p, d, s.id))
                OreWork.say(p, "The warehouse at " + s.name + " can't go up yet: " + no + ". Clear it and the building follows.");
            WAITING.put(s.id, ow.getGameTime() + 200);
            return;
        }
        net.indcomplex.world.Fresh.clear(ow, r[0], r[1], r[2], r[3]);
        int[] l = lotUV(s);
        for (int cx = r[0] >> 4; cx <= r[2] >> 4; cx++) for (int cz = r[1] >> 4; cz <= r[3] >> 4; cz++)
            MineBuilder.level(ow, s, l[0], l[1], l[2], l[3], y(s), cx, cz);
        for (int cx = r[0] >> 4; cx <= r[2] >> 4; cx++) for (int cz = r[1] >> 4; cz <= r[3] >> 4; cz++) {
            place(ow, s, look, cx, cz);
            d.shedChunks.add(s.id + "|" + ChunkPos.asLong(cx, cz));
        }
        d.shedChunks.add(done); d.setDirty();
        WAITING.remove(s.id);
    }

    private static boolean companyHas(ServerPlayer p, OreData d, String siteId) {
        String c = OreWork.companyAccount(p.server, p.getUUID());
        return c != null && d.hasAccess(c, siteId);
    }

    /** null = the lot is free, else what is against it (the first look, on land that may have been around) */
    private static String test(ServerLevel ow, MineSites.Site s, int[] b) {
        for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++) for (int cz = b[1] >> 4; cz <= b[3] >> 4; cz++)
            if (ow.getChunk(cx, cz).getInhabitedTime() >= OLD_LAND_TICKS) return "someone has spent time on its land";
        return against(ow, s, b);
    }

    /** null = nothing of anybody on this ground, else what: owned land, a container, sign or machine, or anything built. */
    private static String against(ServerLevel ow, MineSites.Site s, int[] b) {
        PropertyData pd = PropertyData.get(ow);
        for (List<Claim> claims : List.of(pd.deeds, pd.exts, List.copyOf(pd.lots.values()))) for (Claim c : claims)
            if (c.owner != null && c.x0 <= b[2] && c.x1 >= b[0] && c.z0 <= b[3] && c.z1 >= b[1]) return "it would reach onto owned land";
        for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++) for (int cz = b[1] >> 4; cz <= b[3] >> 4; cz++)
            for (BlockPos p : ow.getChunk(cx, cz).getBlockEntitiesPos())
                if (ow.getBlockState(p).hasBlockEntity() && !ow.getBlockState(p).is(net.minecraft.world.level.block.Blocks.BEE_NEST) && p.getY() >= y(s) - 4 && p.getX() >= b[0] && p.getX() <= b[2] && p.getZ() >= b[1] && p.getZ() <= b[3]
                        && !net.indcomplex.world.Fresh.generated(ow, p, ow.getBlockState(p))) return "a container, sign or machine stands at " + p.toShortString();
        String at = net.indcomplex.factions.MapSites.standing(ow, b[0], b[1], b[2], b[3], y(s) - 1);
        return at == null ? null : at + " stands on it";
    }

    private static void place(ServerLevel ow, MineSites.Site s, int look, int cx, int cz) {
        int[] f = footprint(s);
        int x0 = Math.max(f[0], cx << 4), x1 = Math.min(f[2], (cx << 4) + 15), z0 = Math.max(f[1], cz << 4), z1 = Math.min(f[3], (cz << 4) + 15);
        if (x1 < x0 || z1 < z0) return;
        var t = ow.getStructureManager().get(ResourceLocation.fromNamespaceAndPath("indcomplex", "mine/shed_" + LOOKS[look]));
        if (t.isEmpty()) { IndComplex.LOG.warn("mining: warehouse template {} missing", LOOKS[look]); return; }
        var set = new StructurePlaceSettings().setRotation(rotation(s)).setKnownShape(true)
                .setBoundingBox(new BoundingBox(x0, ow.getMinBuildHeight(), z0, x1, ow.getMaxBuildHeight() - 1, z1));
        BlockPos o = origin(s);
        t.get().placeInWorld(ow, o, o, set, ow.getRandom(), 2);
    }

    /** The building stands in this site's records at this position. */
    private static boolean built(ServerLevel l, BlockPos p) {
        if (l != l.getServer().overworld()) return false;
        OreData d = OreData.get(l.getServer());
        for (MineSites.Site s : MineSites.all()) if (inShed(s, p) && d.shedChunks.contains(s.id + "|" + ChunkPos.asLong(p))) return true;
        return false;
    }

    static void clear() { WAITING.clear(); }

    /** The building is everybody's: it is not taken down, and its racks are part of it (goods are at the ore counter). */
    static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ServerLevel sl && !e.getPlayer().isCreative() && built(sl, e.getPos())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (ExplosionEvent.Detonate e) -> {
            if (e.getLevel() instanceof ServerLevel sl) e.getAffectedBlocks().removeIf(p -> built(sl, p));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock e) -> {
            if (!(e.getLevel() instanceof ServerLevel sl) || e.getEntity().isCreative() || !built(sl, e.getPos())) return;
            var id = BuiltInRegistries.BLOCK.getKey(sl.getBlockState(e.getPos()).getBlock()).getPath();
            if (id.equals("pallet_rack") || id.equals("steel_shelving") || id.equals("tool_cabinet") || id.equals("storage_workbench")) {
                e.setCanceled(true);
                e.getEntity().displayClientMessage(net.minecraft.network.chat.Component.literal("These racks belong to the warehouse. Your goods are at the ore counter."), true);
            }
        });
    }
}
