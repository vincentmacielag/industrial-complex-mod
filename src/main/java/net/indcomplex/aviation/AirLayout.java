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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

final class AirLayout {
    record Op(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {}
    /** k = counter | sign | pump | npc | plane ; a = extra text lines / ids */
    record Sp(String k, BlockPos p, Direction f, String... a) {}
    /** a buyable lot of the aerospace park (local rect) */
    record Lot(String key, String kind, int u0, int u1, int v0, int v1, int signU, int signV) {}

    final Ap ap;
    final List<Op> ops = new ArrayList<>();
    final List<Sp> sp = new ArrayList<>();
    final List<Lot> lots = new ArrayList<>();
    BlockPos stop, counter;
    int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    static BlockState S(net.minecraft.world.level.block.Block b) { return b.defaultBlockState(); }
    static final BlockState AIR = S(Blocks.AIR), BLACK = S(Blocks.BLACK_CONCRETE), GRAY = S(Blocks.GRAY_CONCRETE), LGRAY = S(Blocks.LIGHT_GRAY_CONCRETE),
            WHITE = S(Blocks.WHITE_CONCRETE), YELLOW = S(Blocks.YELLOW_CONCRETE), LAMP = S(Blocks.SEA_LANTERN), GLASS = S(Blocks.GLASS), POL = S(Blocks.POLISHED_ANDESITE),
            WALL = S(Blocks.ANDESITE_WALL), DIRT = S(Blocks.COARSE_DIRT), PLANKS = S(Blocks.SPRUCE_PLANKS), DESK = S(Blocks.DARK_OAK_PLANKS),
            ORANGE = S(Blocks.ORANGE_WOOL), WOOL = S(Blocks.WHITE_WOOL), GREEN = S(Blocks.VERDANT_FROGLIGHT), RED = S(Blocks.OCHRE_FROGLIGHT),
            SHELF = S(Blocks.BOOKSHELF), QUARTZ = S(Blocks.SMOOTH_QUARTZ), ANDESITE = S(Blocks.ANDESITE), SLAB = S(Blocks.SPRUCE_SLAB), IRON = S(Blocks.IRON_BLOCK),
            BENCH = S(Blocks.OAK_SLAB);

    AirLayout(Ap ap) {
        this.ap = ap;
        if (ap.intl()) intl(); else if (ap.isPark()) { park(); stop = ap.pos(167, 1, -46); } else strip();   // a park's "stop" is only where /indc air tp puts you
        for (Op o : ops) { minX = Math.min(minX, o.x0); minZ = Math.min(minZ, o.z0); maxX = Math.max(maxX, o.x1); maxZ = Math.max(maxZ, o.z1); }
    }

    /** box in local coordinates; dy relative to the pavement (0 = the pavement block itself) */
    void b(int u0, int u1, int v0, int v1, int dy0, int dy1, BlockState s) {
        int xa = ap.wx(u0, v0), xb = ap.wx(u1, v1), za = ap.wz(u0, v0), zb = ap.wz(u1, v1), g = ap.g();
        ops.add(new Op(Math.min(xa, xb), g + dy0, Math.min(za, zb), Math.max(xa, xb), g + dy1, Math.max(za, zb), s));
    }
    /** vertical round tank / pole of radius r around (cu, cv) */
    void cyl(int cu, int cv, int r, int dy0, int dy1, BlockState s) {
        for (int d = -r; d <= r; d++) { int h = (int) Math.floor(Math.sqrt(r * r + 0.5 - d * d)); b(cu - h, cu + h, cv + d, cv + d, dy0, dy1, s); }
    }
    void pole(int u, int v, int h) { b(u, u, v, v, 1, h, WALL); b(u, u, v, v, h + 1, h + 1, LAMP); }
    Direction back() { return ap.dv().getOpposite(); }
    void spec(String k, int u, int dy, int v, Direction f, String... a) { sp.add(new Sp(k, ap.pos(u, dy, v), f, a)); }
    void yawPlane(String type, int u, int v) { spec("plane", u, 1, v, ap.dv(), type); }

    // ------------------------------------------------------------------------------------------------ international airport
    private void intl() {
        // runway 320 x 25 with centre dashes, edge lines, thresholds and edge lights
        b(0, 319, -12, 12, 0, 0, BLACK);
        b(0, 319, -12, -12, 0, 0, WHITE); b(0, 319, 12, 12, 0, 0, WHITE);
        for (int u = 14; u < 304; u += 16) b(u, u + 7, 0, 0, 0, 0, WHITE);
        for (int v = -10; v <= 10; v += 4) { b(2, 9, v, v, 0, 0, WHITE); b(310, 317, v, v, 0, 0, WHITE); }
        b(60, 63, -6, 6, 0, 0, WHITE); b(256, 259, -6, 6, 0, 0, WHITE);
        for (int u = 0; u <= 319; u += 12) { b(u, u, -13, -13, 0, 0, LAMP); b(u, u, 13, 13, 0, 0, LAMP); }
        for (int v = -12; v <= 12; v += 4) { b(-1, -1, v, v, 0, 0, GREEN); b(320, 320, v, v, 0, 0, RED); }
        // taxiway + connectors
        b(24, 295, 34, 43, 0, 0, GRAY); b(24, 295, 38, 38, 0, 0, YELLOW);
        for (int u0 : new int[]{24, 150, 286}) { b(u0, u0 + 9, 13, 33, 0, 0, GRAY); b(u0 + 4, u0 + 4, 13, 38, 0, 0, YELLOW); }
        // apron
        b(90, 230, 44, 86, 0, 0, LGRAY);
        for (int u = 90; u <= 230; u += 28) b(u, u, 44, 86, 0, 0, WHITE);
        b(90, 230, 65, 65, 0, 0, YELLOW);
        for (int u = 100; u <= 220; u += 30) pole(u, 87, 6);
        String tn = Airports.lazy(ap) ? "sunreach" : net.indcomplex.world.NationArt.landmarks(ap.nation);
        boolean hasT = net.indcomplex.world.Arch.landmarkSize(tn, "air_terminal") != null && net.indcomplex.world.Arch.landmarkSize(tn, "air_tower") != null
                && net.indcomplex.world.Arch.landmarkSize(tn, "air_hangar_vault") != null && net.indcomplex.world.Arch.landmarkSize(tn, "air_hangar_truss") != null;
        if (hasT) {
            // hand-built terminal, tower and two hangars (south side of each = road side = +v)
            b(109, 210, 86, 123, 0, 0, LGRAY);
            termP = tpl(tn, "air_terminal", 160, 86, ap.dv());
            // BLEND: terminal lot u 132..188, v 86..119 on the apron / forecourt pad; world/Blend.java will soften the pad edge later
            tpl(tn, "air_tower", 215, 90, ap.dv());
            // BLEND: tower lot u 204..225, v 90..104
            for (int[] h : new int[][]{{60, 0}, {260, 1}}) {
                b(h[0] - 20, h[0] + 19, 44, 47, 0, 0, LGRAY);
                tpl(tn, h[1] == 0 ? "air_hangar_vault" : "air_hangar_truss", h[0], 44, ap.dv());
                // BLEND: hangar lot 40 x 36 at v 44..79 on the apron pad
            }
        } else {
            // hangars
            for (int u0 : new int[]{28, 236}) {
                b(u0, u0 + 56, 44, 47, 0, 0, LGRAY);
                b(u0, u0 + 56, 48, 82, 0, 0, GRAY);
                b(u0, u0, 48, 82, 1, 13, LGRAY); b(u0 + 56, u0 + 56, 48, 82, 1, 13, LGRAY); b(u0, u0 + 56, 82, 82, 1, 13, LGRAY);
                b(u0, u0 + 56, 48, 82, 14, 14, GRAY);
                for (int u = u0 + 8; u < u0 + 56; u += 14) for (int v = 56; v <= 78; v += 11) b(u, u, v, v, 13, 13, LAMP);
                b(u0 + 1, u0 + 55, 48, 48, 12, 13, LGRAY);   // door lintel
            }
            // terminal
            b(109, 210, 86, 123, 0, 0, LGRAY);
            b(112, 207, 90, 117, 1, 9, WHITE);
            b(113, 206, 91, 116, 1, 8, AIR);
            b(112, 207, 90, 117, 0, 0, POL);
            b(110, 209, 88, 119, 10, 10, GRAY);
            b(114, 205, 90, 90, 2, 7, GLASS); b(114, 205, 117, 117, 2, 7, GLASS);
            for (int u = 112; u <= 207; u += 8) { b(u, u, 90, 90, 1, 9, WHITE); b(u, u, 117, 117, 1, 9, WHITE); }
            b(157, 169, 90, 90, 1, 5, AIR); b(157, 169, 117, 117, 1, 5, AIR);
            b(150, 176, 118, 122, 7, 7, GRAY); b(150, 150, 122, 122, 1, 6, WHITE); b(176, 176, 122, 122, 1, 6, WHITE);
            b(150, 176, 84, 89, 7, 7, GRAY); b(150, 150, 84, 84, 1, 6, WHITE); b(176, 176, 84, 84, 1, 6, WHITE);
            for (int u = 120; u <= 200; u += 10) for (int v = 96; v <= 112; v += 8) b(u, u, v, v, 8, 8, LAMP);
            // check-in desk (counter in the middle), shelves behind, sales desk
            b(140, 160, 100, 100, 1, 1, QUARTZ); b(140, 160, 98, 98, 1, 3, SHELF);
            b(180, 192, 100, 100, 1, 1, DESK);
            for (int v : new int[]{106, 112}) { b(122, 134, v, v, 1, 1, BENCH); b(176, 188, v, v, 1, 1, BENCH); }
            // control tower
            b(218, 224, 92, 98, 1, 29, WHITE);
            b(216, 226, 90, 100, 30, 30, GRAY);
            b(216, 226, 90, 100, 31, 33, GLASS); b(217, 225, 91, 99, 31, 33, AIR);
            b(215, 227, 89, 101, 34, 34, GRAY); b(221, 221, 95, 95, 35, 37, LAMP);
            b(217, 225, 91, 99, 30, 30, GRAY);
        }
        // fuel farm
        b(244, 276, 96, 124, 0, 0, GRAY);
        cyl(254, 109, 7, 1, 9, WHITE); cyl(268, 109, 6, 1, 8, LGRAY);
        // windsock
        b(70, 70, 22, 22, 1, 9, WHITE); b(71, 73, 22, 22, 9, 9, ORANGE); b(74, 75, 22, 22, 9, 9, WOOL);
        // forecourt: curb road, car park, access spur
        b(96, 223, 120, 128, 0, 0, GRAY); b(96, 223, 124, 124, 0, 0, YELLOW);
        b(96, 223, 130, 155, 0, 0, BLACK);
        for (int u = 100; u <= 220; u += 6) { b(u, u, 131, 138, 0, 0, WHITE); b(u, u, 147, 154, 0, 0, WHITE); }
        b(160, 166, 129, 168, 0, 0, GRAY); b(163, 163, 129, 168, 0, 0, YELLOW);
        for (int u = 100; u <= 220; u += 20) pole(u, 129, 6);
        b(150, 176, 118, 123, 0, 0, POL);
        intlFunctions();
        if (ap.park) park();
    }

    /** every function block / NPC / sign / plane of an international airport, by local (u, dy, v): the one place a hand-built terminal template must fit */
    private void intlFunctions() {
        if (termP == null) {
            spec("counter", 150, 1, 100, ap.dv());
            spec("npc", 150, 1, 99, back(), "port_authority", "clerk");
            spec("npc", 186, 1, 99, back(), "skyway_aircraft", "salesperson");
            spec("sign", 128, 5, 91, ap.dv(), "DEPARTURES");
            spec("sign", 196, 5, 91, ap.dv(), "AIRCRAFT SALES", "Skyway Aircraft", "ask the salesman", "or use your Tablet");
            spec("pump", 96, 1, 85, ap.dv()); spec("pump", 224, 1, 85, ap.dv());
            spec("atc_tower", 221, 0, 95, back(), "full");
            stop = ap.pos(163, 1, 123); counter = ap.pos(150, 1, 100);
        } else {
            // positions come from the template marks (they differ per nation); y = 0 marks stand on the pavement, so one block up
            Direction cf = ap.dv();
            for (var m : termP.marks()) if (m.kind().equals("counter")) cf = m.facing();
            for (var m : termP.marks()) {   // the mark list carries no company / text, so: facing the counter's way = clerk / DEPARTURES, the other way = aircraft salesman / AIRCRAFT SALES
                BlockPos at = m.pos().getY() <= ap.g() ? m.pos().above() : m.pos();
                switch (m.kind()) {
                    case "counter" -> { specAt("counter", at, m.facing()); counter = at; }
                    case "npc" -> { if (m.facing() == cf) specAt("npc", at, m.facing(), "port_authority", "clerk"); else specAt("npc", at, m.facing(), "skyway_aircraft", "salesperson"); }
                    case "stop" -> stop = at;
                    case "pump" -> specAt("pump", at, m.facing());
                    case "sign" -> { if (m.facing() == cf) specAt("sign", at, m.facing(), "DEPARTURES"); else specAt("sign", at, m.facing(), "AIRCRAFT SALES", "Skyway Aircraft", "ask the salesman", "or use your Tablet"); }
                    default -> { }
                }
            }
            spec("atc_npc", 215, 1, 94, back());
            if (stop == null) stop = ap.pos(160, 1, 121);
            if (counter == null) counter = ap.pos(160, 1, 100);
        }
        yawPlane("passenger_airliner", 133, 62); yawPlane("passenger_airliner", 187, 62);
    }

    // ------------------------------------------------------------------------------------------------ aerospace park (-v side)
    private void lotSurface(Lot l) {
        pad(l);
        lots.add(l);
    }
    private void pad(Lot l) {
        b(l.u0, l.u1, l.v0, l.v1, 0, 0, LGRAY);
        b(l.u0, l.u1, l.v0, l.v0, 0, 0, GRAY); b(l.u0, l.u1, l.v1, l.v1, 0, 0, GRAY);
        b(l.u0, l.u0, l.v0, l.v1, 0, 0, GRAY); b(l.u1, l.u1, l.v0, l.v1, 0, 0, GRAY);
        for (int[] c : new int[][]{{l.u0 + 1, l.v0 + 1}, {l.u1 - 1, l.v0 + 1}, {l.u0 + 1, l.v1 - 1}, {l.u1 - 1, l.v1 - 1}}) pole(c[0], c[1], 6);
        if (l.kind.equals("test_site")) { b(l.u0, l.u0 + 1, l.v0, l.v1, 1, 8, GRAY); b(l.u0 + 46, l.u0 + 47, l.v0, l.v1, 1, 8, GRAY); b(l.u0, l.u0 + 47, l.v0, l.v0 + 1, 1, 8, GRAY); }
    }
    private boolean tplLot(Lot l, AirLots.Spec s) {
        String folder = AirLots.design(ap.nation, s), name = s.design();
        if (folder == null) return false;
        int xa = ap.wx(l.u0, l.v0), xb = ap.wx(l.u1, l.v1), za = ap.wz(l.u0, l.v0), zb = ap.wz(l.u1, l.v1);
        java.util.Map<Long, java.util.TreeMap<Integer, BlockState>> cols = new java.util.HashMap<>();
        net.indcomplex.world.Arch.Placed r = net.indcomplex.world.Arch.landmark((x, y, z, st) -> {
            if (st == null || st.isAir()) return;
            cols.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), k -> new java.util.TreeMap<>()).put(y, st);
        }, folder, name, Math.min(xa, xb), ap.g(), Math.min(za, zb), ap.dv()); // BLEND: the template carries its own ground and perimeter; nothing blends it into the airport pavement yet
        for (var e : cols.entrySet()) {
            int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey();
            int y0 = Integer.MIN_VALUE, y1 = 0; BlockState cur = null;
            for (var b : e.getValue().entrySet()) {
                if (cur != null && b.getValue() == cur && b.getKey() == y1 + 1) { y1++; continue; }
                if (cur != null) ops.add(new Op(x, y0, z, x, y1, z, cur));
                cur = b.getValue(); y0 = y1 = b.getKey();
            }
            if (cur != null) ops.add(new Op(x, y0, z, x, y1, z, cur));
        }
        if (r != null) for (var m : r.marks()) if (m.kind().equals("clerk")) sp.add(new Sp("npc", m.pos(), m.facing(), "port_authority", "clerk")); // BLEND: clerks stand on the template's clerk marks
        if (r != null) lotBlds.add(new Bld(folder, name, Math.min(xa, xb), Math.min(za, zb), ap.dv(), Math.abs(xb - xa) + 1, Math.abs(zb - za) + 1, r));
        lots.add(l);
        return true;
    }
    private void park() {
        boolean half = ap.isPark();   // AirPark: u 4..171 only, and no taxiways to a runway
        int end = half ? 171 : 331;
        if (!half) {
            b(24, 295, -43, -34, 0, 0, GRAY); b(24, 295, -39, -39, 0, 0, YELLOW);
            for (int u0 : new int[]{24, 150, 286}) { b(u0, u0 + 9, -33, -13, 0, 0, GRAY); b(u0 + 4, u0 + 4, -39, -13, 0, 0, YELLOW); }
        }
        b(4, end, -48, -44, 0, 0, LGRAY);
        b(164, 171, -153, -44, 0, 0, GRAY); b(4, end, -153, -145, 0, 0, GRAY); b(4, end, -149, -149, 0, 0, YELLOW);
        String town = half ? ap.nation + "_intl" : ap.id;   // the lots keep their names in a park
        for (AirLots.Spec s : half ? AirLots.HALF : AirLots.PARK) {
            if (!half && AirPark.parkOf(town + "_" + s.id()) != null) continue;   // this lot stands in the town's park
            Lot t = new Lot(town + "_" + s.id(), s.kind(), s.u0(), s.u1(), s.v0(), s.v1(), s.signU(), s.signV());
            if (!tplLot(t, s)) { lotSurface(t); continue; } // BLEND: the designs carry their own ground (and the test site its walls)
            if (net.indcomplex.world.NationArt.landmarks(ap.nation).equals(ap.nation)) continue;
            int n = ops.size(); pad(t);   // HangarSwap needs to know what stood here: drawn, noted and taken out again
            var drawn = ops.subList(n, ops.size());
            wasBare.put(lotBlds.get(lotBlds.size() - 1), List.copyOf(drawn)); drawn.clear();
        }
    }

    // ------------------------------------------------------------------------------------------------ hand-built templates (archkit)
    /** a hand-made building placed from a template; it is stamped chunk by chunk like the ops */
    record Bld(String nation, String name, int x, int z, Direction front, int ex, int ez, net.indcomplex.world.Arch.Placed pl) {}
    final List<Bld> blds = new ArrayList<>();
    /** lot buildings (hangar, aerospace works, test site): their blocks are in {@link #ops}; kept for their signs and for HangarSwap */
    final List<Bld> lotBlds = new ArrayList<>();
    final java.util.Map<Bld, List<Op>> wasBare = new java.util.HashMap<>();
    net.indcomplex.world.Arch.Placed termP;

    /** Stand template <nation>/<name> with its front towards the runway (-v), centred on u = uc, front edge at v = vFront. null = no such template (fall back to the code shell). */
    net.indcomplex.world.Arch.Placed tpl(String nation, String name, int uc, int vFront) { return tpl(nation, name, uc, vFront, back()); }
    /** same with the front (the template's south side) turned to any direction: air_intl templates have south = road side = dv() */
    net.indcomplex.world.Arch.Placed tpl(String nation, String name, int uc, int vFront, Direction front) {
        int[] sz = net.indcomplex.world.Arch.landmarkSize(nation, name);
        if (sz == null) return null;
        int w = sz[0], d = sz[1];
        boolean ns = front.getAxis() == Direction.Axis.Z;
        int ex = ns ? w : d, ez = ns ? d : w;
        int cxw = ap.wx(uc, vFront + d / 2), czw = ap.wz(uc, vFront + d / 2);
        int x = cxw - ex / 2, z = czw - ez / 2;
        var pl = net.indcomplex.world.Arch.landmark((px, py, pz, st) -> { }, nation, name, x, ap.g(), z, front);
        if (pl == null) return null;
        blds.add(new Bld(nation, name, x, z, front, ex, ez, pl));
        return pl;
    }
    void specAt(String k, BlockPos p, Direction f, String... a) { sp.add(new Sp(k, p, f, a)); }

    /** The airfields of the new areas take their buildings in turn, not by country, so the three without one get real ones too. */
    private static final String[] LOOKS = {"valemont", "saltmarsh", "sunreach", "tarnfell", "brinehold", "red_mesa", "ironhaven", "kaldera", "verdant"};
    private static final String[] HANGARS = {"air_strip_hangar_brick", "air_strip_hangar_timber", "air_strip_hangar_tin"};
    private int area() {
        var all = net.indcomplex.map.Areas.all();
        for (int i = 0; i < all.size(); i++) if (ap.id.equals(all.get(i).id() + "_air")) return i;
        return 0;
    }
    private String look() { return LOOKS[(area() + 4) % LOOKS.length]; }

    private static String hangarOf(String nation) {
        return switch (nation) { case "red_mesa", "kaldera", "sunreach" -> "air_strip_hangar_tin"; case "ironhaven", "valemont" -> "air_strip_hangar_brick"; default -> "air_strip_hangar_timber"; };
    }
    private void strip() {
        b(0, 127, -4, 4, 0, 0, DIRT);
        for (int u = 0; u <= 127; u += 8) { b(u, u, -4, -4, 0, 0, WHITE); b(u, u, 4, 4, 0, 0, WHITE); }
        for (int u = 8; u < 120; u += 12) b(u, u + 3, 0, 0, 0, 0, WHITE);
        b(60, 68, 5, 14, 0, 0, DIRT); b(44, 84, 15, 35, 0, 0, ANDESITE); b(52, 52, 15, 32, 0, 0, WHITE); b(76, 76, 15, 32, 0, 0, WHITE);
        b(62, 66, 47, 64, 0, 0, DIRT);
        String style = Airports.lazy(ap) ? look() : ap.nation;
        var term = tpl(style, "air_strip_" + style, 59, 36);
        // BLEND: the terminal lot (u 45..73, v 36..57) sits on the pad the terrain code levelled; world/Blend.java will soften its edge later
        if (term == null) {
            hut();
            b(88, 108, 18, 32, 0, 0, ANDESITE); b(90, 108, 18, 32, 1, 5, PLANKS); b(91, 107, 18, 31, 1, 4, AIR); b(90, 108, 18, 32, 5, 5, SLAB);
            b(100, 100, 12, 12, 1, 6, WHITE); b(101, 103, 12, 12, 6, 6, ORANGE);
        } else {
            b(86, 119, 5, 17, 0, 0, ANDESITE);
        }
        var hang = term == null ? null : tpl("neutral", Airports.lazy(ap) ? HANGARS[(area() + 1) % HANGARS.length] : hangarOf(ap.nation), 103, 18);
        // BLEND: the hangar (u 88..117, v 18..43) stands on the same levelled pad as the apron
        stripFunctions(term, hang);
    }
    private void hut() {
        b(50, 68, 36, 46, 0, 0, PLANKS);
        b(50, 68, 36, 46, 1, 4, PLANKS); b(51, 67, 37, 45, 1, 3, AIR);
        b(49, 69, 35, 47, 5, 5, SLAB);
        b(58, 60, 36, 36, 1, 2, AIR); b(53, 55, 36, 36, 2, 3, GLASS); b(63, 65, 36, 36, 2, 3, GLASS);
        b(59, 59, 41, 41, 4, 4, LAMP);
        b(54, 64, 43, 43, 1, 1, DESK);
    }

    /** every function block / NPC / sign / plane of an airstrip: from the template's marks (terminal, hangar), or the old hut positions when there is no template */
    private void stripFunctions(net.indcomplex.world.Arch.Placed term, net.indcomplex.world.Arch.Placed hang) {
        if (term == null) {
            spec("counter", 59, 1, 43, back());
            spec("npc", 59, 1, 44, ap.dv(), "port_authority", "clerk");
            spec("sign", 59, 3, 35, back(), "AIRFIELD", ap.town, "Tickets", "");
            spec("pump", 86, 1, 24, ap.dv());
            stop = ap.pos(59, 1, 33); counter = ap.pos(59, 1, 43);
        } else {
            for (var m : term.marks()) switch (m.kind()) {
                case "counter" -> { specAt("counter", m.pos(), m.facing()); counter = m.pos(); }
                case "clerk" -> specAt("npc", m.pos(), m.facing(), "port_authority", "clerk");
                case "pump" -> specAt("pump", m.pos(), m.facing());
                case "stop" -> stop = m.pos();
                default -> { }
            }
            if (stop == null) stop = ap.pos(59, 1, 33);
            if (counter == null) counter = ap.pos(59, 1, 43);
        }
        spec("atc_tower", 81, 0, 39, back(), "compact");
        yawPlane("civil_plane", 58, 24);
        if (hang != null) {
            for (var m : hang.marks()) if (m.kind().equals("plane")) { specAt("plane", m.pos(), m.facing(), "civil_plane"); break; }
        } else yawPlane("civil_plane", 70, 24);
    }
}
