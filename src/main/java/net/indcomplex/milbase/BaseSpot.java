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

/**
 * One designated spot in the world. key = building key + "/" + spot id. The building key is made of kind and centre
 * ("b:watchtower@100,200", "f:12,25"), never of a construction order's number, so it survives an upgrade and a restart.
 * at = the cell the guard, gun or sentry stands in. facing = away from the building. raised = off the ground: a guard there never leaves it to fight.
 */
public record BaseSpot(String key, String building, String label, SpotKind kind, BlockPos at, Direction facing, boolean raised) {
    public static String buildingOf(String key) { int i = key.lastIndexOf('/'); return i < 0 ? key : key.substring(0, i); }
    public static String idOf(String key) { return key.substring(key.lastIndexOf('/') + 1); }
}
