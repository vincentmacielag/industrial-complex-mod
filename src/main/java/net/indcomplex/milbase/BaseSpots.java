/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.fort.FortData;
import net.indcomplex.fort.FortGrid;
import net.indcomplex.fort.FortPieces;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.routines.Switcher;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Finds the designated spots of a site from saved building records only: no chunk is loaded and nothing is scanned (a spot on the ground
 * outside a building is set on the real ground when its chunk is there anyway). For the open screen and for a purchase; ticks ask
 * {@link #now} for one single building.
 */
public final class BaseSpots {
    private BaseSpots() {}
    /** Wall spots offered per site; long walls get them spread out. */
    static final int MAX_WALL = 12;
    static final String FAR = "Far away: go there", BLOCKED = "Blocked by your blocks", DAMAGED = "Building is damaged", NO_GROUND = "No firm ground here";

    /** outside = on the ground beside the building; wall = counts for {@link #MAX_WALL}; facing null = away from the middle of the land. */
    private record Raw(String key, String building, String label, SpotKind kind, BlockPos at, Direction facing, boolean raised, boolean outside, boolean wall) {}

    public static List<BlockPos> guards(ConstructData.Site b) {
        List<BlockPos> out = new ArrayList<>();
        for (Raw r : built(b, q -> true)) if (r.kind == SpotKind.GUARD && !r.raised) out.add(r.at);
        return out;
    }

    public static List<BaseSpot> of(MinecraftServer s, GuardSites.Site site) {
        Predicate<BlockPos> own = site::contains;
        Map<String, Raw> all = new LinkedHashMap<>(), walls = new LinkedHashMap<>();
        for (ConstructData.Site b : ConstructData.get(s.overworld()).sites.values())
            if (b.done && (b.wall ? touches(site, b) : site.contains(b.cx, b.cz))) for (Raw r : built(b, own)) if (site.contains(r.at)) (r.wall ? walls : all).put(r.key, r);
        for (FortData.Order o : FortData.get(s.overworld()).orders.values()) for (FortData.Item it : o.items)
            if (it.built && site.contains(it.cellX * FortGrid.CELL + FortGrid.MID, it.cellZ * FortGrid.CELL + FortGrid.MID))
                for (Raw r : fort(it, own)) if (site.contains(r.at)) (r.wall ? walls : all).put(r.key, r);
        // walls: the ones in use always, the rest spread evenly up to the limit
        if (walls.size() > MAX_WALL) {
            BaseData d = BaseData.get(s);
            Map<String, Raw> keep = new LinkedHashMap<>();
            List<Raw> rest = new ArrayList<>();
            walls.forEach((k, r) -> { if (d.posts.containsKey(k) || d.mounts.containsKey(k)) keep.put(k, r); else rest.add(r); });
            int room = Math.max(0, MAX_WALL - keep.size());
            for (int i = 0; i < room; i++) { Raw r = rest.get((int) ((long) i * rest.size() / room)); keep.put(r.key, r); }
            walls = keep;
        }
        all.putAll(walls);
        ServerLevel ow = s.overworld();
        int[] mid = middle(site);
        List<BaseSpot> out = new ArrayList<>();
        for (Raw r : all.values()) out.add(spot(ow, r, mid));
        return out;
    }
    /** The spot with this key on this site now, or null (building gone, torn down or replaced). */
    public static BaseSpot find(MinecraftServer s, GuardSites.Site site, String key) {
        for (BaseSpot x : of(s, site)) if (x.key().equals(key)) return x;
        return null;
    }

    // ------------------------------------------------------------------ one building, for the ticks
    enum State { HERE, BUSY, GONE }
    /** BUSY = a crew is working on that building (an upgrade): everything stays as it is until it is finished. */
    record Now(State state, BaseSpot spot) {}

    /** Reads one building's record. The facing of a spot without a front of its own is only right from {@link #of}. */
    static Now now(MinecraftServer s, String key, java.util.UUID who) {
        ServerLevel ow = s.overworld();
        PropertyData land = PropertyData.get(ow);
        Predicate<BlockPos> own = p -> { Claim c = land.claimAt(p.getX(), p.getZ()); return c != null && c.owner != null && c.isMember(who); };
        String building = BaseSpot.buildingOf(key);
        boolean busy = false;
        if (building.startsWith("b:")) {
            for (ConstructData.Site b : ConstructData.get(ow).sites.values()) {
                if (!keyOf(b).equals(building)) continue;
                if (!b.done) { busy = true; continue; }
                for (Raw r : built(b, own)) if (r.key.equals(key)) return new Now(State.HERE, spot(ow, r, null));
            }
        } else for (FortData.Order o : FortData.get(ow).orders.values()) for (FortData.Item it : o.items) {
            if (it.choice == FortGrid.Choice.NONE || !("f:" + it.cellX + "," + it.cellZ).equals(building)) continue;
            if (!it.built) { busy |= o.state == FortData.State.BUILDING; continue; }
            for (Raw r : fort(it, own)) if (r.key.equals(key)) return new Now(State.HERE, spot(ow, r, null));
        }
        return new Now(busy ? State.BUSY : State.GONE, null);
    }

    // ------------------------------------------------------------------ is it usable
    /** "" when somebody or something can go on this spot now, else the reason in plain words. Never loads a chunk. */
    static String why(ServerLevel ow, BaseSpot x) {
        BlockPos at = x.at();
        if (!ChunkGate.has(ow, at)) return FAR;
        if (damaged(ow, x)) return DAMAGED;
        if (!free(ow, at) || x.kind() == SpotKind.GUARD && !free(ow, at.above())) return BLOCKED;
        BlockPos under = at.below();
        return ow.getBlockState(under).isFaceSturdy(ow, under, Direction.UP) || Mounts.foot(ow, x) != null ? ""
                : x.kind() == SpotKind.GUARD && !x.raised() ? NO_GROUND : DAMAGED;   // 042 final: a gate over a slope is not damage
    }
    static boolean free(ServerLevel ow, BlockPos p) {
        BlockState b = ow.getBlockState(p);
        return b.getCollisionShape(ow, p).isEmpty() && b.getFluidState().isEmpty();
    }
    /** What the building is called on the page ("Watchtower"); "" = gone. */
    static String title(ServerLevel ow, String building) {
        if (building.startsWith("b:")) {
            for (ConstructData.Site b : ConstructData.get(ow).sites.values()) if (b.done && keyOf(b).equals(building)) {
                if (b.wall) return "Wall";
                var p = net.indcomplex.construct.Catalogue.piece(b.what);
                return p == null ? "" : p.label();
            }
            return "";
        }
        for (FortData.Order o : FortData.get(ow).orders.values()) for (FortData.Item it : o.items) if (it.built && it.choice != FortGrid.Choice.NONE && ("f:" + it.cellX + "," + it.cellZ).equals(building)) return net.indcomplex.fort.FortOrders.label(it.choice);
        return "";
    }
    /** Fewer than 60 % of the recorded blocks around the spot still stand. */
    private static boolean damaged(ServerLevel ow, BaseSpot x) {
        int[] n = new int[2];   // recorded, standing
        BlockPos at = x.at();
        if (x.building().startsWith("b:")) {
            for (ConstructData.Site b : ConstructData.get(ow).sites.values()) if (b.done && keyOf(b).equals(x.building()))
                for (int i = 0; i < b.pos.size(); i++) if (near(at, b.pos.get(i))) count(ow, b.pos.get(i), b.state.get(i).getBlock(), n);
        } else for (FortData.Order o : FortData.get(ow).orders.values()) for (FortData.Item it : o.items) {
            if (!it.built || !("f:" + it.cellX + "," + it.cellZ).equals(x.building())) continue;
            for (int i = 0; i < it.pos.length; i++) {
                BlockPos q = BlockPos.of(it.pos[i]);
                if (near(at, q)) count(ow, q, BuiltInRegistries.BLOCK.get(ResourceLocation.parse(o.palette.getCompound(it.state[i]).getString("Name"))), n);
            }
        }
        return n[1] * 10 < n[0] * 6;
    }
    private static boolean near(BlockPos at, BlockPos q) {
        return Math.abs(q.getX() - at.getX()) <= 3 && Math.abs(q.getZ() - at.getZ()) <= 3 && q.getY() <= at.getY() + 2 && q.getY() >= at.getY() - 4;
    }
    private static void count(ServerLevel ow, BlockPos q, Block was, int[] n) {
        if (was == Blocks.AIR || !ChunkGate.has(ow, q)) return;
        n[0]++;
        Block is = ow.getBlockState(q).getBlock();
        if (is == was || Switcher.plain(is) == Switcher.plain(was)) n[1]++;
    }

    // ------------------------------------------------------------------ finishing a spot
    private static BaseSpot spot(ServerLevel ow, Raw r, int[] mid) {
        BlockPos at = r.outside ? ground(ow, r.at) : r.at;
        Direction f = r.facing != null ? r.facing : mid == null ? Direction.SOUTH : away(mid, at);
        return new BaseSpot(r.key, r.building, r.label, r.kind, at, f, r.raised);
    }
    /** The land beside a building is not always level with it. */
    private static BlockPos ground(ServerLevel ow, BlockPos p) {
        if (ChunkGate.has(ow, p)) for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos q = p.above(dy), u = q.below();
            if (free(ow, q) && free(ow, q.above()) && ow.getBlockState(u).isFaceSturdy(ow, u, Direction.UP)) return q;
        }
        return p;
    }
    private static int[] middle(GuardSites.Site site) {
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Claim c : site.land()) { x0 = Math.min(x0, c.x0); z0 = Math.min(z0, c.z0); x1 = Math.max(x1, c.x1); z1 = Math.max(z1, c.z1); }
        return new int[]{(x0 + x1) / 2, (z0 + z1) / 2};
    }
    private static Direction away(int[] mid, BlockPos at) {
        int dx = at.getX() - mid[0], dz = at.getZ() - mid[1];
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz < 0 ? Direction.NORTH : Direction.SOUTH;
    }

    // ------------------------------------------------------------------ Builders app
    static String keyOf(ConstructData.Site b) { return "b:" + b.what + "@" + (b.wall ? b.x1 + "," + b.z1 + "," + b.x2 + "," + b.z2 : b.cx + "," + b.cz); }
    private static boolean touches(GuardSites.Site site, ConstructData.Site b) { return site.contains(b.x1, b.z1) || site.contains(b.x2, b.z2); }

    private static List<Raw> built(ConstructData.Site b, Predicate<BlockPos> own) {
        if (b.wall) return wall(b, own);
        Catalogue.Piece p = Catalogue.piece(b.what);
        if (p == null) return List.of();
        List<SpotTable.Local> table = HallSpots.is(b.what) ? HallSpots.of(p, b.tier, b.style) : SpotTable.of(b.what, b.tier, b.style);
        BlockPos origin = table.isEmpty() ? null : Plans.world(p, b.tier, b.style, b.rot, b.cx, b.cz, b.floorY, 0, 0, 0);
        return origin == null ? List.of() : framed(keyOf(b), table, new Frame(origin, Rotation.values()[b.rot & 3]));
    }
    /** Places on the ground outside this building, for whatever else is planned there. */
    public static List<BlockPos> outside(ConstructData.Site b) { return built(b, q -> true).stream().filter(Raw::outside).map(Raw::at).toList(); }
    /** Every place on the floor or ground at a door, indoors and out (self-check of what else stands there). */
    public static List<BlockPos> doors(ConstructData.Site b) { return built(b, q -> true).stream().filter(x -> !x.raised() && x.key().contains("/door")).map(Raw::at).toList(); }
    private static List<Raw> framed(String building, List<SpotTable.Local> table, Frame f) {
        List<Raw> out = new ArrayList<>();
        for (SpotTable.Local l : table) out.add(new Raw(building + "/" + l.id(), building, l.label(), l.kind(), f.at(l.at()), f.face(l.facing()), l.raised(), l.outside(), false));
        return out;
    }

    /** What stands of a wall, by position; kept while the record is the same. */
    private static final Map<ConstructData.Site, Map<BlockPos, BlockState>> STANDS = new WeakHashMap<>();
    private record Ring(Map<BlockPos, BlockState> blocks, List<BlockPos> gate) {}
    private static final Map<FortData.Item, Ring> RINGS = new WeakHashMap<>();

    private static List<Raw> wall(ConstructData.Site b, Predicate<BlockPos> own) {
        Map<BlockPos, BlockState> rec = STANDS.get(b);
        if (rec == null || rec.size() != b.pos.size()) {
            rec = new HashMap<>();
            for (int i = 0; i < b.pos.size(); i++) rec.put(b.pos.get(i), b.state.get(i));
            STANDS.put(b, rec);
        }
        String building = keyOf(b);
        List<Raw> out = new ArrayList<>();
        int lx = Math.abs(b.x2 - b.x1) + 1, lz = Math.abs(b.z2 - b.z1) + 1, n = 0;
        boolean bent = lx > 1 && lz > 1, walk = b.what.equals("hesco") && b.tier == 2;
        // the outer side of each run, as Plans.wall turns it
        Direction frontX = bent && b.z2 > b.z1 ? Direction.NORTH : Direction.SOUTH, frontZ = bent && b.x2 > b.x1 ? Direction.EAST : Direction.WEST;
        for (int run = 0; run < 2; run++) {
            boolean alongX = run == 0;
            int len = alongX ? lx : lz;
            if (len < 2) continue;
            Direction front = alongX ? frontX : frontZ;
            for (int i = 4; i < len - 2; i += 8) {
                int x = alongX ? b.x1 + Integer.signum(b.x2 - b.x1) * i : b.x2, z = alongX ? b.z1 : b.z1 + Integer.signum(b.z2 - b.z1) * i;
                n++;
                if (b.gate.stream().anyMatch(q -> Math.abs(q.getX() - x) + Math.abs(q.getZ() - z) <= 3)) continue;
                int floor = b.grounds.getOrDefault(BlockPos.asLong(x, 0, z), b.floorY);
                // a straight concrete wall is the same on both sides: away from the land's middle
                onWall(out, rec, building, "" + n, new BlockPos(x, floor, z), front, b.what.equals("twall") && !bent ? null : front, walk);
            }
        }
        if (!b.gate.isEmpty()) {
            int dx = b.gate.stream().mapToInt(BlockPos::getX).max().getAsInt() - b.gate.stream().mapToInt(BlockPos::getX).min().getAsInt();
            int dz = b.gate.stream().mapToInt(BlockPos::getZ).max().getAsInt() - b.gate.stream().mapToInt(BlockPos::getZ).min().getAsInt();
            int floor = b.gate.stream().mapToInt(BlockPos::getY).min().getAsInt() - 1;
            atGate(out, rec, building, b.gate, floor, dx > dz ? frontX : frontZ, walk, own);
        }
        return out;
    }

    // ------------------------------------------------------------------ Defenses screen
    private static List<Raw> fort(FortData.Item it, Predicate<BlockPos> own) {
        String building = "f:" + it.cellX + "," + it.cellZ, what = piece(it.choice);
        if (!what.isEmpty()) {
            Plans.FortTemplate t = Plans.fortTemplate(what, it.tier);
            if (t == null) return List.of();
            Map<String, BlockPos> marks = new LinkedHashMap<>();
            it.marks.forEach((k, v) -> { if (v.length == 1) marks.put(k, BlockPos.of(v[0])); });
            Frame f = Frame.solve(t.marks(), marks);
            return f == null ? List.of() : framed(building, SpotTable.of(what, it.tier), f);
        }
        long[] gun = it.marks.get("gun");
        FortGrid.Spot sp = new FortGrid.Spot(it.number, 0, new FortGrid.Cell(it.cellX, it.cellZ), it.from, it.to);
        if (it.choice == FortGrid.Choice.GUN) {
            if (gun == null || gun.length != 1) return List.of();
            boolean ring = it.number > 0;
            Direction f = !ring ? null : side(sp.shape() == FortGrid.Shape.STRAIGHT ? sp.outward() : FortGrid.left(FortGrid.back(it.from)));
            return List.of(new Raw(building + "/gun", building, ring ? "Wall gun " + it.number : "Gun pit", SpotKind.MOUNT, BlockPos.of(gun[0]), f, ring, false, false));
        }
        boolean gate = it.choice == FortGrid.Choice.VEHICLE_GATE || it.choice == FortGrid.Choice.CHECKPOINT;
        if (it.number <= 0 || sp.shape() != FortGrid.Shape.STRAIGHT || !gate && it.choice != FortGrid.Choice.WALL) return List.of();
        // the ring piece as the planner draws it: the order's own list leaves out blocks that were already there
        Ring ring = RINGS.computeIfAbsent(it, k -> {
            FortPieces.Built plan = FortPieces.plan(List.of(List.of(new FortPieces.RingSpot(sp, it.choice, it.wall, it.tier, it.floorY))), List.of(), (x, z) -> it.floorY).get(0);
            return new Ring(parse(plan), List.copyOf(plan.gate));
        });
        Map<BlockPos, BlockState> rec = ring.blocks;
        List<Raw> out = new ArrayList<>();
        Direction front = side(sp.outward());
        boolean walk = it.wall.equals("hesco") && it.tier == 2;
        if (gate) atGate(out, rec, building, ring.gate, it.floorY, front, walk, own);
        else onWall(out, rec, building, "", new BlockPos(sp.cell().x0() + FortGrid.MID, it.floorY, sp.cell().z0() + FortGrid.MID), front, front, walk);
        return out;
    }
    private static Direction side(int d) { return d == 0 ? Direction.NORTH : d == 1 ? Direction.EAST : d == 2 ? Direction.SOUTH : Direction.WEST; }
    private static Map<BlockPos, BlockState> parse(FortPieces.Built plan) {
        Map<String, BlockState> seen = new HashMap<>();
        Map<BlockPos, BlockState> out = new HashMap<>();
        plan.blocks.forEach((p, s) -> out.put(p, seen.computeIfAbsent(s, k -> {
            try { return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), k, false).blockState(); }
            catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { return Blocks.BARRIER.defaultBlockState(); }
        })));
        return out;
    }
    /** The sentry spots a ring gate of this kind will have: id -> label. Read from a trial piece, so it is what stands there later. */
    static Map<String, String> gatePosts(FortGrid.Choice c, String wall, int tier) {
        return GATES.computeIfAbsent(c + "|" + wall + "|" + tier, k -> {
            FortData.Item it = new FortData.Item();
            it.number = 1; it.from = 3; it.to = 1; it.choice = c; it.wall = wall; it.tier = tier; it.floorY = 64;
            Map<String, String> out = new LinkedHashMap<>();
            for (Raw r : fort(it, p -> true)) if (r.kind == SpotKind.SENTRY) out.put(BaseSpot.idOf(r.key), r.label);
            return out;
        });
    }
    private static final Map<String, Map<String, String>> GATES = new java.util.concurrent.ConcurrentHashMap<>();
    /** The spots of a Builders piece in its own frame. A hall is read in its first style: the weapon spots have the same ids in all (checked). */
    static List<SpotTable.Local> table(String what, int tier) {
        Catalogue.Piece p = HallSpots.is(what) ? Catalogue.piece(what) : null;
        return p != null ? HallSpots.of(p, tier, 0) : SpotTable.of(what, tier, Plans.FORT2);
    }
    static String piece(FortGrid.Choice c) {
        return switch (c) {
            case CORNER_TOWER, WATCHTOWER -> "watchtower";
            case BUNKER -> "bunker";
            case COMMAND_POST -> "command_post";
            case AMMO_DUMP -> "ammo_dump";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ walls and gates, from what stands
    /** The cell on top of this column when its highest block is a full one at least `high` above the floor, else null (wire, bars, slabs). */
    private static BlockPos onTop(Map<BlockPos, BlockState> rec, BlockPos col, int high) {
        for (int y = 12; y >= high; y--) {
            BlockPos q = col.above(y);
            BlockState s = rec.get(q);
            if (HallSpots.solid(s, q)) return HallSpots.sturdy(s, q) ? q.above() : null;
        }
        return null;
    }
    /** mid = the wall's centre line at floor height. The outermost full top takes a sentry; an earth wall with a walk also takes a guard. */
    private static void onWall(List<Raw> out, Map<BlockPos, BlockState> rec, String building, String n, BlockPos mid, Direction front, Direction facing, boolean walk) {
        for (int off = 4; off >= -4; off--) {
            BlockPos at = onTop(rec, mid.relative(front, off), 3);
            if (at == null) continue;
            out.add(new Raw(building + "/top" + n, building, "Wall top", SpotKind.SENTRY, at, facing, true, false, true));
            BlockPos g = walk ? onTop(rec, mid.relative(front.getClockWise(), 2).relative(front, off), 3) : null;
            if (g != null) out.add(new Raw(building + "/walk" + n, building, "Wall walk", SpotKind.GUARD, g, facing, true, false, true));
            return;
        }
        // no full top: a slab, a post or bars carry a small stand that is set with the sentry (Mounts.foot)
        for (int off : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos c = mid.relative(front, off);
            for (int y = 12; y >= 3; y--) {
                BlockPos q = c.above(y);
                BlockState s = rec.get(q);
                if (!HallSpots.solid(s, q)) continue;
                int up = Mounts.halfSlab(s) ? 1 : Mounts.post(s) ? 2 : 0;
                if (up == 0) break;
                out.add(new Raw(building + "/top" + n, building, "Wall top", SpotKind.SENTRY, q.above(up), facing, true, false, true));
                return;
            }
        }
    }
    /** Sentries on both posts, a guard each side in front (behind it when the land ends at the wall), one above an earth wall's gate. */
    private static void atGate(List<Raw> out, Map<BlockPos, BlockState> rec, String building, Collection<BlockPos> leaves, int floor, Direction front, boolean walk, Predicate<BlockPos> own) {
        if (leaves.isEmpty()) return;
        Direction along = front.getClockWise();
        int a0 = Integer.MAX_VALUE, a1 = Integer.MIN_VALUE, c = 0;
        for (BlockPos q : leaves) {
            int a = q.getX() * along.getStepX() + q.getZ() * along.getStepZ();
            a0 = Math.min(a0, a); a1 = Math.max(a1, a);
            c = q.getX() * front.getStepX() + q.getZ() * front.getStepZ();
        }
        for (int i = 0; i < 2; i++) {
            int a = i == 0 ? a0 - 1 : a1 + 1;
            BlockPos col = new BlockPos(along.getStepX() * a + front.getStepX() * c, floor, along.getStepZ() * a + front.getStepZ() * c);
            for (int off = 3; off >= -3; off--) {
                BlockPos at = onTop(rec, col.relative(front, off), 3);
                if (at == null) continue;
                out.add(new Raw(building + "/post" + (i + 1), building, i == 0 ? "Gate, left post" : "Gate, right post", SpotKind.SENTRY, at, front, true, false, false));
                break;
            }
            BlockPos stand = beside(rec, col, front, own);
            if (stand == null) stand = beside(rec, col, front.getOpposite(), own);
            if (stand != null) out.add(new Raw(building + "/guard" + (i + 1), building, i == 0 ? "Gate, left" : "Gate, right", SpotKind.GUARD, stand, front, false, true, false));
        }
        if (!walk) return;
        int a = (a0 + a1) / 2;
        BlockPos col = new BlockPos(along.getStepX() * a + front.getStepX() * c, floor, along.getStepZ() * a + front.getStepZ() * c);
        for (int off = 3; off >= -3; off--) {
            BlockPos at = onTop(rec, col.relative(front, off), 4);
            if (at == null) continue;
            out.add(new Raw(building + "/walk", building, "Above the gate", SpotKind.GUARD, at, front, true, false, false));
            return;
        }
    }
    /** The first cell clear of the gate's own blocks, with one cell between, on own land. */
    private static BlockPos beside(Map<BlockPos, BlockState> rec, BlockPos col, Direction way, Predicate<BlockPos> own) {
        int last = 0;
        for (int off = 1; off <= 7; off++) for (int y = 1; y <= 2; y++) { BlockPos q = col.relative(way, off).above(y); if (HallSpots.solid(rec.get(q), q)) last = off; }
        for (int off = last + 2; off > last; off--) { BlockPos q = col.relative(way, off).above(); if (own.test(q)) return q; }
        return null;
    }
}
