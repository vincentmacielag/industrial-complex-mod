/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fort;

import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.SentryBE;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

public final class FortOrders {
    private FortOrders() {}

    public record Option(FortGrid.Choice choice, String why, long price) {}
    public record SpotView(int number, int cellX, int cellZ, FortGrid.Shape shape, int floor, FortGrid.Choice built,
                           String builtWall, int builtTier, List<Option> options) {}
    public record View(String error, int claim, int depth, List<SpotView> spots, List<SpotView> inside, String open,
                       boolean building, int done, int total, long refundNow) {}
    public record Pick(FortGrid.Choice choice, int cellX, int cellZ, String wall, int tier) {}
    public record Result(String error, long money, List<String> notes) {
        static Result no(String why) { return new Result(why, 0, List.of()); }
    }

    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int TICKS_PER_ITEM = 60, MAX_PER_TICK = 400;
    private static final String OFF = "The defense builders are not taking orders.";
    private static final FortGrid.Choice[] RING = {FortGrid.Choice.WALL, FortGrid.Choice.VEHICLE_GATE, FortGrid.Choice.CHECKPOINT,
            FortGrid.Choice.CORNER_TOWER, FortGrid.Choice.WATCHTOWER, FortGrid.Choice.GUN, FortGrid.Choice.FLOODLIGHT, FortGrid.Choice.CAMERA, FortGrid.Choice.NONE};
    private static final FortGrid.Choice[] INSIDE = {FortGrid.Choice.GUN, FortGrid.Choice.AMMO_DUMP, FortGrid.Choice.NONE};
    private static final Set<FortGrid.Choice> BUILDERS = EnumSet.of(FortGrid.Choice.WATCHTOWER, FortGrid.Choice.BUNKER, FortGrid.Choice.COMMAND_POST, FortGrid.Choice.BARRACKS);

    public static String label(FortGrid.Choice c) {
        return switch (c) {
            case NONE -> "Nothing"; case WALL -> "Wall"; case VEHICLE_GATE -> "Vehicle gate"; case CHECKPOINT -> "Checkpoint";
            case CORNER_TOWER -> "Corner tower"; case WATCHTOWER -> "Watchtower"; case GUN -> "Gun Pit"; case FLOODLIGHT -> "Floodlight";
            case CAMERA -> "Camera"; case BUNKER -> "Bunker"; case COMMAND_POST -> "Security Office"; case AMMO_DUMP -> "Ammo Dump"; case BARRACKS -> "Barracks";
        };
    }

    // ------------------------------------------------------------------ prices (the builders' own catalogue, Bastion Works)
    private static long ten(double v) { return Math.round(v / 10.0) * 10L; }

    /** The price of one spot; ring = it stands on the wall (the wall under it is part of the price). */
    public static long price(FortGrid.Choice c, String wall, int tier, boolean ring) {
        Catalogue.Firm f = Catalogue.firm("bastion_works");
        long w = ring ? ten(Catalogue.wall(wall).perCell()[tier] * 8 * f.mult()) : 0;
        return switch (c) {
            case NONE -> 0;
            case WALL -> w;
            case VEHICLE_GATE -> w + Catalogue.gatePrice(f, tier);
            case CHECKPOINT -> w + Catalogue.gatePrice(f, tier) + 2600;
            case CORNER_TOWER, WATCHTOWER -> w + Catalogue.price(f, Catalogue.piece("watchtower"), tier);
            case GUN -> w + Catalogue.price(f, Catalogue.piece(tier == 0 ? "pit_sandbag" : "pit_concrete"), tier);
            case FLOODLIGHT -> w + 250;
            case CAMERA -> w + 400;
            case BUNKER -> Catalogue.price(f, Catalogue.piece("bunker"), tier);
            case COMMAND_POST -> Catalogue.price(f, Catalogue.piece("command_post"), tier);
            case AMMO_DUMP -> Catalogue.price(f, Catalogue.piece("ammo_dump"), tier);
            case BARRACKS -> Catalogue.price(f, Catalogue.piece("barracks"), tier);   // sitesec
        };
    }

    // ------------------------------------------------------------------ the land
    public static int claimFor(ServerPlayer p) {
        PropertyData d = PropertyData.get(p.server.overworld());
        for (Claim c : d.deeds) if (c.isMember(p.getUUID()) && c.contains(p.getBlockX(), p.getBlockZ())) return c.id;
        for (Claim c : d.deeds) if (c.isMember(p.getUUID())) return c.id;
        return -1;
    }

    /** Everything known about one piece of land: its cells, rings and what stands on them. */
    private static final class Land {
        String error;
        ServerLevel lv;
        Set<FortGrid.Cell> owned = new LinkedHashSet<>(), ringCells = new HashSet<>(), used = new HashSet<>();
        List<List<FortGrid.Spot>> rings;
        AABB box;
        /** what stands now, by the north-west cell */
        final Map<FortGrid.Cell, FortData.Item> ring = new HashMap<>(), inside = new LinkedHashMap<>();
        final Map<FortData.Item, FortData.Order> from = new IdentityHashMap<>();
        final Map<BlockPos, BlockState> blocks = new HashMap<>();
        FortSurvey survey;
        /** ring pieces the wall line has moved away from (more land was bought): they can only be taken down */
        final Set<FortGrid.Cell> stranded = new HashSet<>();
        final Map<String, View> views = new HashMap<>();
        final Map<String, String> insideNo = new HashMap<>();
        UUID viewer;
        int claim, depth, version;
        long made;
    }

    private static final Map<UUID, Land> SEEN = new HashMap<>();
    private static int version;
    private static final int KEEP_TICKS = 100;

    static void forget(UUID player) { SEEN.remove(player); }

    private static Land land(ServerPlayer p, int claim, int depth) {
        ServerLevel lv = p.server.overworld();
        Land l = SEEN.get(p.getUUID());
        if (l != null && l.lv == lv && l.claim == claim && l.depth == depth && l.version == version && lv.getGameTime() - l.made < KEEP_TICKS) return l;
        l = survey(p, claim, depth);
        if (l.error == null) SEEN.put(p.getUUID(), l); else SEEN.remove(p.getUUID());
        return l;
    }

