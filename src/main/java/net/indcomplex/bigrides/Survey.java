/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Port Authority's sea bed survey, done from the submarine: take it on with G, dive at three stations and hold G at
 * each. Paid once for all three, and only one paid survey each game day.
 */
public final class Survey {
    private Survey() {}

    public static final int STATIONS = 3, PAY = 600, SAMPLE_TICKS = 40, DEPTH = 4, REACH = 9, MIN_WATER = 6;
    private static final String KEY = "indcSurvey";

    private static CompoundTag data(ServerPlayer p) {
        CompoundTag all = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, all);
        CompoundTag t = all.getCompound(KEY);
        all.put(KEY, t);
        return t;
    }

    public static boolean active(ServerPlayer p) { return data(p).contains("X"); }

    /** water deep enough to work in, 40 to 90 blocks from here, in chunks that are already loaded */
    static BlockPos station(ServerLevel lv, double x, double z, RandomSource rnd) {
        for (int i = 0; i < 60; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = 40 + rnd.nextInt(51);
            int sx = (int) Math.floor(x + Math.cos(a) * d), sz = (int) Math.floor(z + Math.sin(a) * d);
            if (!lv.hasChunk(sx >> 4, sz >> 4)) continue;
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(sx, lv.getHeight(Heightmap.Types.WORLD_SURFACE, sx, sz) - 1, sz);
            int deep = 0;
            while (deep < MIN_WATER && lv.getFluidState(q).is(FluidTags.WATER)) { deep++; q.move(0, -1, 0); }
            if (deep >= MIN_WATER) return new BlockPos(sx, q.getY() + MIN_WATER, sz);
        }
        return null;
    }

    /** G pressed away from any wreck with no survey running */
    static String take(ServerLevel lv, ServerPlayer p, double x, double z) {
        if (!Bigrides.on()) return null;
        CompoundTag t = data(p);
        long day = lv.getServer().overworld().getGameTime() / 24000;
        if (t.contains("PaidDay") && t.getLong("PaidDay") == day) return "Port Authority has no more survey work today.";
        BlockPos s = station(lv, x, z, lv.random);
        if (s == null) return "No deep water near enough for a survey. Try farther out and press G.";
        t.putInt("X", s.getX()); t.putInt("Z", s.getZ()); t.putInt("Done", 0); t.putInt("Held", 0);
        return "Port Authority survey: " + STATIONS + " stations, $" + PAY + ". Station 1 is on your sonar.";
    }

    /** one tick of holding G; returns what to show, or null when not at the station */
    static String sample(ServerLevel lv, ServerPlayer p, double x, double z, double under) {
        CompoundTag t = data(p);
        if (!t.contains("X") || Math.hypot(t.getInt("X") + 0.5 - x, t.getInt("Z") + 0.5 - z) > REACH) return null;
        if (!(under >= DEPTH)) return "Dive: take the sample at least " + DEPTH + " m down (F).";
        int held = t.getInt("Held") + 1;
        t.putInt("Held", held);
        if (held < SAMPLE_TICKS) return "Sampling " + held * 100 / SAMPLE_TICKS + "%";
        lv.playSound(null, x, p.getY(), z, SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1f, 1.4f);
        t.putInt("Held", 0);
        int done = t.getInt("Done") + 1;
        t.putInt("Done", done);
        if (done >= STATIONS) {
            t.remove("X"); t.remove("Z");
            t.putLong("PaidDay", lv.getServer().overworld().getGameTime() / 24000);
            Bank.deposit(p, PAY, "Port Authority survey");
            p.sendSystemMessage(Component.literal("Survey finished: Port Authority paid $" + PAY + "."));
            return "Survey done.";
        }
        BlockPos s = station(lv, x, z, lv.random);
        // with no new deep water in range the next sample is taken here
        if (s != null) { t.putInt("X", s.getX()); t.putInt("Z", s.getZ()); }
        return "Station " + done + " of " + STATIONS + " sampled.";
    }

    /** the sonar line for the station, or null with no survey running */
    static String sonar(ServerPlayer p, double x, double z) {
        CompoundTag t = data(p);
        if (!t.contains("X")) return null;
        double dx = t.getInt("X") + 0.5 - x, dz = t.getInt("Z") + 0.5 - z, d = Math.hypot(dx, dz);
        return d <= REACH ? "Survey station here: dive and hold G" : "Survey station " + (t.getInt("Done") + 1) + ": " + Math.round(d) + " m " + Wrecks.compass(dx, dz);
    }
}
