/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.cargo.show;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.HashMap;
import java.util.Map;

/** The engines of a shown cargo plane: follows the drawing and ends with it. */
final class PlaneSound extends AbstractTickableSoundInstance {
    private static final Map<String, PlaneSound> ON = new HashMap<>();
    private final String key;
    private float power;
    private int idle;

    private PlaneSound(String key, boolean jet) {
        super(net.indcomplex.power.Power.TURBINE_LOOP.get(), SoundSource.NEUTRAL, RandomSource.create());
        this.key = key;
        looping = true;
        volume = 0.1f;
        pitch = jet ? 1.1f : 0.7f;
    }

    static void at(String key, boolean jet, double x, double y, double z, float power) {
        PlaneSound s = ON.get(key);
        if (s == null) {
            ON.put(key, s = new PlaneSound(key, jet));
            s.x = x; s.y = y; s.z = z;
            Minecraft.getInstance().getSoundManager().play(s);
        }
        s.x = x; s.y = y; s.z = z;
        s.power = power;
        s.idle = 0;
    }
    static void clear() { ON.clear(); }

    @Override
    public void tick() {
        if (++idle > 10) { ON.remove(key, this); stop(); return; }
        volume += (0.6f + 3.4f * power - volume) * 0.1f;   // above 1 it carries further than 16 blocks
    }
}