    private static Land survey(ServerPlayer p, int claim, int depth) {
        Land l = new Land();
        l.lv = p.server.overworld();
        l.viewer = p.getUUID(); l.claim = claim; l.depth = depth; l.version = version; l.made = l.lv.getGameTime();
        List<Claim> mine = new ArrayList<>(), joined = new ArrayList<>();
        for (Claim c : PropertyData.get(l.lv).deeds) if (c.isMember(p.getUUID())) mine.add(c);
        for (Claim c : mine) if (c.id == claim) joined.add(c);
        if (joined.isEmpty()) { l.error = "That is not your land."; return l; }
        for (int i = 0; i < joined.size(); i++) {
            Claim a = joined.get(i);
            for (Claim b : mine) if (!joined.contains(b) && a.x0 <= b.x1 + 1 && b.x0 <= a.x1 + 1 && a.z0 <= b.z1 + 1 && b.z0 <= a.z1 + 1) joined.add(b);
        }
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (Claim c : joined) {
            l.owned.addAll(FortGrid.cells(c.x0, c.z0, c.x1, c.z1));
            x0 = Math.min(x0, c.x0); z0 = Math.min(z0, c.z0); x1 = Math.max(x1, c.x1); z1 = Math.max(z1, c.z1);
        }
        if (!ChunkGate.ready(l.lv, x0, z0, x1, z1)) { l.error = "Your land is still loading, try again in a moment."; return l; }
        l.box = new AABB(x0, l.lv.getMinBuildHeight(), z0, x1 + 1, l.lv.getMaxBuildHeight(), z1 + 1);
        l.rings = FortGrid.rings(l.owned, depth);
        for (var r : l.rings) for (var s : r) l.ringCells.add(s.cell());
        FortData data = FortData.get(l.lv);
        for (FortData.Order o : data.orders.values()) {
            BlockState[] pal = palette(l.lv, o);
            for (FortData.Item it : o.items) {
                if (it.choice == FortGrid.Choice.NONE || !it.built && it.placed == 0 && o.state != FortData.State.BUILDING) continue;
                FortGrid.Cell at = new FortGrid.Cell(it.cellX, it.cellZ);
                if (!l.owned.contains(at)) continue;
                (it.number > 0 ? l.ring : l.inside).put(at, it);
                l.from.put(it, o);
                for (int i = 0; i < it.placed && i < it.pos.length; i++) if (!pal[it.state[i]].isAir()) l.blocks.put(BlockPos.of(it.pos[i]), pal[it.state[i]]);
            }
        }
        for (var i = l.ring.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next();
            if (l.ringCells.contains(e.getKey())) continue;
            l.inside.put(e.getKey(), e.getValue());
            l.stranded.add(e.getKey());
            i.remove();
        }
        for (var e : l.inside.entrySet()) cells(e.getKey(), e.getValue().choice, l.used);
        for (var r : l.rings) for (var s : r) {
            FortData.Item it = l.ring.get(s.cell());
            if (it != null && needsBehind(it.choice)) l.used.add(s.behind());
        }
        l.survey = new FortSurvey(l.lv, l.box, l.blocks);
        return l;
    }

    private static boolean needsBehind(FortGrid.Choice c) {
        return c == FortGrid.Choice.CHECKPOINT || c == FortGrid.Choice.CORNER_TOWER || c == FortGrid.Choice.WATCHTOWER || c == FortGrid.Choice.GUN;
    }

    private static void cells(FortGrid.Cell at, FortGrid.Choice c, Set<FortGrid.Cell> into) {
        int[] n = FortGrid.size(c);
        for (int z = 0; z < n[1]; z++) for (int x = 0; x < n[0]; x++) into.add(new FortGrid.Cell(at.x() + x, at.z() + z));
    }

    private static BlockState[] palette(ServerLevel lv, FortData.Order o) {
        BlockState[] out = new BlockState[o.palette.size()];
        for (int i = 0; i < out.length; i++) out[i] = NbtUtils.readBlockState(lv.holderLookup(Registries.BLOCK), o.palette.getCompound(i));
        return out;
    }

    private static int floorOf(Land l, FortGrid.Spot s) {
        FortData.Item it = l.ring.get(s.cell());
        return it != null ? it.floorY : FortGrid.floor(s, l.survey);
    }

    private static boolean same(FortData.Item it, Pick k) {
        return it != null && it.built && it.choice == k.choice && it.wall.equals(k.wall) && it.tier == k.tier;
    }

    private static int insideFloor(Land l, FortGrid.Cell at, FortGrid.Choice c) {
        int[] n = FortGrid.size(c);
        return l.survey.bed(at.x0() + n[0] * FortGrid.MID, at.z0() + n[1] * FortGrid.MID);
    }

