/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.*;

/**
 * Rebuild one site of a world that already exists, once per world and version (a new jar bumps the version). Server thread only; it waits until every
 * chunk of the box and its entities are loaded and never loads or generates anything. A stop half way is harmless: the version is stored last.
 *
 * <p>Call {@code SafeSwap.add(overworld, "market", 5, box, plan)} when the site's position is known (server start). The plan is the same drawing code a
 * new world uses. A new world that draws the current layout itself calls {@link #done}.
 *
 * <p><b>Which cells may change.</b> Only cells inside the box that are empty, replaceable (grass, water ...) or hold a block of ours. "Ours", per cell,
 * compared as {@code Switcher.plain(block)} (the game turns town glass into lit windows), is any of:
 * <ul>
 * <li>what the new plan puts in that cell (so a second run changes nothing that is right);</li>
 * <li>what one of {@link Plan#old()} puts in that cell: <b>the drawing code (or old template) of every release that may have built this site</b>, kept
 *     as a lambda. It is drawn into memory only, never placed. This is the normal way to say what is ours;</li>
 * <li>what {@link Plan#ours} says (the market hall: data/indcomplex/market/known_blocks.txt, made by tools/market_known.py);</li>
 * <li>an indcomplex:light_* block (automatic lamps land in other cells each time a layout is drawn).</li>
 * </ul>
 * A cell an old layout filled, that still holds that block and that the new plan does not mention, is emptied (only above the box's floor layer).
 * Everything else belongs to a player: it stays, with what it hangs on, and is logged; so do containers with something in them and walls behind
 * pictures and frames. When less than half of the planned cells that are not empty are ours, the building is not the one we knew: nothing changes.
 * So a plan with no old() and no ours() changes nothing unless most of the site already looks like it.
 *
 * <p>A site that any player owns (a Claim with an owner touching the box) is skipped and logged, and tried again at the next start.
 * NPCs the plan places are moved (same company and role, name and face kept) or spawned; shop lettering is replaced. Machines and guards are not handled.
 */
public final class SafeSwap {
    private SafeSwap() {}

    /** Where the Canvas of a plan stands. Default: local (0,0,0) = the box's lowest corner, not turned. */
    public record Frame(int x, int y, int z, int sx, int sz, Rotation rot) {}

    public interface Plan {
        /** The same drawing code a new world uses. */
        void draw(Canvas c);
        /** Earlier layouts of this site (same Canvas frame). */
        default List<Plan> old() { return List.of(); }
        /** Extra "this block at this cell is ours" rule. plain = Switcher.plain(block). */
        default boolean ours(BlockPos p, Block plain) { return false; }
        default void after(ServerLevel lv) {}
        /** Override when the drawing code's local origin is not the box's lowest corner, or the site is turned. */
        default Frame frame(BoundingBox box) { return new Frame(box.minX(), box.minY(), box.minZ(), box.getXSpan(), box.getZSpan(), Rotation.NONE); }
        /** For the log line of an owned site: what would change. */
        default String would() { return "be rebuilt with the new look"; }
        /** True = build only on a bare site: with anything a player could have put there no block changes and the version counts as done. */
        default boolean onlyBare() { return false; }
        default void refused(String found) {}
    }

    /** Shortcut: new drawing code, the frame it uses (null = the default) and the old drawing code. */
    public static Plan plan(Frame frame, Plan now, Plan... old) {
        return new Plan() {
            public void draw(Canvas c) { now.draw(c); }
            public List<Plan> old() { return List.of(old); }
            public Frame frame(BoundingBox box) { return frame != null ? frame : Plan.super.frame(box); }
        };
    }

    public static int version(ServerLevel lv, String key) { return State.get(lv).done.getOrDefault(key, 0); }
    /** The site stands in this version already (new world). */
    public static void done(ServerLevel lv, String key, int version) { State s = State.get(lv); s.done.put(key, version); s.setDirty(); }

