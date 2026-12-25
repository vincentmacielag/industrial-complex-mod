/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

final class Ring6 {
    private Ring6() {}
    static final Direction S = Direction.SOUTH;

    /** Avenue rectangle (parent coords) from a capital's core gate to the pad edge. */
    static int[] avenue(String nation, int size) {
        return switch (nation) {
            case "red_mesa" -> new int[]{size - 36, size / 2 - 4, size - 1, size / 2 + 3};
            case "ostrand", "verdant" -> new int[]{size / 2 - 4, size - 36, size / 2 + 3, size - 1};
            default -> new int[]{size / 2 - 4, 0, size / 2 + 3, 36};
        };
    }

    private static BlockState[] asphalt() { return new BlockState[]{B.CG}; }

    private static boolean near(int i, int off) { int m = Math.floorMod(i - off, 24); return m <= 3 || m >= 21; }

    static void capital(Canvas c, String nation) {
        Nation nt = Nation.get(nation);
        Policy pol = Policy.of(nation);
        boolean coastal = nt != null && nt.coastal();
        int Z = Cities.SIZE;
        int[] av = avenue(nation, Z);
        // ring roads, sidewalks
        K.road(c, 22, 22, Z - 23, 25, asphalt());
        K.road(c, 22, Z - 26, Z - 23, Z - 23, asphalt());
        K.road(c, 22, 22, 25, Z - 23, asphalt());
        K.road(c, Z - 26, 22, Z - 23, Z - 23, asphalt());
        for (int i = 24; i < Z - 24; i += 4) { for (int k = 0; k < 2; k++) { c.set(i + k, 0, 23, B.CY); c.set(i + k, 0, Z - 25, B.CY); c.set(23, 0, i + k, B.CY); c.set(Z - 25, 0, i + k, B.CY); } }
        BlockState wh = Cities.b(net.minecraft.world.level.block.Blocks.WHITE_CONCRETE);
        for (int a : new int[]{29, Z - 36}) {   // zebra crossings next to every corner roundabout (stripes along the traffic)
            for (int k = 0; k < 4; k += 2) { c.fill(a, 0, 22 + k, a + 5, 0, 22 + k, wh); c.fill(a, 0, Z - 26 + k, a + 5, 0, Z - 26 + k, wh); c.fill(22 + k, 0, a, 22 + k, 0, a + 5, wh); c.fill(Z - 26 + k, 0, a, Z - 26 + k, 0, a + 5, wh); }
        }
        for (int[] r : new int[][]{{21, 21, Z - 22, 21}, {21, Z - 22, Z - 22, Z - 22}, {21, 21, 21, Z - 22}, {Z - 22, 21, Z - 22, Z - 22},
                {26, 26, Z - 27, 27}, {26, Z - 28, Z - 27, Z - 27}, {26, 26, 27, Z - 27}, {Z - 28, 26, Z - 27, Z - 27}}) c.fill(r[0], 0, r[1], r[2], 0, r[3], B.AND_P);
        // avenue
        K.road(c, av[0], av[1], av[2], av[3], asphalt());
        boolean vert = (av[2] - av[0]) < (av[3] - av[1]);
        if (vert) { for (int z = av[1]; z <= av[3]; z += 4) { c.set(av[0] + 3, 0, z, B.CY); c.set(av[0] + 4, 0, z, B.CY); c.fill(av[0] - 1, 0, z, av[0] - 1, 0, z + 3, B.AND_P); c.fill(av[2] + 1, 0, z, av[2] + 1, 0, z + 3, B.AND_P); } }
        else { for (int x = av[0]; x <= av[2]; x += 4) { c.set(x, 0, av[1] + 3, B.CY); c.set(x, 0, av[1] + 4, B.CY); c.fill(x, 0, av[1] - 1, x + 3, 0, av[1] - 1, B.AND_P); c.fill(x, 0, av[3] + 1, x + 3, 0, av[3] + 1, B.AND_P); } }
        // roundabouts with fountains at the four corners
        for (int[] q : new int[][]{{23, 23}, {Z - 24, 23}, {23, Z - 24}, {Z - 24, Z - 24}}) {
            if (coastal && q[1] > Z / 2) continue;
            // pass 3: a planted traffic island (grass, flowers, a small tree), no fountain on the road corner
            c.cyl(q[0], q[1], 3.4, 0, 0, B.STONE_BR); c.cyl(q[0], q[1], 2.4, 0, 0, Cities.b(Blocks.GRASS_BLOCK));
            c.set(q[0], 1, q[1], Cities.b(Blocks.OAK_LOG)); c.set(q[0], 2, q[1], Cities.b(Blocks.OAK_LOG));
            c.sphere(q[0], 3, q[1], 1.8, Cities.b(Blocks.OAK_LEAVES).setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), false);
            c.set(q[0] + 2, 1, q[1], Cities.b(Blocks.POPPY)); c.set(q[0] - 2, 1, q[1], Cities.b(Blocks.DANDELION)); c.set(q[0], 1, q[1] + 2, Cities.b(Blocks.CORNFLOWER)); c.set(q[0], 1, q[1] - 2, Cities.b(Blocks.OXEYE_DAISY));
        }
        // lamps along both sides of the ring roads and the avenue
        int k = 0;   // street lights every 11 blocks, alternating sides, never in front of a door or sign
        for (int i = 34; i < Z - 30; i += 11, k++) {
            boolean nx = near(i, 12), nz = near(i, 38), a = (k & 1) == 0;
            if (!nx) { Sites6.lamp(c, i, a ? 20 : 28); if (!coastal) Sites6.lamp(c, i, a ? Z - 29 : Z - 21); }
            if (!nz) { Sites6.lamp(c, a ? 28 : 20, i); Sites6.lamp(c, a ? Z - 21 : Z - 29, i); }
        }
        if (vert) { for (int z = av[1] + 4; z < av[3]; z += 22) { Sites6.lamp(c, av[0] - 2, z); Sites6.lamp(c, av[2] + 2, z + 11); } }
        else { for (int x = av[0] + 4; x < av[2]; x += 22) { Sites6.lamp(c, x, av[1] - 2); Sites6.lamp(c, x + 11, av[3] + 2); } }
        // checkpoint where the police are strong
        if (pol.police() >= 70) {
            if (vert) { int zc = av[1] + (av[1] == 0 ? 30 : 6); K.sandbags(c, av[0] - 3, zc, av[0] - 2, zc + 1); K.sandbags(c, av[2] + 2, zc, av[2] + 3, zc + 1);
                c.npc(av[0] - 1, 1, zc, nation, "guard"); c.npc(av[2] + 1, 1, zc, nation, "guard"); }
            else { int xc = av[0] + 6; K.sandbags(c, xc, av[1] - 3, xc + 1, av[1] - 2); K.sandbags(c, xc, av[3] + 2, xc + 1, av[3] + 3);
                c.npc(xc, 1, av[1] - 1, nation, "guard"); c.npc(xc, 1, av[3] + 1, nation, "guard"); }
        }
        // ring guards
        for (int[] g : new int[][]{{40, 27}, {Z - 41, 27}, {27, 100}, {Z - 28, 100}}) c.npc(g[0], 1, g[1], nation, "guard");
        c.npc(Z / 2 + 8, 1, 27, nation, "patrol"); if (!coastal) c.npc(Z / 2 - 8, 1, Z - 28, nation, "patrol");
        // trees on the outer verge (corners)
        for (int[] t : new int[][]{{3, 3}, {Z - 4, 3}}) Sites6.tree(c, nation, t[0], t[1]);
        Sites6.verge(c, 28, 28, Z - 29, 31); Sites6.verge(c, 28, 28, 31, Z - 29); Sites6.verge(c, Z - 32, 28, Z - 29, Z - 29);
        if (!coastal) Sites6.verge(c, 28, Z - 32, Z - 29, Z - 29);
        // lots
        String[] north = {"works", "-", "shop_bakery", "shop_grocery", "shop_guns", "shop_jewelry", "shop_electronics", "house"};
        String[] west = {"shop_pawn", "house", "defense_office", "house", "syndicate_house", "house"};
        String[] east = {"defense_office", "house", "shop_general", "substation", "carpark", "house"};
        String[] south = {"car_dealer", "-", "shop_general", "house", "house", "carpark", "house", "house"};
        strip(c, nation, 0, 0, Z, 21, Rotation.NONE, north, av, 1);
        strip(c, nation, 0, 26, 156, 21, Rotation.COUNTERCLOCKWISE_90, west, av, 2);
        strip(c, nation, Z - 21, 26, 156, 21, Rotation.CLOCKWISE_90, east, av, 3);
        if (!coastal) strip(c, nation, 0, Z - 25, Z, 25, Rotation.CLOCKWISE_180, south, av, 4);
    }

    /** One strip of lots (child canvas 'len' wide, 'depth' deep, lots face its local south). */
    private static void strip(Canvas parent, String nation, int dx, int dz, int len, int depth, Rotation rot, String[] kinds, int[] av, int salt) {
        boolean q = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        Canvas s = parent.sub(dx, dz, len, depth, rot);
        for (int i = 0; i < kinds.length; i++) {
            String k = kinds[i];
            if (k.equals("-")) continue;
            int cx = 12 + 24 * i;
            if (cx + 10 >= len) break;
            boolean works = k.equals("works");
            int size = works ? 28 : k.equals("car_dealer") ? 33 : Sites6.lotSize(k.startsWith("shop_general") || k.equals("house") || k.equals("carpark") ? "x" : k);
            int x0 = works ? cx - 8 : cx - size / 2, z0 = depth - size;
            if (z0 < 0) z0 = 0;
            // keep clear of the avenue
            int[] a = s.toParent(x0, z0), b = s.toParent(x0 + size - 1, z0 + size - 1);
            int ax1 = Math.min(a[0], b[0]), ax2 = Math.max(a[0], b[0]), az1 = Math.min(a[1], b[1]), az2 = Math.max(a[1], b[1]);
            if (ax2 >= av[0] - 3 && ax1 <= av[2] + 3 && az2 >= av[1] - 3 && az1 <= av[3] + 3) continue;
            if (k.equals("car_dealer")) { x0 = 4; Sites6.dealerLot(s, nation, x0, Math.max(0, depth - 25), 33, 25, salt); continue; }
            if (works) Sites6.works(s, nation, x0, 0, 28, 21);
            else Sites6.lot(s, nation, k, x0, z0, size, salt * 11 + i);
        }
        s.finish(); s.merge();
    }

    // ------------------------------------------------------------------ towns (104 pad = 72 core + 16 ring)
    static void town(Canvas c, String nation, String variant, int salt) {
        Policy pol = Policy.of(nation);
        int Z = Towns.SIZE, L = 17;
        boolean works = variant.equals("market") || variant.equals("industrial") || variant.equals("port");
        boolean shady = variant.equals("blackmarket");
        java.util.Random r = new java.util.Random(c.seed * 31 + salt);
        // slot list in priority order
        java.util.List<String> kinds = new java.util.ArrayList<>();
        if (shady) { kinds.add("shop_pawn"); kinds.add("syndicate_house"); kinds.add("shop_guns"); kinds.add("shop_grocery"); }
        else {
            kinds.add(r.nextBoolean() ? "shop_bakery" : "shop_grocery");
            if (r.nextInt(4) != 0) kinds.add("shop_guns");
            if (r.nextInt(5) < 2) kinds.add("shop_pawn");
            if (r.nextInt(4) == 0) kinds.add("shop_jewelry");
            if (r.nextInt(10) < 3) kinds.add("syndicate_house");
            if (variant.equals("market") || variant.equals("port")) kinds.add("shop_grocery");
            kinds.add("substation"); kinds.add("carpark_s");
        }
        // slots: N strip (4), S strip (4), W (2), E (2); the first N slots are used by the works
        java.util.List<int[]> slots = new java.util.ArrayList<>();   // strip, centre
        int[] xs = {10, 31, 73, 94};
        for (int x : xs) slots.add(new int[]{0, x});
        for (int x : xs) slots.add(new int[]{1, x});
        for (int z : new int[]{27, 77}) { slots.add(new int[]{2, z}); slots.add(new int[]{3, z}); }
        String[] N = new String[xs.length], Sx = new String[xs.length], W = new String[2], E = new String[2];
        java.util.List<int[]> order = new java.util.ArrayList<>(slots);
        // works takes N slots 0..1 (x 2..31)
        boolean[] used = new boolean[slots.size()];
        if (works) { used[0] = true; used[1] = true; }
        // pass 3: a real street net. Ring street just outside the core, two cross streets that run to the edge of the site (open on all four sides),
        // lots front onto the ring, so every door is on a path. About a third of the towns have a car dealer lot (33x25) in the south-west.
        boolean dealer = Math.floorMod(c.seed + salt, 3) == 0 && !variant.equals("port") && !variant.equals("farming") && !variant.equals("mining");
        if (dealer) { used[4] = true; used[5] = true; }
        int ki = 0;
        java.util.List<String> assigned = new java.util.ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            if (used[i]) { assigned.add(works && i == 0 ? "works" : "-"); continue; }
            String k = ki < kinds.size() ? kinds.get(ki++) : (i % 3 == 0 ? "shop_general" : "house");
            assigned.add(k);
        }
        // N strip
        Canvas n = c.sub(0, 0, Z, L);
        Canvas s = c.sub(0, Z - L, Z, L, Rotation.CLOCKWISE_180);
        Canvas w = c.sub(0, L, 70, L, Rotation.COUNTERCLOCKWISE_90);
        Canvas e = c.sub(Z - L, L, 70, L, Rotation.CLOCKWISE_90);
        for (int i = 0; i < slots.size(); i++) {
            String k = assigned.get(i);
            if (k.equals("-")) continue;
            int strip = slots.get(i)[0], cx = slots.get(i)[1];
            Canvas t = strip == 0 ? n : strip == 1 ? s : strip == 2 ? w : e;
            if (strip >= 2) cx = cx - L;   // W/E strips run z 17..86: child x = z - 17
            if (k.equals("works")) { Sites6.works(t, nation, 2, 0, 28, 16); continue; }
            int size = Sites6.lotSize(k.startsWith("shop_general") || k.equals("house") ? "x" : k);
            int sz = Math.min(size, L);
            if (size > L) size = L;   // syndicate/defense lots (21) are capital only: towns get a 17 lot of the same kind where registered
            int x0 = cx - size / 2;
            Sites6.lot(t, nation, k, x0, L - size, size, salt * 7 + i);
        }
        BlockState pth = B.PATH;
        int dx0 = dealer ? 54 : 17;
        c.fill(17, 0, 17, 86, 0, 19, pth);                       // north ring street
        c.fill(dx0 > 17 ? dx0 : 17, 0, 84, 86, 0, 86, pth);      // south ring street
        c.fill(17, 0, 17, 19, 0, 86, pth); c.fill(84, 0, 17, 86, 0, 86, pth);
        c.fill(50, 0, 0, 53, 0, 103, pth); c.fill(0, 0, 50, 103, 0, 53, pth);   // cross streets to the site edge
        for (int i : new int[]{20, 41, 62, 83}) { Sites6.lamp(c, i, 16); if (!dealer || i > 55) Sites6.lamp(c, i, 87); }
        for (int i : new int[]{40, 64}) { Sites6.lamp(c, 16, i); Sites6.lamp(c, 87, i); }
        if (dealer) {
            Canvas dc = c.sub(17, 79, 33, 25, Rotation.CLOCKWISE_180);
            Sites6.dealerLot(dc, nation, 0, 0, 33, 25, salt);
            dc.finish(); dc.merge();
        }
        for (Canvas t : new Canvas[]{n, s, w, e}) { t.finish(); t.merge(); }
        // corner lamps and guards at the pad edge
        for (int[] p : new int[][]{{3, 18}, {Z - 4, 18}, {3, Z - 19}, {Z - 4, Z - 19}}) Sites6.lamp(c, p[0], p[1]);
        if (pol.police() >= 70) { c.npc(Z / 2 - 3, 1, 14, nation, "guard"); c.npc(Z / 2 + 3, 1, Z - 15, nation, "guard"); }
    }

    static void estateRing(Canvas c, String nation) {
        int Z = Towns.SIZE;
        for (int[] t : new int[][]{{4, 4}, {Z - 5, 4}, {4, Z - 5}, {Z - 5, Z - 5}, {10, 52}, {Z - 11, 52}}) Sites6.tree(c, nation, t[0], t[1]);
        for (int[] p : new int[][]{{8, 8}, {Z - 9, 8}, {8, Z - 9}, {Z - 9, Z - 9}}) Sites6.lamp(c, p[0], p[1]);
    }
}
