/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.map;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

public final class MapHeightFunction implements DensityFunction.SimpleFunction {
    public static final MapHeightFunction INSTANCE = new MapHeightFunction();
    public static final KeyDispatchDataCodec<MapHeightFunction> KEY = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));
    private MapHeightFunction() {}

    @Override public double compute(FunctionContext c) {
        double h = NationMap.get().heightAt(c.blockX(), c.blockZ()) + net.indcomplex.world.FreshLand.seamOffset(c.blockX(), c.blockZ());
        return (h - c.blockY()) * (1.0 / 16.0);
    }
    @Override public double minValue() { return -40; }
    @Override public double maxValue() { return 40; }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return KEY; }
}
