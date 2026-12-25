/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Canvas;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class Desert {
    private Desert() {}
    static final String[] VILLAGE_NAMES = {"Tarn Hadra", "Sunder Well", "Qesh Ford", "Dry Hollow", "Marrow Gap", "Khet Ridge", "Ash Well", "Salt Ruin", "Dune Rest", "Hollow Spring"};

    public static void init(IEventBus modBus) {
        Hooks.siteSizes.put("insurgent_city", Layout.CITY);
        Hooks.siteSizes.put("insurgent_village", Layout.VILLAGE);
        Hooks.siteBuilders.put("insurgent_city", (lv, c, rot, nation, name) -> queue(lv, "insurgent_city", c, name));
        Hooks.siteBuilders.put("insurgent_village", (lv, c, rot, nation, name) -> queue(lv, "insurgent_village", c, name));
        Market.init();
        Temper.init();
        NeoForge.EVENT_BUS.addListener(Desert::tick);
        NeoForge.EVENT_BUS.addListener(Desert::commands);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> { Market.server = e.getServer(); JOBS.clear(); search = null; });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { Market.server = null; JOBS.clear(); search = null; Temper.HOSTILE.clear(); });
    }

    // ------------------------------------------------------------------ sites
    static DesertData.Site nearest(DesertData d, ServerPlayer p, double within) {
        DesertData.Site best = null; double bd = within * within;
        for (DesertData.Site s : d.sites) {
            double dx = p.getX() - s.pos.getX(), dz = p.getZ() - s.pos.getZ(), dd = dx * dx + dz * dz;
            if (dd < bd) { bd = dd; best = s; }
        }
        return best;
    }

    // ------------------------------------------------------------------ build jobs
    public static List<BlockPos> sitePositions(ServerLevel lv) {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (DesertData.Site s : DesertData.get(lv.getServer()).sites) out.add(s.pos);
        return out;
    }

    static final class Job {
        String kind, name; BlockPos centre; long seed; boolean market; int size, T, n, idx, phase; long since = -1; DesertData.Site site;
        final List<Pen.Spot> spots = new ArrayList<>();
        BoundingBox area;
    }
    static final ArrayDeque<Job> JOBS = new ArrayDeque<>();
    /** A desert site is still being built. */
    public static boolean building() { return !JOBS.isEmpty(); }

    static void queue(ServerLevel lv, String kind, BlockPos c, String name) {
        DesertData d = DesertData.get(lv.getServer());
        for (DesertData.Site s : d.sites) if (Math.abs(s.pos.getX() - c.getX()) < 24 && Math.abs(s.pos.getZ() - c.getZ()) < 24) return;
        for (Job j : JOBS) if (Math.abs(j.centre.getX() - c.getX()) < 24 && Math.abs(j.centre.getZ() - c.getZ()) < 24) return;
        Job j = new Job(); j.kind = kind; j.centre = c;
        boolean city = kind.equals("insurgent_city");
        j.seed = (lv.getSeed() * 31) ^ ((long) c.getX() * 73856093L) ^ ((long) c.getZ() * 19349663L);
        j.market = city || ((j.seed >> 7) & 1) == 0;
        j.size = city ? Layout.CITY : Layout.VILLAGE; j.T = city ? 22 : 16; j.n = j.size / j.T;
        String nm = name == null ? "" : name.trim();
        if (nm.isEmpty() || nm.equalsIgnoreCase("dust_reckoning") || nm.toLowerCase().startsWith("insurgent")) nm = city ? "Kharad Port" : VILLAGE_NAMES[(int) Math.floorMod(j.seed >> 11, (long) VILLAGE_NAMES.length)];
        j.name = nm;
        int x0 = c.getX() - j.size / 2, z0 = c.getZ() - j.size / 2;
        j.area = new BoundingBox(x0, c.getY() - 30, z0, x0 + j.size - 1, c.getY() + 70, z0 + j.size - 1);
        Hooks.reservedAreas.add(new BoundingBox(x0 - 8, c.getY() - 30, z0 - 8, x0 + j.size + 7, c.getY() + 70, z0 + j.size + 7));
        JOBS.add(j);
        net.indcomplex.IndComplex.LOG.info("desert: queued {} '{}' at {}", kind, nm, c);
    }

    static void stepJob(ServerLevel lv, long now) {
        Job j = JOBS.peek();
        if (j == null) return;
        int M = Ground.MARGIN, x0 = j.centre.getX() - j.size / 2, z0 = j.centre.getZ() - j.size / 2, wy = j.centre.getY();
        int tiles = j.n * j.n;
        try {
            if (j.phase < 2) {
                int tx = j.idx % j.n, tz = j.idx / j.n;
                int x1 = x0 + tx * j.T, z1 = z0 + tz * j.T, x2 = x1 + j.T - 1, z2 = z1 + j.T - 1;
                int ex1 = tx == 0 ? x1 - M : x1, ex2 = tx == j.n - 1 ? x2 + M : x2, ez1 = tz == 0 ? z1 - M : z1, ez2 = tz == j.n - 1 ? z2 + M : z2;
                if (j.since < 0) j.since = now;
                if (!ChunkGate.ready(lv, ex1 - 16, ez1 - 16, ex2 + 16, ez2 + 16)) { if (now - j.since > 6000 && j.since > 0 && (now - j.since) % 1200 == 0) net.indcomplex.IndComplex.LOG.warn("desert: waiting for chunks at {}", j.centre); return; }
                j.since = -1;
                if (j.phase == 0 && net.indcomplex.core.Hooks.claimed.test(new BoundingBox(ex1, 0, ez1, ex2, 0, ez2))) {
                    net.indcomplex.IndComplex.LOG.info("desert: part at {} {} not built, a player's land claim is there", x1, z1);
                } else if (j.phase == 0) {
                    BoundingBox clip = new BoundingBox(ex1, Math.max(lv.getMinBuildHeight(), wy - 45), ez1, ex2, Math.min(lv.getMaxBuildHeight() - 1, wy + 70), ez2);
                    Canvas c = new Canvas(lv, clip, x0, wy, z0, j.size, j.size, Rotation.NONE, j.seed);
                    List<Pen.Spot> tileSpots = new ArrayList<>();
                    Pen p = new Pen(c, 0, tileSpots);
                    c.foundation(0, 0, j.size - 1, j.size - 1, Pen.SAND, 40);
                    if (j.kind.equals("insurgent_city")) Layout.city(p, j.seed, false); else Layout.village(p, j.seed, j.market);
                    c.finish();
                    j.spots.addAll(tileSpots);
                } else {
                    try { net.indcomplex.world.AutoLight.run(lv, x1, z1, x2, z2, wy, false); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("desert: light pass failed: {}", ex.toString()); }
                }
                j.idx++;
                if (j.idx >= tiles) { j.idx = 0; j.phase++; }
            } else {
                finish(lv, j, now);
                JOBS.poll();
            }
        } catch (Exception ex) {
            net.indcomplex.IndComplex.LOG.error("desert: build step failed at {}", j.centre, ex);
            JOBS.poll();
        }
    }

    static void finish(ServerLevel lv, Job j, long now) {
        DesertData d = DesertData.get(lv.getServer());
        DesertData.Site s = new DesertData.Site();
        s.id = d.nextId++; s.kind = j.kind; s.name = j.name; s.pos = j.centre; s.seed = j.seed; s.market = j.market;
        s.spots.addAll(j.spots);
        s.nextRaidMin = 25 + new Random(j.seed).nextInt(21); s.lastFighterTopUp = now; s.enemy = d.warNation;
        d.sites.add(s); d.setDirty();
        if (s.kind.equals("insurgent_city")) {
            Hooks.SiteBuilder sb = Hooks.siteBuilders.get("substation");
            if (sb != null) try { sb.build(lv, new BlockPos(s.pos.getX() - Layout.CITY / 2 + 145, s.pos.getY(), s.pos.getZ() - Layout.CITY / 2 + 25), net.minecraft.world.level.block.Rotation.NONE, "dust_reckoning", "substation"); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.warn("desert: substation failed {}", t.toString()); }
        }
        Ents.spawnAll(lv, s);
        net.indcomplex.IndComplex.LOG.info("desert: finished {} '{}' with {} spots", s.kind, s.name, s.spots.size());
        try { Hooks.postNews.post(lv, "military", Component.literal("The Dust Reckoning holds " + s.name + ", a " + (s.kind.equals("insurgent_city") ? "port city" : "village") + (s.market ? " with an open market." : ".")), s.pos); } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ tick
    static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer(); ServerLevel lv = s.overworld();
        int t = s.getTickCount();
        long t0 = System.nanoTime();
        try { tick2(s, lv, t); } finally {
            double ms = (System.nanoTime() - t0) / 1e6; if (ms > worstMs) worstMs = ms;
            if (ms > 50 && t % 20 == 7) net.indcomplex.IndComplex.LOG.info("desert: slow own tick {} ms", (int) ms);
        }
    }
    static double worstMs;
    static void tick2(MinecraftServer s, ServerLevel lv, int t) {
        if (t % 3 == 0 && !JOBS.isEmpty()) stepJob(lv, lv.getGameTime());
        if (t % 20 != 7) return;
        long now = lv.getGameTime();
        DesertData d = DesertData.get(s);
        try {
            if (!d.sites.isEmpty()) { Raids.tick(s, now); Raids.reopen(lv, d, now); Temper.tick(s, now); }
            if (t % 200 == 7) topUp(lv, d, now);
            if (t % 100 == 7 && JOBS.isEmpty() && (d.sites.isEmpty() || force) && !d.fallbackDone) fallback(lv, d, t);
            else if (search != null && JOBS.isEmpty()) fallback(lv, d, t);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("desert tick: {}", ex.toString()); }
    }

    static void topUp(ServerLevel lv, DesertData d, long now) {
        for (DesertData.Site site : d.sites) {
            if (site.state != 0 || now - site.lastFighterTopUp < 14400) continue;
            boolean near = false;
            for (ServerPlayer p : lv.getServer().getPlayerList().getPlayers()) if (Math.abs(p.getX() - site.pos.getX()) < 100 && Math.abs(p.getZ() - site.pos.getZ()) < 100) { near = true; break; }
            if (!near) continue;
            site.lastFighterTopUp = now; d.setDirty();
            int cap = site.kind.equals("insurgent_city") ? 24 : 6, have = Ents.count(lv, site, Ents.T_FIGHT);
            if (have >= cap * 0.6) continue;
            List<Pen.Spot> fs = new ArrayList<>(); for (Pen.Spot sp : site.spots) if (sp.kind().equals("fighter")) fs.add(sp);
            Random r = new Random(now);
            for (int i = 0; i < cap - have && !fs.isEmpty(); i++) Ents.spawn(lv, site, fs.get(r.nextInt(fs.size())));
        }
    }

    // ------------------------------------------------------------------ finding places in ordinary worlds
    static final class Search { int phase, i; BlockPos city; final List<BlockPos> villages = new ArrayList<>(); Random r; int want; }
    static Search search;
    static boolean force; static int seenDesert, seenFlat;

    static boolean desert(ServerLevel lv, int x, int z) {
        var cs = lv.getChunkSource();
        var h = cs.getGenerator().getBiomeSource().getNoiseBiome(x >> 2, ChunkGate.sea(lv) + 6 >> 2, z >> 2, cs.randomState().sampler());
        return h.is(Biomes.DESERT) || h.is(Biomes.BADLANDS) || h.is(Biomes.ERODED_BADLANDS) || h.is(Biomes.WOODED_BADLANDS);
    }
    static boolean area(ServerLevel lv, int cx, int cz, int half, int need) {
        int ok = 0, n = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) { n++; if (desert(lv, cx + dx * half, cz + dz * half)) ok++; }
        return ok >= need;
    }
    static boolean clear(ServerLevel lv, DesertData d, int x, int z, int half) {
        BoundingBox b = new BoundingBox(x - half, -64, z - half, x + half, 320, z + half);
        if (Hooks.reserved(b) || net.indcomplex.core.Planned.taken(lv, b)) return false;
        for (DesertData.Site s : d.sites) if (Math.abs(s.pos.getX() - x) < half * 2 + 40 && Math.abs(s.pos.getZ() - z) < half * 2 + 40) return false;
        return true;
    }
    /** Land check without loading: heights from the generator on a coarse grid; flat enough and above the sea. */
    static int flatHeight(ServerLevel lv, int cx, int cz, int half) {
        int sea = ChunkGate.sea(lv), min = 9999, max = -9999, c = 0, dry = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int h = ChunkGate.height(lv, Heightmap.Types.WORLD_SURFACE_WG, cx + dx * half, cz + dz * half);
            if (h > sea + 1) { dry++; min = Math.min(min, h); max = Math.max(max, h); }
            if (dx == 0 && dz == 0) c = h;
        }
        return dry >= 7 && c > sea + 1 && max - min <= 40 ? c : -1;
    }

    static void fallback(ServerLevel lv, DesertData d, int tick) {
        if (d.fallbackDone || (tick < 1200 * 6 && !force)) return;   // wait for the nations and towns first (about 6 minutes of uptime)
        if (search == null) { search = new Search(); search.r = new Random(lv.getSeed() ^ 0x5DEECE66DL); search.want = 2 + search.r.nextInt(3); }
        BlockPos spawn = lv.getSharedSpawnPos();
        for (int k = 0; k < 64; k++) {
            if (search.phase == 0) {                       // the city: rings of 1300 .. 4300 blocks from the spawn
                int ring = 1300 + (search.i / 48) * 250, step = search.i % 48;
                search.i++;
                if (ring > 6500) { net.indcomplex.IndComplex.LOG.warn("desert: no desert found for a city (desert samples {}, rejected as not flat/dry {})", seenDesert, seenFlat); d.fallbackDone = true; d.setDirty(); search = null; return; }
                double a = (step / 48.0) * Math.PI * 2 + (ring % 7) * 0.13;
                int x = spawn.getX() + (int) (Math.cos(a) * ring), z = spawn.getZ() + (int) (Math.sin(a) * ring);
                if (desert(lv, x, z)) seenDesert++;
                if (!area(lv, x, z, 60, 5) || !clear(lv, d, x, z, 88)) continue;
                int h = flatHeight(lv, x, z, 80); if (h < 0) { seenFlat++; continue; }
                search.city = new BlockPos(x, h, z); search.phase = 1; search.i = 0;
                queue(lv, "insurgent_city", search.city, "");
                return;
            } else {                                         // villages around it: 300 .. 900 blocks out
                if (search.villages.size() >= search.want || search.i > 200) {
                    d.fallbackDone = true; d.setDirty();
                    net.indcomplex.IndComplex.LOG.info("desert: placed a city and {} villages", search.villages.size());
                    search = null; return;
                }
                int ring = 300 + (search.i / 16) * 80, step = search.i % 16;
                search.i++;
                double a = (step / 16.0) * Math.PI * 2 + search.r.nextDouble();
                int x = search.city.getX() + (int) (Math.cos(a) * ring), z = search.city.getZ() + (int) (Math.sin(a) * ring);
                if (!area(lv, x, z, 40, 7) || !clear(lv, d, x, z, 40)) continue;
                boolean apart = true; for (BlockPos v : search.villages) if (Math.abs(v.getX() - x) < 200 && Math.abs(v.getZ() - z) < 200) apart = false;
                if (!apart) continue;
                int h = flatHeight(lv, x, z, 40); if (h < 0) continue;
                BlockPos v = new BlockPos(x, h, z); search.villages.add(v);
                queue(lv, "insurgent_village", v, "");
                return;
            }
        }
    }

    // ------------------------------------------------------------------ commands
    static int raidCmd(CommandSourceStack src, int id) {
        DesertData d = DesertData.get(src.getServer()); DesertData.Site s = id > 0 ? d.byId(id) : null;
        if (s == null && src.getEntity() instanceof ServerPlayer p) s = nearest(d, p, 400);
        if (s == null && !d.sites.isEmpty() && id < 0) s = d.sites.get(0);
        if (s == null) { src.sendFailure(Component.literal("No insurgent place found.")); return 0; }
        final DesertData.Site s2 = s; ServerLevel lv = src.getServer().overworld(); s.closedUntil = 0;
        Raids.startWarning(lv, d, s, lv.getGameTime()); s.stateUntil = lv.getGameTime() + 100;
        src.sendSuccess(() -> Component.literal("Raid started on " + s2.name + "."), false);
        return 1;
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcdesert")
            .then(Commands.literal("papers").executes(c -> { Market.buyPapers(c.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("gift").executes(c -> { Market.gift(c.getSource().getPlayerOrException()); return 1; }))
            .then(Commands.literal("build").requires(s -> s.hasPermission(2))
                .then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(new String[]{"city", "village"}, b)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String k = StringArgumentType.getString(c, "kind");
                    BlockPos at = p.blockPosition().below();
                    queue(p.serverLevel(), k.startsWith("c") ? "insurgent_city" : "insurgent_village", at, "");
                    c.getSource().sendSuccess(() -> Component.literal("Queued " + k + " at " + at.toShortString() + " (" + JOBS.size() + " in queue)."), false);
                    return 1; })))
            .then(Commands.literal("buildat").requires(s -> s.hasPermission(2))
                .then(Commands.argument("kind", StringArgumentType.word()).then(Commands.argument("x", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).then(Commands.argument("z", com.mojang.brigadier.arguments.IntegerArgumentType.integer()).executes(c -> {
                    ServerLevel lv = c.getSource().getServer().overworld(); String k = StringArgumentType.getString(c, "kind");
                    int x = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "x"), z = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "z");
                    int y = ChunkGate.height(lv, Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                    queue(lv, k.startsWith("c") ? "insurgent_city" : "insurgent_village", new BlockPos(x, y, z), "");
                    c.getSource().sendSuccess(() -> Component.literal("Queued " + k + " at " + x + "," + y + "," + z), false);
                    return 1; })))))
            .then(Commands.literal("find").requires(s -> s.hasPermission(2)).executes(c -> {
                DesertData d = DesertData.get(c.getSource().getServer()); d.fallbackDone = false; force = true; search = null; d.setDirty();
                c.getSource().sendSuccess(() -> Component.literal("Searching for a desert (one place every few seconds)."), false); return 1; }))
            .then(Commands.literal("status").requires(s -> s.hasPermission(2)).executes(c -> {
                DesertData d = DesertData.get(c.getSource().getServer());
                StringBuilder sb = new StringBuilder("worstOwnTickMs=" + (int) worstMs + " War: " + d.warNation + "  fallbackDone=" + d.fallbackDone + "  jobs=" + JOBS.size() + (JOBS.peek() != null ? " (" + JOBS.peek().phase + ":" + JOBS.peek().idx + ")" : "") + "  realFighter=" + Ents.real);
                for (DesertData.Site s : d.sites) sb.append("\n#").append(s.id).append(" ").append(s.name).append(" ").append(s.kind).append(" ").append(s.pos.toShortString()).append(" market=").append(s.market)
                    .append(" state=").append(s.state).append(" playMin=").append((int) s.playMin).append("/").append((int) s.nextRaidMin).append(" enemy=").append(s.enemy)
                    .append(" fighters=").append(Ents.count(c.getSource().getServer().overworld(), s, Ents.T_FIGHT)).append(" traders=").append(Ents.count(c.getSource().getServer().overworld(), s, Ents.T_TRADER)).append(" raiders=").append(Ents.count(c.getSource().getServer().overworld(), s, Ents.T_RAID));
                c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false); return 1; }))
            .then(Commands.literal("raid").requires(s -> s.hasPermission(2))
                .executes(c -> raidCmd(c.getSource(), -1))
                .then(Commands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1)).executes(c -> raidCmd(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "id")))))
            .then(Commands.literal("calm").requires(s -> s.hasPermission(2)).executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); Temper.HOSTILE.remove(p.getUUID()); return 1; }))
            .then(Commands.literal("anger").requires(s -> s.hasPermission(2)).executes(c -> { Temper.provoke(c.getSource().getPlayerOrException(), "test", true); return 1; }))
            .then(Commands.literal("tp").requires(s -> s.hasPermission(2))
                .then(Commands.argument("kind", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); DesertData d = DesertData.get(p.server); String k = StringArgumentType.getString(c, "kind");
                    for (DesertData.Site s : d.sites) if (s.kind.endsWith(k.startsWith("c") ? "city" : "village")) {
                        p.teleportTo(p.serverLevel(), s.pos.getX() + 0.5, s.pos.getY() + 2, s.pos.getZ() + 0.5 + (s.radius() - 4), p.getYRot(), 0); return 1; }
                    c.getSource().sendFailure(Component.literal("None built yet.")); return 0; }))));
    }
}