    /** Why this pick cannot be built, or null. Cells already taken by other picks are in `used`. */
    private static String refuse(Land l, Pick k, FortGrid.Spot s, int prev, int next, Set<FortGrid.Cell> used, Map<FortGrid.Cell, Pick> picked) {
        FortGrid.Cell at = new FortGrid.Cell(k.cellX, k.cellZ);
        FortData.Item old = (s != null ? l.ring : l.inside).get(at);
        if (old != null && !mayChange(l, old)) return "Only whoever ordered it, or the landowner, can change this.";
        if (s == null && old != null && l.stranded.contains(at) && k.choice != FortGrid.Choice.NONE) return "Left from the old wall line. Take it down first.";
        if (k.choice == FortGrid.Choice.NONE) return old == null ? "Nothing of yours stands there." : null;
        if (same(old, k)) return "That is already there.";
        if (s != null) {
            String no = FortGrid.check(s, k.choice, l.owned, l.ringCells, l.survey, prev, next);
            if (no == null && old == null && used.contains(s.cell())) no = "Another piece stands there.";
            if (no == null && needsBehind(k.choice) && used.contains(s.behind())) no = "The cell behind is already taken.";
            return no;
        }
        if (k.choice != FortGrid.Choice.WATCHTOWER && k.choice != FortGrid.Choice.GUN && k.choice != FortGrid.Choice.BUNKER
                && k.choice != FortGrid.Choice.COMMAND_POST && k.choice != FortGrid.Choice.AMMO_DUMP && k.choice != FortGrid.Choice.BARRACKS) return "That goes on the wall, not inside it.";
        if (k.choice == FortGrid.Choice.BARRACKS && !net.indcomplex.core.Lanes.on("sitesec")) return "The barracks is switched off on this server.";   // sitesec
        Set<FortGrid.Cell> mine = new LinkedHashSet<>();
        cells(at, k.choice, mine);
        for (FortGrid.Cell c : mine) if (used.contains(c)) return "Another piece stands there.";
        int[] n = FortGrid.size(k.choice);
        String key = at.x() + "," + at.z() + "," + n[0] + "," + n[1];
        if (!l.insideNo.containsKey(key)) l.insideNo.put(key, FortGrid.checkInside(at, n[0], n[1], l.owned, l.ringCells, l.survey));
        return l.insideNo.get(key);
    }

    private static boolean mayChange(Land l, FortData.Item old) {
        if (l.from.get(old).owner.equals(l.viewer)) return true;
        Claim c = claimOf(l.lv, old);
        return c != null && l.viewer.equals(c.owner);
    }

    private static Claim claimOf(ServerLevel lv, FortData.Item it) {
        return PropertyData.get(lv).claimAt(it.cellX * FortGrid.CELL + FortGrid.MID, it.cellZ * FortGrid.CELL + FortGrid.MID);
    }

    private static boolean holds(ServerLevel lv, UUID owner, FortData.Item it) {
        Claim c = claimOf(lv, it);
        return c != null && c.isMember(owner);
    }

    /** Money back to whoever paid, online or not. */
    private static void payBack(MinecraftServer s, UUID who, long amount, String why) {
        if (amount <= 0) return;
        ServerPlayer p = s.getPlayerList().getPlayer(who);
        if (p != null) Hooks.deposit.deposit(p, amount, why);
        else net.indcomplex.economy.Bank.pay(s, who, amount, why);
    }

    /**
     * Where a planned block of a piece that was NOT ordered goes: -2 nowhere, -1 put back only, else into the new piece.
     * Only a finished piece shares (its joints and what came down with a neighbour): a cancelled one is never built on.
     */
    public static int share(boolean finished, boolean thenAir, boolean recorded, boolean tornDown, boolean nowAir, int firstNew) {
        if (!finished || thenAir || recorded || !tornDown && !nowAir) return -2;
        if (firstNew < 0) return tornDown ? -1 : -2;
        return firstNew;
    }

    // ------------------------------------------------------------------ the screen
    public static View view(ServerPlayer p, int claim, int depth, String wall, int tier) {
        FortData.Order run = FortData.get(p.server.overworld()).running(p.getUUID());
        int done = run == null ? 0 : run.next, total = run == null ? 0 : run.items.size();
        long back = run == null ? 0 : run.unbuilt();
        Land l = Lanes.on("fort") ? land(p, claim, depth) : null;
        String error = l == null ? OFF : l.error;
        if (error != null) return new View(error, claim, depth, List.of(), List.of(), "", run != null, done, total, back);
        String key = wall + "," + tier;
        View seen = l.views.get(key);
        if (seen != null) return seen;
        List<SpotView> spots = new ArrayList<>(), inner = new ArrayList<>();
        List<Integer> open = new ArrayList<>();
        for (var r : l.rings) for (int i = 0; i < r.size(); i++) {
            FortGrid.Spot s = r.get(i);
            FortData.Item it = l.ring.get(s.cell());
            if (it == null) open.add(s.number());
            int floor = floorOf(l, s), prev = floorOf(l, r.get((i + r.size() - 1) % r.size())), next = floorOf(l, r.get((i + 1) % r.size()));
            List<Option> options = new ArrayList<>();
            for (FortGrid.Choice c : RING) {
                Pick k = new Pick(c, s.cell().x(), s.cell().z(), wall, tier);
                options.add(new Option(c, refuse(l, k, s, prev, next, l.used, Map.of()), price(c, wall, tier, true)));
            }
            spots.add(new SpotView(s.number(), s.cell().x(), s.cell().z(), s.shape(), floor,
                    it == null ? FortGrid.Choice.NONE : it.choice, it == null ? "" : it.wall, it == null ? 0 : it.tier, options));
        }
        for (FortGrid.Cell c : l.owned) {
            if (l.ringCells.contains(c)) continue;
            FortData.Item it = l.inside.get(c);
            List<Option> options = new ArrayList<>();
            List<FortGrid.Choice> can = new ArrayList<>(List.of(INSIDE));
            if (it != null && BUILDERS.contains(it.choice)) can.add(0, it.choice);
            for (FortGrid.Choice ch : can)
                options.add(new Option(ch, refuse(l, new Pick(ch, c.x(), c.z(), wall, tier), null, 0, 0, l.used, Map.of()), price(ch, wall, tier, false)));
            inner.add(new SpotView(0, c.x(), c.z(), null, insideFloor(l, c, FortGrid.Choice.GUN),
                    it == null ? FortGrid.Choice.NONE : it.choice, it == null ? "" : it.wall, it == null ? 0 : it.tier, options));
        }
        View out = new View(null, claim, depth, spots, inner, l.ring.isEmpty() ? "" : FortGrid.openText(open), run != null, done, total, back);
        l.views.put(key, out);
        return out;
    }

    // ------------------------------------------------------------------ ordering
    public static Result quote(ServerPlayer p, int claim, int depth, List<Pick> picks) { return work(p, claim, depth, picks, false, false); }
    public static Result order(ServerPlayer p, int claim, int depth, List<Pick> picks, boolean free) { return work(p, claim, depth, picks, free, true); }

