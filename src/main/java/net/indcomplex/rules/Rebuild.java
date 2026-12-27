/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.rules;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Public buildings (spawn town, spawn casino, banks and casinos, capitals, nation towns, police stations) put themselves back together.
 * Blocks blown up or broken inside those zones are remembered (state + block entity) and restored a few at a time, bottom up, after the delay.
 * They never drop items (a chest's contents live in the saved copy), never go on top of a living thing, never over something a player put there.
 */
public final class Rebuild {
    private Rebuild() {}
    static final int PER_PASS = 24;
    /** Time my own rebuild pass took (microseconds): worst, total, count. Shown by /indcrules status. */
    static long maxUs, sumUs, runs, slow, tSet, tBe, tFx;

    // ------------------------------------------------------------------ zones
    private static final List<int[]> ZONES = new ArrayList<>();
    static long zonesAt = -1_000_000;

    static List<int[]> zones(ServerLevel ow) {
        long now = ow.getGameTime();
        if (now - zonesAt < 600 && now >= zonesAt) return ZONES;
        zonesAt = now;
        List<int[]> z = new ArrayList<>();
        try {
            MinecraftServer srv = ow.getServer();
            for (var s : net.indcomplex.factions.FactionData.get(ow).sites) {
                int half = siteSide(s.capital(), s.name()) / 2 + 8;
                z.add(new int[]{s.x() - half, s.y() - 8, s.z() - half, s.x() + half, s.y() + 110, s.z() + half});
            }
            try {
                for (var s : net.indcomplex.military.MilData.get(ow).sites) {
                    int half = Math.max(s.w, s.d) / 2 + 12;
                    z.add(new int[]{s.center.getX() - half, s.center.getY() - 8, s.center.getZ() - half, s.center.getX() + half, s.center.getY() + 60, s.center.getZ() + half});
                }
            } catch (Throwable ignored) { }
            for (long l : RulesData.get(ow).extraZones) {
                BlockPos c = BlockPos.of(l); int half = (int) (RulesData.get(ow).extraHalf.getOrDefault(l, 60)) + 8;
                z.add(new int[]{c.getX() - half, c.getY() - 8, c.getZ() - half, c.getX() + half, c.getY() + 110, c.getZ() + half});
            }
            for (var s : net.indcomplex.heists.HeistData.get(srv).sites) {
                var b = s.box();
                z.add(new int[]{b.minX(), Math.max(b.minY(), s.pos().getY() - 8), b.minZ(), b.maxX(), Math.min(b.maxY(), s.pos().getY() + 80), b.maxZ()});
            }
            var cd = net.indcomplex.casino.CasinoData.get(srv);
            if (cd.built) z.add(new int[]{cd.bx - 66, cd.by - 8, cd.bz - 50, cd.bx + 54, cd.by + 60, cd.bz + 50});
            var wd = net.indcomplex.world.WorldData.get(ow);
            if (wd.townBuilt) { BlockPos c = wd.townCenter; z.add(new int[]{c.getX() - 270, c.getY() - 8, c.getZ() - 215, c.getX() + 385, c.getY() + 90, c.getZ() + 155}); }
            for (var st : net.indcomplex.law.LawData.get(srv).stations) {
                if (st.temp || st.front == null) continue;
                BlockPos f = st.front;
                z.add(new int[]{f.getX() - 28, f.getY() - 8, f.getZ() - 28, f.getX() + 28, f.getY() + 40, f.getZ() + 28});
            }
        } catch (Throwable t) { IndComplex.LOG.warn("rules: zone list failed", t); }
        ZONES.clear(); ZONES.addAll(z);
        return ZONES;
    }

    /** Side length of a nation site by kind (read from the shared Hooks.siteSizes plan, with the plan's numbers as fallback). */
    static int siteSide(boolean capital, String name) {
        String n = name == null ? "" : name.toLowerCase();
        String k = capital ? "capital" : n.contains("outpost") ? "outpost" : n.contains("colony") ? "colony" : n.contains("hamlet") ? "hamlet"
                : n.contains("insurgent") && n.contains("city") ? "insurgent_city" : n.contains("insurgent") || n.contains("camp") ? "insurgent_camp" : n.contains("village") ? "insurgent_village" : "town";
        int fb = switch (k) { case "capital" -> 208; case "outpost" -> 52; case "colony" -> 128; case "hamlet" -> 56; case "insurgent_city" -> 176; case "insurgent_camp", "insurgent_village" -> 64; default -> 104; };
        Integer v = net.indcomplex.core.Hooks.siteSizes.get(k);
        return Math.max(v == null ? fb : v, fb);
    }

    /** Ground level of the zone a block is in (stone and ore deep below it, the bottom 3 layers of the zone, is the land and is never rebuilt; above it, stone is part of the building/hill cut). */
    static int floorOf(ServerLevel ow, BlockPos p) {
        int f = Integer.MAX_VALUE;
        for (int[] b : zones(ow)) if (p.getX() >= b[0] && p.getX() <= b[3] && p.getZ() >= b[2] && p.getZ() <= b[5] && p.getY() >= b[1] && p.getY() <= b[4]) f = Math.min(f, b[1] + 3);
        return f;
    }

    static boolean inZone(ServerLevel ow, BlockPos p) {
        for (int[] b : zones(ow)) if (p.getX() >= b[0] && p.getX() <= b[3] && p.getZ() >= b[2] && p.getZ() <= b[5] && p.getY() >= b[1] && p.getY() <= b[4]) return true;
        return false;
    }

    /** Bedrock-ish ground: stone and ores are the land under the buildings, so digging there is never rebuilt. (Lawns, planters, trees are decor and are.) */
    static boolean natural(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
                || s.is(BlockTags.GOLD_ORES) || s.is(Blocks.BEDROCK);
    }

    /** Ore belongs to whoever digs it, everywhere: it drops as usual and is never put back. */
    static boolean ore(BlockState s) { return s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES); }

    /** A lot, deed or extension that a player has bought. */
    static boolean ownLot(ServerLevel ow, BlockPos p) {
        var c = net.indcomplex.property.PropertyData.get(ow).claimAt(p.getX(), p.getZ());
        return c != null && c.owner != null;
    }

    /** Plain ground inside a town: it grows back, but whoever digs it still gets the item. */
    static boolean ground(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BADLANDS_TERRACOTTA)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    // ------------------------------------------------------------------ capture
    public static boolean capture(ServerLevel sl, RulesData d, BlockPos p) {
        BlockState st = net.indcomplex.sentry.GunRoom.repaired(sl.getBlockState(p));
        // 043: a cell of a gun turret is the turret: a player's own drops, a public one is saved and taken away whole
        if (st.getBlock() instanceof net.indcomplex.sentry.GunPart) {
            BlockPos home = net.indcomplex.sentry.GunPart.home(sl, p);
            if (home.equals(p) || ownLot(sl, home) || !capture(sl, d, home)) return false;
            silentRemove(sl, home);
            return true;
        }
        if (st.isAir() || !st.getFluidState().isEmpty() && st.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || ore(st) || natural(st) && p.getY() < floorOf(sl, p)) return false;
        if (d.placed.remove(p.asLong())) { if (st.hasProperty(HALF)) d.placed.remove((lower(st) ? p.above() : p.below()).asLong()); d.setDirty(); return false; }
        BlockEntity be = sl.getBlockEntity(p);
        // a machine comes back empty: what it holds drops once, here, so nothing is doubled and nothing goes with a dropped repair
        List<net.minecraft.world.item.ItemStack> held = be instanceof net.indcomplex.machine.KeepsMaterial k ? k.takeContents() : List.of();
        CompoundTag tag = be != null ? be.saveWithFullMetadata(sl.registryAccess()) : null;
        boolean added = d.add(p.asLong(), st, tag, sl.getGameTime() + RulesConfig.rebuildTicks());
        for (var s : held) net.minecraft.world.Containers.dropItemStack(sl, p.getX() + .5, p.getY() + .5, p.getZ() + .5, s);
        return added;
    }

    static void silentRemove(ServerLevel sl, BlockPos p) {
        BlockEntity be = sl.getBlockEntity(p);
        if (be instanceof net.indcomplex.machine.MachinePartBlockEntity || be instanceof net.indcomplex.energy.parts.ShowpieceBE) Clearable.tryClear(be);
        // contents live in the saved copy: with the block entity gone first, onRemove has nothing to drop (tanks and other private lists were doubled)
        else if (be != null) sl.removeBlockEntity(p);
        BlockState fl = sl.getFluidState(p).createLegacyBlock();
        sl.setBlock(p, fl.isAir() ? Blocks.AIR.defaultBlockState() : fl, 2 | 16 | 32);
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Rebuild::onDetonate);
        NeoForge.EVENT_BUS.addListener(Rebuild::onBreak);
        NeoForge.EVENT_BUS.addListener(Rebuild::onPlace);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 10 == 3) { long t0 = System.nanoTime(); int n = tick(e.getServer()); long us = (System.nanoTime() - t0) / 1000; if (us > maxUs) maxUs = us; sumUs += us; runs++; if (us > 30000) { slow++; IndComplex.LOG.info("rules: slow rebuild pass {} ms ({} blocks, {} waiting; setBlock {} ms, block entities {} ms, effects {} ms so far)", us / 1000, n, pending(e.getServer()), tSet / 1000000, tBe / 1000000, tFx / 1000000); } } });
    }

    static void onDetonate(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD || !RulesConfig.rebuild()) return;
        List<BlockPos> list = e.getAffectedBlocks();
        if (list.isEmpty() || zones(sl).isEmpty()) return;
        long t0 = System.nanoTime();
        RulesData d = RulesData.get(sl);
        int n = 0;
        for (Iterator<BlockPos> it = list.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            if (!inZone(sl, p) || ownLot(sl, p)) continue;   // a bought lot is never taken apart here
            if (capture(sl, d, p.immutable())) {
                it.remove(); silentRemove(sl, p); n++;
                if (n % 6 == 0) sl.sendParticles(ParticleTypes.POOF, p.getX() + .5, p.getY() + .5, p.getZ() + .5, 2, .3, .3, .3, .02);
            }
        }
        if (n > 0) IndComplex.LOG.info("rules: {} public blocks blown away, they come back in {} min (handled in {} ms)", n, RulesConfig.REBUILD_MIN.get(), (System.nanoTime() - t0) / 1000000);
    }

    static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD || !RulesConfig.rebuild()) return;
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return;
        BlockPos pos = e.getPos();
        if (e.isCanceled() || !inZone(sl, pos) || ownLot(sl, pos)) return;   // on a bought lot only members get this far (Protection): their building, their items
        BlockState st = e.getState();
        if (capture(sl, RulesData.get(sl), pos.immutable())) {
            e.setCanceled(true);
            sl.levelEvent(2001, pos, Block.getId(st));
            silentRemove(sl, pos);
            net.minecraft.world.item.ItemStack tool = p.getMainHandItem(), was = tool.copy();
            tool.mineBlock(sl, st, pos, p);   // tools wear as usual
            if (ground(st)) { if (p.hasCorrectToolForDrops(st, sl, pos) || was.isCorrectToolForDrops(st)) Block.dropResources(st, sl, pos, null, p, was); }
            else p.displayClientMessage(net.minecraft.network.chat.Component.literal("Town property: it drops nothing and gets repaired in " + RulesConfig.REBUILD_MIN.get() + " min."), true);
        }
    }

    private static final net.minecraft.world.level.block.state.properties.EnumProperty<net.minecraft.world.level.block.state.properties.DoubleBlockHalf> HALF = net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
    private static boolean lower(BlockState s) { return s.hasProperty(HALF) && s.getValue(HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER; }

    static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD || !(e.getEntity() instanceof ServerPlayer p) || p.isCreative()) return;
        if (!inZone(sl, e.getPos())) return;
        RulesData d = RulesData.get(sl);
        if (d.placed.size() < RulesData.MAX_PLACED) { d.placed.add(e.getPos().asLong()); if (lower(e.getPlacedBlock())) d.placed.add(e.getPos().above().asLong()); d.setDirty(); }
        d.byPos.computeIfPresent(e.getPos().asLong(), (k, en) -> { d.entries.remove(en); d.setDirty(); return null; });   // they built over the gap: that is theirs now
    }

    // ------------------------------------------------------------------ restore
    static int pending(MinecraftServer srv) { return RulesData.get(srv.overworld()).entries.size(); }

    static void makeAllDue(MinecraftServer srv) {
        ServerLevel ow = srv.overworld(); RulesData d = RulesData.get(ow);
        long now = ow.getGameTime();
        for (RulesData.Entry e : d.entries) e.due = Math.min(e.due, now);
        d.setDirty();
    }

    /** Move someone out of a cell that is about to be filled: the first free, standable 2-high spot above it (up to 64 up, through the restored roof if need be). */
    static boolean lift(ServerLevel ow, LivingEntity le, BlockPos p) {
        for (int dy = 1; dy <= 64; dy++) {
            double y = p.getY() + dy;
            AABB box = le.getBoundingBox().move(0, y - le.getBoundingBox().minY, 0);
            if (!ow.noCollision(le, box)) continue;
            if (dy > 1 && !ow.getBlockState(BlockPos.containing(le.getX(), y - 0.5, le.getZ())).blocksMotion()) continue;   // dy 1 = on top of the block we are about to place
            if (le instanceof net.minecraft.server.level.ServerPlayer sp) sp.teleportTo(ow, le.getX(), y, le.getZ(), le.getYRot(), le.getXRot());
            else le.teleportTo(le.getX(), y, le.getZ());
            return true;
        }
        return false;
    }

    static int tick(MinecraftServer srv) {
        ServerLevel ow = srv.overworld();
        RulesData d = RulesData.get(ow);
        if (d.entries.isEmpty()) return 0;
        long now = ow.getGameTime();
        List<RulesData.Entry> due = new ArrayList<>();
        for (RulesData.Entry e : d.entries) if (e.due <= now) due.add(e);
        if (due.isEmpty()) return 0;
        due.sort(Comparator.<RulesData.Entry>comparingInt(e -> BlockPos.getY(e.pos)).thenComparingLong(e -> e.pos));
        int done = 0, looked = 0;
        BlockPos first = null;
        long budgetEnd = System.nanoTime() + 6_000_000L;   // never spend more than ~6 ms of one tick here
        for (RulesData.Entry e : due) {
            if (done >= PER_PASS || ++looked > PER_PASS * 6) break;
            if (looked > 1 && System.nanoTime() > budgetEnd) break;
            BlockPos p = BlockPos.of(e.pos);
            if (!net.indcomplex.core.ChunkGate.has(ow, p)) continue;
            if (ownLot(ow, p)) { d.remove(e); continue; }   // the owner took it out: it stays out
            BlockState cur = ow.getBlockState(p);
            if (cur == e.state) { d.remove(e); continue; }
            if (!(cur.isAir() || cur.canBeReplaced() || !cur.getFluidState().isEmpty())) { d.remove(e); continue; }   // something solid stands there now: not ours
            if (e.state.blocksMotion()) {
                List<LivingEntity> in = ow.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(0.05));
                if (!in.isEmpty()) {
                    // someone stands where the block goes (a guard or player in the crater): lift them one block, never bury them
                    boolean lifted = true;
                    for (LivingEntity le : in) if (!lift(ow, le, p)) lifted = false;
                    if (!lifted) { e.due = now + 100; continue; }
                }
            }
            long q0 = System.nanoTime();
            ow.setBlock(p, e.state, 2 | 16);
            tSet += System.nanoTime() - q0; q0 = System.nanoTime();
            if (e.be != null) {
                BlockEntity be = ow.getBlockEntity(p);
                if (be != null) { try { be.loadWithComponents(e.be, ow.registryAccess()); be.setChanged(); } catch (Exception ex) { IndComplex.LOG.warn("rules: block entity restore failed at {}", p); } }
            }
            tBe += System.nanoTime() - q0; q0 = System.nanoTime();
            ow.sendParticles(ParticleTypes.CLOUD, p.getX() + .5, p.getY() + .5, p.getZ() + .5, 1, .25, .25, .25, .005);
            tFx += System.nanoTime() - q0;
            if (first == null) first = p;
            d.remove(e);
            done++;
        }
        if (first != null) ow.playSound(null, first, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.5f, 0.9f);
        return done;
    }
}
