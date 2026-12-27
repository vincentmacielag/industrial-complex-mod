/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;

/** The designated spots of the fort pieces, in their own frame (front = south, y 0 = ground block), measured from the templates. MilBaseCheck proves them. */
public final class SpotTable {
    private SpotTable() {}

    /** outside = on the ground beside the building, so what is there depends on the land. */
    public record Local(String id, String label, SpotKind kind, BlockPos at, Direction facing, boolean raised, boolean outside) {}

    private static Local l(String id, String label, SpotKind k, int x, int y, int z, boolean raised) { return new Local(id, label, k, new BlockPos(x, y, z), Direction.SOUTH, raised, false); }
    private static Local out(String id, String label, int x, int z) { return new Local(id, label, SpotKind.GUARD, new BlockPos(x, 1, z), Direction.SOUTH, false, true); }

    /** The template a piece uses, for the check. */
    static String template(String what, int tier) { return what.equals("gate") ? new String[]{"fence_gate", "twall_gate", "hesco_gate"}[tier] : what; }

    /** The spots of a building as it was ordered: its saved style says which plans it was built from. */
    public static List<Local> of(String what, int tier, int style) {
        List<Local> now = net.indcomplex.construct.Plans.spots(what, tier, style);
        return now != null ? now : of(what, tier);
    }
    /** The first plans, tier 0..2 (older buildings and the Defenses planner); empty for a piece without fixed spots. */
    public static List<Local> of(String what, int tier) {
        tier = Math.max(0, Math.min(2, tier));
        switch (what) {
            case "watchtower" -> {
                int deck = new int[]{7, 9, 8}[tier], roof = new int[]{11, 13, 12}[tier];
                return List.of(l("gun", "Tower gun", SpotKind.MOUNT, 2, deck, 2, true), l("guard", "Tower platform", SpotKind.GUARD, 3, deck, 2, true),
                        l("roof", "Tower roof", SpotKind.SENTRY, 1, roof, 1, true));
            }
            case "bunker" -> {
                return List.of(l("gun", "Bunker gun", SpotKind.MOUNT, 6, 1, 5, false), l("guard", "Inside the bunker", SpotKind.GUARD, 2, 1, 4, false),
                        l("roof", "Bunker roof", SpotKind.SENTRY, 4, 6, 3, true));
            }
            case "command_post" -> {
                Local in = l("guard", "Security Office", SpotKind.GUARD, 3, 1, 6, false), door = out("door", "Security Office door", 4, 9);
                return tier == 0 ? List.of(in, door) : List.of(in, door,
                        l("roof1", "Security Office roof, left", SpotKind.SENTRY, 1, 6, 7, true), l("roof2", "Security Office roof, right", SpotKind.SENTRY, 9, 6, 7, true));
            }
            case "pit_sandbag", "pit_concrete" -> { return List.of(l("gun", "Gun pit", SpotKind.MOUNT, 2, 1, 2, false)); }
            case "ammo_dump" -> { return List.of(out("guard", "Ammo dump", 3, 9)); }
            case "barracks" -> { return List.of(out("door", "Barracks door", 4, 9)); }
            case "gate" -> {
                int y = tier == 0 ? 4 : 5, z = tier == 2 ? 3 : 0, front = tier == 2 ? 7 : 3;
                Local a = l("post1", "Gate, left post", SpotKind.SENTRY, 0, y, z, true), b = l("post2", "Gate, right post", SpotKind.SENTRY, 7, y, z, true);
                Local c = out("guard1", "Gate, left", 0, front), d = out("guard2", "Gate, right", 7, front);
                return tier == 2 ? List.of(a, b, c, d, l("walk", "Above the gate", SpotKind.GUARD, 3, 5, 3, true)) : List.of(a, b, c, d);
            }
            default -> { return List.of(); }
        }
    }
}
