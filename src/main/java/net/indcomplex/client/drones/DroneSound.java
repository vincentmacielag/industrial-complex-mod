/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.drones;

import net.indcomplex.drones.DroneEntity;
import net.indcomplex.drones.DroneType;
import net.indcomplex.drones.Drones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Looping rotor buzz (quads) / prop-plane drone (UAV). Volume and pitch follow thrust and speed. */
public class DroneSound extends AbstractTickableSoundInstance {
    private final DroneEntity d;
    private final DroneType t;
    public DroneSound(DroneEntity d) {
        super((d.droneType().fixedWing ? Drones.PROP : Drones.BUZZ).get(), SoundSource.NEUTRAL, RandomSource.create());
        this.d = d; this.t = d.droneType();
        this.looping = true; this.delay = 0; this.volume = 0.01f; this.pitch = 1f;
        this.x = d.getX(); this.y = d.getY(); this.z = d.getZ();
    }
    @Override public void tick() {
        if (d.isRemoved()) { stop(); return; }
        x = d.getX(); y = d.getY(); z = d.getZ();
        float th = d.thrust();
        boolean mine = DroneClient.drone == d;
        float base = d.isLanded() ? 0f : 0.22f + th * 0.5f;
        volume = base * (mine ? 0.55f : 1f) * (t == DroneType.FPV ? 1.15f : 1f);
        pitch = switch (t) {
            case QUAD -> 0.72f + th * 0.62f;
            case FPV -> 1.0f + th * 0.75f;
            case UAV -> 0.78f + (float) Mth.clamp(d.speedMs / 35.0, 0, 1.2) * 0.65f;
        };
        if (d.battery() <= 0.001f && !d.isLanded()) { volume *= 0.35f; pitch *= 0.8f; }
    }
}
