/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.vehicles;

import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Engine loop that follows the vehicle; pitch and volume rise with speed (jets with throttle). */
public class VehicleEngineSound extends AbstractTickableSoundInstance {
    private final VehicleBase v;
    public VehicleEngineSound(VehicleBase v) {
        super(v.engineSound(), SoundSource.NEUTRAL, RandomSource.create());
        this.v = v; this.looping = true; this.delay = 0; this.volume = 0.35f; this.pitch = 0.7f; this.relative = false;
        this.x = v.getX(); this.y = v.getY(); this.z = v.getZ();
    }
    @Override public void tick() {
        if (v.isRemoved() || !v.flag(VehicleBase.F_ENGINE)) { stop(); return; }
        float f;
        if (v instanceof Fighter j) f = j.power() * 0.8f + (j.afterburner() ? 0.4f : 0);
        else if (v instanceof net.indcomplex.vehicles.Helicopter h) f = Mth.clamp(h.rotorSpeed / 50f, 0, 1);
        else f = (float) Mth.clamp(v.visSpeed / v.maxSpeed(), 0, 1.1);
        this.x = v.getX(); this.y = v.getY(); this.z = v.getZ();
        this.pitch = v.engineSoundPitch() * 0.6f + f * 0.9f;
        this.volume = 0.3f + f * 0.7f;
    }
}
