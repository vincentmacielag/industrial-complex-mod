/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** One airport / airstrip from data/indcomplex/airports.json. Local frame: u along the runway (u=0 is the runway start), v across it (terminal side = +v). */
public final class Ap {
    public String id, name, town, nation, type, site;
    public boolean park;
    public int o, ox, oz, y;
    public int[] fp;          // x0, z0, x1, z1 (world, inclusive)
    public int[][] link;      // x, z, surface y

    public boolean intl() { return "intl".equals(type); }
    /** the aerospace park on its own: no runway, terminal or flight stop (AirPark) */
    public boolean isPark() { return "park".equals(type); }
    /** y of the top solid block of the pavement */
    public int g() { return y - 1; }

    public int wx(int u, int v) { return switch (o) { case 0 -> ox + u; case 1 -> ox + u; case 2 -> ox + v; default -> ox - v; }; }
    public int wz(int u, int v) { return switch (o) { case 0 -> oz + v; case 1 -> oz - v; case 2 -> oz + u; default -> oz + u; }; }
    public BlockPos pos(int u, int dy, int v) { return new BlockPos(wx(u, v), g() + dy, wz(u, v)); }
    /** direction of +u and +v */
    public Direction du() { return switch (o) { case 0, 1 -> Direction.EAST; default -> Direction.SOUTH; }; }
    public Direction dv() { return switch (o) { case 0 -> Direction.SOUTH; case 1 -> Direction.NORTH; case 2 -> Direction.EAST; default -> Direction.WEST; }; }
    public int cx() { return (fp[0] + fp[2]) / 2; }
    public int cz() { return (fp[1] + fp[3]) / 2; }
}