    private static Result work(ServerPlayer p, int claim, int depth, List<Pick> picks, boolean free, boolean place) {
        if (!Lanes.on("fort")) return Result.no(OFF);
        if (picks == null || picks.isEmpty() || picks.size() > 600) return Result.no("Choose something for at least one spot.");
        Land l = land(p, claim, depth);
        if (l.error != null) return Result.no(l.error);
        FortData data = FortData.get(l.lv);
        for (FortData.Order o : data.orders.values()) {
            if (o.state != FortData.State.BUILDING) continue;
            if (o.owner.equals(p.getUUID()) || o.items.stream().anyMatch(i -> l.owned.contains(new FortGrid.Cell(i.cellX, i.cellZ))))
                return Result.no("A crew is still building here. Cancel that order first.");
        }
        Map<FortGrid.Cell, FortGrid.Spot> spot = new HashMap<>();
        for (var r : l.rings) for (var s : r) spot.put(s.cell(), s);
        Map<FortGrid.Cell, Pick> picked = new LinkedHashMap<>();
        for (Pick k : picks) {
            if (k.tier < 0 || k.tier > 2 || Catalogue.wall(k.wall) == null) return Result.no("No such wall.");
            picked.put(new FortGrid.Cell(k.cellX, k.cellZ), k);
        }
        // floors: what stands keeps its floor
        Map<FortGrid.Cell, Integer> floors = new HashMap<>();
        for (var s : spot.values()) floors.put(s.cell(), floorOf(l, s));
        Set<FortGrid.Cell> used = new HashSet<>(l.used);
        for (var e : picked.entrySet()) {   // what is replaced frees its cells
            FortGrid.Spot s = spot.get(e.getKey());
            FortData.Item old = (s != null ? l.ring : l.inside).get(e.getKey());
            FortGrid.Choice want = e.getValue().choice;
            if (!free && s == null && BUILDERS.contains(want) && (old == null || old.choice != want)) return Result.no("Order the " + label(want) + " in the Builders app: it is a bigger building now.");
            if (old == null) continue;
            if (s == null) { Set<FortGrid.Cell> c = new HashSet<>(); cells(e.getKey(), old.choice, c); used.removeAll(c); }
            else if (needsBehind(old.choice)) used.remove(s.behind());
        }
        List<String> notes = new ArrayList<>();
        List<Pick> good = new ArrayList<>();
        for (Pick k : picked.values()) {
            FortGrid.Cell at = new FortGrid.Cell(k.cellX, k.cellZ);
            FortGrid.Spot s = spot.get(at);
            int prev = 0, next = 0;
            if (s != null) {
                List<FortGrid.Spot> r = l.rings.get(s.ring());
                int i = r.indexOf(s);
                prev = floors.get(r.get((i + r.size() - 1) % r.size()).cell());
                next = floors.get(r.get((i + 1) % r.size()).cell());
            }
            String no = refuse(l, k, s, prev, next, used, picked);
            if (no == null && (s != null ? l.ring : l.inside).get(at) != null) no = holding(l, (s != null ? l.ring : l.inside).get(at));
            if (no != null) { notes.add((s != null ? "Spot " + s.number() : label(k.choice)) + ": " + no); continue; }
            good.add(k);
            if (s == null) cells(at, k.choice, used);
            else if (needsBehind(k.choice)) used.add(s.behind());
        }
        if (good.isEmpty()) return new Result(notes.isEmpty() ? "Nothing to build." : notes.get(0), 0, notes);

        // plan the whole ring as it will be, then keep what belongs to the new pieces
        List<List<FortPieces.RingSpot>> ringSpecs = new ArrayList<>();
        List<FortGrid.Cell> at = new ArrayList<>();                 // plan index -> cell
        List<Integer> floorAt = new ArrayList<>();
        Set<Integer> fresh = new LinkedHashSet<>();
        Set<FortGrid.Cell> goodCells = new HashSet<>();
        for (Pick k : good) goodCells.add(new FortGrid.Cell(k.cellX, k.cellZ));
        for (var r : l.rings) {
            List<FortPieces.RingSpot> specs = new ArrayList<>();
            for (var s : r) {
                Pick k = goodCells.contains(s.cell()) ? picked.get(s.cell()) : null;
                FortData.Item it = l.ring.get(s.cell());
                FortPieces.RingSpot spec = k != null ? new FortPieces.RingSpot(s, k.choice, k.wall, k.tier, floors.get(s.cell()))
                        : it != null ? new FortPieces.RingSpot(s, it.choice, it.wall, it.tier, it.floorY)
                        : new FortPieces.RingSpot(s, FortGrid.Choice.NONE, "fence", 0, floors.get(s.cell()));
                if (k != null && k.choice != FortGrid.Choice.NONE) fresh.add(at.size());
                specs.add(spec);
                at.add(s.cell());
                floorAt.add(spec.floor());
            }
            ringSpecs.add(specs);
        }
        int ringCount = at.size();
        List<FortPieces.Inside> inner = new ArrayList<>();
        double cx = l.owned.stream().mapToInt(c -> c.x0() + FortGrid.MID).average().orElse(0);
        double cz = l.owned.stream().mapToInt(c -> c.z0() + FortGrid.MID).average().orElse(0);
        for (var e : l.inside.entrySet()) {
            if (goodCells.contains(e.getKey()) || l.stranded.contains(e.getKey())) continue;
            FortData.Item it = e.getValue();
            inner.add(new FortPieces.Inside(e.getKey(), it.choice, it.tier, it.floorY, it.from));
            at.add(e.getKey()); floorAt.add(it.floorY);
        }
        for (Pick k : good) {
            FortGrid.Cell c = new FortGrid.Cell(k.cellX, k.cellZ);
            if (spot.containsKey(c) || k.choice == FortGrid.Choice.NONE) continue;
            int[] n = FortGrid.size(k.choice);
            double dx = c.x0() + n[0] * FortGrid.MID - cx, dz = c.z0() + n[1] * FortGrid.MID - cz;
            int away = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
            int face = k.choice == FortGrid.Choice.BUNKER || k.choice == FortGrid.Choice.GUN ? away : FortGrid.back(away);
            int floor = insideFloor(l, c, k.choice);
            fresh.add(at.size());
            inner.add(new FortPieces.Inside(c, k.choice, k.tier, floor, face));
            at.add(c); floorAt.add(floor);
        }
        List<FortPieces.Built> plan = FortPieces.plan(ringSpecs, inner, l.survey::bed);

        // blocks of the replaced pieces that still stand: they come down first
        Map<FortGrid.Cell, FortData.Item> replaced = new LinkedHashMap<>();
        for (Pick k : good) {
            FortGrid.Cell c = new FortGrid.Cell(k.cellX, k.cellZ);
            FortData.Item old = (spot.containsKey(c) ? l.ring : l.inside).get(c);
            if (old != null) replaced.put(c, old);
        }
        Set<BlockPos> down = new LinkedHashSet<>();
        long credit = 0;
        Map<UUID, Long> others = new LinkedHashMap<>();     // to whoever else paid for a piece
        Map<net.indcomplex.campus.Account, Long> payers = new LinkedHashMap<>();   // the same money by the account that paid, where that is known
        for (var e : replaced.entrySet()) {
            FortData.Item old = e.getValue();
            FortData.Order o = l.from.get(old);
            BlockState[] pal = palette(l.lv, o);
            int solid = 0, stand = 0;
            for (int i = 0; i < old.placed && i < old.pos.length; i++) {
                if (pal[old.state[i]].isAir()) continue;
                solid++;
                BlockPos q = BlockPos.of(old.pos[i]);
                if (l.lv.getBlockState(q).getBlock() == pal[old.state[i]].getBlock()) { stand++; down.add(q); }
                else if (open(l.lv, old, q)) stand++;
            }
            Pick k = picked.get(e.getKey());
            long paid = old.built ? old.price : old.price - old.unbuilt();
            if (free || o.free || solid == 0 || !holds(l.lv, o.owner, old)) continue;
            boolean finishing = !old.built && k.choice == old.choice && k.wall.equals(old.wall) && k.tier == old.tier;
            long part = paid * stand / solid / (finishing ? 1 : 2);
            if (o.owner.equals(p.getUUID())) credit += part;
            if (o.payer != null) payers.merge(new net.indcomplex.campus.Account(o.owner, o.payer), part, Long::sum);
            else others.merge(o.owner, part, Long::sum);
        }

        // every block the crew would touch must be clearable
        Set<BlockPos> recordedElsewhere = new HashSet<>(l.blocks.keySet());
        recordedElsewhere.removeAll(down);
        Map<Integer, LinkedHashMap<BlockPos, BlockState>> want = new LinkedHashMap<>();
        for (int i : fresh) want.put(i, new LinkedHashMap<>());
        int firstNew = fresh.isEmpty() ? -1 : fresh.iterator().next();
        String blocked = null;
        Map<BlockPos, BlockState> restore = new LinkedHashMap<>();
        for (int i = 0; i < plan.size(); i++) {
            for (var e : plan.get(i).blocks.entrySet()) {
                BlockPos q = e.getKey();
                BlockState then = state(l.lv, e.getValue()), now = l.lv.getBlockState(q);
                int to = i;
                if (!fresh.contains(i)) {
                    // the neighbours' share: what was torn down with the old piece, and new joints beside a new neighbour
                    FortData.Item have = (i < ringCount ? l.ring : l.inside).get(at.get(i));
                    to = share(have != null && have.built, then.isAir(), recordedElsewhere.contains(q), down.contains(q), now.isAir(), firstNew);
                    if (to == -1) restore.put(q, then);
                    if (to < 0) continue;
                }
                if (then.isAir() && now.isAir() && !down.contains(q)) continue;
                if (now != then && !down.contains(q) && !l.survey.clearable(q)) {
                    if (then.isAir() && recordedElsewhere.contains(q)) continue;
                    blocked = "Blocks placed by hand are here (at " + q.getX() + ", " + q.getY() + ", " + q.getZ() + "); clear them first.";
                    break;
                }
                want.get(to).put(q, then);
            }
            if (blocked != null) return new Result(blocked, 0, notes);
        }

        long price = 0;
        for (int i : fresh) {
            Pick k = picked.get(at.get(i));
            price += price(k.choice, k.wall, k.tier, i < ringCount);
        }
        if (free) { price = 0; credit = 0; }
        if (!place) return new Result(null, price - credit, notes);

        String payer = net.indcomplex.business.Business.payerOf(p);   // a refund goes back there
        if (price > 0 && !Hooks.charge.charge(p, price, "Bastion Works: defenses")) return new Result("That costs $" + String.format("%,d", price) + ". You can't afford it.", price, notes);
        if (!free) payers.forEach((who, sum) -> who.refund(p.server, sum, "Bastion Works: old work taken down"));
        others.forEach((who, sum) -> payBack(p.server, who, sum, "Bastion Works: old work taken down"));
        version++;
        // join2: old war damage inside what is ordered now (or taken down) is dropped and refunded, like under a builder's order
        // spot by spot, never a box: what the new pieces take, what comes down or is put back, and every solid block the
        // replaced pieces had (also the ones war already destroyed, so the repair crew never rebuilds a removed wall)
        Set<BlockPos> taken = new HashSet<>(down);
        taken.addAll(restore.keySet());
        want.values().forEach(w -> taken.addAll(w.keySet()));
        for (FortData.Item old : replaced.values()) {
            BlockState[] pal = palette(l.lv, l.from.get(old));
            for (int i = 0; i < old.pos.length; i++) if (!pal[old.state[i]].isAir()) taken.add(BlockPos.of(old.pos[i]));
        }
        net.indcomplex.war.ThreatHooks.coveredAt.accept(l.lv, taken);
        // take the old work down
        for (FortData.Item old : replaced.values()) {
            removeGate(l.lv, old);
            old.choice = FortGrid.Choice.NONE; old.pos = new long[0]; old.state = new int[0]; old.gate = new long[0]; old.marks.clear();
            old.built = true; old.placed = 0;
        }
        down.stream().sorted(Comparator.<BlockPos>comparingInt(q -> -q.getY())).forEach(q -> l.lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS));
        restore.forEach((q, b) -> l.lv.setBlock(q, b, FLAGS));
        if (fresh.isEmpty()) { data.setDirty(); return new Result(null, price - credit, notes); }

