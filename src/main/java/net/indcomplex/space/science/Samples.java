/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.core.Reg;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;

/** What you can bring back from the Moon. Other packages find these by id. */
public final class Samples {
    private Samples() {}

    public static final String ROCK_ID = "moon_rock", SOIL_ID = "moon_regolith_sample", ICE_ID = "polar_ice_core", BASALT_ID = "basalt_core", METEOR_ID = "meteorite_fragment";
    /** every sample, common ones first */
    public static final List<String> IDS = List.of(ROCK_ID, SOIL_ID, BASALT_ID, ICE_ID, METEOR_ID);
    /** list prices, in the order of IDS */
    static final long[] PRICES = {3, 4, 120, 180, 300};

    static DeferredItem<Item> ROCK, SOIL, ICE, BASALT, METEOR;

    static void init() {
        ROCK = Reg.item(ROCK_ID, Reg.Tab.PARTS);
        SOIL = Reg.item(SOIL_ID, Reg.Tab.PARTS);
        BASALT = Reg.item(BASALT_ID, Reg.Tab.PARTS);
        ICE = Reg.item(ICE_ID, Reg.Tab.PARTS);
        METEOR = Reg.item(METEOR_ID, Reg.Tab.PARTS);
    }

    public static Item item(String id) { return BuiltInRegistries.ITEM.get(Reg.id(id)); }
}