    private static final Map<net.minecraft.server.MinecraftServer, Set<String>> ARMED = new WeakHashMap<>();
    private static net.minecraft.server.MinecraftServer busy;
    private record Waiting(int version, BoundingBox box) {}
    private static final Map<net.minecraft.server.MinecraftServer, Map<String, Waiting>> WAITING = new WeakHashMap<>();
    private static final Set<String> FAILED = new HashSet<>();
    /** Swaps that change what stands on a lot that can be sold. */
    private static final String[] LOT_SWAPS = {"estate_", "pad030:", "lot030:", "lot030dock:", "lot030air:", "lot031air:"};

    /** A swap that will be queued once its chunks are there: the lot counts as waiting from now on. */
    public static void expect(ServerLevel lv, String key, int version, BoundingBox box) {
        WAITING.computeIfAbsent(lv.getServer(), s -> new HashMap<>()).put(key, new Waiting(version, box));
    }

    /**
     * The box of a swap that still has to rebuild what stands on this lot, or null. Null as well when the swap would be skipped
     * (something owned in its box) or has failed in this run, so that a lot is never held back for good.
     */
    public static BoundingBox waitingOn(ServerLevel lv, int x0, int z0, int x1, int z1) {
        Map<String, Waiting> all = WAITING.get(lv.getServer());
        if (all == null) return null;
        for (var e : all.entrySet()) {
            String key = e.getKey(); BoundingBox b = e.getValue().box();
            // two columns both ways: the swap boxes have a one-block margin that touches the neighbour
            if (Math.min(x1, b.maxX()) - Math.max(x0, b.minX()) < 1 || Math.min(z1, b.maxZ()) - Math.max(z0, b.minZ()) < 1) continue;
            if (version(lv, key) >= e.getValue().version() || FAILED.contains(key)) continue;
            for (String p : LOT_SWAPS) if (key.startsWith(p)) { if (owner(lv, b) == null) return b; break; }
        }
        return null;
    }

