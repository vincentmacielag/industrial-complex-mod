/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

public final class Dmg {
    private Dmg() {}

    public static final float VEHICLE_BLAST = 4.0f;
    public static final float PLAYER_BLAST = 1.5f;
    /** Player-fired vehicle-mounted guns (APC, helicopters, jet, tank coax, patrol boat, warship shells). */
    public static final float PLAYER_GUN = 1.5f;

    /** Blast point for a projectile that hit a block: pulled 0.4 off the face it hit. A blast centred exactly on a face is
     *  hidden from everything in front of it (vanilla's seen-percent rays end inside the block), so a missile landing
     *  under a tank did ~1 damage. */
    public static Vec3 off(net.minecraft.world.phys.HitResult hit, double d) {
        if (hit instanceof net.minecraft.world.phys.BlockHitResult bh && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            var n = bh.getDirection();
            return bh.getLocation().add(n.getStepX() * d, n.getStepY() * d, n.getStepZ() * d);
        }
        return hit.getLocation();
    }
    public static float gun(float base, boolean playerFired) { return playerFired ? base * PLAYER_GUN : base; }

    /** The entity whose health a hit lands on: a hull segment's parent, else the entity itself. */
    public static Entity root(Entity e) { return e instanceof PartEntity<?> p && p.getParent() != null ? p.getParent() : e; }

    public static boolean isVehicle(Entity e) {
        Entity r = root(e);
        return r instanceof net.indcomplex.vehicles.VehicleBase || r instanceof net.indcomplex.naval.ShipBase;
    }

    /** Vanilla blast damage to one entity (ExplosionDamageCalculator.getEntityDamageAmount), 0 when out of reach. */
    public static float raw(Explosion ex, Entity e) {
        float f = ex.radius() * 2.0f;
        Vec3 c = ex.center();
        double d0 = Math.sqrt(e.distanceToSqr(c)) / f;
        if (d0 > 1.0) return 0f;
        double d1 = (1.0 - d0) * Explosion.getSeenPercent(c, e);
        return (float) Math.max(0.0, (d1 * d1 + d1) / 2.0 * 7.0 * f + 1.0);
    }

    /** A vehicle takes a blast where it is nearest: the best of its body and all its hull segments. */
    public static float nearest(Explosion ex, Entity e, float vanilla) {
        Entity r = root(e);
        float best = Math.max(vanilla, r == e ? 0f : raw(ex, r));
        PartEntity<?>[] parts = r.isMultipartEntity() ? r.getParts() : null;
        if (parts != null) for (PartEntity<?> p : parts) if (p != null && p != e) best = Math.max(best, raw(ex, p));
        return best;
    }

    /** Per-blast state: who already took this blast, whether a player fired it, and who fired it. */
    public static final class Tracker {
        private final Set<Entity> hit = new HashSet<>();
        public final boolean playerFired;
        @Nullable private final Entity shooter;
        public Tracker(boolean playerFired) { this(playerFired, null); }
        public Tracker(boolean playerFired, @Nullable Entity shooter) { this.playerFired = playerFired; this.shooter = shooter; }
        /** false for the 2nd+ segment of a vehicle that already took this blast */
        public boolean once(Entity e) { return !isVehicle(e) || hit.add(root(e)); }
        /** Damage for e, given vanilla's figure for it. */
        public float amount(Explosion ex, Entity e, float vanilla) {
            if (isVehicle(e)) return nearest(ex, e, vanilla) * VEHICLE_BLAST;
            return playerFired && e != shooter ? vanilla * PLAYER_BLAST : vanilla;
        }
    }

    /** Explosion calculator with vanilla falloff and block rules (as Level.explode would pick) plus the multipliers above. */
    public static ExplosionDamageCalculator calc(@Nullable Entity source, @Nullable Entity shooter) {
        return calc(source, new Tracker(shooter instanceof Player, shooter));
    }

    public static ExplosionDamageCalculator calc(@Nullable Entity source, boolean playerFired) {
        return calc(source, new Tracker(playerFired));
    }

    private static ExplosionDamageCalculator calc(@Nullable Entity source, Tracker t) {
        if (source == null) return new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion ex, Entity e) { return super.shouldDamageEntity(ex, e) && t.once(e); }
            @Override public float getEntityDamageAmount(Explosion ex, Entity e) { return t.amount(ex, e, super.getEntityDamageAmount(ex, e)); }
        };
        return new net.minecraft.world.level.EntityBasedExplosionDamageCalculator(source) {
            @Override public boolean shouldDamageEntity(Explosion ex, Entity e) { return super.shouldDamageEntity(ex, e) && t.once(e); }
            @Override public float getEntityDamageAmount(Explosion ex, Entity e) { return t.amount(ex, e, super.getEntityDamageAmount(ex, e)); }
        };
    }
}
