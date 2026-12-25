/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.util.List;

/** Airline tickets: price and flight time by distance, and the in-flight experience (boarding, take-off, cruise, landing) for Travel's "flight" trips. */
public final class Flights {
    private Flights() {}

    public static int price(double dist) {
        return (int) (Math.round(Math.min(1800, Math.max(250, 150 + dist * 0.07)) / 5.0) * 5);
    }
    /** ticks from buying the ticket to touching down */
    public static int duration(double dist) {
        return (int) Math.min(800, Math.max(200, 180 + dist * 0.03));
    }

    /** called every tick by Travel for a flight; true = land now (the destination airport has to be built before the passengers arrive) */
    public static boolean tick(MinecraftServer sv, BlockPos dest, int t, int dur, List<ServerPlayer> ps) {
        boolean built = Airports.urgent(sv, dest);
        int left = dur - t;
        if (t == 1) for (ServerPlayer p : ps) {
            p.displayClientMessage(Component.literal("Boarding... fasten your seatbelt").withStyle(ChatFormatting.AQUA), true);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 1f, 1.2f);
        }
        if (t >= 20 && t % 40 == 0 && left > 60) for (ServerPlayer p : ps) {
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 6, false, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4, false, false, false));
        }
        if (t == 24) for (ServerPlayer p : ps) {
            p.displayClientMessage(Component.literal("Take-off: the engines spool up").withStyle(ChatFormatting.AQUA), true);
            p.playNotifySound(SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1f, 0.5f);
        }
        if (t > 60 && t % 100 == 0 && left > 100) for (ServerPlayer p : ps)
            p.displayClientMessage(Component.literal("Cruising at 10,400 m  -  " + Math.max(1, left / 20) + " s to go").withStyle(ChatFormatting.GRAY), true);
        if (left == 70) for (ServerPlayer p : ps) {
            p.displayClientMessage(Component.literal("Descending... landing in a moment").withStyle(ChatFormatting.AQUA), true);
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 90, 0, false, false, false));
        }
        if (t < dur) return false;
        if (!built && t < dur + 900) {   // wait (blind) for the destination airport to appear; give up after 45 s so nobody is stuck
            if (t % 40 == 0) for (ServerPlayer p : ps) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0, false, false, false));
            return false;
        }
        for (ServerPlayer p : ps) { p.removeEffect(MobEffects.BLINDNESS); p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN); p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1f); }
        return true;
    }
}
