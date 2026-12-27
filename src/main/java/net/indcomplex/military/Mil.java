/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.military;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

/** Military module: nation air bases beside every capital, four tiers of outposts, radar/AA/SAM, base alerts and restocking. */
public final class Mil {
    private Mil() {}
    static BlockBehaviour.Properties props() { return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3f, 12f).sound(SoundType.METAL).noOcclusion(); }
    public static final DeferredBlock<Gear.MilBlock> RADAR = Reg.BLOCKS.register("radar_dish", () -> new Gear.MilBlock(Gear.Kind.RADAR, props()));
    public static final DeferredBlock<Gear.MilBlock> AA = Reg.BLOCKS.register("aa_gun", () -> new Gear.MilBlock(Gear.Kind.AA, props()));
    public static final DeferredBlock<Gear.MilBlock> SAM = Reg.BLOCKS.register("sam_launcher", () -> new Gear.MilBlock(Gear.Kind.SAM, props()));
    public static final DeferredItem<BlockItem> RADAR_ITEM = Reg.item("radar_dish", p -> new BlockItem(RADAR.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredItem<BlockItem> AA_ITEM = Reg.item("aa_gun", p -> new BlockItem(AA.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredItem<BlockItem> SAM_ITEM = Reg.item("sam_launcher", p -> new BlockItem(SAM.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Gear.RadarBE>> RADAR_BE =
            Reg.BLOCK_ENTITIES.register("radar_dish", () -> BlockEntityType.Builder.of(Gear.RadarBE::new, RADAR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Gear.TurretBE>> TURRET_BE =
            Reg.BLOCK_ENTITIES.register("air_defense", () -> BlockEntityType.Builder.of(Gear.TurretBE::new, AA.get(), SAM.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<Gear.SamMissile>> SAM_MISSILE = Reg.ENTITIES.register("sam_missile",
            () -> EntityType.Builder.<Gear.SamMissile>of(Gear.SamMissile::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune().build("sam_missile"));

    static final Deque<Ctx> QUEUE = new ArrayDeque<>();
    private static final class Pending {
        final ServerLevel lv; final int[] box; final Runnable start; int since = -1;
        MilData.Site site;
        boolean repair;
        Pending(ServerLevel lv, int[] box, Runnable start) { this.lv = lv; this.box = box; this.start = start; }
    }
    private static final Deque<Pending> PENDING = new ArrayDeque<>();
    static final Map<String, Long> PROVOKED = new HashMap<>();
    static final Map<Integer, List<UUID>> PURSUIT = new HashMap<>();
    static final int CELL = 760;
    static final String[] NATIONS = net.indcomplex.factions.Nation.ALL.keySet().toArray(new String[0]);

    public static void init(IEventBus modBus) {
        Hooks.settlementBuilt.add(Mil::settlement);
        Hooks.vehicleStolen.add(Mil::stolen);
        var prev = Hooks.alarm;
        Hooks.alarm = (l, p, c, r) -> { if (prev != null) prev.raise(l, p, c, r); try { converge(l, p, 150); } catch (Exception ignored) {} };
        Hooks.structureFinders.add(Mil::nearby);
        NeoForge.EVENT_BUS.addListener(Mil::tick);
        NeoForge.EVENT_BUS.addListener(Mil::commands);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> {
            MilData md = MilData.get(e.getServer().overworld());
            for (Pending p : PENDING) if (p.site != null && p.site.kind.equals("base") && md.sites.remove(p.site)) md.setDirty();
            dropRepairs(e.getServer().overworld());
            for (Ctx x : QUEUE) if (x.c.noSkirt) while (!x.steps.isEmpty()) try { x.steps.remove(0).run(); } catch (Exception ex) { IndComplex.LOG.error("military: build step failed", ex); }
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { QUEUE.clear(); PENDING.clear(); });
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel lv) || net.indcomplex.underworld.Gang.is(e.getTarget())) return;
            MilData.Site s = MilData.get(lv.getServer().overworld()).nearest(e.getTarget().blockPosition(), 90);
            if (s != null) PROVOKED.put(p.getUUID() + s.nation, (long) lv.getServer().getTickCount() + 6000);
        });
    }

    // ---------------------------------------------------------------- nations + hostility
    public static boolean hostile(ServerPlayer p, String nation) {
        if (nation == null || nation.isEmpty()) return false;
        if (Hooks.standing.get(p, nation) <= -40) return true;
        Long t = PROVOKED.get(p.getUUID() + nation);
        return t != null && t > p.server.getTickCount();
    }
    static String nationOf(ServerLevel lv, BlockPos p) {
        String n = Hooks.nationAt.at(lv, p);
        if (n != null) return n;
        String bio = lv.getBiome(p).unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (bio.contains("ocean") || bio.contains("river")) return null;
        String nn = net.indcomplex.factions.NewNations.byBiome(bio); if (nn != null) return nn;
        if (bio.contains("mangrove") || bio.contains("swamp")) return "saltmarsh";
        if (bio.contains("stony_shore") || bio.contains("snowy_beach")) return "ironhaven";
        if (bio.contains("snow") || bio.contains("frozen") || bio.contains("taiga") || bio.contains("grove") || bio.contains("peak") || bio.contains("ice")) return "ostrand";
        if (bio.contains("badlands") || bio.contains("desert") || bio.contains("mesa")) return "red_mesa";
        if (bio.contains("jungle") || bio.contains("bamboo") || bio.contains("forest")) return "verdant";
        if (bio.contains("warm") || bio.contains("lukewarm")) return "brinehold";
        if (bio.contains("beach") || bio.contains("plains") || bio.contains("savanna") || bio.contains("meadow")) return "valemont";
        return null;
    }

    // ---------------------------------------------------------------- settlements -> bases / checkpoints
    private static void settlement(ServerLevel lv, BlockPos center, String nation, String kind, int radius) {
        switch (kind) {
            case "capital" -> { if (!net.indcomplex.factions.MapSites.queueMapBase(lv, nation)) queueBaseBeside(lv, center, nation, radius); }
            case "town", "port" -> queueOutpost(lv, outpostSpot(center, radius, 1), nation, 2 + (center.hashCode() & 1), null, null);
            case "village" -> queueOutpost(lv, outpostSpot(center, radius, 2), nation, 1, null, null);
            default -> {}
        }
    }
    /** {x0, z0, x1, z1} of the outpost settlement() puts beside a town or village centred at x, z (core/Planned). */
    public static int[] plannedOutpost(int x, int z, int side, int radius) {
        BlockPos p = outpostSpot(new BlockPos(x, 0, z), radius, side, true);
        int tier = side == 1 ? 3 : 1;   // a town gets tier 2 or 3: the larger
        int sw = Outposts.size(tier), sd = Outposts.depth(tier);
        if (Math.floorMod(p.getX() * 7 + p.getZ() * 13, 4) % 2 == 1) { int t = sw; sw = sd; sd = t; }
        return new int[]{p.getX() - sw / 2 - 4, p.getZ() - sd / 2 - 4, p.getX() + sw / 2 + 4, p.getZ() + sd / 2 + 4};
    }
    private static BlockPos outpostSpot(BlockPos c, int radius, int side) { return outpostSpot(c, radius, side, net.indcomplex.map.NationMap.mapMode); }
    /** {@code onMap}: the spot as a nations-map world picks it (core/KeepOut asks that in any world). */
    private static BlockPos outpostSpot(BlockPos c, int radius, int side, boolean onMap) {
        BlockPos p = centerEdge(c, radius, side);
        if (onMap && net.indcomplex.core.KeepOut.on() && !clear(p)) for (int k = 1; k < 4; k++) { BlockPos q = centerEdge(c, radius, side + k); if (clear(q)) { p = q; break; } }
        return onMap && p.getX() == 935 && p.getZ() == -36 ? p.north(8) : p;
    }
    /** Room for the largest town outpost: dry, no road or rail, no planned place. */
    private static boolean clear(BlockPos p) {
        int h = 28;
        var map = net.indcomplex.map.NationMap.get();
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (map.heightAt(p.getX() + a * h, p.getZ() + b * h) < 63) return false;
        if (net.indcomplex.core.KeepOut.onLine(p.getX() - h, p.getZ() - h, p.getX() + h, p.getZ() + h)) return false;
        if (places == null) places = net.indcomplex.core.KeepOut.places();
        for (var x : places) if (x.x0() <= p.getX() + h && x.x1() >= p.getX() - h && x.z0() <= p.getZ() + h && x.z1() >= p.getZ() - h) return false;
        return true;
    }
    private static volatile List<net.indcomplex.core.KeepOut.Box> places;
    private static BlockPos centerEdge(BlockPos c, int radius, int side) {
        int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        int[] d = dirs[Math.floorMod(c.getX() * 31 + c.getZ() + side, 4)];
        int dist = radius + 40;
        return new BlockPos(c.getX() + d[0] * dist, c.getY(), c.getZ() + d[1] * dist);
    }
    static int height(ServerLevel lv, int x, int z) { return net.indcomplex.core.ChunkGate.height(lv, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z); }

    /** A pad here would be built over one of Puerto Esmeral's roads (ids cap_*). */
    private static boolean onCapitalRoad(int x0, int z0, int x1, int z1) {
        for (var r : net.indcomplex.living.road.LivingRoads.lines()) {
            if (!r.id().startsWith("cap_")) continue;
            int[][] p = r.pts();
            for (int i = 0; i + 1 < p.length; i++)
                if (new java.awt.geom.Line2D.Double(p[i][0], p[i][1], p[i + 1][0], p[i + 1][1]).intersects(x0 - 9, z0 - 9, x1 - x0 + 18, z1 - z0 + 18)) return true;
        }
        return false;
    }

    static void queueBaseBeside(ServerLevel lv, BlockPos cap, String nation, int radius) {
        int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        double best = 1e18; int bi = 0; int[] bc = {cap.getX(), cap.getZ()};
        MilData d = MilData.get(lv.getServer().overworld());
        for (int i = 0; i < 4; i++) for (int extra : new int[]{0, 70, 150}) {
            int dist = radius + 20 + (dirs[i][0] != 0 ? Base.D : Base.W) / 2 + 20 + extra;
            int bx = cap.getX() + dirs[i][0] * dist, bz = cap.getZ() + dirs[i][1] * dist;
            int halfX = (dirs[i][0] != 0 ? Base.D / 2 : Base.W / 2) + 14, halfZ = (dirs[i][0] != 0 ? Base.W / 2 : Base.D / 2) + 14;
            int wet = 0, lo = 9999, hi = -9999;
            int[] hs = new int[9 * 7]; int hn = 0;
            for (int a = 0; a < 9; a++) for (int b = 0; b < 7; b++) {
                int px = bx - halfX + (halfX * 2) * a / 8, pz = bz - halfZ + (halfZ * 2) * b / 6;
                int h = height(lv, px, pz);
                if (h < net.indcomplex.core.ChunkGate.sea(lv) + 1) wet++;
                hs[hn++] = h;
            }
            java.util.Arrays.sort(hs); lo = hs[5]; hi = hs[hn - 6];   // robust range (drops the 5 extremes each side)
            double score = wet * 40 + (hi - lo) + extra * 0.05 + (d.nearest(new BlockPos(bx, 0, bz), 120) != null ? 5000 : 0)
                    + (onCapitalRoad(bx - halfX, bz - halfZ, bx + halfX, bz + halfZ) ? 100000 : 0);
            if (score < best) { best = score; bi = i; bc = new int[]{bx, bz}; }
        }
        IndComplex.LOG.info("military: {} air base spot {} {} score {}", nation, bc[0], bc[1], (int) best);
        Rotation rot = new Rotation[]{Rotation.NONE, Rotation.COUNTERCLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.CLOCKWISE_90}[bi];
        queueBase(lv, new BlockPos(bc[0], 0, bc[1]), nation, rot, null);
    }

    // ---------------------------------------------------------------- building
    static int groundBase(ServerLevel lv, int cx, int cz, int hx, int hz) {
        int[] h = new int[25]; int i = 0;
        for (int a = 0; a < 5; a++) for (int b = 0; b < 5; b++) h[i++] = height(lv, cx - hx + (2 * hx) * a / 4, cz - hz + (2 * hz) * b / 4);
        Arrays.sort(h);
        return Math.max(h[14], net.indcomplex.core.ChunkGate.sea(lv) + 1) - 1;
    }
    static boolean sideways(Rotation r) { return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90; }

    public static boolean unfinished(int x, int z) {
        for (Pending p : PENDING) if (p.site != null && p.site.kind.equals("base") && Math.abs(p.site.center.getX() - x) < 120 && Math.abs(p.site.center.getZ() - z) < 120) return true;
        for (Ctx c : QUEUE) if (c.site.kind.equals("base") && Math.abs(c.site.center.getX() - x) < 120 && Math.abs(c.site.center.getZ() - z) < 120) return true;
        return false;
    }

    public static MilData.Site queueBase(ServerLevel lv, BlockPos center, String nation, Rotation rot, Integer forcedY) {
        int ww = sideways(rot) ? Base.D : Base.W, wd = sideways(rot) ? Base.W : Base.D;
        return queue(lv, center, nation, "base", 5, rot, forcedY, Base.W, Base.D, ww, wd, x -> Base.build(x));
    }
    public static MilData.Site queueOutpost(ServerLevel lv, BlockPos center, String nation, int tier, Integer forcedY, Rotation forcedRot) {
        int t = Math.max(1, Math.min(4, tier));
        Rotation rot = forcedRot != null ? forcedRot : Rotation.values()[Math.floorMod(center.getX() * 7 + center.getZ() * 13, 4)];
        int sw = Outposts.size(t), sd = Outposts.depth(t);
        int ww = sideways(rot) ? sd : sw, wd = sideways(rot) ? sw : sd;
        return queue(lv, center, nation, "outpost", t, rot, forcedY, sw, sd, ww, wd, x -> Outposts.build(x, t));
    }
    private static boolean repairing;
    private static MilData.Site queue(ServerLevel lv, BlockPos center, String nation, String kind, int tier, Rotation rot, Integer forcedY, int sw, int sd, int ww, int wd,
                                      java.util.function.Consumer<Ctx> builder) {
        int x0 = center.getX() - ww / 2, z0 = center.getZ() - wd / 2;
        int baseY = forcedY != null ? forcedY : groundBase(lv, center.getX(), center.getZ(), ww / 2, wd / 2);
        MilData.Site s = new MilData.Site(); s.nation = nation; s.kind = kind; s.tier = tier; s.w = ww; s.d = wd; s.center = new BlockPos(center.getX(), baseY, center.getZ());
        MilData.get(lv.getServer().overworld()).add(s);
        try { Hooks.reservedAreas.add(new BoundingBox(x0 - 4, lv.getMinBuildHeight(), z0 - 4, x0 + ww + 3, lv.getMaxBuildHeight() - 1, z0 + wd + 3)); } catch (Throwable ignored) { }
        BoundingBox clip = new BoundingBox(x0 - 12 - net.indcomplex.core.Ground.MARGIN, lv.getMinBuildHeight(), z0 - 12 - net.indcomplex.core.Ground.MARGIN, x0 + ww + 11 + net.indcomplex.core.Ground.MARGIN, lv.getMaxBuildHeight() - 1, z0 + wd + 11 + net.indcomplex.core.Ground.MARGIN);
        int[] gate = {x0 - 12 - net.indcomplex.core.Ground.MARGIN, z0 - 12 - net.indcomplex.core.Ground.MARGIN, x0 + ww + 12 + net.indcomplex.core.Ground.MARGIN, z0 + wd + 12 + net.indcomplex.core.Ground.MARGIN};
        final boolean repair = repairing;
        Pending waits = new Pending(lv, gate, () -> {
            // an outpost does not flatten what stands there (the same test as a map site's); it is dropped from the record, nothing changes
            java.util.function.BiPredicate<net.minecraft.world.level.block.state.BlockState, BlockPos> left = repair
                    ? leftover(lv, nation, tier, rot, x0, z0, ww, wd, baseY) : (bs, bp) -> false;
            String at = kind.equals("outpost") ? net.indcomplex.factions.MapSites.standing(lv, x0, z0, x0 + ww - 1, z0 + wd - 1, baseY, left) : null;
            if (at == null && kind.equals("outpost") && net.indcomplex.core.Planned.taken(lv, new BoundingBox(x0, 0, z0, x0 + ww - 1, 0, z0 + wd - 1), false)) at = "planned land";
            if (at == null && Hooks.claimed.test(new BoundingBox(x0 - 12, 0, z0 - 12, x0 + ww + 11, 0, z0 + wd + 11))) at = "a player's land claim";
            if (at == null && net.indcomplex.aviation.AtcTower.inOffLimits(x0 - 12, z0 - 12, x0 + ww + 11, z0 + wd + 11)) at = "an off-limits repair zone";
            if (at == null && repair) at = theirsNear(lv, x0, z0, ww, wd);
            if (at != null) {
                IndComplex.LOG.warn("military: {} outpost at {} {} stopped, {} stands on its land, nothing changed", nation, center.getX(), center.getZ(), at);
                MilData md = MilData.get(lv.getServer().overworld()); md.sites.remove(s); md.setDirty();
                return;
            }
            net.indcomplex.world.Fresh.clear(lv, x0 - 12, z0 - 12, x0 + ww + 11, z0 + wd + 11);
            Canvas c = new Canvas(lv, clip, x0, baseY, z0, sw, sd, rot, (long) center.getX() * 341873128712L + center.getZ() * 132897987541L + tier);
            c.noSkirt = repair;
            Ctx x = new Ctx(lv, s, c, Sty.get(nation));
            x.gate = gate;
            builder.accept(x);
            x.steps.add(() -> { for (MilData.Slot sl : s.slots) spawnSlot(lv, s, sl); MilData.get(lv.getServer().overworld()).setDirty(); });
            if (repair) x.steps.add(() -> net.indcomplex.living.town.TownFix.leaves(x0 - 8, z0 - 8, x0 + ww + 7, z0 + wd + 7));
            QUEUE.add(x);
        });
        waits.site = s;
        waits.repair = repair;
        PENDING.add(waits);
        IndComplex.LOG.info("military: queued {} {} tier {} at {} {} (y {})", nation, kind, tier, center.getX(), center.getZ(), baseY);
        return s;
    }

    /** Tier 1 only, and only where the footprint lies across newly made land and kept land: the kept side still has this
     *  outpost's road, sandbags and crates from before the other side was made again. Those do not count as somebody's build. */
    private static java.util.function.BiPredicate<net.minecraft.world.level.block.state.BlockState, BlockPos> leftover(
            ServerLevel lv, String nation, int tier, Rotation rot, int x0, int z0, int ww, int wd, int baseY) {
        boolean fresh = false, kept = false;
        for (int x : new int[]{x0, x0 + ww - 1}) for (int z : new int[]{z0, z0 + wd - 1})
            if (net.indcomplex.world.FreshLand.isFresh(x, z)) fresh = true; else kept = true;
        if (tier != 1 || !fresh || !kept) return (s, p) -> false;
        Sty st = Sty.get(nation);
        // where Outposts.t1 puts its road, its two crates, its barrel and its three sandbag rows: nothing else is ours
        Canvas at = new Canvas(lv, new BoundingBox(x0, baseY, z0, x0 + ww - 1, baseY + 3, z0 + wd - 1), x0, baseY, z0, Outposts.size(1), Outposts.depth(1), rot, 0);
        Set<BlockPos> road = new HashSet<>();
        Map<BlockPos, net.minecraft.world.level.block.Block> ours = new HashMap<>();
        for (int x = 0; x < Outposts.size(1); x++) for (int z = 7; z <= 14; z++) road.add(at.pos(x, 0, z));
        for (int[] r : new int[][]{{18, 4, 22, 5}, {6, 16, 10, 17}, {18, 16, 22, 17}})
            for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) for (int y = 1; y <= 2; y++)
                ours.put(at.pos(x, y, z), (((x + z + y) & 1) == 0 ? st.hesco1 : st.hesco2).getBlock());
        ours.put(at.pos(2, 1, 19), st.crate.getBlock());
        ours.put(at.pos(3, 1, 19), st.crate.getBlock());
        ours.put(at.pos(2, 2, 19), Blocks.BARREL);
        int good = 0, cells = 0;
        for (BlockPos p : road) {
            if (net.indcomplex.world.FreshLand.isFresh(p.getX(), p.getZ())) continue;
            cells++;
            if (roadBlock(lv.getBlockState(p))) good++;
        }
        if (cells == 0 || good * 10 < cells * 9) return (s, p) -> false;
        return (s, p) -> {
            if (net.indcomplex.world.FreshLand.isFresh(p.getX(), p.getZ())) {
                // the new land brought a ruined portal with it: its netherrack is the world's while nobody has spent a minute there
                return (s.is(Blocks.NETHERRACK) || s.is(Blocks.MAGMA_BLOCK)) && lv.getChunk(p.getX() >> 4, p.getZ() >> 4).getInhabitedTime() < 1200 && byRuinedPortal(lv, p);
            }
            if (road.contains(p)) return roadBlock(s);
            if (!s.is(ours.getOrDefault(p, Blocks.AIR))) return false;
            return !s.is(Blocks.BARREL) || lv.getBlockEntity(p) instanceof net.minecraft.world.Container c && c.isEmpty();
        };
    }
    private static boolean byRuinedPortal(ServerLevel lv, BlockPos p) {
        var all = lv.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        net.minecraft.world.level.ChunkPos at = new net.minecraft.world.level.ChunkPos(p);
        for (int cx = at.x - 1; cx <= at.x + 1; cx++) for (int cz = at.z - 1; cz <= at.z + 1; cz++)
            for (var st : lv.structureManager().startsForStructure(new net.minecraft.world.level.ChunkPos(cx, cz), x -> all.wrapAsHolder(x).is(net.minecraft.tags.StructureTags.RUINED_PORTAL))) {
                var b = st.getBoundingBox();
                if (p.getX() >= b.minX() - 16 && p.getX() <= b.maxX() + 16 && p.getZ() >= b.minZ() - 16 && p.getZ() <= b.maxZ() + 16) return true;
            }
        return false;
    }
    private static boolean roadBlock(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(Blocks.GRAY_CONCRETE) || s.is(Blocks.YELLOW_CONCRETE) || s.is(Blocks.WHITE_CONCRETE) || s.is(Blocks.POLISHED_ANDESITE);
    }

    /** The planned outposts beside built towns, hamlets and colonies that have no record. */
    public static List<net.indcomplex.map.NationMap.Site> missingOutposts(ServerLevel ow) {
        List<net.indcomplex.map.NationMap.Site> out = new ArrayList<>();
        if (!net.indcomplex.map.NationMap.mapMode) return out;
        var built = net.indcomplex.map.MapState.get(ow).built;
        MilData d = MilData.get(ow);
        for (var s : net.indcomplex.map.NationMap.get().sites) {
            if (!List.of("town", "hamlet", "colony").contains(s.kind()) || !built.contains(s.id())) continue;
            boolean near = false;   // whichever side of the town it went to when it was built
            for (BlockPos at : spots(s)) near |= d.sites.stream().anyMatch(m -> Math.abs(m.center.getX() - at.getX()) < 60 && Math.abs(m.center.getZ() - at.getZ()) < 60);
            if (!near) out.add(s);
        }
        return out;
    }
    private static boolean village(net.indcomplex.map.NationMap.Site s) { return s.kind().equals("hamlet") || s.kind().equals("town") && "farming".equals(s.variant()); }
    private static int radius(net.indcomplex.map.NationMap.Site s) { return s.kind().equals("colony") ? 72 : s.kind().equals("hamlet") ? 36 : 52; }
    private static List<BlockPos> spots(net.indcomplex.map.NationMap.Site s) {
        List<BlockPos> out = new ArrayList<>();
        for (int k = 0; k < 4; k++) out.add(centerEdge(new BlockPos(s.x(), 64, s.z()), radius(s), (village(s) ? 2 : 1) + k));
        return out;
    }
    public static BlockPos spotFor(net.indcomplex.map.NationMap.Site s) {
        return outpostSpot(new BlockPos(s.x(), 64, s.z()), radius(s), village(s) ? 2 : 1, true);
    }
    /** The floor height of what is left of a tier 1 outpost at {@code at} (its road on the kept side of new land), or null. */
    private static Integer remnant(ServerLevel ow, BlockPos at) {
        Rotation rot = Rotation.values()[Math.floorMod(at.getX() * 7 + at.getZ() * 13, 4)];
        int ww = sideways(rot) ? Outposts.depth(1) : Outposts.size(1), wd = sideways(rot) ? Outposts.size(1) : Outposts.depth(1);
        int x0 = at.getX() - ww / 2, z0 = at.getZ() - wd / 2;
        int px = ww >= wd ? x0 : x0 + 10, pz = ww >= wd ? z0 + 10 : z0;
        if (net.indcomplex.world.FreshLand.isFresh(px, pz)) { if (ww >= wd) px = x0 + ww - 1; else pz = z0 + wd - 1; }
        if (net.indcomplex.world.FreshLand.isFresh(px, pz) || !net.indcomplex.world.FreshLand.isFresh(2 * at.getX() - px, 2 * at.getZ() - pz)) return null;
        int top = ow.getHeight(Heightmap.Types.WORLD_SURFACE, px, pz) - 1;
        return roadBlock(ow.getBlockState(new BlockPos(px, top, pz))) ? top : null;
    }
    /** Queues one of them on the first side of the town where it hurts nothing: no planned land, road or water, nobody's
     *  land or things, nothing standing there, and level enough to need no work round it (the build has no blend ring).
     *  None: it is left out and no record is made, so nothing sends anybody there. Chunks 180 blocks round must be loaded. */
    public static void repairOutpost(ServerLevel ow, net.indcomplex.map.NationMap.Site s) {
        int tier = village(s) ? 1 : 2 + (new BlockPos(s.x(), 64, s.z()).hashCode() & 1);
        if (tier == 1) for (BlockPos p : spots(s)) {   // what is left of it says where it stood and how high
            Integer y = remnant(ow, p);
            if (y != null) { queueRepair(ow, p, s.nation(), tier, y); return; }
        }
        List<BlockPos> sides = new ArrayList<>(List.of(spotFor(s)));
        sides.addAll(spots(s));
        Set<BlockPos> tried = new HashSet<>();
        for (BlockPos at : sides) {
            if (!tried.add(at)) continue;
            String why = unfit(ow, at, tier);
            if (why == null) { queueRepair(ow, at, s.nation(), tier, null); return; }
            IndComplex.LOG.info("townfix: outpost of {} not at {} {}: {}", s.id(), at.getX(), at.getZ(), why);
        }
        IndComplex.LOG.info("townfix: outpost of {} left out, no side of the town is free", s.id());
    }
    private static void queueRepair(ServerLevel ow, BlockPos at, String nation, int tier, Integer y) {
        repairing = true;
        try { queueOutpost(ow, at, nation, tier, y, null); } finally { repairing = false; }
    }
    /** Why no outpost may be put at {@code at}, or null. */
    private static String unfit(ServerLevel ow, BlockPos at, int tier) {
        Rotation rot = Rotation.values()[Math.floorMod(at.getX() * 7 + at.getZ() * 13, 4)];
        int ww = sideways(rot) ? Outposts.depth(tier) : Outposts.size(tier), wd = sideways(rot) ? Outposts.size(tier) : Outposts.depth(tier);
        int x0 = at.getX() - ww / 2, z0 = at.getZ() - wd / 2;
        if (!clear(at)) return "water, a road or a place";
        if (net.indcomplex.core.Planned.taken(ow, new BoundingBox(x0, 0, z0, x0 + ww - 1, 0, z0 + wd - 1), false)) return "planned land";
        if (Hooks.claimed.test(new BoundingBox(x0 - 12, 0, z0 - 12, x0 + ww + 11, 0, z0 + wd + 11))) return "a player's land claim";
        String theirs = theirsNear(ow, x0, z0, ww, wd);
        if (theirs != null) return theirs;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = x0; x < x0 + ww; x += 2) for (int z = z0; z < z0 + wd; z += 2) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, height(ow, x, z) - 1, z);
            while (p.getY() > ow.getMinBuildHeight() && (ow.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS) || !ow.getBlockState(p).blocksMotion()
                    && ow.getBlockState(p).getFluidState().isEmpty())) p.move(0, -1, 0);
            lo = Math.min(lo, p.getY()); hi = Math.max(hi, p.getY());
        }
        if (hi - lo > 4) return "uneven ground (" + (hi - lo) + " blocks)";
        String stands = net.indcomplex.factions.MapSites.standing(ow, x0, z0, x0 + ww - 1, z0 + wd - 1, groundBase(ow, at.getX(), at.getZ(), ww / 2, wd / 2));
        return stands == null ? null : stands + " stands there";
    }
    /** Owned land within the blend distance, or a player's container or picture within the 12 round the footprint. */
    private static String theirsNear(ServerLevel ow, int x0, int z0, int ww, int wd) {
        int m = net.indcomplex.core.Ground.MARGIN;
        if (!net.indcomplex.core.ChunkGate.ready(ow, x0 - 12, z0 - 12, x0 + ww + 11, z0 + wd + 11)) return "chunks not loaded";
        if (net.indcomplex.factions.PlayerThings.find(ow, new BoundingBox(x0 - m, ow.getMinBuildHeight(), z0 - m, x0 + ww - 1 + m, ow.getMaxBuildHeight() - 1, z0 + wd - 1 + m)).land())
            return "a player's land";
        if (net.indcomplex.factions.PlayerThings.find(ow, new BoundingBox(x0 - 12, ow.getMinBuildHeight(), z0 - 12, x0 + ww + 11, ow.getMaxBuildHeight() - 1, z0 + wd + 11)).things())
            return "a player's things";
        return null;
    }
    /** Forgets the repair's outposts that are not started yet (townfix stop, server stopping). */
    public static void dropRepairs(ServerLevel ow) {
        MilData md = MilData.get(ow);
        PENDING.removeIf(p -> {
            if (!p.repair) return false;
            md.sites.remove(p.site); md.setDirty();
            IndComplex.LOG.info("townfix: outpost at {} {} not built, forgotten", p.site.center.getX(), p.site.center.getZ());
            return true;
        });
    }
    /** True while an outpost or base is still waiting or being built. */
    public static boolean working() { return !PENDING.isEmpty() || !QUEUE.isEmpty(); }

    // ---------------------------------------------------------------- spawning (every provider is optional)
    static Entity spawnSoldier(ServerLevel lv, BlockPos p, String nation, String rank) {
        try { return Hooks.spawnSoldier.spawn(lv, p, nation, rank); } catch (Exception e) { return null; }
    }
    static Entity spawnVeh(ServerLevel lv, BlockPos p, String type, String nation, boolean patrol) {
        Entity e;
        try { e = Hooks.spawnVehicle.spawn(lv, p, type, nation, patrol); } catch (Exception ex) { e = null; }
        if (e != null || !Hooks.vehicleTypes.isEmpty()) return e;
        try { // dev fallback only when no vehicle provider is registered at all
            EntityType<?> et = switch (type) {
                case "apc" -> Vehicles.APC.get();
                case "tank" -> net.indcomplex.tank.Tank.TANK.get();
                case "pickup_truck" -> Vehicles.PICKUP.get();
                case "fighter_jet" -> Vehicles.JET.get();
                case "stealth_jet" -> Vehicles.STEALTH.get();
                case "helicopter" -> Vehicles.HELI.get();
                case "attack_helicopter" -> Vehicles.ATTACK_HELI.get();
                case "transport_helicopter" -> Vehicles.TRANSPORT_HELI.get();
                case "heavy_lift_helicopter" -> Vehicles.HEAVY_HELI.get();
                default -> null; };
            if (et == null) return null;
            Entity v = et.create(lv); if (v == null) return null;
            v.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0); lv.addFreshEntity(v); return v;
        } catch (Exception ex) { return null; }
    }
    static void spawnSlot(ServerLevel lv, MilData.Site site, MilData.Slot sl) {
        lv.getChunk(sl.pos.getX() >> 4, sl.pos.getZ() >> 4);
        if ("atc".equals(sl.kind)) {
            Entity e = net.indcomplex.aviation.AtcTower.spawnController(lv, sl.pos, net.minecraft.core.Direction.fromYRot(sl.yaw), site.nation, site.name());
            if (e != null) { e.addTag("indcmil_" + site.id); sl.uuid = e.getUUID(); }
            else sl.uuid = null;
            return;
        }
        String spawnArg = sl.arg;
        String airframe = null;
        if ("vehicle".equals(sl.kind) && sl.arg != null && sl.arg.contains(":")) {
            int idx = sl.arg.indexOf(':');
            spawnArg = sl.arg.substring(0, idx);
            airframe = sl.arg.substring(idx + 1);
        }
        Entity e = sl.kind.equals("soldier") ? spawnSoldier(lv, sl.pos, site.nation, spawnArg) : spawnVeh(lv, sl.pos, spawnArg, site.nation, sl.patrol);
        if (e == null) { sl.uuid = null; return; }
        if (airframe != null && !airframe.isEmpty()) {
            e.addTag("indc_air:" + airframe);
            if (e instanceof net.indcomplex.vehicles.VehicleBase vb) vb.setModelId(airframe);
            if (e instanceof net.indcomplex.vehicles.Fighter f) f.rearmAll();
        }
        e.setYRot(sl.yaw); e.setYHeadRot(sl.yaw); e.addTag("indcmil_" + site.id);
        sl.uuid = e.getUUID();
    }

    // ---------------------------------------------------------------- tick: build queue, alerts, restock, lazy outposts
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer(); int t = s.getTickCount();
        ServerLevel ow = s.overworld();
        if (!PENDING.isEmpty() && t % 20 == 0) {
            Pending p = PENDING.peek();
            if (p.lv.getServer() != s) PENDING.poll();   // left over from another world in this game session
            else {
                if (p.since < 0) p.since = t;
                if (net.indcomplex.core.ChunkGate.ready(p.lv, p.box[0], p.box[1], p.box[2], p.box[3]) || t - p.since > 2400) {
                    PENDING.poll();
                    try { p.start.run(); } catch (Exception ex) { IndComplex.LOG.error("military: starting a build failed", ex); }
                }
            }
        }
        if (!QUEUE.isEmpty() && t % 2 == 0) {
            Ctx x = QUEUE.peek();
            if (x.lv.getServer() != s) { QUEUE.poll(); return; }
            if (x.gate != null && t % 200 == 0) net.indcomplex.core.ChunkGate.ready(x.lv, x.gate[0], x.gate[1], x.gate[2], x.gate[3]);   // keep its chunks loaded
            if (x.steps.isEmpty()) QUEUE.poll();
            else { Runnable r = x.steps.remove(0); try { r.run(); } catch (Exception ex) { IndComplex.LOG.error("military: build step failed", ex); } }
        }
        if (t % 10 == 0) alerts(ow);
        if (t % 6000 == 3000) restock(ow, false);
        if (t % 200 == 100 && QUEUE.isEmpty() && PENDING.isEmpty() && !isFlat(ow)) scan(ow);
    }
    static boolean isFlat(ServerLevel ow) { return ow.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource; }

    /** Lazy worldgen: a jittered grid (cell 760) of outpost sites; built when a player gets near and the checks pass. */
    private static void scan(ServerLevel ow) {
        MilData d = MilData.get(ow);
        BlockPos town = Hooks.townCenter.get(ow);
        for (ServerPlayer p : ow.players()) {
            int cx0 = Math.floorDiv(p.getBlockX(), CELL), cz0 = Math.floorDiv(p.getBlockZ(), CELL);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                int cx = cx0 + i, cz = cz0 + j; long key = ((long) cx << 32) ^ (cz & 0xffffffffL);
                if (d.cells.contains(key)) continue;
                long h = cx * 341873128712L + cz * 132897987541L + 0x5DEECE66DL; h ^= h >>> 21; h *= 0x9E3779B97F4A7C15L; h ^= h >>> 29;
                int sx = cx * CELL + 90 + (int) Math.floorMod(h, (long) CELL - 180), sz = cz * CELL + 90 + (int) Math.floorMod(h >>> 20, (long) CELL - 180);
                double dx = sx - p.getX(), dz = sz - p.getZ();
                if (dx * dx + dz * dz > 150.0 * 150.0) continue;
                d.cells.add(key); d.setDirty();
                if (town != null && Math.hypot(sx - town.getX(), sz - town.getZ()) < 600) continue;
                if (net.indcomplex.map.NationMap.mapMode && net.indcomplex.core.KeepOut.onRoad(sx - 28, sz - 28, sx + 28, sz + 28)) continue;
                if (d.nearest(new BlockPos(sx, 0, sz), 320) != null) continue;
                int hh = height(ow, sx, sz);
                if (hh < net.indcomplex.core.ChunkGate.sea(ow) + 1) continue;
                String nation = nationOf(ow, new BlockPos(sx, hh, sz));
                if (nation == null) continue;
                int roll = (int) Math.floorMod(h >>> 40, 100L);
                int tier = roll < 35 ? 1 : roll < 65 ? 2 : roll < 90 ? 3 : 4;
                queueOutpost(ow, new BlockPos(sx, hh, sz), nation, tier, null, null);
            }
        }
    }

    private static List<String> nearby(ServerLevel lv, BlockPos from, int radius) {
        List<String> out = new ArrayList<>();
        for (MilData.Site s : MilData.get(lv.getServer().overworld()).sites) {
            double dist = Math.hypot(s.center.getX() - from.getX(), s.center.getZ() - from.getZ());
            if (dist <= radius) out.add(s.name() + " at " + s.center.getX() + ", " + s.center.getZ() + " (" + Math.round(dist) + " m)");
        }
        return out;
    }

    // ---------------------------------------------------------------- restock
    static int restock(ServerLevel ow, boolean force) {
        int n = 0;
        for (MilData.Site s : MilData.get(ow).sites) {
            if (!net.indcomplex.core.ChunkGate.has(ow, s.center) || s.alertUntil > ow.getGameTime()) continue;
            int cap = 5;
            for (MilData.Slot sl : s.slots) {
                if (cap <= 0) break;
                if (!net.indcomplex.core.ChunkGate.has(ow, sl.pos)) continue;
                Entity e = sl.uuid == null ? null : ow.getEntity(sl.uuid);
                if (e != null && !e.isRemoved()) { net.indcomplex.rules.Rules.noteAlive(ow, sl.pos, "mil"); continue; }
                if (!force && sl.uuid != null && !net.indcomplex.rules.Rules.respawnReady(ow, sl.pos, "mil")) continue;
                spawnSlot(ow, s, sl); if (sl.uuid != null) { n++; cap--; }
            }
            // 042 airdef: a lost dish comes back like a lost soldier, never on bought land and never over a block
            if (net.indcomplex.airdef.AirDef.on()) for (BlockPos p : s.dishes) {
                if (!net.indcomplex.core.ChunkGate.has(ow, p)) continue;
                if (ow.getBlockState(p).is(RADAR.get())) { net.indcomplex.rules.Rules.noteAlive(ow, p, "dish"); continue; }
                if (!ow.getBlockState(p).isAir() || net.indcomplex.command.Site.claimAt(ow, p.getX(), p.getZ()) != null) continue;
                if (!force && !net.indcomplex.rules.Rules.respawnReady(ow, p, "dish")) continue;
                ow.setBlock(p, RADAR.get().defaultBlockState(), 3); n++;
            }
        }
        MilData.get(ow).setDirty();
        return n;
    }

    // ---------------------------------------------------------------- alert (stolen vehicle) + alarm convergence
    static void converge(ServerLevel lv, BlockPos pos, int range) {
        MilData.Site s = MilData.get(lv.getServer().overworld()).nearest(pos, range);
        if (s != null) sendSoldiers(lv, s, pos);
    }
    static void sendSoldiers(ServerLevel lv, MilData.Site s, BlockPos pos) {
        var target = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        for (MilData.Slot sl : s.slots) {
            if (!sl.kind.equals("soldier") || sl.uuid == null) continue;
            Entity e = lv.getEntity(sl.uuid);
            if (e instanceof Mob m && !m.isRemoved() && m.distanceToSqr(target) < 200 * 200) m.getNavigation().moveTo(target.x, target.y, target.z, 1.25);
        }
    }

    private static void stolen(ServerLevel lv, Entity vehicle, String faction, String type, ServerPlayer thief) {
        if (net.indcomplex.underworld.Gang.is(vehicle) || net.indcomplex.underworld.Gang.crew(faction)) return;
        MilData.Site s = MilData.get(lv.getServer().overworld()).nearest(vehicle.blockPosition(), 200);
        if (s == null) return;
        startAlert(lv, s, vehicle, type == null ? "" : type);
    }
    static void startAlert(ServerLevel lv, MilData.Site s, Entity vehicle, String type) {
        s.alertUntil = lv.getGameTime() + 3600; s.alertVehicle = vehicle == null ? null : vehicle.getUUID(); s.alertPos = vehicle == null ? s.center : vehicle.blockPosition();
        MilData.get(lv.getServer().overworld()).setDirty();
        setGate(lv, s, true);
        for (BlockPos p : s.floodLamps) setLit(lv, p, true);
        sendSoldiers(lv, s, s.alertPos);
        boolean air = type.contains("jet") || type.contains("heli");
        List<UUID> ids = new ArrayList<>();
        BlockPos g = s.groundSpawn != null ? s.groundSpawn : s.center.above(), a = s.airSpawn != null ? s.airSpawn : s.center.above(6);
        var r = lv.random;
        List<Entity> made = new ArrayList<>();
        if (air) {
            int n = 1 + r.nextInt(2);
            for (int i = 0; i < n; i++) made.add(spawnVeh(lv, a.offset(i * 26, 0, 0), "attack_helicopter", s.nation, true));
            if (s.kind.equals("base")) made.add(spawnVeh(lv, a.offset(-60, 0, -52), "fighter_jet", s.nation, true));
        } else if (r.nextInt(3) == 0) made.add(spawnVeh(lv, g, "tank", s.nation, true));
        else { int n = 1 + r.nextInt(2); for (int i = 0; i < n; i++) made.add(spawnVeh(lv, g.offset(i * 10, 0, 0), "apc", s.nation, true)); }
        for (Entity e : made) if (e != null) {
            ids.add(e.getUUID()); e.addTag("indcmil_pursuit");
            if (vehicle != null) { double dx = vehicle.getX() - e.getX(), dz = vehicle.getZ() - e.getZ(); float yaw = (float) (Math.atan2(-dx, dz) * 57.2958); e.setYRot(yaw); e.setYHeadRot(yaw); }
        }
        PURSUIT.put(s.id, ids);
        IndComplex.LOG.info("military: ALERT at {} ({}), pursuit {}", s.name(), type, ids.size());
    }

    static void setLit(ServerLevel lv, BlockPos p, boolean on) {
        BlockState cur = lv.getBlockState(p);
        if (cur.is(Blocks.REDSTONE_LAMP) && cur.getValue(RedstoneLampBlock.LIT) != on) lv.setBlock(p, cur.setValue(RedstoneLampBlock.LIT, on), 2);
    }
    static void setGate(ServerLevel lv, MilData.Site s, boolean closed) {
        for (int i = 0; i < s.gateClosed.size(); i++) lv.setBlock(s.gateClosed.get(i), closed ? ((i & 1) == 0 ? B.CR : B.CW) : B.AIR, 2);
        for (BlockPos p : s.gateOpen) lv.setBlock(p, closed ? B.AIR : ((p.getY() & 1) == 0 ? B.CR : B.CW), 2);
    }

    private static void alerts(ServerLevel ow) {
        long now = ow.getGameTime();
        for (MilData.Site s : MilData.get(ow).sites) {
            if (s.alertUntil == 0 || !net.indcomplex.core.ChunkGate.has(ow, s.center)) continue;
            if (now >= s.alertUntil) {
                s.alertUntil = 0; MilData.get(ow).setDirty();
                setGate(ow, s, false);
                for (BlockPos p : s.floodLamps) setLit(ow, p, false);
                for (BlockPos p : s.alarmLamps) setLit(ow, p, false);
                continue;
            }
            boolean on = (now / 10) % 2 == 0;
            for (BlockPos p : s.alarmLamps) {
                setLit(ow, p, on);
                if (on) ow.sendParticles(new DustParticleOptions(new org.joml.Vector3f(1f, 0.05f, 0.05f), 3f), p.getX() + 0.5, p.getY() + 1.2, p.getZ() + 0.5, 3, 0.4, 0.4, 0.4, 0);
            }
            if (now % 40 < 10) {
                ow.playSound(null, s.center, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 6f, 1.6f);
                ow.playSound(null, s.center, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 4f, 0.6f);
            }
            if (s.alertVehicle != null) { Entity v = ow.getEntity(s.alertVehicle); if (v != null) s.alertPos = v.blockPosition(); }
            if (now % 60 < 10) sendSoldiers(ow, s, s.alertPos);
        }
        for (Iterator<Map.Entry<Integer, List<UUID>>> it = PURSUIT.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next(); MilData.Site s = null; for (MilData.Site q : MilData.get(ow).sites) if (q.id == en.getKey()) s = q;
            if (s == null || (s.alertUntil == 0 && now % 6000 < 10)) { for (UUID u : en.getValue()) { Entity e = ow.getEntity(u); if (e != null && e.getPassengers().isEmpty()) e.discard(); } it.remove(); }
        }
    }

    // ---------------------------------------------------------------- commands
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<net.minecraft.commands.CommandSourceStack, String> nat() {
        return Commands.argument("nation", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(NATIONS, b));
    }
    private static void commands(RegisterCommandsEvent ev) {
        ev.getDispatcher().register(Commands.literal("indcmil").requires(s -> s.hasPermission(2))
                .then(Commands.literal("base").then(nat().then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                            queueBase(c.getSource().getLevel(), p, StringArgumentType.getString(c, "nation"), Rotation.NONE, p.getY());
                            c.getSource().sendSuccess(() -> Component.literal("Base queued at " + p.toShortString()), false); return 1; })
                        .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3)).executes(c -> {
                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                            queueBase(c.getSource().getLevel(), p, StringArgumentType.getString(c, "nation"), Rotation.values()[IntegerArgumentType.getInteger(c, "rot")], p.getY());
                            c.getSource().sendSuccess(() -> Component.literal("Base queued (rotated)"), false); return 1; })))))
                .then(Commands.literal("outpost").then(Commands.argument("tier", IntegerArgumentType.integer(1, 4)).then(nat()
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos");
                            queueOutpost(c.getSource().getLevel(), p, StringArgumentType.getString(c, "nation"), IntegerArgumentType.getInteger(c, "tier"), p.getY(), Rotation.NONE);
                            c.getSource().sendSuccess(() -> Component.literal("Outpost queued at " + p.toShortString()), false); return 1; })))))
                .then(Commands.literal("settle").then(Commands.argument("kind", StringArgumentType.word()).then(nat()
                        .then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
                            BlockPos p = BlockPosArgument.getBlockPos(c, "pos"); String kind = StringArgumentType.getString(c, "kind"), n = StringArgumentType.getString(c, "nation");
                            settlement(c.getSource().getLevel(), p, n, kind, kind.equals("capital") ? 72 : 30);
                            c.getSource().sendSuccess(() -> Component.literal("settlement -> " + kind), false); return 1; })))))
                .then(Commands.literal("alert").then(nat().executes(c -> {
                    ServerLevel lv = c.getSource().getLevel(); String n = StringArgumentType.getString(c, "nation"); MilData.Site best = null; double bd = 1e18;
                    for (MilData.Site s : MilData.get(lv.getServer().overworld()).sites) if (s.nation.equals(n)) { double dd = s.center.distSqr(BlockPos.containing(c.getSource().getPosition())); if (dd < bd) { bd = dd; best = s; } }
                    if (best == null) { c.getSource().sendFailure(Component.literal("No site for " + n)); return 0; }
                    startAlert(lv, best, null, "apc");
                    String nm = best.name(); c.getSource().sendSuccess(() -> Component.literal("Alert at " + nm), false); return 1; })))
                .then(Commands.literal("hostile").then(nat().executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String n = StringArgumentType.getString(c, "nation");
                    PROVOKED.put(p.getUUID() + n, (long) p.server.getTickCount() + 12000);
                    c.getSource().sendSuccess(() -> Component.literal("You are hostile to " + n), false); return 1; })))
                .then(Commands.literal("restock").executes(c -> { int n = restock(c.getSource().getLevel().getServer().overworld(), true); c.getSource().sendSuccess(() -> Component.literal("Respawned " + n), false); return 1; }))
                .then(Commands.literal("info").executes(c -> {
                    MilData d = MilData.get(c.getSource().getLevel().getServer().overworld());
                    c.getSource().sendSuccess(() -> Component.literal("sites=" + d.sites.size() + " queued=" + QUEUE.size()), false);
                    for (MilData.Site s : d.sites) c.getSource().sendSuccess(() -> Component.literal(" " + s.name() + " @ " + s.center.toShortString() + " slots=" + s.slots.size()), false);
                    return 1; })));
    }
}
