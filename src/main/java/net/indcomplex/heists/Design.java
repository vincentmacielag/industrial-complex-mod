/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.world.Canvas;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/** One building design: a deterministic painter over a Canvas (local +z = front, +x = right when facing out). */
public record Design(String id, String title, int sx, int sz, String kind, BiConsumer<Canvas, Rec> paint) {

    /** Things that must go in AFTER all slices are painted (vault doors, casino tables): other slices could overwrite their cells. */
    public static final class Rec {
        public record Late(String id, int x, int y, int z, Direction f, boolean door3) {}
        public final List<Late> late = new ArrayList<>();
        private final Set<String> seen = new HashSet<>();
        public void late(String id, int x, int y, int z, Direction f, boolean door3) {
            if (seen.add(id + x + "," + y + "," + z)) late.add(new Late(id, x, y, z, f, door3));
        }
    }
}
