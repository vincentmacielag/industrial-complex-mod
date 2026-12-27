/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Faceted stealth fighter: weapons in an internal bay (4 missiles, doors open to fire), tagged "indcomplex_stealth" so radar/AA see it at x0.3 range. */
public class StealthJet extends Fighter {
    public static final String STEALTH_TAG = "indcomplex_stealth";
    private int bayTimer, bayOpen;
    private boolean queued;
    private LivingEntity queuedPilot;

    public StealthJet(EntityType<?> type, Level level) { super(type, level); addTag(STEALTH_TAG); }
    @Override public net.indcomplex.aircombat.JetSpec spec() {
        for (String tag : getTags()) if (tag.startsWith("indc_air:")) {
            net.indcomplex.aircombat.JetSpec s = net.indcomplex.aircombat.JetSpec.FLEET.get(tag.substring(9));
            if (s != null) return s;
        }
        return net.indcomplex.aircombat.JetSpec.STEALTH;
    }
    @Override public float maxHealth() { return 90; }
    @Override public float armor() { return 0.7f; }
    @Override public float modelScale() { return 2.6f; }
    @Override protected double[][] partSpec() { return new double[][]{{7.5, 1.6, 1.6}, {3.5, 2.6, 1.8}, {-0.5, 9.5, 1.3}, {-4.5, 2.6, 1.8}, {-8, 3.4, 1.8}}; }
    @Override public double cullRadius() { return 14.0; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Vehicles.STEALTH_ITEM.get();
    }
    @Override protected Vec3 seatOffset(int i) { return new Vec3(0, 0.22, 1.1); }

    @Override protected Vec3 missileOrigin(double side, Vec3 n) {
        Vec3 left = new Vec3(Math.cos(getYRot() * 0.017453292f), 0, Math.sin(getYRot() * 0.017453292f));
        return position().add(0, 0.9, 0).add(left.scale(side > 0 ? 0.45 : -0.45)).add(n.scale(1.0));
    }

    @Override public void devFire() { launchMissile(null); }
    @Override public void launchMissile(LivingEntity pilot) {
        if (missileCd > 0 || queued) return;
        if (missiles() <= 0 && pilot != null && !(pilot instanceof net.minecraft.world.entity.player.Player p && p.getAbilities().instabuild)) { super.launchMissile(pilot); return; }
        bayTimer = 50;
        if (bayOpen >= 12) super.launchMissile(pilot);
        else { queued = true; queuedPilot = pilot; }
    }

    @Override protected void serverTick() {
        super.serverTick();
        if (queued) bayTimer = Math.max(bayTimer, 30);
        if (bayTimer > 0) { bayTimer--; setFlag(F_DOORS, true); bayOpen++; }
        else { setFlag(F_DOORS, false); bayOpen = 0; }
        if (queued && bayOpen >= 12) { queued = false; LivingEntity p = queuedPilot; queuedPilot = null; if (!isRemoved()) super.launchMissile(p); }
    }
}