        FortData.Order o = new FortData.Order();
        o.owner = p.getUUID(); o.claim = claim; o.depth = depth; o.firm = "bastion_works"; o.payer = payer; o.price = price; o.free = free;
        Map<BlockState, Integer> pal = new LinkedHashMap<>();
        Map<FortGrid.Cell, FortPieces.Inside> byCell = new HashMap<>();
        for (var in : inner) byCell.put(in.cell(), in);
        for (int i : fresh) {
            Pick k = picked.get(at.get(i));
            FortData.Item it = new FortData.Item();
            it.cellX = k.cellX; it.cellZ = k.cellZ; it.choice = k.choice; it.wall = k.wall; it.tier = k.tier;
            it.floorY = floorAt.get(i);
            if (i < ringCount) { FortGrid.Spot s = spot.get(at.get(i)); it.number = s.number(); it.from = s.from(); it.to = s.to(); }
            else it.from = it.to = byCell.get(at.get(i)).face();
            it.price = free ? 0 : price(k.choice, k.wall, k.tier, i < ringCount);
            // ground that is built over first, then clear, then build, fittings last; always from below, so that
            // stone under the soil is still covered (and so still ground) when the crew gets to it
            List<Map.Entry<BlockPos, BlockState>> ops = new ArrayList<>(want.get(i).entrySet());
            // sitesec: the Barracks block goes in last, so a cancelled order never leaves it standing and refunded
            ops.sort(Comparator.<Map.Entry<BlockPos, BlockState>>comparingInt(e -> e.getValue().getBlock() instanceof net.indcomplex.garrison.BarracksBlock ? 9 : e.getValue().isAir() ? 1
                            : fitting(e.getValue()) ? 3 : l.lv.getBlockState(e.getKey()).isAir() ? 2 : 0)
                    .thenComparingInt(e -> e.getKey().getY()));
            it.pos = ops.stream().mapToLong(e -> e.getKey().asLong()).toArray();
            it.state = ops.stream().mapToInt(e -> pal.computeIfAbsent(e.getValue(), x -> pal.size())).toArray();
            it.gate = plan.get(i).gate.stream().filter(want.get(i)::containsKey).mapToLong(BlockPos::asLong).toArray();
            plan.get(i).marks.forEach((n, v) -> it.marks.put(n, v.stream().mapToLong(BlockPos::asLong).toArray()));
            o.items.add(it);
        }
        for (BlockState b : pal.keySet()) o.palette.add(NbtUtils.writeBlockState(b));
        data.add(o);
        return new Result(null, price - credit, notes);
    }

    private static boolean fitting(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return s.hasBlockEntity() || id.startsWith("light_") || id.equals("chain") || id.equals("police_barrier") || id.endsWith("ladder") || id.endsWith("lantern");
    }

    private static BlockState state(ServerLevel lv, String text) {
        try { return BlockStateParser.parseForBlock(lv.holderLookup(Registries.BLOCK), text, false).blockState(); }
        catch (Exception e) { throw new IllegalStateException("fort block " + text, e); }
    }

    /** Why the old piece may not be taken down (contents, a gun), or null. */
    private static String holding(Land l, FortData.Item old) {
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (long q : old.pos) {
            BlockPos at = BlockPos.of(q);
            x0 = Math.min(x0, at.getX()); y0 = Math.min(y0, at.getY()); z0 = Math.min(z0, at.getZ());
            x1 = Math.max(x1, at.getX()); y1 = Math.max(y1, at.getY()); z1 = Math.max(z1, at.getZ());
            BlockEntity be = l.lv.getBlockEntity(at);
            if (be instanceof SentryBE) return "Take your gun down before changing this spot.";
            if (be instanceof AmmoDumpBE d && d.total() > 0) return "Empty the ammo dump first.";
            if (be instanceof Container c && !c.isEmpty()) return "Empty the container there first.";
        }
        if (old.pos.length == 0) return null;
        AABB box = new AABB(x0, y0, z0, x1 + 1, y1 + 3, z1 + 1);
        return l.lv.getEntitiesOfClass(Entity.class, box, e -> e instanceof net.indcomplex.fortify.Emplaced).isEmpty() ? null : "Take your gun down before changing this spot.";
    }

    private static boolean open(ServerLevel lv, FortData.Item it, BlockPos q) {
        ConstructData.Site s = it.site == 0 ? null : ConstructData.get(lv).sites.get(it.site);
        return s != null && s.what.equals("fort_gate") && s.gateOpen.contains(q);
    }

    private static void removeGate(ServerLevel lv, FortData.Item it) {
        if (it.site == 0) return;
        ConstructData d = ConstructData.get(lv);
        ConstructData.Site s = d.sites.get(it.site);
        if (s != null && s.what.equals("fort_gate")) { d.sites.remove(it.site); d.setDirty(); }
        it.site = 0;
    }

    // ------------------------------------------------------------------ cancel
    public static Result cancel(ServerPlayer p) {
        ServerLevel lv = p.server.overworld();
        FortData data = FortData.get(lv);
        FortData.Order o = data.running(p.getUUID());
        if (o == null) return Result.no("Nothing is being built for you.");
        return new Result(null, stop(lv, data, o, "Bastion Works: order cancelled"), List.of());
    }

    /** Ends a running order and pays back what is not built; what stands keeps working. */
    static long stop(ServerLevel lv, FortData data, FortData.Order o, String why) {
        long back = o.cancel();
        data.setDirty();
        version++;
        if (o.payer != null) new net.indcomplex.campus.Account(o.owner, o.payer).refund(lv.getServer(), back, why);
        else payBack(lv.getServer(), o.owner, back, why);
        BlockState[] pal = palette(lv, o);
        for (FortData.Item it : o.items) if (!it.built && it.placed > 0) settle(lv, o, it, pal);
        // 042 milbase: below (weapons bought for pieces that are not built any more)
        for (FortData.Item it : o.items) if (!it.built) net.indcomplex.milbase.Mounts.cancelled(lv.getServer(), net.indcomplex.milbase.Mounts.key(it));
        return back;
    }

    /** What the stepper knows about the ground under the piece it is building. */
    private record Step(int item, long made, FortSurvey survey) {}
    private static final Map<FortData.Order, Step> STEPS = new WeakHashMap<>();

    // ------------------------------------------------------------------ the stepper
    public static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        FortData data = FortData.get(lv);
        for (FortData.Order o : data.orders.values()) {
            if (o.state != FortData.State.BUILDING) continue;
            if (o.next >= o.items.size()) { o.state = FortData.State.DONE; data.setDirty(); continue; }
            FortData.Item it = o.items.get(o.next);
            if (!holds(lv, o.owner, it)) {
                stop(lv, data, o, "Bastion Works: the land changed hands, order cancelled");
                continue;
            }
            if (!Lanes.on("fort")) continue;                                                      // switched off: orders wait, Cancel still works
            if (!loaded(lv, it)) continue;                                                        // waits for the chunks
            if (needsOwner(o, it) && server.getPlayerList().getPlayer(o.owner) == null) continue;
            BlockState[] pal = palette(lv, o);
            int left = it.pos.length - it.placed;
            int n = Math.min(MAX_PER_TICK, (int) Math.ceil(left / (double) Math.max(1, TICKS_PER_ITEM - o.elapsed)));
            if (n > 0) {
                Step step = STEPS.get(o);
                if (step == null || step.item != o.next || step.survey.world() != lv || lv.getGameTime() - step.made >= 20) {
                    step = new Step(o.next, lv.getGameTime(), new FortSurvey(lv, box(it), recorded(lv, List.of(it))));
                    STEPS.put(o, step);
                }
                FortSurvey survey = step.survey;
                for (int k = 0; k < n; k++, it.placed++) {
                    BlockPos q = BlockPos.of(it.pos[it.placed]);
                    BlockState then = pal[it.state[it.placed]];
                    // something placed there since the order stays
                    if (lv.getBlockState(q) != then && survey.clearable(q)) lv.setBlock(q, then, FLAGS);
                }
            }
            o.elapsed++;
            if (it.placed >= it.pos.length && o.elapsed >= TICKS_PER_ITEM) {
                it.built = true;
                version++;
                settle(lv, o, it, pal);
                o.next++;
                o.elapsed = 0;
                if (o.next >= o.items.size()) {
                    o.state = FortData.State.DONE;
                    ServerPlayer p = server.getPlayerList().getPlayer(o.owner);
                    if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Bastion Works: your defenses are finished."));
                }
            }
            data.setDirty();
        }
    }

    private static boolean needsOwner(FortData.Order o, FortData.Item it) {
        return it.choice == FortGrid.Choice.COMMAND_POST || it.choice == FortGrid.Choice.AMMO_DUMP || it.choice == FortGrid.Choice.CAMERA || it.choice == FortGrid.Choice.BARRACKS;
    }

    private static AABB box(FortData.Item it) {
        int x0 = it.cellX * 8 - 8, z0 = it.cellZ * 8 - 8;
        return new AABB(x0, -64, z0, x0 + 32, 320, z0 + 32);
    }

    private static boolean loaded(ServerLevel lv, FortData.Item it) {
        for (long q : it.pos) if (!ChunkGate.has(lv, BlockPos.of(q))) return false;
        return true;
    }

    private static Map<BlockPos, BlockState> recorded(ServerLevel lv, List<FortData.Item> items) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        FortData data = FortData.get(lv);
        for (FortData.Order o : data.orders.values()) {
            BlockState[] pal = palette(lv, o);
            for (FortData.Item it : o.items) {
                if (items.stream().noneMatch(n -> Math.abs(n.cellX - it.cellX) <= 3 && Math.abs(n.cellZ - it.cellZ) <= 3)) continue;
                int n = o.state == FortData.State.BUILDING ? it.pos.length : Math.min(it.placed, it.pos.length);
                for (int i = 0; i < n; i++) if (!pal[it.state[i]].isAir()) out.put(BlockPos.of(it.pos[i]), pal[it.state[i]]);
            }
        }
        return out;
    }

    /** A finished (or cancelled half way) piece: the gate gets its opener, the fittings their owner. */
    private static void settle(ServerLevel lv, FortData.Order o, FortData.Item it, BlockState[] pal) {
        ConstructData d = ConstructData.get(lv);
        Map<BlockPos, BlockState> leaves = new LinkedHashMap<>();
        Set<Long> gate = new HashSet<>();
        for (long q : it.gate) gate.add(q);
        ServerPlayer p = lv.getServer().getPlayerList().getPlayer(o.owner);
        for (int i = 0; i < it.placed && i < it.pos.length; i++) {
            BlockPos q = BlockPos.of(it.pos[i]);
            BlockState s = pal[it.state[i]];
            if (lv.getBlockState(q).getBlock() != s.getBlock()) continue;
            if (gate.contains(it.pos[i])) leaves.put(q, s);
            // the barracks and command post have no block entity but still have to be told their owner
            if (p != null && (s.hasBlockEntity() || special(s))) s.getBlock().setPlacedBy(lv, q, s, p, new ItemStack(s.getBlock()));
        }
        if (leaves.isEmpty()) return;
        ConstructData.Site site = new ConstructData.Site();
        site.id = d.nextId++; site.owner = o.owner; site.firm = o.firm; site.what = "fort_gate"; site.tier = it.tier; site.done = true;
        site.floorY = it.floorY; site.cx = it.cellX * 8 + FortGrid.MID; site.cz = it.cellZ * 8 + FortGrid.MID;
        site.x0b = it.cellX * 8; site.z0b = it.cellZ * 8; site.x1b = site.x0b + 7; site.z1b = site.z0b + 7;
        leaves.forEach((q, s) -> { site.gate.add(q); site.gateState.add(s); });
        d.sites.put(site.id, site);
        d.setDirty();
        it.site = site.id;
    }

    private static boolean special(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return id.equals("command_post") || id.equals("barracks") || id.equals("ammo_dump");
    }

    // ------------------------------------------------------------------ for the others
    /** One finished piece near a site, for the war's defence count. solid = the blocks it was built from (no air). */
    public record Finished(boolean ring, FortGrid.Choice choice, String wall, int tier, int x, int z, boolean gate, ConstructData.Site gateSite, Map<BlockPos, BlockState> solid) {}

    /** Finished pieces whose 8x8 cell touches this rectangle. Saved records only, never loads a chunk. */
    public static List<Finished> finished(ServerLevel lv, int x0, int z0, int x1, int z1) {
        List<Finished> out = new ArrayList<>();
        for (FortData.Order o : FortData.get(lv).orders.values()) {
            BlockState[] pal = null;
            for (FortData.Item it : o.items) {
                if (!it.built || it.choice == FortGrid.Choice.NONE || it.placed <= 0) continue;
                if (it.cellX * 8 + 7 < x0 || it.cellX * 8 > x1 || it.cellZ * 8 + 7 < z0 || it.cellZ * 8 > z1) continue;
                if (pal == null) pal = palette(lv, o);
                Map<BlockPos, BlockState> solid = new HashMap<>();
                for (int i = 0; i < it.placed && i < it.pos.length; i++)
                    if (!pal[it.state[i]].isAir()) solid.put(BlockPos.of(it.pos[i]), pal[it.state[i]]);
                out.add(new Finished(it.number > 0, it.choice, it.wall, it.tier, it.cellX * 8 + FortGrid.MID, it.cellZ * 8 + FortGrid.MID,
                        it.gate.length > 0, it.site == 0 ? null : ConstructData.get(lv).sites.get(it.site), solid));
            }
        }
        return out;
    }

    public static boolean hasCommandPost(MinecraftServer s, UUID owner) { return CommandPlaces.any(s, owner); }
    /** A finished Security Office of the Defenses planner. */
    static boolean plannedPost(MinecraftServer s, UUID owner) {
        for (FortData.Order o : FortData.get(s.overworld()).orders.values()) {
            if (!o.owner.equals(owner)) continue;
            for (FortData.Item it : o.items)
                if (it.built && it.choice == FortGrid.Choice.COMMAND_POST && holds(s.overworld(), owner, it) && postStands(s.overworld(), it)) return true;
        }
        return false;
    }

    /** Not mined or blown up, as far as the loaded chunks show. */
    private static boolean postStands(ServerLevel lv, FortData.Item it) {
        for (long q : it.marks.getOrDefault("command_post", new long[0])) {
            BlockPos at = BlockPos.of(q);
            if (ChunkGate.has(lv, at) && !BuiltInRegistries.BLOCK.getKey(lv.getBlockState(at).getBlock()).getPath().equals("command_post")) return false;
        }
        return true;
    }

    public static List<BlockPos> marks(MinecraftServer s, UUID owner, String kind) {
        List<BlockPos> out = new ArrayList<>();
        for (FortData.Order o : FortData.get(s.overworld()).orders.values()) {
            if (!o.owner.equals(owner)) continue;
            for (FortData.Item it : o.items) if (it.built && it.choice != FortGrid.Choice.NONE && holds(s.overworld(), owner, it))
                for (long q : it.marks.getOrDefault(kind, new long[0])) out.add(BlockPos.of(q));
        }
        return out;
    }

    /** The solid blocks running orders have still to place on the columns of this rectangle: air now, but already paid for. */
    public static Set<BlockPos> pending(ServerLevel lv, int x0, int z0, int x1, int z1) {
        Set<BlockPos> out = new HashSet<>();
        for (FortData.Order o : FortData.get(lv).orders.values()) {
            if (o.state != FortData.State.BUILDING) continue;
            BlockState[] pal = palette(lv, o);
            for (FortData.Item it : o.items) for (int i = it.placed; i < it.pos.length; i++) {
                BlockPos q = BlockPos.of(it.pos[i]);
                if (!pal[it.state[i]].isAir() && q.getX() >= x0 && q.getX() <= x1 && q.getZ() >= z0 && q.getZ() <= z1) out.add(q);
            }
        }
        return out;
    }

    /** The solid fort blocks standing on the columns of this rectangle, so other builders do not build over them. */
    public static Set<BlockPos> standing(ServerLevel lv, int x0, int z0, int x1, int z1) {
        Set<BlockPos> out = new HashSet<>();
        for (FortData.Order o : FortData.get(lv).orders.values()) {
            BlockState[] pal = null;
            for (FortData.Item it : o.items) {
                if (it.cellX * 8 + 24 < x0 || it.cellX * 8 - 16 > x1 || it.cellZ * 8 + 24 < z0 || it.cellZ * 8 - 16 > z1) continue;
                if (pal == null) pal = palette(lv, o);
                int n = o.state == FortData.State.BUILDING ? it.pos.length : Math.min(it.placed, it.pos.length);
                for (int i = 0; i < n; i++) {
                    BlockPos q = BlockPos.of(it.pos[i]);
                    if (!pal[it.state[i]].isAir() && q.getX() >= x0 && q.getX() <= x1 && q.getZ() >= z0 && q.getZ() <= z1) out.add(q);
                }
            }
        }
        return out;
    }
}
