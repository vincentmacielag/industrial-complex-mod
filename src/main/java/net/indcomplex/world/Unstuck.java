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
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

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
        // a hired worker or guard, and anybody on sold land, stays where the player put them
        if (e instanceof IndustrialNpc n && n.isHired() || e instanceof net.indcomplex.security.SecurityGuard g && g.getOwnerId() != null || SafeSwap.owner(lv, new BoundingBox(e.blockPosition())) != null) return;
        BlockPos from = e.blockPosition();
        if (free(e)) IndComplex.LOG.info("unstuck: {} stood in {} at {}, now at {}", e.getName().getString(), e.level().getBlockState(BlockPos.containing(from.getX() + 0.5, from.getY() + 1.6, from.getZ() + 0.5)).getBlock().getDescriptionId(), from.toShortString(), e.blockPosition().toShortString());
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

    private static boolean step(Entity e, BlockPos p) {
        Level lv = e.level();
        if (!lv.isLoaded(p)) return false;
        AABB there = e.getBoundingBox().move(p.getX() + 0.5 - e.getX(), p.getY() - e.getY(), p.getZ() + 0.5 - e.getZ());
        if (!lv.noCollision(e, there.deflate(0.05)) || lv.getBlockState(p.below()).getCollisionShape(lv, p.below()).isEmpty()) return false;
        e.teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return true;
    }
}
