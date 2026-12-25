/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.venue;

import net.indcomplex.IndComplex;
import net.indcomplex.construct.Halls;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Planned;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.karts.KartEntity;
import net.indcomplex.karts.Karts;
import net.indcomplex.karts.LapTimer;
import net.indcomplex.karts.TrackData;
import net.indcomplex.map.MapLayers;
import net.indcomplex.pharma.PharmaBlocks;
import net.indcomplex.plants.PlantsNet;
import net.indcomplex.plants.Services;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Venues {
    private Venues() {}

    public static final long RENT = 40;
    public static final int RENT_TICKS = 20 * 300, MAX_KARTS = 6, SLICE = 700;
    public static final String RENTAL = "indc_rental", ER = "indc_venue_er", DESK = "indc_venue_kart";

    private record Venue(String id, String name, boolean kart, int[][] at) {
        int w() { return kart ? 52 : 38; }
        int d() { return kart ? 36 : 31; }
        BoundingBox box(int n, int y0, int y1) { return new BoundingBox(at[n][0], y0, at[n][1], at[n][0] + w() - 1, y1, at[n][1] + d() - 1); }
    }

    private static final Venue[] ALL = {
            new Venue("hospital_serenza", "Serenza General Hospital", false, new int[][]{{300, -180}, {600, -456}}),
            new Venue("hospital_ostburg", "Ostburg General Hospital", false, new int[][]{{-521, -1633}, {-657, -1481}}),
            new Venue("hospital_oudara", "Oudara General Hospital", false, new int[][]{{418, 2050}, {202, 2210}}),
            new Venue("kart_serenza", "Serenza Kart Track", true, new int[][]{{276, -276}, {228, -204}}),
    };

    public static final class Data extends SavedData {
        /** venue id -> {Cand, Y, Done} */
        final CompoundTag sites = new CompoundTag();
        static Data get(net.minecraft.server.MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, (t, r) -> {
                Data d = new Data();
                d.sites.merge(t.getCompound("sites"));
                return d;
            }), "indcomplex_venues");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { t.put("sites", sites.copy()); return t; }
    }

    private static List<int[]> built = new ArrayList<>();   // boxes of finished venues, kept off by other builders

    // ------------------------------------------------------------------ set up
    public static void init() {
        PlantsNet.handler("venue_er", new Er());
        PlantsNet.handler("venue_kart", new Desk());
        Planned.keep("venues", () -> built);
        NeoForge.EVENT_BUS.addListener(Venues::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> remember(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { run = null; pending = null; built = new ArrayList<>(); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").then(Commands.literal("venues")
                .requires(c -> c.hasPermission(2))
                .then(Commands.literal("count").executes(c -> start(c.getSource(), true)))
                .then(Commands.literal("run").executes(c -> start(c.getSource(), false)))
                .then(Commands.literal("status").executes(c -> say(c.getSource(), status(c.getSource().getServer())))))));
        Checks.add("venues", Venues::check);
        MapLayers.layer(new MapLayers.Layer("venues", "Hospitals and kart track", MapLayers.Icon.BUILDING, 0xFF0EA5E9, true));
        MapLayers.add("venues", (p, out) -> {
            if (!Lanes.on("venues")) return;
            Data d = Data.get(p.server);
            for (Venue v : ALL) {
                CompoundTag t = d.sites.getCompound(v.id);
                if (!t.getBoolean("Done")) continue;
                int[] a = v.at[t.getInt("Cand")];
                out.accept(MapLayers.Mark.at("venue_" + v.id, v.name, a[0] + v.w() / 2, a[1] + v.d() / 2).area(v.w(), v.d())
                        .text(v.kart ? "Rental karts $" + RENT + " for 5 minutes, timed laps." : "Treatment $" + Services.CALL_FEE + " and a pharmacy counter."));
            }
        });
    }

    private static void remember(net.minecraft.server.MinecraftServer s) {
        Data d = Data.get(s);
        List<int[]> out = new ArrayList<>();
        for (Venue v : ALL) {
            CompoundTag t = d.sites.getCompound(v.id);
            if (!t.getBoolean("Done")) continue;
            BoundingBox b = v.box(t.getInt("Cand"), 0, 0);
            out.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()});
            BoundingBox whole = new BoundingBox(b.minX(), -64, b.minZ(), b.maxX(), 320, b.maxZ());   // no parcel is sold over it
            if (!Hooks.reservedAreas.contains(whole)) Hooks.reservedAreas.add(whole);
        }
        built = out;
    }

    // ------------------------------------------------------------------ the plan
    /** Every block of one venue, floor at y = g. Cells the plan does not name are cleared (above) or filled (below). */
    private static Map<BlockPos, BlockState> plan(Venue v, int n, int g) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        int x0 = v.at[n][0], z0 = v.at[n][1];
        for (int x = 0; x < v.w(); x++) for (int z = 0; z < v.d(); z++) m.put(new BlockPos(x0 + x, g, z0 + z), Blocks.GRASS_BLOCK.defaultBlockState());
        if (v.kart) track(m, x0 + 2, g, z0 + 2);
        else {
            var hall = Halls.blocks("hospital");
            if (hall == null) return null;
            hall.forEach((p, s) -> { if (!s.isAir() || p.getY() > 0) m.put(p.offset(x0 + 2, g, z0 + 2), s); });
            // the pharmacy counter of the town pharmacies, its prices
            m.put(new BlockPos(x0 + 2 + 19, g + 1, z0 + 2 + 16), PharmaBlocks.COUNTER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
        }
        return m;
    }

    private static int height(Venue v) { return v.kart ? 6 : 18; }

    private static boolean rounded(int x, int z, int ax, int az, int bx, int bz, int r) {
        if (x < ax || x > bx || z < az || z > bz) return false;
        int dx = Math.max(0, Math.max(ax + r - x, x - (bx - r))), dz = Math.max(0, Math.max(az + r - z, z - (bz - r)));
        return dx * dx + dz * dz <= r * r + 1;
    }

    private static boolean road(int x, int z) { return rounded(x, z, 2, 1, 45, 24, 7) && !rounded(x, z, 10, 9, 37, 16, 3); }

    /** Where the four timing lines lie (local, on the strip layer), in driving order: start, east, north, west. */
    private static List<List<int[]>> gates() {
        List<List<int[]>> out = new ArrayList<>();
        int[][] lines = {{24, 17, 24, 24}, {37, 12, 45, 12}, {24, 1, 24, 8}, {2, 12, 10, 12}};
        for (int[] l : lines) {
            List<int[]> g = new ArrayList<>();
            for (int x = l[0]; x <= l[2]; x++) for (int z = l[1]; z <= l[3]; z++) if (road(x, z)) g.add(new int[]{x, z});
            out.add(g);
        }
        return out;
    }

    private static void track(Map<BlockPos, BlockState> m, int ox, int g, int oz) {
        BlockState asphalt = BuiltInRegistries.BLOCK.get(net.indcomplex.core.Reg.id("asphalt")).defaultBlockState();
        for (int x = 0; x < 48; x++) for (int z = 0; z < 32; z++) {
            boolean pit = z >= 25 && z <= 30 && x >= 13 && x <= 35;
            if (road(x, z)) {
                boolean edge = !road(x + 1, z) || !road(x - 1, z) || !road(x, z + 1) || !road(x, z - 1);
                m.put(new BlockPos(ox + x, g, oz + z), edge ? ((x + z) / 2 % 2 == 0 ? Blocks.RED_CONCRETE : Blocks.WHITE_CONCRETE).defaultBlockState() : asphalt);
            } else if (pit) m.put(new BlockPos(ox + x, g, oz + z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
            else if ((road(x + 1, z) || road(x - 1, z) || road(x, z + 1) || road(x, z - 1) || road(x + 1, z + 1) || road(x - 1, z - 1) || road(x + 1, z - 1) || road(x - 1, z + 1))
                    && !(z >= 24 && x >= 18 && x <= 32))   // the way out of the pits stays open
                m.put(new BlockPos(ox + x, g + 1, oz + z), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());   // tyre stacks
        }
        BlockState strip = Karts.STRIP.get().defaultBlockState();
        for (List<int[]> line : gates()) for (int[] c : line) m.put(new BlockPos(ox + c[0], g + 1, oz + c[1]), strip);
        for (int[] p : new int[][]{{14, 27}, {18, 27}, {14, 30}, {18, 30}}) for (int y = 1; y <= 3; y++) m.put(new BlockPos(ox + p[0], g + y, oz + p[1]), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        for (int x = 13; x <= 19; x++) for (int z = 26; z <= 30; z++) m.put(new BlockPos(ox + x, g + 4, oz + z), Blocks.RED_CONCRETE.defaultBlockState());
        for (int[] p : new int[][]{{13, 12}, {34, 12}, {13, 25}, {35, 25}}) {
            for (int y = 1; y <= 3; y++) m.put(new BlockPos(ox + p[0], g + y, oz + p[1]), Blocks.OAK_FENCE.defaultBlockState());
            m.put(new BlockPos(ox + p[0], g + 4, oz + p[1]), Blocks.LANTERN.defaultBlockState());
        }
        m.put(new BlockPos(ox + 20, g + 1, oz + 30), Karts.BOARD.get().defaultBlockState());
    }

    // ------------------------------------------------------------------ is it free
    private static String land(ServerLevel lv, BoundingBox b) {
        BoundingBox w = new BoundingBox(b.minX() - 8, lv.getMinBuildHeight(), b.minZ() - 8, b.maxX() + 8, lv.getMaxBuildHeight() - 1, b.maxZ() + 8);
        PropertyData d = PropertyData.get(lv);
        List<Claim> all = new ArrayList<>(d.lots.values());
        all.addAll(d.deeds);
        all.addAll(d.exts);
        for (Claim c : all) if (c.x0 <= w.maxX() && c.x1 >= w.minX() && c.z0 <= w.maxZ() && c.z1 >= w.minZ())
            return (c.owner == null ? "a plot for sale" : "owned land") + " at " + c.x0 + " " + c.z0 + " to " + c.x1 + " " + c.z1;
        // taken: map roads and side roads, districts, sale land, town lots, mines, unbuilt sites (reserved() knows none of these)
        if (Hooks.reserved(w) || Planned.onLand(w) || Planned.taken(lv, w)) return "planned or reserved land";
        return null;
    }

    private static boolean natural(BlockState s) {
        return s.getFluidState().isEmpty() && (PlayerThings.natural(s) || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().endsWith("_ore"));
    }

    /** Height of the natural ground under trees and plants. */
    private static int ground(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        while (p.getY() > lv.getMinBuildHeight() + 1) {
            BlockState s = lv.getBlockState(p);
            if (!s.getFluidState().isEmpty() || !(s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.FLOWERS) || s.getCollisionShape(lv, p).isEmpty())) break;
            p.move(Direction.DOWN);
        }
        return p.getY();
    }

    /** The floor level of a candidate, or MIN_VALUE with the reason in why. */
    private static int level(ServerLevel lv, Venue v, int n, StringBuilder why) {
        BoundingBox b = v.box(n, 0, 0);
        int[] hs = new int[v.w() * v.d()];
        int i = 0;
        for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) hs[i++] = ground(lv, x, z);
        Arrays.sort(hs);
        if (hs[i - 1] - hs[0] > 4) { why.append("ground not flat: ").append(hs[0]).append(" to ").append(hs[i - 1]); return Integer.MIN_VALUE; }
        return hs[i / 2];
    }

    /** Null when nothing of anybody's is in the way. {@code plan} blocks count as ours (a build the server stop cut short). */
    private static String refuse(ServerLevel lv, Venue v, int n, int g, Map<BlockPos, BlockState> plan) {
        BoundingBox b = v.box(n, g - 4, g + height(v));
        String no = land(lv, b);
        if (no != null) return no;
        PlayerThings keep = PlayerThings.find(lv, b);
        if (keep.land() || keep.things()) return "somebody's container, machine or picture";
        for (Entity e : lv.getEntities((Entity) null, AABB.of(b), e -> e instanceof VehicleBase || e instanceof ArmorStand || e instanceof IndustrialNpc || e instanceof ServerPlayer))
            return "a " + e.getType().toShortString() + " at " + e.blockPosition().toShortString();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) for (int y = b.minY(); y <= b.maxY(); y++) {
            BlockState s = lv.getBlockState(p.set(x, y, z));
            if (natural(s)) continue;
            BlockState ours = plan.get(p);
            if (ours != null && ours.getBlock() == s.getBlock()) continue;
            return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() + " at " + p.toShortString();
        }
        return null;
    }

    // ------------------------------------------------------------------ the run
    private record Op(BlockPos pos, BlockState state) {}
    private static final class Run {
        boolean dry;
        int venue, cand, waited, at, kept;
        List<Op> ops;
        Map<BlockPos, BlockState> plan;
        final List<BlockPos> logs = new ArrayList<>();
    }
    private static Run run;
    private static final List<String> REPORT = new ArrayList<>();
    private static final TicketType<ChunkPos> TICKET = TicketType.create("indcomplex_venues", Comparator.comparingLong(ChunkPos::toLong), 100);

    private static int say(CommandSourceStack s, String text) {
        s.sendSuccess(() -> Component.literal(text), true);
        return 1;
    }

    private static String status(net.minecraft.server.MinecraftServer s) {
        Data d = Data.get(s);
        StringBuilder out = new StringBuilder(run == null ? "venues: idle" : "venues: " + (run.dry ? "counting " : "building ") + ALL[run.venue].id
                + (run.ops == null ? "" : " " + run.at + "/" + run.ops.size()));
        for (Venue v : ALL) if (d.sites.getCompound(v.id).getBoolean("Done")) out.append("; ").append(v.id).append(" stands");
        for (String line : REPORT) out.append("\n").append(line);
        return out.toString();
    }

    private static int start(CommandSourceStack src, boolean dry) {
        if (!Lanes.on("venues") || !Lanes.on("plants")) return say(src, "venues are switched off");
        if (run != null) return say(src, "venues: already running");
        REPORT.clear();
        run = new Run();
        run.dry = dry;
        return say(src, "venues: " + (dry ? "counting " : "building ") + ALL.length + " sites; ask /indc venues status");
    }

    private static void note(String line) {
        REPORT.add(line);
        IndComplex.LOG.info("venues: {}", line);
    }

    private static void next(Run r) {
        r.venue++;
        r.cand = 0; r.waited = 0; r.at = 0; r.kept = 0; r.ops = null; r.plan = null; r.logs.clear();
        if (r.venue >= ALL.length) { run = null; note((r.dry ? "count" : "run") + " finished"); }
    }

    /** The venue's chunks and one ring round them, loaded with their entities. */
    private static boolean ready(ServerLevel lv, BoundingBox b) {
        var cs = lv.getChunkSource();
        boolean all = true;
        for (int x = (b.minX() >> 4) - 1; x <= (b.maxX() >> 4) + 1; x++) for (int z = (b.minZ() >> 4) - 1; z <= (b.maxZ() >> 4) + 1; z++) {
            ChunkPos p = new ChunkPos(x, z);
            cs.addRegionTicket(TICKET, p, 2, p);
            if (cs.getChunkNow(x, z) == null || !lv.areEntitiesLoaded(p.toLong())) all = false;
        }
        return all;
    }

    private static Checks.Report pending;   // the self check waits until the venues' entities are loaded
    private static int pendingWait;

    private static void tick(ServerTickEvent.Post e) {
        if (pending != null) {
            ServerLevel ow = e.getServer().overworld();
            boolean all = true;
            for (Venue venue : ALL) {
                CompoundTag t = Data.get(e.getServer()).sites.getCompound(venue.id);
                if (t.getBoolean("Done")) all &= ready(ow, venue.box(t.getInt("Cand"), 0, 0));
            }
            if (all || ++pendingWait > 1200) { Checks.Report r = pending; pending = null; checkNow(r); }
        }
        Run r = run;
        if (r == null) return;
        if (!Lanes.on("venues")) { run = null; return; }
        ServerLevel lv = e.getServer().overworld();
        Venue v = ALL[r.venue];
        Data data = Data.get(e.getServer());
        CompoundTag saved = data.sites.getCompound(v.id);
        if (saved.getBoolean("Done")) { note(v.id + ": already stands, left alone"); next(r); return; }
        if (saved.contains("Cand")) r.cand = saved.getInt("Cand");
        BoundingBox box = v.box(r.cand, 0, 0);
        if (!ready(lv, box)) {
            if (++r.waited > 2400) { note(v.id + ": chunks did not load, nothing done"); next(r); }
            return;
        }
        if (r.ops == null) {
            StringBuilder why = new StringBuilder();
            int g = saved.contains("Cand") ? saved.getInt("Y") : level(lv, v, r.cand, why);
            Map<BlockPos, BlockState> plan = g == Integer.MIN_VALUE ? null : plan(v, r.cand, g);
            String no = g == Integer.MIN_VALUE ? why.toString() : plan == null ? "the hospital template is missing"
                    : refuse(lv, v, r.cand, g, saved.contains("Cand") ? plan : Map.of());
            if (no != null) {
                note(v.id + " site " + box.minX() + " " + box.minZ() + " to " + box.maxX() + " " + box.maxZ() + " refused: " + no);
                if (!saved.contains("Cand") && r.cand + 1 < v.at.length) { r.cand++; r.waited = 0; }
                else next(r);
                return;
            }
            note(v.id + " site " + box.minX() + " " + box.minZ() + " to " + box.maxX() + " " + box.maxZ() + " floor " + g + ": free");
            if (r.dry) { next(r); return; }
            CompoundTag t = new CompoundTag();
            t.putInt("Cand", r.cand); t.putInt("Y", g);
            data.sites.put(v.id, t);
            data.setDirty();
            r.plan = plan;
            r.ops = ops(lv, v, r.cand, g, plan);
            return;
        }
        String no = land(lv, box);   // bought while we built: stop at once
        if (no != null) { note(v.id + ": stopped, " + no); next(r); return; }
        int g = saved.getInt("Y");
        for (int k = 0; k < SLICE && r.at < r.ops.size(); k++, r.at++) {
            Op op = r.ops.get(r.at);
            BlockState now = lv.getBlockState(op.pos);
            if (now.getBlock() == op.state.getBlock()) continue;
            BlockState ours = r.plan.get(op.pos);
            if (!natural(now) && !(ours != null && ours.getBlock() == now.getBlock())) { r.kept++; continue; }
            if (op.pos.getY() > g && now.is(BlockTags.OVERWORLD_NATURAL_LOGS)) r.logs.add(op.pos);
            lv.setBlock(op.pos, op.state, 2 | 16);
        }
        if (r.at < r.ops.size()) return;
        finish(lv, v, r, g);
        saved.putBoolean("Done", true);
        data.sites.put(v.id, saved);
        data.setDirty();
        remember(e.getServer());
        note(v.id + ": built, " + r.ops.size() + " cells, " + r.kept + " left as found");
        next(r);
    }

    private static List<Op> ops(ServerLevel lv, Venue v, int n, int g, Map<BlockPos, BlockState> plan) {
        List<Op> out = new ArrayList<>();
        BoundingBox b = v.box(n, 0, 0);
        BlockState air = Blocks.AIR.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState();
        for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
            int top = Math.max(lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, g);
            for (int y = top; y > g; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (!plan.containsKey(p) && !lv.getBlockState(p).isAir()) out.add(new Op(p, air));
            }
            for (int y = g - 4; y < g; y++) {   // fill holes under the floor, bottom up
                BlockPos p = new BlockPos(x, y, z);
                BlockState s = lv.getBlockState(p);
                if (!plan.containsKey(p) && (s.isAir() || s.canBeReplaced())) out.add(new Op(p, dirt));
            }
        }
        plan.entrySet().stream().sorted(Comparator.comparingInt(en -> en.getKey().getY())).forEach(en -> out.add(new Op(en.getKey(), en.getValue())));
        return out;
    }

    /** No floating trunk: what is left of a tree the box cut through goes too (a crown of natural leaves, at most 64 logs). */
    private static void fell(ServerLevel lv, BoundingBox box, List<BlockPos> cut) {
        Set<BlockPos> seen = new HashSet<>(cut);
        for (BlockPos from : cut) for (BlockPos start : BlockPos.betweenClosedStream(from.offset(-1, -1, -1), from.offset(1, 1, 1)).map(BlockPos::immutable).toList()) {
            if (seen.contains(start) || !lv.getBlockState(start).is(BlockTags.OVERWORLD_NATURAL_LOGS)) continue;
            List<BlockPos> tree = new ArrayList<>(List.of(start));
            seen.add(start);
            boolean crown = false, built = false;
            for (int i = 0; i < tree.size() && tree.size() <= 64; i++)
                for (BlockPos q : BlockPos.betweenClosedStream(tree.get(i).offset(-1, -1, -1), tree.get(i).offset(1, 1, 1)).map(BlockPos::immutable).toList()) {
                    BlockState s = lv.getBlockState(q);
                    if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) crown = true;
                    if (!natural(s)) built = true;   // logs against planks, glass, torches: somebody's cabin, not a tree
                    if (s.is(BlockTags.OVERWORLD_NATURAL_LOGS) && seen.add(q)) tree.add(q);
                }
            if (!crown || built || tree.size() > 64) continue;
            for (BlockPos q : tree) if (!box.isInside(q.getX(), box.minY(), q.getZ()) && land(lv, new BoundingBox(q)) == null) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static void finish(ServerLevel lv, Venue v, Run r, int g) {
        int x0 = v.at[r.cand][0] + 2, z0 = v.at[r.cand][1] + 2;
        fell(lv, v.box(r.cand, g, g), r.logs);
        if (v.kart) {
            TrackData tracks = TrackData.get(lv.getServer());
            List<BlockPos> starts = new ArrayList<>();
            for (List<int[]> line : gates()) starts.add(new BlockPos(x0 + line.get(0)[0], g + 1, z0 + line.get(0)[1]));
            Karts.publicTrack(lv, tracks, new BlockPos(x0 + 20, g + 1, z0 + 30), starts);
            staff(lv, new BlockPos(x0 + 16, g + 1, z0 + 28), "roadline_motors", DESK, "Kart desk");
        } else staff(lv, new BlockPos(x0 + 13, g + 1, z0 + 16), "civic_health", ER, "Doctor");
    }

    private static void staff(ServerLevel lv, BlockPos at, String company, String tag, String what) {
        Entity e = Hooks.spawnNpc.spawn(lv, at, company, "clerk");
        if (e == null) { note("no " + what + " could be placed at " + at.toShortString()); return; }
        e.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, 0f, 0f);
        e.setYHeadRot(0f); e.setYBodyRot(0f);
        if (e instanceof Mob mob) { mob.setNoAi(true); mob.setPersistenceRequired(); }
        e.setCustomName(Component.literal(what));
        e.addTag(tag);
        e.setInvulnerable(true);   // nothing would put a dead one back
    }

    // ------------------------------------------------------------------ the services
    private static boolean atStaff(ServerPlayer p, BlockPos pos, String tag) {
        return p.blockPosition().distSqr(pos) <= 100 && !p.serverLevel().getEntitiesOfClass(IndustrialNpc.class, new AABB(pos).inflate(2), n -> n.getTags().contains(tag)).isEmpty();
    }

    private static final class Er implements PlantsNet.Handler {
        @Override public PlantsNet.Menu menu(ServerPlayer p, BlockPos pos) {
            if (!Lanes.on("venues") || !atStaff(p, pos, ER)) return null;
            var m = new PlantsNet.Menu("Hospital");
            m.text("Civic Health. Full health, bad effects gone.");
            m.row("  Treatment: $" + Services.CALL_FEE, "treat", "Treat me", Services.needsCare(p));
            m.text("Medicines: at the pharmacy counter inside.");
            return m;
        }
        @Override public String act(ServerPlayer p, BlockPos pos, String action) {
            return Lanes.on("venues") && atStaff(p, pos, ER) && action.equals("treat") ? Services.houseCall(p) : "";
        }
    }

    private static List<KartEntity> rentals(ServerLevel lv, BlockPos desk) {
        return lv.getEntitiesOfClass(KartEntity.class, new AABB(desk).inflate(64), k -> k.getTags().contains(RENTAL) && !k.isRemoved());
    }

    static String rent(ServerPlayer p, BlockPos desk) {
        ServerLevel lv = p.serverLevel();
        if (!Lanes.on("karts")) return "This is switched off on this server right now.";
        List<KartEntity> out = rentals(lv, desk);
        for (KartEntity k : out) if (p.getUUID().equals(k.renter())) return "You already have a kart out.";
        if (out.size() >= MAX_KARTS) return "All karts are out. Try again in a few minutes.";
        CompoundTag site = Data.get(p.server).sites.getCompound("kart_serenza");
        Venue v = ALL[3];
        BoundingBox box = v.box(site.getInt("Cand"), lv.getMinBuildHeight(), lv.getMaxBuildHeight() - 1);
        for (int i = 0; i < MAX_KARTS; i++) {
            double x = box.minX() + 2 + 22.5 + i * 2.2, y = site.getInt("Y") + 1, z = box.minZ() + 2 + 27.5;
            if (!lv.getEntitiesOfClass(VehicleBase.class, new AABB(x - 1, y, z - 1, x + 1, y + 2, z + 1)).isEmpty()) continue;
            KartEntity k = Karts.ELECTRIC.get().create(lv);
            if (k == null) break;
            k.moveTo(x, y, z, 180f, 0f);
            k.rentOut(p.getUUID(), lv.getGameTime() + RENT_TICKS, box);
            if (!lv.addFreshEntity(k)) break;   // no kart, no charge
            if (!Hooks.charge.charge(p, RENT, "Kart rental")) { k.discard(); return "You cannot pay $" + RENT + "."; }
            return "Kart " + (i + 1) + " is yours for 5 minutes. Stay on the track.";
        }
        return "No free kart spot. Move the karts in the pits.";
    }

    private static final class Desk implements PlantsNet.Handler {
        @Override public PlantsNet.Menu menu(ServerPlayer p, BlockPos pos) {
            if (!Lanes.on("venues") || !atStaff(p, pos, DESK)) return null;
            var m = new PlantsNet.Menu("Kart track");
            m.text("Right click your kart to get in. Laps are timed; records are on the board.");
            m.row("  Electric kart, 5 minutes: $" + RENT, "rent", "Rent", true);
            m.text("Leaving the track ends the rental. No refunds.");
            return m;
        }
        @Override public String act(ServerPlayer p, BlockPos pos, String action) {
            return Lanes.on("venues") && atStaff(p, pos, DESK) && action.equals("rent") ? rent(p, pos) : "";
        }
    }

    // ------------------------------------------------------------------ self check
    private static void check(Checks.Report r) {
        pending = r;
        pendingWait = 0;
    }

    private static void checkNow(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        Data d = Data.get(r.server);
        r.check("the hospital template loads", Halls.blocks("hospital") != null);
        r.check("the four timing lines are on the road", gates().stream().allMatch(g -> g.size() >= 5));
        var p = FakePlayerFactory.getMinecraft(lv);
        long[] paid = {0};
        var was = Hooks.charge;
        try {
            Hooks.charge = (who, amount, why) -> { paid[0] += amount; return true; };
            p.setHealth(4);
            Services.houseCall(p);
            r.check("treatment heals and costs the fee", p.getHealth() == p.getMaxHealth() && paid[0] == Services.CALL_FEE);
            for (Venue v : ALL) {
                CompoundTag t = d.sites.getCompound(v.id);
                if (!t.getBoolean("Done")) continue;
                int x0 = v.at[t.getInt("Cand")][0] + 2, z0 = v.at[t.getInt("Cand")][1] + 2, g = t.getInt("Y");
                BlockPos desk = v.kart ? new BlockPos(x0 + 16, g + 1, z0 + 28) : new BlockPos(x0 + 13, g + 1, z0 + 16);
                lv.getChunk(desk.getX() >> 4, desk.getZ() >> 4);
                p.moveTo(desk.getX() + 1.5, desk.getY(), desk.getZ() + .5);
                if (!v.kart) {
                    r.check(v.id + " has its counter", lv.getBlockState(new BlockPos(x0 + 19, g + 1, z0 + 16)).is(PharmaBlocks.COUNTER.get()));
                    continue;
                }
                String key = TrackData.key(lv, new BlockPos(x0 + 20, g + 1, z0 + 30));
                TrackData.Track track = TrackData.get(r.server).track(key);
                r.check("the track has four gates", track != null && track.gates.size() == 4);
                paid[0] = 0;
                String said = rent(p, desk);
                List<KartEntity> out = rentals(lv, desk);
                r.check("a rental kart comes out for $40 (" + said + ")", paid[0] == RENT && out.size() == 1);
                r.check("one kart each", rent(p, desk).startsWith("You already") && paid[0] == RENT);
                for (KartEntity k : out) {
                    r.check("a rental is never an item", k.rentalDropsNothing());
                    k.discard();
                }
                if (track != null) {
                    List<Vec3> path = new ArrayList<>();
                    int[][] lap = {{20, 21}, {30, 21}, {41, 18}, {41, 6}, {30, 4}, {18, 4}, {6, 6}, {6, 18}, {18, 21}, {30, 21}};
                    for (int i = 0; i + 1 < lap.length; i++) for (int k = 0; k < 8; k++)
                        path.add(new Vec3(x0 + lap[i][0] + (lap[i + 1][0] - lap[i][0]) * k / 8.0 + .5, g + 1, z0 + lap[i][1] + (lap[i + 1][1] - lap[i][1]) * k / 8.0 + .5));
                    long[] ms = new long[path.size()];
                    for (int i = 0; i < ms.length; i++) ms[i] = i * 250L;
                    var before = new TreeMap<>(track.best);
                    long lapTime = LapTimer.testLap(lv, path, ms, "venues_check", 3.0);
                    r.check("a lap round the track is timed (" + lapTime + " ms)", lapTime > 0);
                    track.best.clear();
                    track.best.putAll(before);
                    TrackData.get(r.server).setDirty();
                }
            }
        } finally {
            Hooks.charge = was;
        }
        r.done();
    }
}
