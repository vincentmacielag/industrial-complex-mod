/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * Industrial Park layout in park-relative coordinates (rx, rz). The main road runs east-west along rz=0,
 * the connector road north-south along rx=0, a second east-west road along rz=49. Lots front onto roads.
 */
public final class ParkLayout {
    private ParkLayout() {}

    /** One sellable lot. Plot = building + 3 block yard on every side. Coordinates are park-relative. */
    public static final class LotSpec {
        public final int id; public final Tier tier;
        public final int px0, pz0, px1, pz1;        // plot bounds (inclusive)
        public final Direction front;               // world direction the front (road side) faces
        public final int bx0, bz0;                  // building min corner (width along x, depth along z)
        LotSpec(int id, Tier t, int px0, int pz0, Direction front) {
            this.id = id; this.tier = t; this.px0 = px0; this.pz0 = pz0; this.front = front;
            this.px1 = px0 + t.plotW() - 1; this.pz1 = pz0 + t.plotD() - 1;
            this.bx0 = px0 + Tier.MARGIN; this.bz0 = pz0 + Tier.MARGIN;
        }
        public boolean contains(int rx, int rz) { return rx >= px0 && rx <= px1 && rz >= pz0 && rz <= pz1; }
        public String name() { return tier.label + " #" + id; }
    }

    public static final int X_MIN = -30, X_MAX = 292, Z_MIN = -34, Z_MAX = 112;
    public static final List<LotSpec> LOTS = new ArrayList<>();
    /** Park office (not for sale): bounds in park-relative coordinates, front faces south onto the main road. */
    public static final int OFF_X0 = -26, OFF_Z0 = -22, OFF_W = 18, OFF_D = 12;

    static {
        int id = 1;
        // north row (fronts face south onto the main road): garages then shops
        int x = 6;
        for (int i = 0; i < Tier.GARAGE.count; i++) { LOTS.add(new LotSpec(id++, Tier.GARAGE, x, -6 - (Tier.GARAGE.plotD() - 1), Direction.SOUTH)); x += Tier.GARAGE.plotW(); }
        for (int i = 0; i < Tier.SHOP.count; i++) { LOTS.add(new LotSpec(id++, Tier.SHOP, x, -6 - (Tier.SHOP.plotD() - 1), Direction.SOUTH)); x += Tier.SHOP.plotW(); }
        // south row (fronts face north): workshops then factories
        x = 6;
        for (int i = 0; i < Tier.WORKSHOP.count; i++) { LOTS.add(new LotSpec(id++, Tier.WORKSHOP, x, 6, Direction.NORTH)); x += Tier.WORKSHOP.plotW(); }
        for (int i = 0; i < Tier.FACTORY.count; i++) { LOTS.add(new LotSpec(id++, Tier.FACTORY, x, 6, Direction.NORTH)); x += Tier.FACTORY.plotW(); }
        // second road row: industrial complexes
        x = 6;
        for (int i = 0; i < Tier.COMPLEX.count; i++) { LOTS.add(new LotSpec(id++, Tier.COMPLEX, x, 55, Direction.NORTH)); x += Tier.COMPLEX.plotW(); }
    }

    public static final int HELIPAD_RX0 = 165, HELIPAD_RZ0 = 62, HELIPAD_SIZE = 15;

    public static LotSpec lot(int id) { return id >= 1 && id <= LOTS.size() ? LOTS.get(id - 1) : null; }

    // ---- terrain classification ----
    public static boolean inBounds(int rx, int rz) { return rx >= X_MIN && rx <= X_MAX && rz >= Z_MIN && rz <= Z_MAX; }

