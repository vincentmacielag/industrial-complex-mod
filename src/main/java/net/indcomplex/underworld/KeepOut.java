/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Config;
import net.indcomplex.core.Lanes;
import net.indcomplex.crime.Camp;
import net.indcomplex.crime.CrimeData;
import net.indcomplex.crime.Insurgent;
import net.indcomplex.crime.Shops;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.townlife.Ledger;
import net.indcomplex.townlife.NetworkData;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.TownNpc;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * No criminal place within {@link #radius()} blocks of land a player owns or of oil, mine and big plots for sale. New ones are not
 * placed there; standing ones are taken down to the ground, a little per tick, where the chunks are loaded and nothing of a player is in them.
 */
@EventBusSubscriber(modid = IndComplex.MODID)
public final class KeepOut {
    private KeepOut() {}

    private static final long BUDGET_NANOS = 2_000_000L;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public static boolean on() { return Lanes.on("landall") && radius() > 0; }
    public static int radius() { return Config.SPEC.isLoaded() ? Config.KEEP_OUT.get() : 200; }

    // ------------------------------------------------------------------ the protected land
    private static List<int[]> forSale;   // fixed by the map
    private static List<int[]> owned = List.of();
    private static long ownedAt;
    private static MinecraftServer ownedFor;

    /** Oil plots, mines, industrial areas, estates and the blocks of the big lands, as {x0, z0, x1, z1}. */
    private static synchronized List<int[]> forSale() {
        if (forSale != null) return forSale;
        List<int[]> out = new ArrayList<>();
        try {
            for (var p : net.indcomplex.oil.site.OilPlots.all()) out.add(new int[]{p.box().x0(), p.box().z0(), p.box().x1(), p.box().z1()});
            for (var m : net.indcomplex.mining.MineSites.plannedFootprints()) out.add(m);
            out.addAll(net.indcomplex.factions.PlannedReserve.saleBoxes());
        } catch (Exception ex) { IndComplex.LOG.warn("keep-out: sale land not read: {}", ex.toString()); }
        return forSale = out;
    }

    private static List<int[]> owned(MinecraftServer s) {
        if (s == ownedFor && System.nanoTime() - ownedAt < 10_000_000_000L) return owned;
        PropertyData d = PropertyData.get(s.overworld());
        List<int[]> out = new ArrayList<>();
        for (var list : List.of(d.lots.values(), d.deeds, d.exts))
            for (Claim c : list) if (c.owner != null) out.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        ownedFor = s; ownedAt = System.nanoTime();
        return owned = out;
    }

    static boolean within(List<int[]> boxes, BoundingBox b, int r) {
        for (int[] q : boxes) {
            long dx = Math.max(0, Math.max(q[0] - b.maxX(), b.minX() - q[2])), dz = Math.max(0, Math.max(q[1] - b.maxZ(), b.minZ() - q[3]));
            if (dx * dx + dz * dz <= (long) r * r) return true;
        }
        return false;
    }

    /** May no criminal place stand on this box? Overworld of a nations-map world; a flat or other world only has the owned land. */
    public static boolean near(ServerLevel lv, BoundingBox b) {
        if (!on() || lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
        return net.indcomplex.map.NationMap.mapMode && within(forSale(), b, radius()) || within(owned(lv.getServer()), b, radius());
    }

    public static boolean near(ServerLevel lv, int x, int z, int half) {
        return near(lv, new BoundingBox(x - half, 0, z - half, x + half, 0, z + half));
    }

    /** At world generation only the map's own sale land is known (no saved data is read off the server thread). */
    public static boolean nearSaleLand(int x, int z, int half) {
        return on() && within(forSale(), new BoundingBox(x - half, 0, z - half, x + half, 0, z + half), radius());
    }

    // ------------------------------------------------------------------ taking down
    private record Change(BlockPos pos, BlockState was, BlockState to) {}
    private static final class Job {
        ServerLevel lv; String what; BoundingBox box; List<Change> changes; Runnable finish; PlayerThings keep; int at;
    }
    private static Job job;
    private static final Set<String> SAID = new HashSet<>();
    /** places whose taking down threw: left until a restart, so they do not hold up the others */
    private static final Set<String> FAILED = new HashSet<>();

    @SubscribeEvent static void stopped(ServerStoppedEvent e) { job = null; SAID.clear(); FAILED.clear(); ownedFor = null; owned = List.of(); }

    @SubscribeEvent static void tick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer();
        if (!on()) { job = null; return; }
        if (job != null) {
            try { step(System.nanoTime() + BUDGET_NANOS); }
            catch (Exception ex) { IndComplex.LOG.warn("keep-out: {} failed", job == null ? "a place" : job.what, ex); if (job != null) FAILED.add(job.what); job = null; }
            return;
        }
        if (srv.getTickCount() % 100 != 57 || srv.overworld().players().isEmpty() || net.indcomplex.townlife.Builder.pending() > 0) return;
        try { job = find(srv.overworld()); } catch (Exception ex) { IndComplex.LOG.warn("keep-out: scan failed", ex); }
    }

    private static void step(long deadline) {
        Job j = job;
        while (j.at < j.changes.size()) {
            if (System.nanoTime() >= deadline) return;
            Change c = j.changes.get(j.at);
            if (!ChunkGate.around(j.lv, c.pos())) { job = null; return; }   // left: looked at again when somebody is back
            j.at++;
            if (j.keep.keeps(c.pos()) || !j.lv.getBlockState(c.pos()).is(c.was().getBlock())) continue;
            var be = j.lv.getBlockEntity(c.pos());
            if (be instanceof RandomizableContainerBlockEntity r && r.getLootTable() != null) r.setLootTable(null);
            else if (be instanceof net.minecraft.world.Container box && !box.isEmpty()) continue;   // never emptied: a filled one stays standing
            j.lv.setBlock(c.pos(), c.to(), FLAGS);
        }
        j.finish.run();
        job = null;
        IndComplex.LOG.info("keep-out: {} was too close to owned or sale land: taken down ({} blocks)", j.what, j.changes.size());
    }

    private static boolean loaded(ServerLevel lv, BoundingBox b) {
        for (int cx = (b.minX() >> 4) - 1; cx <= (b.maxX() >> 4) + 1; cx++)
            for (int cz = (b.minZ() >> 4) - 1; cz <= (b.maxZ() >> 4) + 1; cz++) if (!ChunkGate.hasChunk(lv, cx, cz)) return false;
        return true;
    }

    /** A job for this box, or null when it may stay, is not loaded or has something of a player in it. */
    private static Job open(ServerLevel lv, String what, BoundingBox box, Set<BlockPos> own) {
        if (FAILED.contains(what) || !near(lv, box) || !loaded(lv, box)) return null;
        PlayerThings keep = PlayerThings.find(lv, box);
        if (keep.thingsBut(own)) {
            if (SAID.add(what)) IndComplex.LOG.info("keep-out: {} stays, something of a player is in it", what);
            return null;
        }
        Job j = new Job(); j.lv = lv; j.what = what; j.box = box; j.keep = keep; j.changes = new ArrayList<>();
        return j;
    }

    /** The ground just outside the box, so sand stays sand. */
    private static BlockState ground(ServerLevel lv, BoundingBox b) {
        int x = b.minX() - 3, z = (b.minZ() + b.maxZ()) / 2;
        if (ChunkGate.hasBlock(lv, x, z)) {
            BlockState s = lv.getBlockState(new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z));
            if (s.is(net.minecraft.tags.BlockTags.SAND) || s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(Blocks.RED_SAND) || s.is(Blocks.SNOW_BLOCK)) return s;
        }
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    /** Only blocks the drawing itself put there go (a player's block of another kind stays); the floor layer becomes ground. */
    private static Job drawn(ServerLevel lv, String what, Plot p, int groundY) {
        java.util.LinkedHashMap<BlockPos, BlockState> ours = new java.util.LinkedHashMap<>();
        for (var list : List.of(p.pre, p.ops)) for (Plot.Op o : list) ours.put(o.pos(), o.st());
        ours.values().removeIf(s -> s == null || s.isAir());
        if (ours.isEmpty()) return null;
        BoundingBox box = BoundingBox.encapsulatingPositions(ours.keySet()).orElseThrow();
        // the place's own chests are filled when it is built (camp loot): they do not count as a player's, and they are left standing
        Set<BlockPos> own = new HashSet<>();
        ours.forEach((q, s) -> { if (s.hasBlockEntity()) own.add(q); });
        Job j = open(lv, what, box, own);
        if (j == null) return null;
        BlockState g = ground(lv, box);
        ours.entrySet().stream().sorted((a, b) -> b.getKey().getY() - a.getKey().getY()).forEach(en -> {
            BlockPos q = en.getKey(); BlockState now = lv.getBlockState(q);
            if (now.isAir() || !now.is(en.getValue().getBlock()) || j.keep.keeps(q)) return;
            if (q.getY() <= groundY && (now.is(net.minecraft.tags.BlockTags.DIRT) || now.is(net.minecraft.tags.BlockTags.SAND))) return;
            BlockState to = q.getY() > groundY ? Blocks.AIR.defaultBlockState() : q.getY() == groundY ? g : Blocks.DIRT.defaultBlockState();
            j.changes.add(new Change(q, now, to));
        });
        return j;
    }

    /** A building with no drawing to replay (a generated structure, a lab): everything above ground that nature does not make. */
    private static Job cleared(ServerLevel lv, String what, BoundingBox box, int groundY) {
        Job j = open(lv, what, box, Set.of());
        if (j == null) return null;
        BlockState g = ground(lv, box);
        for (int y = box.maxY(); y >= groundY; y--)
            for (int x = box.minX(); x <= box.maxX(); x++)
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    BlockPos q = new BlockPos(x, y, z); BlockState s = lv.getBlockState(q);
                    if (PlayerThings.natural(s) && !s.is(Blocks.SNOW) || j.keep.keeps(q)) continue;
                    j.changes.add(new Change(q, s, y > groundY ? Blocks.AIR.defaultBlockState() : g));
                }
        return j;
    }

    private static void people(ServerLevel lv, Job j) {
        AABB area = AABB.of(j.box).inflate(12, 8, 12);
        for (Entity e : lv.getEntitiesOfClass(Entity.class, area, x -> x instanceof TownNpc n && j.box.isInside(n.homePos())
                || x instanceof Display d && j.box.isInside(d.blockPosition()) && !j.keep.keeps(d.blockPosition()))) e.discard();
    }

    /** Records of a place that is gone: its stash site(s), their guards and pins, and jobs with nothing left to rob. */
    private static void drop(ServerLevel lv, List<UwData.Site> gone) {
        if (gone.isEmpty()) return;
        UwData d = UwData.get(lv.getServer());
        for (UwData.Site s : gone) { for (var g : Underworld.guards(lv, s)) g.discard(); d.sites.remove(s); }
        for (var it = d.jobs.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next(); String t = en.getValue().getString("t");
            if (d.sites.stream().anyMatch(o -> o.faction.equals(t))) continue;
            it.remove();
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(en.getKey());
            if (p != null) p.sendSystemMessage(Component.literal("Your job is called off: the place it was against has moved away.").withStyle(ChatFormatting.GRAY));
        }
        d.setDirty();
    }

    private static List<UwData.Site> sitesAt(ServerLevel lv, BlockPos c, int r) {
        return new ArrayList<>(UwData.get(lv.getServer()).sites.stream().filter(s -> Math.abs(s.pos().getX() - c.getX()) <= r && Math.abs(s.pos().getZ() - c.getZ()) <= r).toList());
    }

    private static void sync(ServerLevel lv) { for (ServerPlayer p : lv.players()) Underworld.sync(p, false); }

    /** The first standing place that has to go, ready to be taken down; null when there is none in loaded land. */
    private static Job find(ServerLevel lv) {
        MinecraftServer srv = lv.getServer();
        UwData d = UwData.get(srv);
        for (UwData.Site s : d.sites) {
            Fac f = Fac.get(s.faction);
            BlockPos c = s.pos();
            if (f == null || !near(lv, c.getX(), c.getZ(), s.radius)) continue;
            Job j = null;
            try {
            if (s.kind.equals(Sites.kindOf(s.tier))) j = drawn(lv, s.name + " at " + c.toShortString(), Sites.drawing(lv, f, s.tier, c.below()), c.getY() - 1);
            else if (s.kind.equals("drug_lab")) {
                for (var pl : net.indcomplex.pharma.PharmaData.get(srv).placed)
                    if (pl.hasBox && pl.centre == s.centre) j = cleared(lv, s.name + " at " + c.toShortString(), pl.box(), c.getY() - 1);
            }
            } catch (Exception ex) { bad(s.name, ex); }
            if (j == null) continue;
            Job x = j;
            x.finish = () -> { people(lv, x); drop(lv, List.of(s)); sync(lv); };
            return x;
        }
        CrimeData cd = CrimeData.get(srv);
        for (CrimeData.Camp c : cd.camps) {
            BlockPos at = BlockPos.of(c.centre);
            if (!near(lv, at.getX(), at.getZ(), 32)) continue;
            Job j = null;
            try { j = drawn(lv, c.name + " at " + at.toShortString(), Camp.drawing(lv, at), at.getY()); } catch (Exception ex) { bad(c.name, ex); }
            if (j == null) continue;
            Job x = j;
            j.finish = () -> {
                for (Insurgent m : lv.getEntitiesOfClass(Insurgent.class, AABB.of(x.box).inflate(24, 16, 24), m -> m.campCentre == c.centre)) m.discard();
                people(lv, x); cd.camps.remove(c); cd.setDirty(); drop(lv, sitesAt(lv, at, 16)); sync(lv);
            };
            return j;
        }
        for (CrimeData.Shop sh : cd.shops) {
            if (!sh.type.equals("syndicate")) continue;
            BlockPos front = BlockPos.of(sh.front), c = front.offset(0, -1, -8);
            if (!near(lv, c.getX(), c.getZ(), 10)) continue;
            Job j = null;
            try { j = drawn(lv, "syndicate house at " + c.toShortString(), Shops.syndicate(lv, c, sh.nation), c.getY()); } catch (Exception ex) { bad("syndicate house", ex); }
            if (j == null) continue;
            Job x = j;
            j.finish = () -> { people(lv, x); cd.shops.remove(sh); cd.setDirty(); drop(lv, sitesAt(lv, c, 12)); sync(lv); };
            return j;
        }
        NetworkData nd = NetworkData.get(srv);
        for (NetworkData.Loc l : nd.locs) {
            if (!l.kind().equals("hideout") || !near(lv, l.pad().getX(), l.pad().getZ(), 16)) continue;
            Job j = null;
            try { j = drawn(lv, l.name() + " at " + l.pad().toShortString(), Ledger.hideoutDrawing(lv, l), l.pad().getY()); } catch (Exception ex) { bad(l.name(), ex); }
            if (j == null) continue;
            Job x = j;
            j.finish = () -> { people(lv, x); nd.remove(l); };   // also forgotten by everyone who knew it: the id may be used again
            return j;
        }
        return generated(lv);
    }

    private static void bad(String what, Exception ex) {
        if (SAID.add("bad " + what)) IndComplex.LOG.warn("keep-out: {} could not be looked at", what, ex);
    }

    /** /indc check landall: a stash house beside owned land is taken down; one with a player's filled chest stays. */
    public static void check(net.indcomplex.core.Checks.Report r) {
        ServerLevel lv = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld();
        List<int[]> land = List.of(new int[]{0, 0, 20, 20});
        r.check("keep-out: 200 blocks from the land's edge", within(land, new BoundingBox(215, 0, 0, 230, 0, 10), 200)
                && !within(land, new BoundingBox(222, 0, 0, 230, 0, 10), 200));
        r.check("keep-out: verdant oil plot's front is sale land", !net.indcomplex.map.NationMap.mapMode || near(lv, -7340, -1460, 8));
        BlockPos at = new BlockPos(lv.getSharedSpawnPos().getX() + 160, 150, lv.getSharedSpawnPos().getZ() + 160);
        for (int cx = (at.getX() >> 4) - 3; cx <= (at.getX() >> 4) + 3; cx++) for (int cz = (at.getZ() >> 4) - 3; cz <= (at.getZ() >> 4) + 3; cz++) lv.getChunk(cx, cz);
        Fac f = Fac.get("sol_negro");
        Plot p = Sites.drawing(lv, f, 1, at);
        java.util.Map<BlockPos, BlockState> built = new java.util.LinkedHashMap<>();
        for (Plot.Op o : p.ops) built.put(o.pos(), o.st());
        built.forEach((q, s) -> lv.setBlock(q, s, FLAGS));
        List<BlockPos> solid = built.keySet().stream().filter(q -> q.getY() > at.getY() && !built.get(q).isAir()).toList();
        Claim c = new Claim(Claim.Kind.DEED, -36_037);
        c.owner = java.util.UUID.randomUUID(); c.x0 = at.getX() + 80; c.z0 = at.getZ(); c.x1 = at.getX() + 100; c.z1 = at.getZ() + 20;
        PropertyData pd = PropertyData.get(lv);
        pd.deeds.add(c); ownedFor = null;
        BlockPos chest = at.above(1);
        try {
            BlockState was = lv.getBlockState(chest);
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), FLAGS);
            ((net.minecraft.world.Container) lv.getBlockEntity(chest)).setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
            r.check("keep-out: a house with a player's full chest stays", drawn(lv, "trial", p, at.getY()) == null);
            ((net.minecraft.world.Container) lv.getBlockEntity(chest)).clearContent();
            lv.setBlock(chest, was, FLAGS);
            Job j = drawn(lv, "trial stash house", p, at.getY());
            r.check("keep-out: a house near owned land is found (" + solid.size() + " blocks)", j != null && !solid.isEmpty());
            if (j != null) {
                j.finish = () -> { };
                job = j;
                for (int i = 0; i < 10_000 && job != null; i++) step(System.nanoTime() + BUDGET_NANOS);
                r.check("keep-out: it is taken down", solid.stream().allMatch(q -> !lv.getBlockState(q).is(built.get(q).getBlock())));
            }
            // a camp's loot chests are filled when it is built
            Plot camp = Camp.drawing(lv, at);
            for (Plot.Op o : camp.ops) lv.setBlock(o.pos(), o.st(), FLAGS);
            List<BlockPos> loot = new ArrayList<>();
            for (Plot.Op o : camp.ops) if (o.post() != null && o.st().is(Blocks.CHEST)) { o.post().accept(lv); loot.add(o.pos()); }
            Job k = drawn(lv, "trial camp", camp, at.getY());
            r.check("keep-out: a camp with its loot chests leaves (" + loot.size() + " chests)", k != null && !loot.isEmpty());
            if (k != null) {
                k.finish = () -> { };
                job = k;
                for (int i = 0; i < 10_000 && job != null; i++) step(System.nanoTime() + BUDGET_NANOS);
                r.check("keep-out: its filled chests stay with what is in them", loot.stream().allMatch(q ->
                        lv.getBlockEntity(q) instanceof net.minecraft.world.Container box && !box.isEmpty()));
            }
            for (BlockPos q : loot) if (lv.getBlockEntity(q) instanceof net.minecraft.world.Container box) box.clearContent();
            camp.ops.forEach(o -> lv.setBlock(o.pos(), Blocks.AIR.defaultBlockState(), FLAGS));
        } finally {
            job = null;
            pd.deeds.remove(c); ownedFor = null; SAID.clear();
            built.keySet().forEach(q -> lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS));
        }
    }

    /** A generated fence hideout in the chunks around a player. Once cleared nothing is left to take, so it is not picked again. */
    private static Job generated(ServerLevel lv) {
        Structure st = lv.registryAccess().registryOrThrow(Registries.STRUCTURE).get(net.indcomplex.core.Reg.id("fence_hideout"));
        if (st == null) return null;
        for (ServerPlayer p : lv.players()) {
            int px = p.getBlockX() >> 4, pz = p.getBlockZ() >> 4;
            for (int cx = px - 8; cx <= px + 8; cx++)
                for (int cz = pz - 8; cz <= pz + 8; cz++) {
                    var ch = lv.getChunkSource().getChunkNow(cx, cz);
                    if (ch == null) continue;
                    StructureStart s = ch.getStartForStructure(st);
                    if (s == null || !s.isValid()) continue;
                    BoundingBox all = s.getBoundingBox();
                    int m = net.indcomplex.core.Ground.MARGIN, by = all.minY() + 1;
                    Job j = cleared(lv, "fence hideout at " + all.minX() + " " + all.minZ(),
                            new BoundingBox(all.minX() + m, all.minY(), all.minZ() + m, all.maxX() - m, all.maxY(), all.maxZ() - m), by);
                    if (j == null || j.changes.size() < 40) continue;   // already gone
                    j.finish = () -> people(lv, j);
                    return j;
                }
        }
        return null;
    }
}
