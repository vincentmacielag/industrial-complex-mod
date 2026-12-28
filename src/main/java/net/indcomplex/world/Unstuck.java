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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class Unstuck {
    private Unstuck() {}

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent ev) {
        if (!ev.getSource().is(DamageTypes.IN_WALL)) return;
        LivingEntity e = ev.getEntity();
        if (e.level().isClientSide || !person(e)) return;
        ev.setCanceled(true);
        // a rider's place is its seat: the vehicle puts it back the next tick, so a step out never sticks (cash truck crew with the cab against a wall)
        if (e.isPassenger()) return;
        if (e.tickCount % 20 != 0 || !(e.level() instanceof ServerLevel lv)) return;
        // a hired guard stays where posted; hired workers trapped inside a wall/glass pane step 1-3 blocks to the nearest clear floor
        if (e instanceof IndustrialNpc n && n.isHired()) {
            freeNear(e, 3);
            return;
        }
        if (e instanceof net.indcomplex.security.SecurityGuard g && g.getOwnerId() != null || SafeSwap.owner(lv, new BoundingBox(e.blockPosition())) != null) return;
        BlockPos from = e.blockPosition();
        if (free(e)) IndComplex.LOG.info("unstuck: {} stood in {} at {}, now at {}", e.getName().getString(), e.level().getBlockState(BlockPos.containing(from.getX() + 0.5, from.getY() + 1.6, from.getZ() + 0.5)).getBlock().getDescriptionId(), from.toShortString(), e.blockPosition().toShortString());
    }

    private static boolean inSite(int[] site, BlockPos p) {
        return site.length == 4 && p.getX() >= site[0] && p.getX() <= site[2] && p.getZ() >= site[1] && p.getZ() <= site[3];
    }

    private static boolean wallBlock(Level lv, BlockPos p) {
        if (!lv.isLoaded(p)) return true;
        BlockState bs = lv.getBlockState(p);
        var sh = bs.getCollisionShape(lv, p);
        return !sh.isEmpty() && (sh.max(Direction.Axis.Y) > 0.5 || thinWall(bs.getBlock()));
    }

    private static boolean clearStep(Level lv, BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        int max = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (max <= 1) {
            if (Math.abs(dx) == 1 && Math.abs(dz) == 1) {
                BlockPos a = new BlockPos(from.getX() + dx, to.getY(), from.getZ());
                BlockPos b = new BlockPos(from.getX(), to.getY(), from.getZ() + dz);
                if ((wallBlock(lv, a) || wallBlock(lv, a.above())) && (wallBlock(lv, b) || wallBlock(lv, b.above()))) return false;
            }
            return true;
        }
        int steps = max * 2;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            BlockPos mid = BlockPos.containing(from.getX() + 0.5 + dx * t, from.getY() + 0.5 + dy * t, from.getZ() + 0.5 + dz * t);
            if (mid.equals(from) || mid.equals(to)) continue;
            if (wallBlock(lv, mid) || wallBlock(lv, mid.above())) return false;
        }
        return true;
    }

    /** Steps a wedged/stacked worker cleanly onto the nearest clear floor cell within maxR blocks. */
    public static boolean freeNear(Entity e, int maxR) {
        Level lv = e.level();
        BlockPos at = e.blockPosition();
        boolean sky = lv.canSeeSky(at);
        int[] fabSite = new int[0];
        boolean keepInSite = false;
        BlockPos anchor = at;
        if (e instanceof IndustrialNpc npc) {
            fabSite = npc.getPersistentData().getIntArray("FabSite");
            BlockPos home = npc.homePos();
            boolean hasHome = home != null && !home.equals(BlockPos.ZERO);
            if (hasHome) anchor = home;
            boolean atInside = inSite(fabSite, at);
            keepInSite = fabSite.length == 4 && (atInside || (hasHome && inSite(fabSite, home)));
        }
        record Cand(BlockPos pos, boolean siteOk, boolean skyOk, boolean clearOk, double anchorDist, int yDiff, double atDist) {}
        List<Cand> cands = new ArrayList<>();
        for (int r = 1; r <= maxR; r++) {
            for (int dy : new int[]{0, -1, 1}) {
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    BlockPos p = at.offset(dx, dy, dz);
                    if (!canStep(e, p)) continue;
                    boolean siteOk = !keepInSite || inSite(fabSite, p);
                    boolean pSky = lv.canSeeSky(p);
                    boolean skyOk = pSky == sky;
                    boolean clearOk = clearStep(lv, at, p);
                    // Never pop an indoor worker through an exterior wall
                    if (e instanceof IndustrialNpc && !sky && pSky && (!clearOk || !siteOk)) continue;
                    if (keepInSite && !siteOk && !clearOk) continue;
                    cands.add(new Cand(p, siteOk, skyOk, clearOk, p.distSqr(anchor), Math.abs(dy), p.distSqr(at)));
                }
            }
        }
        if (cands.isEmpty()) return false;
        cands.sort(Comparator.comparing((Cand c) -> !c.siteOk)
                .thenComparing(c -> !c.skyOk)
                .thenComparing(c -> !c.clearOk)
                .thenComparingDouble(c -> c.anchorDist)
                .thenComparingInt(c -> c.yDiff)
                .thenComparingDouble(c -> c.atDist));
        BlockPos best = cands.get(0).pos;
        e.teleportTo(best.getX() + 0.5, best.getY(), best.getZ() + 0.5);
        return true;
    }

    private static boolean person(LivingEntity e) {
        return e instanceof net.indcomplex.factions.Soldier s && !s.raider() || e instanceof net.indcomplex.townlife.TownNpc || e instanceof IndustrialNpc
                || e instanceof net.indcomplex.law.PoliceOfficer || e instanceof net.indcomplex.security.SecurityGuard;
    }

    /** To the nearest spot with room and a floor: three blocks around on this level, else straight up, else further out. false = none, stays where it is. */
    public static boolean free(Entity e) {
        BlockPos at = e.blockPosition();
        for (int r = 1; r <= 3; r++) for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, 0, -r), at.offset(r, 1, r))) if (step(e, p)) return true;
        for (int up = 1; up <= 16; up++) if (step(e, at.above(up))) return true;
        for (int r = 4; r <= 12; r++) for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, 0, -r), at.offset(r, 1, r))) if (step(e, p)) return true;
        return false;
    }

    private static boolean thinWall(net.minecraft.world.level.block.Block b) {
        return b instanceof net.minecraft.world.level.block.WallBlock
                || b instanceof net.minecraft.world.level.block.FenceBlock
                || b instanceof net.minecraft.world.level.block.IronBarsBlock
                || b instanceof net.minecraft.world.level.block.DoorBlock;
    }

    private static boolean canStep(Entity e, BlockPos p) {
        Level lv = e.level();
        if (!lv.isLoaded(p)) return false;
        var below = lv.getBlockState(p.below());
        if (thinWall(below.getBlock()) || thinWall(lv.getBlockState(p).getBlock()) || thinWall(lv.getBlockState(p.above()).getBlock())) return false;
        if (!net.minecraft.world.level.block.Block.isFaceFull(below.getCollisionShape(lv, p.below()), Direction.UP)) return false;
        AABB there = e.getBoundingBox().move(p.getX() + 0.5 - e.getX(), p.getY() - e.getY(), p.getZ() + 0.5 - e.getZ());
        return lv.noCollision(e, there.deflate(0.05));
    }

    private static boolean step(Entity e, BlockPos p) {
        if (!canStep(e, p)) return false;
        e.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return true;
    }
}
