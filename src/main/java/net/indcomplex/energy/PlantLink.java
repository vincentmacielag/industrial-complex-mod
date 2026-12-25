/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class PlantLink {
    private PlantLink() {}

    /** key = unique, stable id ("nuclear@ostrand"), desk = the cell of the buyer behind the reception counter. */
    public record Plant(String key, String nation, PlantType type, BlockPos center, BlockPos desk) {}

    public static volatile Function<ServerLevel, List<Plant>> allImpl = l -> List.of();
    public static volatile BiFunction<ServerLevel, Plant, Boolean> runningImpl = (l, p) -> true;
    public static volatile BiFunction<ServerLevel, Plant, List<String>> brokenImpl = (l, p) -> List.of();
    /** (level, plant, partId, size) */
    public static volatile Delivered deliveredImpl = (l, p, id, size) -> {};
    public interface Delivered { void on(ServerLevel level, Plant plant, String partId, int size); }

    public static volatile Consumer<ServerPlayer> openDesk = p -> {};

    public static List<Plant> all(ServerLevel level) { return allImpl.apply(level); }

    /** Nearest plant whose centre is within range blocks (horizontal) of pos, or null. */
    public static Plant near(ServerLevel level, BlockPos pos, int range) {
        Plant best = null; double bd = (double) range * range;
        for (Plant p : all(level)) {
            double dx = p.center().getX() - pos.getX(), dz = p.center().getZ() - pos.getZ(), d = dx * dx + dz * dz;
            if (d <= bd) { bd = d; best = p; }
        }
        return best;
    }

    /** A part was delivered: it becomes visible at the plant (and an old one leaves) and a broken need of that kind is cleared. */
    public static void delivered(ServerLevel level, Plant plant, String partId, int size) { deliveredImpl.on(level, plant, partId, size); }

    /** false while the plant is shut down (damaged or without a vital part): its country has a blackout then. Needs a ServerLevel to look up; overworld is used. */
    public static boolean running(ServerLevel level, Plant plant) { return runningImpl.apply(level, plant); }
    /** Same, for callers without a level at hand (uses the server overworld that PlantSites remembers). */
    public static volatile java.util.function.Predicate<Plant> runningNoLevel = p -> true;
    public static boolean running(Plant plant) { return runningNoLevel.test(plant); }

    /** Part ids this plant urgently needs (empty = healthy). */
    public static List<String> broken(ServerLevel level, Plant plant) { return brokenImpl.apply(level, plant); }
    public static volatile java.util.function.Function<Plant, List<String>> brokenNoLevel = p -> List.of();
    public static List<String> broken(Plant plant) { return brokenNoLevel.apply(plant); }
}
