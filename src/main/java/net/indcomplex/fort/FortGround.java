/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

public final class FortGround {
    private FortGround() {}

    /** Kinds of a block. STONE = a building material that is ground only when covered; ROCK = natural here even bare. */
    public static final int OPEN = 0, WATER = 1, SOIL = 2, STONE = 3, ROCK = 4, LOG = 5, LEAF = 6, FORT = 7, OTHER = 8;

    public interface Cells { int kind(int x, int y, int z); }

    public static boolean ground(Cells c, int x, int y, int z) {
        int k = c.kind(x, y, z);
        if (k != SOIL && k != STONE && k != ROCK) return false;
        if (k == STONE && !covered(c, x, y, z)) return false;
        return !(thin(c, x, y, z) && (thin(c, x, y - 1, z) || thin(c, x, y + 1, z)));
    }

    /** Under soil, bare rock, water or a fort block. A floor or wall of building stone has air above. */
    private static boolean covered(Cells c, int x, int y, int z) {
        for (int i = 1; i <= 24; i++) {
            int k = c.kind(x, y + i, z);
            if (k == STONE) continue;
            return k == SOIL || k == ROCK || k == WATER || k == FORT;
        }
        return true;
    }

    private static boolean solid(int k) { return k != OPEN && k != WATER; }

    /** A solid block that is part of no solid 3 x 3 square of its layer: walls one or two thick, their corners too. */
    private static boolean thin(Cells c, int x, int y, int z) {
        if (!solid(c.kind(x, y, z))) return false;
        for (int ox = -2; ox <= 0; ox++) for (int oz = -2; oz <= 0; oz++) if (square(c, x + ox, y, z + oz)) return false;
        return true;
    }

    private static boolean square(Cells c, int x, int y, int z) {
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) if (!solid(c.kind(x + dx, y, z + dz))) return false;
        return true;
    }

    /** A trunk or branch: climbing its logs ends right under leaves, with nothing built beside it on the way. */
    public static boolean tree(Cells c, int x, int y, int z) {
        for (int i = 0; i < 40; i++) {
            if (c.kind(x + 1, y, z) == OTHER || c.kind(x - 1, y, z) == OTHER || c.kind(x, y, z + 1) == OTHER || c.kind(x, y, z - 1) == OTHER) return false;
            if (c.kind(x, y + 1, z) == LOG) { y++; continue; }
            boolean up = false;
            for (int dx = -1; dx <= 1 && !up; dx++) for (int dz = -1; dz <= 1 && !up; dz++)
                if (c.kind(x + dx, y + 1, z + dz) == LOG) { x += dx; y++; z += dz; up = true; }
            if (!up) break;
        }
        int top = c.kind(x, y + 1, z);
        return top == LEAF || top == FORT;   // FORT: the crew has already built into the crown
    }
}