    public static void add(ServerLevel lv, String key, int version, BoundingBox box, Plan plan) {
        if (version(lv, key) >= version || !ARMED.computeIfAbsent(lv.getServer(), s -> new HashSet<>()).add(key)) return;
        expect(lv, key, version, box);
        IndComplex.LOG.info("swap: {} waiting for its chunks (version {} -> {})", key, version(lv, key), version);
        int[] tick = {Math.floorMod(key.hashCode(), 20)};
        boolean[] held = {false};
        SpawnRoads.poll(() -> {
            if (!lv.getServer().isRunning() || version(lv, key) >= version) return true;
            if (busy == lv.getServer() || ++tick[0] % 20 != 0) return false;
            // one chunk more each way (as ChunkGate.around): updates at the box edge and a shop name fitted a few blocks out read it
            for (int cx = (box.minX() >> 4) - 1; cx <= (box.maxX() >> 4) + 1; cx++) for (int cz = (box.minZ() >> 4) - 1; cz <= (box.maxZ() >> 4) + 1; cz++)
                if (lv.getChunkSource().getChunkNow(cx, cz) == null) return false;
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                if (!lv.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return false;
            // a parked vehicle or a dropped thing in the way would end up inside a wall: wait until it is gone (looked at once a second)
            List<Entity> in = lv.getEntitiesOfClass(Entity.class, AABB.of(box), SafeSwap::inTheWay);
            if (!in.isEmpty()) {
                if (!held[0]) IndComplex.LOG.info("swap: {} waits: {} at {} is in the way", key, in.get(0).getType().toShortString(), in.get(0).blockPosition().toShortString());
                held[0] = true;
                return false;
            }
            try { run(lv, key, version, box, plan); }
            catch (Exception ex) { busy = null; FAILED.add(key); IndComplex.LOG.error("swap: {} failed, tried again at the next start", key, ex); }
            return true;
        });
    }

    /** Untouched spot cars in the box go first; their spot fills again by itself when there is room. */
    private static void dropSpotCars(ServerLevel lv, BoundingBox box) {
        for (var c : lv.getEntitiesOfClass(net.indcomplex.cars.CivilianCar.class, AABB.of(box), c -> c.parked() && c.getPassengers().isEmpty()))
            net.indcomplex.vehicles.ParkedCars.drop(c);
    }

    private static boolean inTheWay(Entity e) {
        // lying items do not hold a swap up (eggs and seeds never stop falling): they are moved out of the new blocks afterwards, see entities()
        if (e instanceof net.indcomplex.vehicles.VehicleBase v) return !modPlaced(v);
        return e instanceof net.minecraft.world.entity.vehicle.AbstractMinecart || e instanceof net.minecraft.world.entity.vehicle.Boat;
    }

    /** A vehicle the mod put there that no player has taken: an untouched spot car (not saved), a faction's own vehicle, an airport's plane on its mark. */
    private static boolean modPlaced(net.indcomplex.vehicles.VehicleBase v) {
        if (v.hasPassenger(p -> p instanceof net.minecraft.world.entity.player.Player)) return false;
        if (v instanceof net.indcomplex.cars.CivilianCar c && c.parked()) return true;
        if (v.owned || v.isStolen()) return false;
        return !v.faction().isEmpty() || net.indcomplex.aviation.Airports.onPlaneMark(v);
    }

    private static void run(ServerLevel lv, String key, int version, BoundingBox box, Plan plan) {
        Claim owned = owner(lv, box);
        if (owned != null) {
            IndComplex.LOG.info("swap: skipped {} ({}), owned by {}, would: {}", key, owned.lotKind.isEmpty() ? owned.kind.name().toLowerCase(Locale.ROOT) : owned.lotKind,
                    owned.ownerName.isEmpty() ? owned.owner : owned.ownerName, plan.would());
            return;
        }
        long t0 = System.nanoTime();
        Frame f = plan.frame(box);
        // the old layouts, in memory only
        Map<BlockPos, List<Block>> before = new HashMap<>();
        List<Canvas.Label> oldLabels = new ArrayList<>();
        Set<String> oldSellers = new HashSet<>();   // company|role an old layout had: they leave with it
        for (Plan o : plan.old()) {
            Canvas oc = draw(lv, box, f, o, false);
            oc.filter((p, s) -> { if (!s.isAir()) before.computeIfAbsent(p.immutable(), k -> new ArrayList<>(2)).add(s.getBlock()); return true; });
            oldLabels.addAll(oc.labels);
            for (Canvas.NpcSpawn n : oc.npcs) oldSellers.add(n.company() + "|" + n.role());
        }
        Canvas c = draw(lv, box, f, plan, true);
        Map<BlockPos, Block> now = new HashMap<>();
        final List<BlockPos> panes = new ArrayList<>();
        c.filter((p, s) -> {
            if (!s.isAir()) now.put(p.immutable(), s.getBlock());
            if (s.is(Blocks.GLASS_PANE) || s.is(Blocks.GLASS)) panes.add(p.immutable());
            return true;
        });
        java.util.function.BiPredicate<BlockPos, BlockState> ours = (p, s) -> {
            Block b = net.indcomplex.routines.Switcher.plain(s.getBlock());
            List<Block> was = before.get(p);
            return now.get(p) == b || (was != null && was.contains(b)) || plan.ours(p, b) || lamp(s);
        };
        // is this still the building we knew?
        Set<BlockPos> planned = new HashSet<>(now.keySet()); planned.addAll(before.keySet());
        int good = 0, all = 0;
        for (BlockPos p : planned) {
            if (!box.isInside(p)) continue;
            BlockState s = lv.getBlockState(p); if (s.isAir() || wild(s)) continue;
            all++; if (ours.test(p, s)) good++;
        }
        if (good < all / 2) {
            IndComplex.LOG.warn("swap: {} is not the building we knew ({} of {} planned blocks are ours), left alone", key, good, all);
            done(lv, key, version); return;
        }
        // old things the new layout does not mention: air in the plan, so they are cleared below
        for (BlockPos p : before.keySet()) {
            if (!box.isInside(p) || p.getY() <= box.minY() || c.recorded(p)) continue;
            BlockState s = lv.getBlockState(p);
            if (!s.isAir() && before.get(p).contains(net.indcomplex.routines.Switcher.plain(s.getBlock()))) c.put(p, Blocks.AIR.defaultBlockState(), 2);
        }
        Set<BlockPos> locked = new HashSet<>();
        List<String> kept = new ArrayList<>();
        playerThings(lv, box, ours, locked, kept);
        if (plan.onlyBare() && !kept.isEmpty()) {   // before anything is cleared
            String found = String.join(", ", kept.subList(0, Math.min(8, kept.size()))) + (kept.size() > 8 ? " and " + (kept.size() - 8) + " more" : "");
            IndComplex.LOG.info("swap: {}: nothing built, the site is not bare: {}", key, found);
            plan.refused(found);
            done(lv, key, version); return;
        }
        java.util.TreeMap<String, Integer> inside = new java.util.TreeMap<>();
        for (String k : kept) {
            String[] w = k.split(" "); int n = w.length; if (!k.contains(" at ") || k.contains(",")) continue;
            int x = Integer.parseInt(w[n - 3]), y = Integer.parseInt(w[n - 2]), z = Integer.parseInt(w[n - 1]);
            if (x > box.minX() && x < box.maxX() && z > box.minZ() && z < box.maxZ() && y > box.minY()) inside.merge(w[0].substring(w[0].indexOf(':') + 1), 1, Integer::sum);
        }
        int[] same = {0};
        c.filter((p, s) -> {
            if (locked.contains(p)) return false;
            BlockState cur = lv.getBlockState(p);
            if (s.isAir() && lamp(cur)) return false;
            if (s.canOcclude() && cur == s) { same[0]++; return false; }
            return true;
        });
        final Map<BlockPos, BlockState> fragile = new LinkedHashMap<>();   // lamps, chains, pots ...: checked again at the end
        c.filter((p, s) -> { if (!s.isAir() && !s.canOcclude()) fragile.put(p.immutable(), s); return true; });
        Litter.watch(lv, box);
        c.filter((p, s) -> {
            BlockState cur = lv.getBlockState(p);
            if (!cur.isAir() && (s.isAir() || !cur.canOcclude())) lv.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            return true;
        });
        dropSpotCars(lv, box);
        busy = lv.getServer();
        Litter.watch(lv, box);
        IndComplex.LOG.info("swap: {}: {} of {} planned blocks are ours, {} already right, planned in {} ms", key, good, all, same[0], (System.nanoTime() - t0) / 1_000_000);
        c.commit(() -> {
            Litter.watch(lv, box);
            try {
                try { entities(lv, key, box, c, oldLabels, oldSellers); } catch (Exception ex) { IndComplex.LOG.error("swap: {}: entities step failed", key, ex); }
                plan.after(lv);
                int left = 0;   // blocks an old layout put there that still stand where the new one does not want them: must be 0
                for (var e : before.entrySet()) {
                    BlockPos p = e.getKey();
                    if (!box.isInside(p) || p.getY() <= box.minY() || locked.contains(p)) continue;
                    BlockState s = lv.getBlockState(p); Block b = net.indcomplex.routines.Switcher.plain(s.getBlock());
                    if (!s.isAir() && !lamp(s) && now.get(p) != b && e.getValue().contains(b)) left++;
                }
                IndComplex.LOG.info("swap: {}: {} old blocks left over", key, left);
                int n = 0;
                for (var e : fragile.entrySet()) if (lv.getBlockState(e.getKey()).isAir() && e.getValue().canSurvive(lv, e.getKey())) { lv.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); n++; }
                if (n > 0) IndComplex.LOG.info("swap: {}: {} lamps or small pieces put back", key, n);
                int lit = net.indcomplex.routines.Switcher.convertAgain(lv, panes);
                if (lit > 0) IndComplex.LOG.info("swap: {}: {} windows can light up again", key, lit);
            } catch (Exception ex) { IndComplex.LOG.error("swap: {}: entities step failed", key, ex); }
            for (int i = 0; i < Math.min(60, kept.size()); i++) IndComplex.LOG.info("swap: {}: kept {}", key, kept.get(i));
            IndComplex.LOG.info("swap: {} done, {} player things kept in place", key, kept.size());
            if (!inside.isEmpty()) IndComplex.LOG.info("swap: {}: kept INSIDE the walls: {}", key, inside);   // the box has a 1-block margin that shows neighbours; this is what stands in the rooms
            dropSpotCars(lv, box);   // one that was put back while the walls went up
            done(lv, key, version); busy = null;
        });
    }

