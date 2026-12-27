/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Halls {
    private Halls() {}

    private record Info(String id, String label, long base) {}
    /** base price before the firm's markup */
    private static final Info[] ALL = {
            new Info("command_center_hall", "Command Center Hall", 150_000),
            new Info("vehicle_hall", "Vehicle Hall", 120_000),   // 042 milsite
            new Info("chip_fab_shell", "Chip Fab", 225_000),
            new Info("data_hall", "Data Hall", 185_000),
            new Info("computer_factory", "Computer Factory", 230_000),
            new Info("estate_warehouse_a", "Big Warehouse: Brick Mill", 260_000),
            new Info("estate_warehouse_b", "Big Warehouse: Concrete Tilt-Up", 260_000),
            new Info("estate_warehouse_c", "Big Warehouse: White High-Bay", 260_000),
            new Info("estate_warehouse_d", "Big Warehouse: Corrugated Steel", 260_000),
            new Info("estate_jet_a", "Jet Engine Plant: Brick Mill", 1_500_000),
            new Info("estate_jet_b", "Jet Engine Plant: Concrete Tilt-Up", 1_500_000),
            new Info("estate_jet_c", "Jet Engine Plant: White High-Bay", 1_500_000),
            new Info("estate_jet_d", "Jet Engine Plant: Corrugated Steel", 1_500_000),
            new Info("estate_aircraft_a", "Aircraft Plant: Brick Mill", 4_500_000),
            new Info("estate_aircraft_b", "Aircraft Plant: Concrete Tilt-Up", 4_500_000),
            new Info("estate_aircraft_c", "Aircraft Plant: White High-Bay", 4_500_000),
            new Info("estate_aircraft_d", "Aircraft Plant: Corrugated Steel", 4_500_000),
            new Info("estate_yard", "Shipping Company Yard", 120_000),
            new Info("estate_chip_factory", "Chip Factory", 140_000),
            new Info("estate_rocket_factory", "Rocket Factory", 1_000_000),
            new Info("hospital", "Hospital", 120_000),
            // 043 radarstation: below
            new Info(net.indcomplex.airdef.RadarForm.PYRAMID.piece(), net.indcomplex.airdef.RadarForm.PYRAMID.label, 12_000_000),
            new Info(net.indcomplex.airdef.RadarForm.ONEFACE.piece(), net.indcomplex.airdef.RadarForm.ONEFACE.label, 8_000_000),
            // 043 defense_industry: below
            new Info("estate_armor_plant", "Armor Plant", 1_300_000),
            new Info("estate_weapons_plant", "Weapons Plant", 700_000),
    };

    /** the pieces of the launch site (campus presets launch_site*): on the price list as halls, checked by turnkey_launch */
    private static final Info[] LAUNCH = {
            new Info("launch_control", "Launch Site: Control", 91_000),
            new Info("launch_test", "Launch Site: Test Area", 30_000),
            new Info("launch_heron", "Launch Site: Heron Pad", 60_000),
            new Info("launch_ground", "Launch Site: Reserve", 5_000),
            new Info("launch_anvil", "Launch Site: Anvil Pad", 110_000),
            new Info("launch_power", "Launch Site: Power", 9_000),
    };
    static final String OFF = "This is switched off on this server right now.";
    private static final Map<String, JsonObject> FILES = new java.util.LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, JsonObject> e) { return size() > 4; }
    };
    private static final Map<ConstructData.Site, Set<BlockPos>> ROCK = new WeakHashMap<>();

    private static synchronized JsonObject file(String id) {
        return FILES.computeIfAbsent(id, k -> {
            var in = Halls.class.getClassLoader().getResourceAsStream("data/indcomplex/construct/hall_" + k + ".json");
            if (in == null) return null;
            try (var r = new InputStreamReader(in, StandardCharsets.UTF_8)) { return JsonParser.parseReader(r).getAsJsonObject(); }
            catch (Exception e) { IndComplex.LOG.error("construct: the plan for {} failed to load", k, e); return null; }
        });
    }

    static boolean is(String id) {
        for (Info i : ALL) if (i.id().equals(id)) return true;
        for (Info i : LAUNCH) if (i.id().equals(id)) return true;
        return false;
    }

    /** Puts the halls on the price list. */
    static void addTo(Map<String, Catalogue.Piece> pieces) {
        add(pieces, LAUNCH, "Space");
        for (Info i : ALL) {
            if (i.id().equals("hospital") && !net.indcomplex.core.Lanes.on("plants")) continue;
            if (RadarBuild.is(i.id()) && !net.indcomplex.airdef.RadarStation.on()) continue;   // 043 radarstation
            JsonObject o = file(i.id());
            if (o == null) continue;
            int[] size = {o.get("w").getAsInt(), o.get("d").getAsInt(), o.get("h").getAsInt()};
            pieces.put(i.id(), new Catalogue.Piece(i.id(), i.label(), "Technology", false, "", "", List.of(),
                    new int[][]{size}, new long[]{i.base()}, new String[]{i.label()}));
        }
        net.indcomplex.estate.Buildings.group(pieces);
    }
    private static void add(Map<String, Catalogue.Piece> pieces, Info[] list, String group) {
        for (Info i : list) {
            JsonObject o = file(i.id());
            if (o == null) continue;
            int[] size = {o.get("w").getAsInt(), o.get("d").getAsInt(), o.get("h").getAsInt()};
            pieces.put(i.id(), new Catalogue.Piece(i.id(), i.label(), group, false, "", "", List.of(),
                    new int[][]{size}, new long[]{i.base()}, new String[]{i.label()}));
        }
    }

    public static Map<BlockPos, BlockState> blocks(String id) {
        Plans.Local l = local(id);
        return l == null ? null : l.b;
    }

    /** The hall in its own frame; null when the file is missing or names a block that does not exist. */
    static Plans.Local local(String id) {
        JsonObject o = file(id);
        if (o == null) return null;
        List<BlockState> palette = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("palette")) {
            try { palette.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), e.getAsString(), false).blockState()); }
            catch (Exception ex) { IndComplex.LOG.error("construct: {} has an unknown block {}", id, e.getAsString()); return null; }
        }
        Plans.Local l = new Plans.Local();
        JsonArray b = o.getAsJsonArray("blocks");
        for (int i = 0; i + 3 < b.size(); i += 4)
            l.set(b.get(i).getAsInt(), b.get(i + 1).getAsInt(), b.get(i + 2).getAsInt(), palette.get(b.get(i + 3).getAsInt()));
        l.w = o.get("w").getAsInt();
        l.d = o.get("d").getAsInt();
        return l;
    }

    static boolean natural(ServerLevel lv, BlockPos p, BlockState s) {
        return open(lv, p, s) && (s.canBeReplaced() || !rock(s) || covered(lv, p) || bare(lv, p, s));
    }

    static boolean askable(ServerLevel lv, BlockPos p, BlockState s) {
        if (s.hasBlockEntity()) return false;
        return rock(s) || (net.indcomplex.land.PlotRoads.laidBlock(s) || s.is(Blocks.DIRT_PATH)) && p.getY() <= GroundWork.gen(lv, p.getX(), p.getZ()) + 1
                && !net.indcomplex.land.PlotRoads.onRoad(lv, p.getX(), p.getZ()) && !net.indcomplex.living.road.LivingRoads.covers(p.getX(), p.getZ()) && lv.getBlockState(p.above()).canBeReplaced();
    }

    /** Bare rock of the land itself: a stone hill, the rim of a lava pool. */
    private static boolean bare(ServerLevel lv, BlockPos p, BlockState s) {
        if (p.getY() > GroundWork.gen(lv, p.getX(), p.getZ()) || net.indcomplex.land.PlotRoads.onRoad(lv, p.getX(), p.getZ())
                || net.indcomplex.living.road.LivingRoads.covers(p.getX(), p.getZ())) return false;
        if (!lv.getBlockState(p.above()).canBeReplaced() || !lv.getBlockState(p.below()).is(BlockTags.DIRT)) return true;
        // one layer of stone on earth is a path, unless it is the rim of a lava pool
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -2, -3), p.offset(3, 1, 3))) if (lv.getBlockState(q).is(Blocks.LAVA)) return true;
        return false;
    }

    static boolean nest(BlockState s) { return s.is(Blocks.BEE_NEST) || s.is(Blocks.SUSPICIOUS_SAND) || s.is(Blocks.SUSPICIOUS_GRAVEL); }
    /** One that nobody hung there: a bee nest has to be on a wild tree. */
    static boolean wild(ServerLevel lv, BlockPos p, BlockState s) {
        if (!nest(s)) return false;
        if (!s.is(Blocks.BEE_NEST)) return true;
        for (var d : net.minecraft.core.Direction.values()) if (lv.getBlockState(p.relative(d)).is(BlockTags.OVERWORLD_NATURAL_LOGS) && treeTrunk(lv, p.relative(d))) return true;
        return false;
    }
    /** While the crew works: a nest that was there when the job was ordered. */
    static boolean goes(ConstructData.Site s, BlockPos q, BlockState now) {
        Set<BlockPos> rocks = ROCK.get(s);
        return nest(now) && (rocks == null || rocks.contains(q));
    }

    static boolean ground(ServerLevel lv, BlockPos p, BlockState s) { return s.getFluidState().isEmpty() && open(lv, p, s); }

    /** By the kind of block alone. */
    private static boolean open(ServerLevel lv, BlockPos p, BlockState s) {
        if (s.isAir()) return true;
        if (s.hasBlockEntity()) return false;
        if (s.getBlock() instanceof LeavesBlock) return !s.getValue(LeavesBlock.PERSISTENT);
        if (s.is(BlockTags.LOGS)) return treeTrunk(lv, p);
        return s.canBeReplaced() || rock(s) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.FLOWERS)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT);
    }

    private static boolean rock(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(Tags.Blocks.ORES)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    /** Does the top of this column, trees and water aside, end in dirt, grass or sand? */
    private static boolean covered(ServerLevel lv, BlockPos p) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(p.getX(),
                lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 1, p.getZ());
        for (; q.getY() > lv.getMinBuildHeight(); q.move(0, -1, 0)) {
            BlockState s = lv.getBlockState(q);
            if (s.canBeReplaced() || s.is(BlockTags.LOGS) || s.getBlock() instanceof LeavesBlock) continue;
            return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND);
        }
        return false;
    }

    /** Called when a hall order goes in, before anything is touched. */
    static void remember(ServerLevel lv, ConstructData.Site s) {
        Set<BlockPos> rocks = new HashSet<>();
        for (BlockPos q : s.pos) { BlockState b = lv.getBlockState(q); if (rock(b) || nest(b)) rocks.add(q); }
        ROCK.put(s, rocks);
    }

    static boolean stillClear(ServerLevel lv, ConstructData.Site s, BlockPos q) {
        BlockState now = lv.getBlockState(q);
        if (s.yes.contains(q.asLong()) && (askable(lv, q, now) || q.getY() <= s.floorY && !now.hasBlockEntity())) return true;
        if (goes(s, q, now) || Jobs.paving(s, q, now)) return true;
        if (!open(lv, q, now)) return false;
        if (now.canBeReplaced() || !rock(now)) return true;
        Set<BlockPos> rocks = ROCK.get(s);
        return rocks == null || rocks.contains(q);
    }

    /** A log belongs to a wild tree when leaves that nobody placed touch the trunk above it. */
    private static boolean treeTrunk(ServerLevel lv, BlockPos p) {
        BlockPos.MutableBlockPos q = p.mutable();
        for (int i = 0; i < 32; i++) {
            for (var d : net.minecraft.core.Direction.values()) {
                BlockState n = lv.getBlockState(q.relative(d));
                if (n.getBlock() instanceof LeavesBlock && !n.getValue(LeavesBlock.PERSISTENT)) return true;
            }
            q.move(0, 1, 0);
            if (!lv.getBlockState(q).is(BlockTags.LOGS)) return false;
        }
        return false;
    }

    /** Everything that is in the way, by name and number. */
    static String why(Map<String, Integer> stop, BlockPos p, boolean hall) {
        return "In the way: " + list(stop) + ". The first is at " + p.toShortString() + ". " + (hall ? "Take these away by hand and press Order again, or put the outline on another spot (left-click turns it)."
                : "The crew does not build over containers or machines: move them and press Order again, or pick another spot.");
    }

    /** "12 x Stone, 3 x Andesite", every kind. */
    public static String list(Map<String, Integer> stop) {
        List<Map.Entry<String, Integer>> l = new ArrayList<>(stop.entrySet());
        l.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) b.append(i == 0 ? "" : ", ").append(l.get(i).getValue()).append(" x ").append(l.get(i).getKey());
        return b.toString();
    }

    // ------------------------------------------------------------------ /indc check buildings
    public static void init() {
        BuildlistCheck.init();
        Checks.add("buildings", r -> {
            ServerLevel lv = r.server.overworld();
            List<Runnable> steps = new ArrayList<>();
            steps.add(() -> checkGround(r, lv));
            steps.add(() -> checkRefusal(r, lv));
            for (Info i : ALL) steps.add(() -> checkHall(r, lv, i));
            for (int k = 0; k < steps.size(); k++) r.after(5 + k * 20, steps.get(k));
            r.after(5 + steps.size() * 20, r::done);
        });
    }

    /** High above the spawn point, where the test builds in open air and takes everything away again. */
    private static final int TEST_Y = 250;

    private static void checkHall(Checks.Report r, ServerLevel lv, Info info) {
        String id = info.id();
        Catalogue.Piece p = Catalogue.piece(id);
        if (!r.check(id + " is on the price list", p != null && p.base()[0] == info.base())) return;
        boolean sold = false;
        for (Catalogue.Firm f : Catalogue.firms()) if (f.facilities() && Catalogue.price(f, p, 0) >= info.base()) sold = true;
        r.check(id + " is sold by a firm at its price or above", sold);
        Plans.Local l = local(id);
        if (!r.check(id + " block plan loads with every block known", l != null && l.b.size() > 4000, l == null ? "no plan" : l.b.size())) return;
        int[] size = ConstructNet.size(p, 0, 0);
        r.check(id + " planner outline matches the plan", size[0] == l.w && size[1] == l.d, size[0] + "x" + size[1] + " and " + l.w + "x" + l.d);

        for (JsonElement e : file(id).getAsJsonArray("free")) {
            JsonArray a = e.getAsJsonArray();
            String name = a.get(0).getAsString();
            int x = a.get(1).getAsInt(), y = a.get(2).getAsInt(), z = a.get(3).getAsInt(), blocked = 0;
            for (int i = 0; i < a.get(4).getAsInt(); i++) for (int j = 0; j < a.get(5).getAsInt(); j++) for (int k = 0; k < a.get(6).getAsInt(); k++) {
                BlockState s = l.b.get(new BlockPos(x + i, y + j, z + k));
                if (s != null && !s.isAir()) blocked++;
            }
            r.check(id + " has room for " + name, blocked == 0, blocked + " cells taken");
        }

        BlockPos c = lv.getSharedSpawnPos();
        Plans.Plan plan = Plans.piece(lv, p, 0, 0, 0, c.getX(), c.getZ(), TEST_Y);
        if (!r.check(id + " can be planned", plan != null && plan.blocks.size() == l.b.size() && plan.y1 < lv.getMaxBuildHeight() - 2)) return;
        for (int x = plan.x0 >> 4; x <= plan.x1 >> 4; x++) for (int z = plan.z0 >> 4; z <= plan.z1 >> 4; z++) lv.getChunk(x, z);
        for (BlockPos q : plan.blocks.keySet()) {
            if (lv.getBlockState(q).isAir()) continue;
            r.check(id + " test space above spawn is empty", false, q.toShortString() + " " + lv.getBlockState(q));
            return;   // nothing was placed, so there is nothing to clean up
        }
        List<Map.Entry<BlockPos, BlockState>> ops = new ArrayList<>(plan.blocks.entrySet());
        ops.sort(Comparator.comparingInt(e -> e.getKey().getY()));
        int wrong = 0;
        String first = "";
        try {
            for (var e : ops) lv.setBlock(e.getKey(), e.getValue(), 2 | 16);
            for (var e : ops) if (lv.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock() && wrong++ == 0)
                first = e.getValue().getBlock().getName().getString() + " at " + e.getKey().toShortString();
        } finally {
            for (int i = ops.size() - 1; i >= 0; i--) lv.setBlock(ops.get(i).getKey(), Blocks.AIR.defaultBlockState(), 2 | 16);
            for (var e : ops) for (BlockPos q = e.getKey().above(); lv.getBlockState(q).getBlock() instanceof net.indcomplex.power.StreetLightBlock; q = q.above())
                lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);   // a lamp base grows its own pole and head; take those away too
        }
        r.check(id + " builds in the world as planned", wrong == 0, wrong + " wrong, first " + first);
        int left = 0;
        for (var e : ops) if (!lv.getBlockState(e.getKey()).isAir()) left++;
        r.check(id + " test build is cleared away", left == 0, left);
    }

    public static void checkOne(Checks.Report r, ServerLevel lv, String id) {
        for (Info i : ALL) if (i.id().equals(id)) { checkHall(r, lv, i); return; }
        r.check(id + " is a hall", false);
    }

    private static void checkGround(Checks.Report r, ServerLevel lv) {
        BlockPos p = lv.getSharedSpawnPos().atY(TEST_Y), top = p.above();
        lv.getChunk(p.getX() >> 4, p.getZ() >> 4);
        if (!r.check("ground test space above spawn is empty", lv.getBlockState(p).isAir() && lv.getBlockState(top).isAir())) return;
        r.check("open air and dirt may be built over", natural(lv, p, Blocks.AIR.defaultBlockState()) && natural(lv, p, Blocks.DIRT.defaultBlockState()));
        for (var b : new net.minecraft.world.level.block.Block[]{Blocks.OAK_PLANKS, Blocks.COBBLESTONE, Blocks.STONE_BRICKS,
                Blocks.GLASS, Blocks.WHITE_CONCRETE, Blocks.CHEST, Blocks.FARMLAND, Blocks.TORCH, Blocks.OAK_LOG})
            r.check("a placed " + BuiltInRegistries.BLOCK.getKey(b).getPath() + " is never built over", !natural(lv, p, b.defaultBlockState()));
        r.check("placed leaves are never built over", !natural(lv, p, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)));
        try {
            for (var b : new net.minecraft.world.level.block.Block[]{Blocks.STONE, Blocks.SANDSTONE, Blocks.SNOW_BLOCK, Blocks.PACKED_ICE}) {
                lv.setBlock(p, b.defaultBlockState(), 2 | 16);
                r.check("a bare wall of " + BuiltInRegistries.BLOCK.getKey(b).getPath() + " is never built over", !natural(lv, p, lv.getBlockState(p)));
            }
            lv.setBlock(p, Blocks.STONE.defaultBlockState(), 2 | 16);
            lv.setBlock(top, Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
            r.check("stone under grass counts as ground", natural(lv, p, lv.getBlockState(p)));
        } finally {
            lv.setBlock(top, Blocks.AIR.defaultBlockState(), 2 | 16);
            lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }

    /**
     * A plank inside a hall's footprint, high above spawn: the real order code must refuse the job and the real crew code
     * must leave the plank alone. Fails if either line in Jobs gets lost.
     */
    private static void checkRefusal(Checks.Report r, ServerLevel lv) {
        Info info = ALL[0];
        Catalogue.Piece p = Catalogue.piece(info.id());
        Catalogue.Firm firm = null;
        for (Catalogue.Firm f : Catalogue.firms()) if (f.facilities()) firm = f;
        BlockPos c = lv.getSharedSpawnPos();
        Plans.Plan plan = p == null ? null : Plans.piece(lv, p, 0, 0, 0, c.getX(), c.getZ(), TEST_Y);
        if (!r.check("refusal test has a plan and a firm", plan != null && firm != null)) return;
        List<BlockPos> box = new ArrayList<>();
        for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++) {
            lv.getChunk(x >> 4, z >> 4);
            for (int y = plan.floorY - 5; y <= plan.y1; y++) box.add(new BlockPos(x, y, z));
        }
        if (!r.check("refusal test space above spawn is empty", box.stream().allMatch(q -> lv.getBlockState(q).isAir()))) return;
        BlockPos at = plan.blocks.keySet().iterator().next();
        BlockState plank = Blocks.OAK_PLANKS.defaultBlockState();
        ConstructData data = ConstructData.get(lv);
        try {
            lv.setBlock(at, plank, 2 | 16);
            ConstructData.Site s = new ConstructData.Site();
            s.what = info.id(); s.cx = c.getX(); s.cz = c.getZ();
            var nobody = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(lv);
            Jobs.Result res = Jobs.start(nobody, firm, s, plan, 0, 0, null, true, true, info.label());
            boolean on = net.indcomplex.core.Lanes.on("buildings");
            r.check("an order over a placed plank is refused", res.error() != null && (on ? res.error().contains(at.toShortString()) : res.error().equals(OFF)), res.error());
            r.check("the refused order leaves the plank and records no job", lv.getBlockState(at) == plank && !data.sites.containsValue(s));
            if (res.error() == null) data.sites.values().remove(s);
            ConstructData.Site crew = new ConstructData.Site();
            crew.what = info.id(); crew.pos.add(at); crew.state.add(Blocks.AIR.defaultBlockState());
            Jobs.apply(lv, crew, 1);
            r.check("the crew leaves a plank placed during a job", lv.getBlockState(at) == plank);
        } finally {
            for (int i = box.size() - 1; i >= 0; i--) if (!lv.getBlockState(box.get(i)).isAir()) lv.setBlock(box.get(i), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }
}
