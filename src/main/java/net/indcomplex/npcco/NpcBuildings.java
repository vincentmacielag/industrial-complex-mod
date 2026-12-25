/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npcco;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Lanes;
import net.indcomplex.living.town.Wild;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.map.MapLayers;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.Lamps;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class NpcBuildings {
    private NpcBuildings() {}

    static final int NEAR = 620;
    private static final int FORECOURT = 14;
    private static final long BUDGET_NS = 8_000_000L;

    // ------------------------------------------------------------------ templates

    /** Blocks in the template's own frame: front = south, y 0 = ground block. */
    record Template(String id, int w, int d, int h, List<Map.Entry<BlockPos, BlockState>> blocks) {}
    private static final Map<String, Optional<Template>> FILES = new HashMap<>();

    static Template template(String id) {
        return FILES.computeIfAbsent(id, k -> Optional.ofNullable(load(k))).orElse(null);
    }

    private static Template load(String id) {
        try (var in = NpcBuildings.class.getClassLoader().getResourceAsStream("data/indcomplex/construct/hall_" + id + ".json")) {
            if (in == null) return null;
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<BlockState> palette = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("palette"))
                palette.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), e.getAsString(), false).blockState());
            JsonArray b = o.getAsJsonArray("blocks");
            List<Map.Entry<BlockPos, BlockState>> list = new ArrayList<>(b.size() / 4);
            for (int i = 0; i + 3 < b.size(); i += 4)
                list.add(Map.entry(new BlockPos(b.get(i).getAsInt(), b.get(i + 1).getAsInt(), b.get(i + 2).getAsInt()), palette.get(b.get(i + 3).getAsInt())));
            return new Template(id, o.get("w").getAsInt(), o.get("d").getAsInt(), o.get("h").getAsInt(), list);
        } catch (Exception e) { IndComplex.LOG.error("npc companies: the plan {} failed to load", id, e); return null; }
    }

    /** The building of a place: the looks first (a different one per branch), the plain hall, then the fallback. */
    static Template choose(NpcCompanies.Place p) {
        NpcCompanies.Co c = p.co();
        int n = c.looks().size();
        for (int i = 0; i < n; i++) {
            Template t = template(c.build() + "__" + c.looks().get((p.index() + i) % n));
            if (t != null) return t;
        }
        Template t = template(c.build());
        return t != null ? t : template(c.fallback());
    }

    // ------------------------------------------------------------------ layout

    /** A facility laid out in the world (positions only; nothing is read). */
    static final class Plan {
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        BlockPos counter, clerk, sign;
        Direction front;
        BoundingBox box;
    }

    private static Rotation rotation(String sea) {
        return switch (sea) { case "W" -> Rotation.CLOCKWISE_90; case "N" -> Rotation.CLOCKWISE_180; case "E" -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
    }

    private static BlockState turned(BlockState s, Rotation r) {
        if (r == Rotation.NONE) return s;
        BlockState t = s.rotate(r);
        if (t == s && s.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            t = s.setValue(BlockStateProperties.HORIZONTAL_FACING, r.rotate(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));
        return t;
    }

    private static BlockState mod(String id, Block or) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(IndComplex.MODID, id));
        return (b == Blocks.AIR ? or : b).defaultBlockState();
    }

    private static BlockState facing(BlockState s, Direction d) {
        return s.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? s.setValue(BlockStateProperties.HORIZONTAL_FACING, d) : s;
    }

    /** Layouts are pure (place + ground height), so each is worked out once. */
    private static final Map<String, Plan> PLANS = new HashMap<>();

    static NpcCompanies.Place moved(NpcCompanies.Place p, int dx, int dz) {
        int[] r = p.rect();
        if (dx == 0 && dz == 0) return p;
        return new NpcCompanies.Place(p.key(), p.co(), p.area(), p.lot(), p.hq(), new int[]{r[0] + dx, r[1] + dz, r[2] + dx, r[3] + dz}, p.sea(), p.y(), p.index());
    }

    static Plan plan(NpcCompanies.Place p, int ground) {
        String k = p.key() + "@" + ground + "@" + p.rect()[0] + "," + p.rect()[1];
        Plan known = PLANS.get(k);
        if (known != null) return known;
        Plan made = layout(p, ground);
        if (made != null) PLANS.put(k, made);
        return made;
    }

    private static Plan layout(NpcCompanies.Place p, int ground) {
        Template t = choose(p);
        if (t == null) return null;
        Rotation r = rotation(p.sea());
        int w = t.w(), d = t.d() + FORECOURT;
        boolean side = r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90;
        int ox = p.cx() - (side ? d : w) / 2, oz = p.cz() - (side ? w : d) / 2;
        Plan out = new Plan();
        out.front = r.rotate(Direction.SOUTH);
        java.util.function.Function<BlockPos, BlockPos> at = q -> {
            int x = q.getX(), z = q.getZ(), wx, wz;
            switch (r) {
                case CLOCKWISE_90 -> { wx = d - 1 - z; wz = x; }
                case CLOCKWISE_180 -> { wx = w - 1 - x; wz = d - 1 - z; }
                case COUNTERCLOCKWISE_90 -> { wx = z; wz = w - 1 - x; }
                default -> { wx = x; wz = z; }
            }
            return new BlockPos(ox + wx, ground + q.getY(), oz + wz);
        };
        java.util.function.BiConsumer<BlockPos, BlockState> set = (q, s) -> out.blocks.put(at.apply(q), turned(s, r));
        for (var e : t.blocks()) set.accept(e.getKey(), e.getValue());

        // forecourt
        BlockState paving = mod("paving_slab", Blocks.SMOOTH_STONE), air = Blocks.AIR.defaultBlockState();
        int f = t.d(), mid = w / 2;
        for (int x = 0; x < w; x++) for (int z = f; z < d; z++) {
            set.accept(new BlockPos(x, 0, z), paving);
            for (int y = 1; y <= 5; y++) set.accept(new BlockPos(x, y, z), air);
        }
        // the counter: left of the middle, a canopy on two posts, the clerk behind the desk
        int kx = Math.max(4, mid - 9), kz = f + 7;
        BlockState accent = concrete(p.co().color()), post = Blocks.IRON_BARS.defaultBlockState(), roof = Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
        BlockState desk = facing(mod("hq_desk", Blocks.SPRUCE_PLANKS), Direction.SOUTH);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 1; z++) {
            set.accept(new BlockPos(kx + x, 0, kz + z), accent);
            set.accept(new BlockPos(kx + x, 4, kz + z), roof);
        }
        for (int y = 1; y <= 3; y++) { set.accept(new BlockPos(kx - 2, y, kz - 2), post); set.accept(new BlockPos(kx + 2, y, kz - 2), post); }
        for (int x = -1; x <= 1; x++) set.accept(new BlockPos(kx + x, 1, kz), desk);
        set.accept(new BlockPos(kx - 2, 1, kz - 2), accent);
        set.accept(new BlockPos(kx + 2, 1, kz - 2), accent);
        out.counter = at.apply(new BlockPos(kx, 1, kz));
        out.clerk = at.apply(new BlockPos(kx, 1, kz - 1));
        // the sign: a pylon in the company colour, right of the middle
        int sx = Math.min(w - 5, mid + 8), sz = f + 9;
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) set.accept(new BlockPos(sx + x, y, sz), y == 3 ? accent : Blocks.WHITE_CONCRETE.defaultBlockState());
        BlockPos sign = new BlockPos(sx, 2, sz + 1);
        set.accept(sign, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH));
        out.sign = at.apply(sign);
        // the mod's street lights at the two front corners, arms inward, and a panel under the canopy
        Lamps.street(set, new BlockPos(1, 1, d - 2), Direction.EAST);
        Lamps.street(set, new BlockPos(w - 2, 1, d - 2), Direction.WEST);
        set.accept(new BlockPos(kx, 3, kz), Lamps.ceiling());
        BlockPos a = at.apply(new BlockPos(0, -1, 0)), b = at.apply(new BlockPos(w - 1, Math.max(t.h(), 8), d - 1));
        out.box = BoundingBox.fromCorners(a, b);
        return out;
    }

    private static BlockState concrete(String color) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(color + "_concrete"));
        return (b == Blocks.AIR ? Blocks.GRAY_CONCRETE : b).defaultBlockState();
    }

    /** The ground block of a place, from the generator (not from what was built there since). */
    static int ground(ServerLevel lv, NpcCompanies.Place p) {
        var cs = lv.getChunkSource();
        return cs.getGenerator().getBaseHeight(p.cx(), p.cz(), Heightmap.Types.WORLD_SURFACE_WG, lv, cs.randomState()) - 1;
    }


    /** A cave can open into made land. The nearest spot in the lot whose whole footprint (+4) is at the lot's height; a little per tick. */
    private static final class Search {
        NpcCompanies.Place p; BoundingBox box; int i;
        final List<int[]> spots = new ArrayList<>();
        final Map<Long, Boolean> flat = new HashMap<>();
        int x, z;
    }
    private static Search search;
    /** per place: {dx, dz}, or an empty array when the lot has no such spot */
    private static final Map<String, int[]> SPOTS = new HashMap<>();

    private static void look(NpcCompanies.Place p) {
        Plan pl = plan(p, p.y());
        if (pl == null) { SPOTS.put(p.key(), new int[0]); return; }
        Search s = new Search();
        s.p = p; s.box = pl.box.inflatedBy(4);
        int[] r = p.rect();
        for (int dx = -96; dx <= 96; dx += 8) for (int dz = -96; dz <= 96; dz += 8)
            if (dx == 0 && dz == 0 || s.box.minX() + dx >= r[0] && s.box.maxX() + dx <= r[2] && s.box.minZ() + dz >= r[1] && s.box.maxZ() + dz <= r[3]) s.spots.add(new int[]{dx, dz});
        s.spots.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        search = s;
    }

    private static void searching(ServerLevel lv) {
        Search s = search;
        long end = System.nanoTime() + BUDGET_NS;
        var cs = lv.getChunkSource();
        int w = s.box.getXSpan() - 1, d = s.box.getZSpan() - 1;
        while (System.nanoTime() < end) {
            if (s.i >= s.spots.size()) { SPOTS.put(s.p.key(), new int[0]); search = null; return; }
            int[] o = s.spots.get(s.i);
            int x = s.box.minX() + o[0] + Math.min(s.x, w), z = s.box.minZ() + o[1] + Math.min(s.z, d);
            boolean ok = s.flat.computeIfAbsent((long) x << 32 | z & 0xffffffffL, k ->
                    Math.abs(cs.getGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, lv, cs.randomState()) - 1 - s.p.y()) <= 2);
            if (!ok) { s.i++; s.x = 0; s.z = 0; continue; }
            if (s.x < w) { s.x += 4; continue; }
            s.x = 0;
            if (s.z < d) { s.z += 4; continue; }
            SPOTS.put(s.p.key(), o); search = null;
            if (o[0] != 0 || o[1] != 0) IndComplex.LOG.info("npc companies: {} moved by {} {} to firm ground", s.p.key(), o[0], o[1]);
            return;
        }
    }

    // ------------------------------------------------------------------ building

    private static NpcCompanies.Place cur;
    private static Plan plan;
    private static List<Map.Entry<BlockPos, BlockState>> ops;
    private static int next;
    private static final Set<String> held = new HashSet<>();
    /** finished facilities, for the protection below */
    private static final Map<String, BoundingBox> STANDING = new LinkedHashMap<>();

    static void started(MinecraftServer s) {
        cur = null; plan = null; ops = null; held.clear(); STANDING.clear(); PLANS.clear(); search = null; SPOTS.clear();
        NpcData d = NpcData.get(s);
        for (NpcCompanies.Place p : NpcCompanies.places()) {
            NpcData.Built b = d.built.get(p.key());
            if (b == null || !b.done) continue;
            Plan pl = plan(moved(p, b.dx, b.dz), b.ground);
            if (pl == null) continue;
            STANDING.put(p.key(), pl.box);
            Hooks.reservedAreas.add(pl.box);
        }
    }

    static void tick(MinecraftServer s) {
        if (!NpcCompanies.on()) return;
        int t = s.getTickCount();
        ServerLevel ow = s.overworld();
        if (cur != null) { step(s, ow); return; }
        if (search != null) { searching(ow); return; }
        if (t % 40 != 13 || !net.indcomplex.map.NationMap.mapMode) return;
        NpcData d = NpcData.get(s);
        for (NpcCompanies.Place p : NpcCompanies.places()) {
            double best = Double.MAX_VALUE;
            for (ServerPlayer pl : ow.players()) best = Math.min(best, Math.hypot(pl.getX() - p.cx(), pl.getZ() - p.cz()));
            if (best > NEAR) continue;
            NpcData.Built b = d.built.get(p.key());
            if (b != null && b.done) {
                NpcCompanies.Place at = moved(p, b.dx, b.dz);
                if (best < 64) staff(ow, at, b.ground);
                if (!b.wild && !Wild.busy(ow) && Lanes.on(Wild.LANE)) {   // the jungle off the building and a small rim, once
                    Plan made = plan(at, b.ground);
                    if (made != null) Wild.start(ow, p.key(), made.box.minX() - 8, made.box.minZ() - 8, made.box.maxX() + 8, made.box.maxZ() + 8,
                            made.blocks::containsKey, () -> { b.wild = true; d.setDirty(); });
                }
                continue;
            }
            if (held.contains(p.key())) continue;
            int ground = b != null ? b.ground : ground(ow, p);
            int[] off = b != null ? new int[]{b.dx, b.dz} : new int[]{0, 0};
            if (b == null && Lanes.on("hqspot")) {
                int[] spot = SPOTS.get(p.key());
                if (spot == null) { look(p); return; }
                if (spot.length == 2) { off = spot; ground = p.y(); }
            }
            if (b == null && Math.abs(ground - p.y()) > 2) {   // no made land here (an older map): never build in water or a hill
                held.add(p.key());
                IndComplex.LOG.warn("npc companies: {} not built, ground at {} instead of {}", p.key(), ground, p.y());
                continue;
            }
            Plan pl = plan(moved(p, off[0], off[1]), ground);
            if (pl == null) { held.add(p.key()); IndComplex.LOG.warn("npc companies: no building for {}", p.key()); continue; }
            cur = p; plan = pl; ops = null; next = 0;
            return;
        }
    }

    private static void step(MinecraftServer s, ServerLevel ow) {
        BoundingBox box = plan.box;
        if (!ChunkGate.ready(ow, box.minX() - 16, box.minZ() - 16, box.maxX() + 16, box.maxZ() + 16)) return;
        NpcData d = NpcData.get(s);
        if (ops == null) {
            NpcData.Built b = d.built.get(cur.key());
            if (b == null) {
                String why = inTheWay(ow, box);
                if (why != null) {
                    held.add(cur.key());
                    IndComplex.LOG.warn("npc companies: {} not built, {}", cur.key(), why);
                    cur = null; return;
                }
                b = new NpcData.Built();
                b.ground = plan.box.minY() + 1;
                int[] spot = SPOTS.get(cur.key());
                if (spot != null && spot.length == 2 && Lanes.on("hqspot")) { b.dx = spot[0]; b.dz = spot[1]; }
                d.built.put(cur.key(), b); d.setDirty();
            }
            ops = new ArrayList<>(plan.blocks.entrySet());
            // trees and plants standing where the building goes
            for (BlockPos q : BlockPos.betweenClosed(box.minX(), b.ground + 1, box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                if (!plan.blocks.containsKey(q) && !ow.getBlockState(q).isAir()) ops.add(Map.entry(q.immutable(), Blocks.AIR.defaultBlockState()));
            ops.sort(Comparator.comparingInt(e -> e.getKey().getY()));
            next = 0;
        }
        long end = System.nanoTime() + BUDGET_NS;
        while (next < ops.size()) {
            var e = ops.get(next++);
            if (!(ow.getBlockEntity(e.getKey()) instanceof Container)) ow.setBlock(e.getKey(), e.getValue(), 2 | 16);
            if ((next & 63) == 0 && System.nanoTime() > end) return;
        }
        write(ow, plan, cur);
        NpcData.Built b = d.built.get(cur.key());
        b.done = true; d.setDirty();
        STANDING.put(cur.key(), box);
        Hooks.reservedAreas.add(box);
        IndComplex.LOG.info("npc companies: {} built, {} blocks", cur.key(), ops.size());
        cur = null; plan = null; ops = null;
    }

    /** A first build never goes over a player's claim or anything that holds items. */
    private static String inTheWay(ServerLevel ow, BoundingBox box) {
        if (Hooks.claimed.test(box)) return "a player's land claim is there";
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
            for (var be : ow.getChunk(cx, cz).getBlockEntities().entrySet())
                if (be.getValue() instanceof Container && box.isInside(be.getKey())) return "a container stands at " + be.getKey().toShortString();
        return null;
    }

    private static void write(ServerLevel ow, Plan plan, NpcCompanies.Place p) {
        if (!(ow.getBlockEntity(plan.sign) instanceof SignBlockEntity sign)) return;
        String[] name = p.co().name().split(" ", 2);
        SignText text = new SignText()
                .setMessage(0, Component.literal(name[0]))
                .setMessage(1, Component.literal(name.length > 1 ? name[1] : ""))
                .setMessage(2, Component.literal(p.hq() ? "Head office" : "Branch"))
                .setMessage(3, Component.literal(p.co().trade()));
        sign.setText(text, true);
        sign.setChanged();
    }

    /** The clerk stands at the counter; a missing one is put back once the entities there are loaded. */
    private static void staff(ServerLevel ow, NpcCompanies.Place p, int ground) {
        Plan pl = plan(p, ground);
        if (pl == null) return;
        BlockPos c = pl.clerk;
        if (!ChunkGate.has(ow, c) || !ow.areEntitiesLoaded(ChunkPos.asLong(c))) return;
        if (!ow.getEntitiesOfClass(IndustrialNpc.class, new AABB(c).inflate(12), n -> p.co().id().equals(n.company())).isEmpty()) return;
        Hooks.spawnNpc.spawn(ow, c, p.co().id(), "clerk");
    }

    /** The counter of this company within reach of the player, or null. */
    static NpcCompanies.Place counterNear(ServerPlayer p, String company) {
        if (p.level().dimension() != Level.OVERWORLD) return null;
        NpcData d = NpcData.get(p.server);
        for (NpcCompanies.Place q : NpcCompanies.places()) {
            if (!q.co().id().equals(company)) continue;
            NpcData.Built b = d.built.get(q.key());
            if (b == null || Math.hypot(p.getX() - q.cx(), p.getZ() - q.cz()) > 150) continue;
            Plan pl = plan(moved(q, b.dx, b.dz), b.ground);
            if (pl != null && p.blockPosition().distSqr(pl.counter) <= 64) return q;
        }
        return null;
    }

    // ------------------------------------------------------------------ map

    static void mapLayer() {
        MapLayers.layer(new MapLayers.Layer("companies", "Companies", MapLayers.Icon.HQ, 0xFF2DD4BF, true));
        MapLayers.add("companies", (player, out) -> {
            if (!NpcCompanies.on() || !net.indcomplex.map.NationMap.mapMode) return;
            for (NpcCompanies.Place p : NpcCompanies.places())
                out.accept(MapLayers.Mark.at("co_" + p.key(), p.co().name(), p.cx(), p.cz())
                        .icon(p.hq() ? MapLayers.Icon.HQ : MapLayers.Icon.BUILDING)
                        .text((p.hq() ? "Head office" : "Branch") + " in " + NpcCompanies.areaName(p.area()) + ": " + p.co().trade() + ". Counter in front of the building."));
        });
    }

    // ------------------------------------------------------------------ protection

    /** Company buildings are theirs: nothing in them can be broken, built into or blown up (operators can). */
    public static final class Guard {
        private static boolean inside(net.minecraft.world.level.LevelAccessor la, BlockPos p) {
            if (!(la instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD || !NpcCompanies.on()) return false;
            for (BoundingBox b : STANDING.values()) if (b.isInside(p)) return true;
            return false;
        }
        @SubscribeEvent
        public static void onBreak(BlockEvent.BreakEvent e) {
            if (e.getPlayer().hasPermissions(2) || !inside(e.getLevel(), e.getPos())) return;
            e.setCanceled(true);
            e.getPlayer().displayClientMessage(Component.literal("This is company property."), true);
        }
        @SubscribeEvent
        public static void onPlace(BlockEvent.EntityPlaceEvent e) {
            if (!(e.getEntity() instanceof ServerPlayer p) || p.hasPermissions(2) || !inside(e.getLevel(), e.getPos())) return;
            e.setCanceled(true);
            p.displayClientMessage(Component.literal("This is company property."), true);
        }
        @SubscribeEvent
        public static void onExplosion(ExplosionEvent.Detonate e) {
            if (!STANDING.isEmpty()) e.getAffectedBlocks().removeIf(p -> inside(e.getLevel(), p));
        }
    }
}