    public static boolean isRoad(int rx, int rz) {
        if (rz >= -3 && rz <= 3 && rx >= -30 && rx <= 285) return true;       // main road + entry road
        if (rx >= -3 && rx <= 3 && rz >= -3 && rz <= 52) return true;          // connector
        if (rz >= 46 && rz <= 52 && rx >= -3 && rx <= 152) return true;        // second road
        return false;
    }
    public static boolean isRoadLine(int rx, int rz) {
        if (!isRoad(rx, rz)) return false;
        if (rz == 0 && rx >= -30 && rx <= 285 && !(rx >= -3 && rx <= 3)) return Math.floorMod(rx, 4) < 2;
        if (rx == 0 && rz >= -3 && rz <= 52 && !(rz >= -3 && rz <= 3) && !(rz >= 46 && rz <= 52)) return Math.floorMod(rz, 4) < 2;
        if (rz == 49 && rx >= 4 && rx <= 152) return Math.floorMod(rx, 4) < 2;
        return false;
    }
    public static boolean isSidewalk(int rx, int rz) {
        if (isRoad(rx, rz) || lotAt(rx, rz) != null) return false;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (isRoad(rx + dx, rz + dz)) return true;
        return false;
    }
    public static LotSpec lotAt(int rx, int rz) {
        for (LotSpec l : LOTS) if (l.contains(rx, rz)) return l;
        return null;
    }
    public static boolean inOffice(int rx, int rz) { return rx >= OFF_X0 - 3 && rx <= OFF_X0 + OFF_W + 2 && rz >= OFF_Z0 - 3 && rz <= OFF_Z0 + OFF_D + 2; }

    /** Street lamp pole columns (pole at lamp, arm one block toward the road). */
    public static int lampArmDir(int rx, int rz) {
        int dir = nominalLamp(rx, rz);
        if (dir != 0) return lampColumn(rx, rz) == rx ? dir : 0;
        for (int d = -12; d <= 12; d++) {
            int n = nominalLamp(rx + d, rz);
            if (n != 0 && lampColumn(rx + d, rz) == rx) return n;
        }
        return 0;
    }
    /** Where the lamp planned at column rx of row rz really stands: never in front of a garage or dock door, nor 1 block beside it. */
    public static int lampColumn(int rx, int rz) {
        for (LotSpec l : LOTS) {
            if (!faces(l, rz)) continue;
            int[] doors = switch (l.tier) {
                case GARAGE -> new int[]{3, 8};
                case WORKSHOP -> new int[]{10, 17};
                case FACTORY -> new int[]{17, 23};
                case COMPLEX -> new int[]{21, 27, 44, 50};
                default -> new int[0];
            };
            for (int i = 0; i < doors.length; i += 2) {
                boolean south = l.front == Direction.SOUTH;   // a south front is the drawing turned round
                int a = l.bx0 + (south ? l.tier.w - 1 - doors[i + 1] : doors[i]) - 1, b = l.bx0 + (south ? l.tier.w - 1 - doors[i] : doors[i + 1]) + 1;
                if (rx >= a && rx <= b) return rx - a <= b - rx ? a - 1 : b + 1;
            }
        }
        return rx;
    }
    /** True when the lot's front is on the street whose lamps stand in row rz. */
    public static boolean faces(LotSpec l, int rz) {
        return rz == -4 ? l.front == Direction.SOUTH : rz == 4 ? l.front == Direction.NORTH && l.pz0 == 6 : rz == 53 && l.front == Direction.NORTH && l.pz0 == 55;
    }
    public static int nominalLamp(int rx, int rz) {
        if (Math.abs(rx) <= 6) return 0;
        if (Math.floorMod(rx, 16) != 8) return 0;
        if (rx > 285 || rx < -28) return 0;
        if (rz == -4) return 1;
        if (rz == 4) return -1;
        if (rx <= 152 && rx >= 4) { if (rz == 45) return 1; if (rz == 53) return -1; }
        return 0;
    }
    /** Corner marker: plot corners get a bollard post. */
    public static boolean isPlotCorner(int rx, int rz) {
        for (LotSpec l : LOTS) if ((rx == l.px0 || rx == l.px1) && (rz == l.pz0 || rz == l.pz1)) return true;
        return false;
    }
    public static boolean onPlotRim(LotSpec l, int rx, int rz) { return rx == l.px0 || rx == l.px1 || rz == l.pz0 || rz == l.pz1; }

    public static BlockPos centerOf(LotSpec l, BlockPos origin) {
        return origin.offset((l.px0 + l.px1) / 2, 0, (l.pz0 + l.pz1) / 2);
    }
}
