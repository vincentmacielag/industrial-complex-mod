/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class ModSounds {
    private ModSounds() {}
    public static final DeferredHolder<SoundEvent, SoundEvent>
            SPINDLE_LOOP = Reg.sound("spindle_loop"), LASER_LOOP = Reg.sound("laser_loop"), CUT_CHATTER = Reg.sound("cut_chatter"),
            GUN_PISTOL = Reg.sound("gun_pistol"), GUN_RIFLE = Reg.sound("gun_rifle"), GUN_SHOTGUN = Reg.sound("gun_shotgun"),
            GUN_RAIL = Reg.sound("gun_rail"), RELOAD = Reg.sound("reload"), MISSILE_LAUNCH = Reg.sound("missile_launch"),
            ROCKET_LAUNCH = Reg.sound("rocket_launch"), EXPLOSION_BIG = Reg.sound("explosion_big"), CASH_REGISTER = Reg.sound("cash_register"),
            CONTRACT_WIN = Reg.sound("contract_win"), MACHINE_DONE = Reg.sound("machine_done"), BOAT_ENGINE_LOOP = Reg.sound("boat_engine_loop"),
            SHIP_HORN = Reg.sound("ship_horn");
    public static void init() {}
}
