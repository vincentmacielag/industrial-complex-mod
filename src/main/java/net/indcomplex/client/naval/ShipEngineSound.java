/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.naval;

import net.indcomplex.core.ModSounds;
import net.indcomplex.naval.ShipBase;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Engine loop that follows the ship: pitch and volume rise with speed. */
public class ShipEngineSound extends AbstractTickableSoundInstance {
    private final ShipBase ship;
    public ShipEngineSound(ShipBase ship) {
        super(ModSounds.BOAT_ENGINE_LOOP.get(), SoundSource.NEUTRAL, RandomSource.create());
        this.ship = ship; this.looping = true; this.delay = 0; this.volume = 0.4f; this.pitch = 0.7f; this.relative = false;
        this.x = ship.getX(); this.y = ship.getY(); this.z = ship.getZ();
    }
    @Override public void tick() {
        if (ship.isRemoved() || ship.getControllingPassenger() == null) { stop(); return; }
        float f = (float) Mth.clamp(ship.visSpeed / ship.maxSpeed(), 0, 1.1);
        this.x = ship.getX(); this.y = ship.getY(); this.z = ship.getZ();
        this.pitch = 0.6f + f * 0.95f;
        this.volume = 0.35f + f * 0.65f;
    }
}
