/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fortify;

import net.minecraft.world.entity.EntityType;

public enum Gun {
    //      kind        title                  item               max   delay reload arc  turn range npcDmg   defense
    MG50("mg_50", "M2 .50 cal", "heavy_mg_50cal", 3000, 3, 0, 60f, 7f, 90, 22f, 2),
    MG30("mg_30", ".30 cal machine gun", "mg_30cal", 4000, 2, 0, 60f, 8f, 70, 11f, 2),
    RECOILLESS("recoilless", "Recoilless rifle", "recoilless_rifle", 40, 0, 100, 60f, 5f, 90, 200f, 2),
    TOW("tow", "TOW launcher", "tow_launcher", 12, 0, 160, 90f, 4f, 150, 350f, 5),
    SPIKE("spike", "Spike launcher", "spike_launcher", 8, 0, 200, 180f, 5f, 160, 400f, 5);

    public final String kind, title, item;
    public final int max, delay, reload, range, defense;
    public final float arc, turn, damage;
    Gun(String kind, String title, String item, int max, int delay, int reload, float arc, float turn, int range, float damage, int defense) {
        this.kind = kind; this.title = title; this.item = item; this.max = max; this.delay = delay; this.reload = reload;
        this.arc = arc; this.turn = turn; this.range = range; this.damage = damage; this.defense = defense;
    }
    public boolean mg() { return reload == 0; }
    /** Missiles only go after vehicles. */
    public boolean vehiclesOnly() { return this == TOW || this == SPIKE; }

    public static Gun of(EntityType<?> t) {
        return switch (EntityType.getKey(t).getPath()) {
            case "emplacement_mg30" -> MG30;
            case "emplacement_recoilless" -> RECOILLESS;
            case "emplacement_tow" -> TOW;
            case "emplacement_spike" -> SPIKE;
            default -> MG50;
        };
    }
}