    private static Canvas draw(ServerLevel lv, BoundingBox box, Frame f, Plan plan, boolean lamps) {
        Canvas c = new Canvas(lv, box, f.x(), f.y(), f.z(), f.sx(), f.sz(), f.rot(), lv.getSeed()).defer();
        c.autoLight = lamps; c.blendLand = false;
        plan.draw(c);
        c.finish();
        return c;
    }

    private static boolean lamp(BlockState s) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return id.getNamespace().equals(IndComplex.MODID) && id.getPath().startsWith("light_");
    }

    static Claim owner(ServerLevel lv, BoundingBox b) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return null;
        PropertyData d = PropertyData.get(lv);
        List<Claim> all = new ArrayList<>(d.lots.values()); all.addAll(d.deeds); all.addAll(d.exts);
        for (Claim c : all) if (c.owner != null && c.x0 <= b.maxX() && c.x1 >= b.minX() && c.z0 <= b.maxZ() && c.z1 >= b.minZ()) return c;
        return null;
    }

    /** Fills locked with every cell that must stay as it is: player blocks and what they hang on, containers with contents (and the lid space above), walls behind pictures and frames. */
    private static void playerThings(ServerLevel lv, BoundingBox b, java.util.function.BiPredicate<BlockPos, BlockState> ours, Set<BlockPos> locked, List<String> kept) {
        for (BlockPos q : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
            BlockState s = lv.getBlockState(q);
            if (s.isAir()) continue;
            BlockPos p = q.immutable();
            boolean full = s.hasBlockEntity() && lv.getBlockEntity(p) instanceof Container ct && !(ct instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) && !ct.isEmpty();
            if (!full && (ours.test(p, s) || s.canBeReplaced() || wild(s))) continue;
            locked.add(p);
            // the ground under and around a building is not a "player thing" worth a log line
            if (full || !(s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)))
                kept.add(BuiltInRegistries.BLOCK.getKey(s.getBlock()) + (full ? " with items" : "") + " at " + p.getX() + " " + p.getY() + " " + p.getZ());
            if (s.hasBlockEntity()) locked.add(p.above());
            if (!s.canOcclude()) locked.add(p.relative(support(s)));
        }
        for (HangingEntity h : lv.getEntitiesOfClass(HangingEntity.class, AABB.of(b))) {
            for (BlockPos p : BlockPos.betweenClosedStream(h.getBoundingBox().deflate(0.02)).map(BlockPos::immutable).toList()) { locked.add(p); locked.add(p.relative(h.getDirection().getOpposite())); }
            kept.add(h.getType().toShortString() + " at " + h.blockPosition().toShortString());
        }
    }

    /** Leaves a tree grew (a player's are persistent). Locked, they kept the furniture out, and the lot's tree pass removed them afterwards. */
    private static boolean wild(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT) && !s.getValue(BlockStateProperties.PERSISTENT);
    }

    /** Side of the block it hangs on or stands on. */
    private static Direction support(BlockState s) {
        if (s.hasProperty(BlockStateProperties.HANGING) && s.getValue(BlockStateProperties.HANGING)) return Direction.UP;
        if (s.hasProperty(BlockStateProperties.ATTACH_FACE)) switch (s.getValue(BlockStateProperties.ATTACH_FACE)) { case CEILING: return Direction.UP; case FLOOR: return Direction.DOWN; default: return s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite(); }
        Block b = s.getBlock();
        if (b instanceof WallTorchBlock || b instanceof WallSignBlock || b instanceof LadderBlock || b instanceof WallBannerBlock || b instanceof TripWireHookBlock) return s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        return s.hasProperty(BlockStateProperties.FACING) ? s.getValue(BlockStateProperties.FACING).getOpposite() : Direction.DOWN;
    }

    private static void entities(ServerLevel lv, String key, BoundingBox b, Canvas c, List<Canvas.Label> oldLabels, Set<String> oldSellers) {
        AABB area = AABB.of(b).inflate(2);
        int labels = 0, litter = 0, moved = 0, spawned = 0, dupes = 0, freed = 0;
        Set<String> texts = new HashSet<>();
        for (Canvas.Label l : c.labels) texts.add(l.text());
        for (Canvas.Label l : oldLabels) texts.add(l.text());
        for (Display.TextDisplay td : lv.getEntitiesOfClass(Display.TextDisplay.class, area)) {
            String text = td.saveWithoutId(new CompoundTag()).getString("text");
            if (texts.stream().anyMatch(t -> text.contains("\"" + t.replace("\"", "'") + "\""))) { td.discard(); labels++; }
        }
        for (Canvas.Label l : c.labels) Sites.label(lv, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
        // lamps knocked off by the rebuild lie around as items; anything a player threw has a thrower and stays
        for (ItemEntity it : lv.getEntitiesOfClass(ItemEntity.class, area)) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it.getItem().getItem());
            if (id.getNamespace().equals(IndComplex.MODID) && id.getPath().startsWith("light_") && !it.saveWithoutId(new CompoundTag()).contains("Thrower")) { it.discard(); litter++; }
        }
        Set<String> kinds = new HashSet<>(oldSellers);
        Set<String> gone = new HashSet<>(oldSellers);   // sellers only an old layout had
        for (Canvas.NpcSpawn n : c.npcs) gone.remove(n.company() + "|" + n.role());
        for (Canvas.NpcSpawn n : c.npcs) kinds.add(n.company() + "|" + n.role());
        List<IndustrialNpc> old = new ArrayList<>(lv.getEntitiesOfClass(IndustrialNpc.class, area, n -> !n.isHired() && kinds.contains(n.company() + "|" + n.role())));
        // a seller that goes may have walked off: found by its post, not by where it stands now
        AABB posts = AABB.of(b).inflate(2);
        old.addAll(lv.getEntitiesOfClass(IndustrialNpc.class, posts.inflate(24), n -> !n.isHired() && !old.contains(n) && gone.contains(n.company() + "|" + n.role()) && posts.contains(n.homePos().getCenter())));
        for (Canvas.NpcSpawn n : c.npcs) {
            IndustrialNpc e = null; double best = Double.MAX_VALUE;
            for (IndustrialNpc o : old) if (o.company().equals(n.company()) && o.role().equals(n.role()) && o.distanceToSqr(n.pos().getCenter()) < best) { e = o; best = o.distanceToSqr(n.pos().getCenter()); }
            float yaw = n.face() != null ? n.face().toYRot() : 0f;
            boolean fresh = e == null;
            if (fresh) { e = World.NPC.get().create(lv); if (e == null) continue; }
            String name = fresh ? null : e.npcName(), skin = fresh ? n.skin() : e.skin();
            if (!fresh) { old.remove(e); moved++; e.getNavigation().stop(); }
            e.moveTo(n.pos().getX() + 0.5, n.pos().getY(), n.pos().getZ() + 0.5, yaw, 0);
            e.setYHeadRot(yaw); e.setYBodyRot(yaw);
            e.setup(n.company(), n.role(), skin, name, n.pos());
            if (fresh) { lv.addFreshEntityWithPassengers(e); spawned++; }
        }
        // second copies of the same seller, and sellers of an old layout that the new one does not have
        for (IndustrialNpc o : old) { o.discard(); dupes++; }
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, AABB.of(b), e -> e.isAlive() && !lv.noCollision(e, e.getBoundingBox().deflate(0.05)))) {
            if (Unstuck.free(e)) freed++;
        }
        for (ItemEntity it : lv.getEntitiesOfClass(ItemEntity.class, AABB.of(b), it -> it.isAlive() && !lv.noCollision(it, it.getBoundingBox().deflate(0.05)))) if (Unstuck.free(it)) freed++;   // nothing that lies around gets walled in
        IndComplex.LOG.info("swap: {}: {} sellers moved, {} spawned, {} duplicates removed, {} old labels removed, {} new labels, {} freed from blocks, {} fallen lamps swept up",
                key, moved, spawned, dupes, labels, c.labels.size(), freed, litter);
    }

    /** Overworld data "indc_swaps": key -> version that stands. */
    private static final class State extends SavedData {
        final Map<String, Integer> done = new HashMap<>();
        static State get(ServerLevel lv) {
            return lv.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(State::new, State::load), "indc_swaps");
        }
        static State load(CompoundTag t, HolderLookup.Provider r) {
            State s = new State();
            for (String k : t.getAllKeys()) s.done.put(k, t.getInt(k));
            return s;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { done.forEach(t::putInt); return t; }
    }
}
