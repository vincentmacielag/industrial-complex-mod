/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * The drydock as a list of block placements, worked out in one go once every chunk of the site is loaded (terrain heights are then cheap to read).
 * Local coordinates (u toward the sea, v sideways, y 0 = dock deck) are turned into world positions by the DockDef. Nothing is placed here:
 * DockBuilder applies columns, clearing boxes and detail blocks a few thousand per tick.
 */
final class DockPlan {
    final DockDef d; final int sea, deckY, floorY, waterTop;
    /** terrain columns: {x, z, y0, y1, paletteIndex}, applied first */
    final List<int[]> cols = new ArrayList<>();
    final List<BlockState> pal = new ArrayList<>();
    /** things above the deck to remove: {x0, z0, x1, z1, y0, y1} */
    final List<int[]> clears = new ArrayList<>();
    /** detail blocks keyed y-major so a sort makes them go bottom up */
    final Long2ObjectOpenHashMap<BlockState> blocks = new Long2ObjectOpenHashMap<>();
    BlockPos boardPos, signPos;

    DockPlan(DockDef d, ServerLevel lv) {
        this.d = d; this.sea = ChunkGate.sea(lv); this.deckY = sea + 2; this.floorY = deckY - DockDef.DEPTH; this.waterTop = sea - 1;
    }

    // ------------------------------------------------------------------ palette
    static BlockState b(Block b) { return b.defaultBlockState(); }
    static BlockState steel() {
        try { return net.indcomplex.material.Materials.BLOCK.get(net.indcomplex.material.Metal.STEEL).get().defaultBlockState(); } catch (Throwable t) { return Blocks.IRON_BLOCK.defaultBlockState(); }
    }
    int palIdx(BlockState s) { int i = pal.indexOf(s); if (i < 0) { pal.add(s); i = pal.size() - 1; } return i; }

    static long key(int x, int y, int z) { return ((long) (y + 64) << 52) | ((long) (x + (1 << 25)) & 0x3ffffffL) << 26 | ((long) (z + (1 << 25)) & 0x3ffffffL); }
    static int kx(long k) { return (int) ((k >> 26) & 0x3ffffffL) - (1 << 25); }
    static int kz(long k) { return (int) (k & 0x3ffffffL) - (1 << 25); }
    static int ky(long k) { return (int) (k >> 52) - 64; }

    void setAbs(int x, int y, int z, BlockState s) { blocks.put(key(x, y, z), s); }
    /** local u, v, y relative to the deck */
    void set(int u, int v, int y, BlockState s) { BlockPos p = d.at(u, v, deckY + y); blocks.put(key(p.getX(), p.getY(), p.getZ()), s); }
    void fill(int u0, int v0, int y0, int u1, int v1, int y1, BlockState s) {
        for (int u = Math.min(u0, u1); u <= Math.max(u0, u1); u++) for (int v = Math.min(v0, v1); v <= Math.max(v0, v1); v++) for (int y = y0; y <= y1; y++) set(u, v, y, s);
    }
    void walls(int u0, int v0, int y0, int u1, int v1, int y1, BlockState s) {
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) if (u == u0 || u == u1 || v == v0 || v == v1) for (int y = y0; y <= y1; y++) set(u, v, y, s);
    }
    void col(int x, int z, int y0, int y1, BlockState s) { if (y1 >= y0) cols.add(new int[]{x, z, y0, y1, palIdx(s)}); }

    BlockState rail() {
        return Blocks.RAIL.defaultBlockState().setValue(BlockStateProperties.RAIL_SHAPE, d.dir.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH);
    }
    BlockState slab(Block b, boolean top) { return b.defaultBlockState().setValue(SlabBlock.TYPE, top ? SlabType.TOP : SlabType.BOTTOM); }
    BlockState axisY(Block b) { return b.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y); }

    // ------------------------------------------------------------------ generation
    void generate(ServerLevel lv) {
        final int L = d.L, hw = d.hw;
        final BlockState STONE = b(Blocks.STONE), LGC = b(Blocks.LIGHT_GRAY_CONCRETE), GC = b(Blocks.GRAY_CONCRETE), YEL = b(Blocks.YELLOW_CONCRETE), WHITE = b(Blocks.WHITE_CONCRETE),
                SMOOTH = b(Blocks.SMOOTH_STONE), ROAD = b(Blocks.BLACK_CONCRETE), FLOOR = b(Blocks.POLISHED_ANDESITE), WATER = b(Blocks.WATER), AIR = b(Blocks.AIR);
        final BlockState STEEL = steel();
        int hu0 = d.hallU0(), hu1 = d.hallU1(), hv0 = d.hallV0(), hv1 = d.hallV1();

        // ---- 1. ground: every column of the quay
        for (int u = d.u0(); u <= 0; u++) for (int v = d.v0(); v <= d.v1(); v++) {
            BlockPos p = d.at(u, v, 0); int x = p.getX(), z = p.getZ();
            int base = ChunkGate.height(lv, Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            boolean basin = u >= -(L + 2) && u <= -3 && Math.abs(v) <= hw;
            if (basin) {
                if (base - 1 < floorY) col(x, z, base - 1, floorY - 1, STONE);
                col(x, z, floorY, floorY, FLOOR);
                col(x, z, floorY + 1, deckY, AIR);
            } else {
                col(x, z, Math.min(base - 2, deckY - 1), deckY - 1, STONE);
                BlockState top;
                boolean inHall = u >= hu0 && u <= hu1 && v >= hv0 && v <= hv1;
                if (inHall) top = SMOOTH;
                else if (Math.abs(v) == hw + 1 && u >= -(L + 5) && u <= -1) top = YEL;
                else if (v >= hw + 5 && v <= hw + 8) top = ((v == hw + 6 || v == hw + 7) && Math.floorMod(u, 6) == 0 && v == hw + 6) ? WHITE : ROAD;
                else top = (Math.floorMod(u, 12) == 0 || Math.floorMod(v, 12) == 0) ? GC : LGC;
                col(x, z, deckY, deckY, top);
            }
        }
        // ---- 2. dredged entrance channel in front of the gate
        for (int u = 1; u <= 46; u++) for (int v = -(hw + 3); v <= hw + 3; v++) {
            BlockPos p = d.at(u, v, 0);
            int y0 = u > 36 ? sea - 5 : sea - 7;
            col(p.getX(), p.getZ(), y0, waterTop, WATER);
        }
        // ---- 3. clear everything above the deck on the quay
        int[] bb = d.bounds();
        clears.add(new int[]{bb[0], bb[1], bb[2], bb[3], deckY + 1, deckY + 36});

        // ---- 4. details
        basinDetails(STEEL, YEL);
        gate(STEEL, YEL);
        hall(STEEL, YEL);
        pumpHouse(STEEL, YEL);
        yard(STEEL, YEL);
        if (!(templated && cranesTemplate(officeU0))) gantries(STEEL, YEL);   // last, so a crane template can take over its own footprint
    }

    // ---- basin: concrete faces, steps, end wall grates
    private void basinDetails(BlockState STEEL, BlockState YEL) {
        final int L = d.L, hw = d.hw;
        BlockState LGC = b(Blocks.LIGHT_GRAY_CONCRETE), GC = b(Blocks.GRAY_CONCRETE), PA = b(Blocks.POLISHED_ANDESITE);
        for (int s = -1; s <= 1; s += 2) {
            fill(-(L + 3), s * (hw + 1), -DockDef.DEPTH, -1, s * (hw + 1), -1, GC);                       // inner wall face
            for (int u = -(L + 2); u <= -3; u++) {
                for (int y = -9; y <= -8; y++) { set(u, s * hw, y, LGC); set(u, s * (hw - 1), y, LGC); }       // dock steps (altars)
                for (int y = -7; y <= -5; y++) set(u, s * hw, y, LGC);
                if (Math.floorMod(u, 10) == 0) fill(u, s * (hw + 1), -9, u, s * (hw + 1), -1, STEEL);          // steel ribs
            }
        }
        fill(-(L + 3), -(hw + 1), -DockDef.DEPTH, -(L + 3), hw + 1, -1, GC);                                   // end wall face
        for (int v : new int[]{-8, 0, 8}) if (Math.abs(v) < hw) { fill(-(L + 3), v - 1, -9, -(L + 3), v + 1, -7, b(Blocks.POLISHED_BLACKSTONE_BRICKS)); fill(-(L + 3), v, -8, -(L + 3), v, -8, b(Blocks.BLACK_CONCRETE)); }
        // centre line drain trench marks
        for (int u = -(L + 2); u <= -3; u += 2) set(u, 0, -DockDef.DEPTH, PA);
        // edge fenders: yellow bollards on the coping
        for (int u = -(L + 1); u <= -4; u += 8) for (int s = -1; s <= 1; s += 2) set(u, s * (hw + 3), 1, b(Blocks.ANDESITE_WALL));
        // stair down for the crews, hall side
        for (int i = 0; i < 9; i++) { set(-(L / 2) + 8 + i, hw, -9 + i, b(Blocks.STONE_BRICKS)); fill(-(L / 2) + 8 + i, hw - 1, -9 + i, -(L / 2) + 8 + i, hw - 1, -9 + i, b(Blocks.STONE_BRICKS)); }
    }

    /** one block of the caisson gate (u -2..0, y -DEPTH..0 relative to the deck) */
    BlockState gateAt(int u, int v, int y) {
        BlockState STEEL = steel();
        if (y == 0) return (Math.floorMod(v, 2) == 0 ? b(Blocks.YELLOW_CONCRETE) : b(Blocks.BLACK_CONCRETE));
        if (u == 0 && y <= -6) return b(Blocks.RED_CONCRETE);
        if ((u == 0 || u == -2) && Math.floorMod(v, 3) == 0) return STEEL;
        if (y == -2 && (u == 0 || u == -2) && Math.floorMod(v, 3) != 0) return b(Blocks.IRON_BARS);
        if (y == -1 || y == -4) return STEEL;
        return b(Blocks.POLISHED_DEEPSLATE);
    }

    // ---- the caisson gate and its machinery
    private void gate(BlockState STEEL, BlockState YEL) {
        final int hw = d.hw;
        for (int v = -hw; v <= hw; v++) for (int y = -DockDef.DEPTH; y <= 0; y++) for (int u = -2; u <= 0; u++) set(u, v, y, gateAt(u, v, y));
        for (int s = -1; s <= 1; s += 2) {                                                                       // hydraulic gate machinery houses on the coping
            fill(-3, s * (hw + 1), 1, -1, s * (hw + 3), 3, b(Blocks.POLISHED_DEEPSLATE));
            fill(-2, s * (hw + 2), 4, -2, s * (hw + 2), 5, STEEL);
            set(-2, s * (hw + 2), 6, b(Blocks.REDSTONE_LAMP));
            set(-2, s * (hw + 1), 2, b(Blocks.BLACK_STAINED_GLASS));
        }
        for (int v = -hw; v <= hw; v++) {
            set(0, v, 1, Math.floorMod(v, 3) == 0 ? b(Blocks.POLISHED_BLACKSTONE_WALL) : b(Blocks.IRON_BARS));
            set(-2, v, 1, Math.floorMod(v, 3) == 0 ? b(Blocks.POLISHED_BLACKSTONE_WALL) : b(Blocks.IRON_BARS));
        }
        // sign plinth, west of the gate on the quay, 3 x 3 yellow pad
        int sv = -(hw + 6), su = -6;
        fill(su - 1, sv - 1, 0, su + 1, sv + 1, 0, YEL);
        signPos = d.at(su, sv, deckY + 1);
    }

    // ---- dock gantry cranes on rails over the basin
    private void gantries(BlockState STEEL, BlockState YEL) {
        final int L = d.L, hw = d.hw;
        for (int s = -1; s <= 1; s += 2) for (int u = -(L + 2); u <= -4; u++) set(u, s * (hw + 2), 1, rail());
        int[] ugs = d.size.equals("small") ? new int[]{-(int) (L * 0.45)} : new int[]{-(int) (L * 0.28), -(int) (L * 0.70)};
        for (int ug : ugs) {
            int top = 20;
            for (int s = -1; s <= 1; s += 2) {
                for (int du = 0; du <= 1; du++) for (int dv = 0; dv <= 1; dv++) {
                    int v = s > 0 ? hw + 2 + dv : -(hw + 2 + dv);
                    fill(ug + du, v, 1, ug + du, v, top, (du == 0 && dv == 0) ? YEL : STEEL);
                }
                fill(ug, s * (hw + 2), 4, ug + 1, s * (hw + 3), 5, STEEL);          // wheel bogies
            }
            fill(ug, -(hw + 3), top + 1, ug + 1, hw + 3, top + 2, STEEL);          // main girder
            fill(ug - 1, -(hw + 3), top + 3, ug + 2, hw + 3, top + 3, b(Blocks.SMOOTH_STONE_SLAB));   // walkway on top
            fill(ug, -1, top - 1, ug + 1, 1, top, YEL);                             // trolley
            fill(ug, 0, top - 8, ug, 0, top - 2, b(Blocks.CHAIN).setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            set(ug, 0, top - 9, b(Blocks.HOPPER));
            walls(ug + 2, -(hw - 1), top - 4, ug + 4, -(hw - 3), top - 2, b(Blocks.LIGHT_BLUE_STAINED_GLASS));   // operator cab
            fill(ug + 2, -(hw - 1), top - 5, ug + 4, -(hw - 3), top - 5, STEEL);
            fill(ug + 3, -(hw - 2), top - 4, ug + 3, -(hw - 2), top - 2, b(Blocks.AIR));
            set(ug + 3, -(hw - 2), top - 2, b(Blocks.SEA_LANTERN));
        }
    }

    // ---- the ship assembly hall
    /** hand-drawn archkit templates (dock_hall_<size>, dock_office) when the nation has them; false = fall back to the code-built shell */
    boolean templated; int officeU0;
    /** staff and function marks from the templates: {kind, pos, facing} */
    final List<net.indcomplex.world.arch.Tpl.Mark> staff = new ArrayList<>();
    /** lettering of the templates (yard names), hung when the dock is finished */
    final List<net.indcomplex.world.Canvas.Label> labels = new ArrayList<>();

    /** The one place the project board goes (a position and the way it faces); the hall shell, template or code, only supplies the position. */
    void placeBoard(BlockPos pos, Direction facing) {
        boardPos = pos;
        setAbs(pos.getX(), pos.getY(), pos.getZ(), Shipyard.BOARD.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, facing));
    }

    /** Stand a landmark template with its x axis along the dock's u (inland -> sea) and its front toward `front`; corner = lowest world corner of the footprint (u0..u1, vA..vB).
     *  Everything detailed above the deck inside the footprint is dropped first so the template's own space stays clean. */
    net.indcomplex.world.Arch.Placed stand(String name, int u0, int u1, int vA, int vB, Direction front, boolean mirror) {
        if (net.indcomplex.world.Arch.landmarkSize(d.nation, name) == null) return null;
        BlockPos a = d.at(u0, vA, 0), c = d.at(u1, vB, 0);
        int x0 = Math.min(a.getX(), c.getX()), x1 = Math.max(a.getX(), c.getX()), z0 = Math.min(a.getZ(), c.getZ()), z1 = Math.max(a.getZ(), c.getZ());
        for (var it = blocks.long2ObjectEntrySet().iterator(); it.hasNext(); ) {
            long k = it.next().getLongKey(); int x = kx(k), z = kz(k);
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1 && ky(k) > deckY) it.remove();
        }
        var pl = net.indcomplex.world.arch.Tpl.placeNamed((x, y, z, st) -> { if (st != null && !st.isAir()) setAbs(x, y, z, st); }, d.nation, "landmark", name, x0, deckY, z0, front, mirror);
        if (pl != null) { staff.addAll(pl.marks()); labels.addAll(pl.labels()); }
        return pl;
    }
    net.indcomplex.world.Arch.Placed stand(String name, int u0, int u1, int vA, int vB) { return stand(name, u0, u1, vA, vB, d.vdir.getOpposite(), !d.mirror); }

    /** Portal cranes (dock_crane 15 x 26): front rail on the coping line v = +-(hw+2), jib over the basin. Two on the quiet side, one on the hall side if it fits beside the office. */
    boolean cranesTemplate(int officeU0) {
        int[] sz = net.indcomplex.world.Arch.landmarkSize(d.nation, "dock_crane");
        if (sz == null) return false;
        int W = sz[0], hw = d.hw, L = d.L;
        int[] cs = d.size.equals("small") ? new int[]{-(int) (L * 0.45)} : new int[]{-(int) (L * 0.28), -(int) (L * 0.70)};
        for (int cu : cs)   // BLEND: crane 15 x 26 on the coping, rails at v = -(hw+2) and the back rail behind; ground is the plain quay
            stand("dock_crane", cu - W / 2, cu - W / 2 + W - 1, -(hw + 13), -(hw - 12), d.vdir, d.mirror);
        int cu1 = officeU0 - 1, cu0 = cu1 - (W - 1);
        if (cu0 >= -(L + 4)) stand("dock_crane", cu0, cu1, hw - 12, hw + 13);   // BLEND: hall-side crane between the basin end wall and the head office
        return true;
    }

    private boolean hallTemplate() {
        var pl = stand("dock_hall_" + d.size, d.hallU0(), d.hallU1(), d.hallV0(), d.hallV1());   // BLEND: the hall carries its own floor; the quay around it is plain concrete until Blend lands
        if (pl == null) return false;
        BlockPos bp = null; Direction bf = d.vdir.getOpposite();
        for (var m : pl.marks()) if (m.kind().equals("board")) { bp = m.pos(); bf = m.facing(); }
        if (bp == null) bp = d.at(d.hallU1() - 2, d.hallV0() + 1, deckY + 1);
        placeBoard(bp, bf);
        int W = 24, D = 22;
        int[] os = net.indcomplex.world.Arch.landmarkSize(d.nation, "dock_office");
        if (os != null) { W = os[0]; D = os[1]; }
        int ou1 = d.hallU0() - 2, ou0 = ou1 - W + 1;
        stand("dock_office", ou0, ou1, d.hallV0(), d.hallV0() + D - 1);
        officeU0 = ou0;   // BLEND: head office at the inland end of the hall, steps down to the apron road
        templated = true; return true;
    }

    private void hall(BlockState STEEL, BlockState YEL) {
        if (hallTemplate()) return;
        hallCode(STEEL, YEL);
    }

    private void hallCode(BlockState STEEL, BlockState YEL) {
        final int HH = 18;
        int hu0 = d.hallU0(), hu1 = d.hallU1(), hv0 = d.hallV0(), hv1 = d.hallV1();
        BlockState LGC = b(Blocks.LIGHT_GRAY_CONCRETE), GC = b(Blocks.GRAY_CONCRETE), GLASS = b(Blocks.GRAY_STAINED_GLASS);
        // doors in the basin-side wall
        List<int[]> doors = new ArrayList<>();
        for (int k = 0; k < 3; k++) { int c = hu0 + (int) (d.HL * (k + 0.5) / 3.0); doors.add(new int[]{c - 5, c + 4}); }
        for (int u = hu0; u <= hu1; u++) for (int v = hv0; v <= hv1; v++) {
            boolean wallU = u == hu0 || u == hu1, wallV = v == hv0 || v == hv1;
            if (!wallU && !wallV) continue;
            boolean corner = wallU && wallV;
            boolean pil = corner || (wallV ? Math.floorMod(u - hu0, 8) == 0 : Math.floorMod(v - hv0, 8) == 0);
            for (int y = 1; y <= HH; y++) {
                BlockState s;
                if (pil) s = STEEL;
                else if (y <= 3) s = GC;
                else if (y >= 14 && y <= 16) s = GLASS;
                else s = LGC;
                set(u, v, y, s);
            }
            if (v == hv0) for (int[] dr : doors) if (u >= dr[0] - 1 && u <= dr[1] + 1) {
                boolean frame = u == dr[0] - 1 || u == dr[1] + 1;
                for (int y = 1; y <= 12; y++) set(u, v, y, frame ? ((y & 1) == 0 ? YEL : b(Blocks.BLACK_CONCRETE)) : b(Blocks.AIR));
                set(u, v, 13, STEEL); set(u, v, 14, ((u & 1) == 0) ? YEL : b(Blocks.BLACK_CONCRETE));
            }
        }
        // side door at the back wall and a personnel door to the road
        int vc = (hv0 + hv1) / 2;
        for (int y = 1; y <= 5; y++) for (int dv = -2; dv <= 2; dv++) set(hu0, vc + dv, y, b(Blocks.AIR));
        // roof: shallow gable along u, stepped slabs (rise 1/4 per column)
        int yE = HH + 1;
        for (int v = hv0; v <= hv1; v++) {
            int dvIn = Math.min(v - hv0, hv1 - v), kk = dvIn / 2, yS = yE + kk / 2; boolean top = (kk & 1) == 1;
            for (int u = hu0; u <= hu1; u++) {
                boolean ridgeSky = Math.floorMod(u - hu0, 12) >= 4 && Math.floorMod(u - hu0, 12) <= 7 && kk >= 3;
                set(u, v, yS, ridgeSky ? GLASS : slab(Blocks.SMOOTH_STONE_SLAB, top));
            }
            for (int y = yE; y < yS; y++) { set(hu0, v, y, LGC); set(hu1, v, y, LGC); }                         // gable ends
        }
        // steel roof trusses, tie beams and king posts
        int yRidge = yE + ((hv1 - hv0) / 2 / 2) / 2;
        for (int u = hu0 + 4; u <= hu1 - 3; u += 8) {
            fill(u, hv0 + 1, HH, u, hv1 - 1, HH, STEEL);
            fill(u, vc, HH + 1, u, vc, yRidge - 1, STEEL);
            for (int s = 1; s <= 8; s++) { set(u, vc - s * 2, HH + s / 2 + 1, STEEL); set(u, vc + s * 2, HH + s / 2 + 1, STEEL); }
        }
        // overhead travelling crane: runways on both long walls, bridge girder, trolley and hook
        fill(hu0 + 1, hv0 + 1, 15, hu1 - 1, hv0 + 1, 15, STEEL);
        fill(hu0 + 1, hv1 - 1, 15, hu1 - 1, hv1 - 1, 15, STEEL);
        int[] ubs = d.HL >= 80 ? new int[]{hu0 + d.HL / 3 + 2, hu0 + 2 * d.HL / 3 + 2} : new int[]{hu0 + d.HL / 2 + 2};
        for (int ub : ubs) {
            fill(ub, hv0 + 1, 16, ub + 1, hv1 - 1, 17, STEEL);
            fill(ub, hv0 + 1, 15, ub + 1, hv0 + 1, 15, YEL); fill(ub, hv1 - 1, 15, ub + 1, hv1 - 1, 15, YEL);
            int tv = vc - 3;
            fill(ub, tv - 1, 14, ub + 1, tv + 1, 15, YEL);
            fill(ub, tv, 8, ub, tv, 13, b(Blocks.CHAIN).setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            set(ub, tv, 7, b(Blocks.HOPPER));
        }
        // hanging lamps
        for (int u = hu0 + 8; u <= hu1 - 6; u += 8) for (int v = hv0 + 7; v <= hv1 - 6; v += 11) {
            boolean clash = false; for (int ub : ubs) if (Math.abs(u - ub) <= 2) clash = true;
            if (clash) continue;
            fill(u, v, 15, u, v, 17, b(Blocks.CHAIN).setValue(BlockStateProperties.AXIS, Direction.Axis.Y)); set(u, v, 14, b(Blocks.SEA_LANTERN)); set(u + 1, v, 14, b(Blocks.SEA_LANTERN));
        }
        // welding bays along the far wall
        for (int k = 0; hu0 + 3 + 10 * k + 7 <= hu1 - 3; k++) {
            int a = hu0 + 3 + 10 * k;
            fill(a, hv1 - 5, 1, a, hv1 - 1, 3, b(Blocks.ORANGE_STAINED_GLASS));
            fill(a + 7, hv1 - 5, 1, a + 7, hv1 - 1, 3, b(Blocks.ORANGE_STAINED_GLASS));
            fill(a + 1, hv1 - 1, 1, a + 6, hv1 - 1, 1, b(Blocks.SMOOTH_STONE_SLAB));
            set(a + 1, hv1 - 1, 2, b(Blocks.BLAST_FURNACE)); set(a + 3, hv1 - 1, 2, b(Blocks.ANVIL)); set(a + 5, hv1 - 1, 2, b(Blocks.GRINDSTONE)); set(a + 6, hv1 - 1, 2, b(Blocks.CAULDRON));
            fill(a, hv1 - 5, 4, a + 7, hv1 - 5, 4, STEEL);
            set(a + 3, hv1 - 3, 4, b(Blocks.SEA_LANTERN)); set(a + 4, hv1 - 3, 4, b(Blocks.SEA_LANTERN));
            fill(a + 2, hv1 - 4, 0, a + 5, hv1 - 2, 0, b(Blocks.BLACKSTONE));
        }
        // plate racks at the back of the hall
        for (int k = 0; k < 3; k++) {
            int v = hv0 + 5 + k * 12;
            for (int u = hu0 + 2; u <= hu0 + 5; u++) for (int dv = 0; dv <= 9; dv++) { set(u, v + dv, 1, b(Blocks.IRON_BLOCK)); set(u, v + dv, 2, b(Blocks.IRON_BLOCK)); if (dv < 6) set(u, v + dv, 3, b(Blocks.IRON_BLOCK)); }
            for (int dv = 0; dv <= 9; dv += 9) for (int u = hu0 + 2; u <= hu0 + 5; u += 3) fill(u, v + dv, 1, u, v + dv, 4, STEEL);
        }
        // the project board, just inside the middle door
        int bu = hu1 - 2, bv = hv0 + 1;
        placeBoard(d.at(bu, bv, deckY + 1), d.w(0, -1));
    }

    // ---- naval drydock control & pump station behind the end wall
    private void pumpHouse(BlockState STEEL, BlockState YEL) {
        final int L = d.L;
        int a = -(L + 17), z = -(L + 6);
        BlockState LGC = b(Blocks.LIGHT_GRAY_CONCRETE), DS = b(Blocks.POLISHED_DEEPSLATE), GLASS = b(Blocks.GRAY_STAINED_GLASS), PARAPET = b(Blocks.POLISHED_DEEPSLATE_SLAB);
        for (int u = a; u <= z; u++) for (int v = -8; v <= 8; v++) {
            boolean edge = u == a || u == z || v == -8 || v == 8;
            boolean pilaster = (u == a || u == z || u == (a + z) / 2) && (Math.abs(v) == 8 || Math.abs(v) == 4 || v == 0);
            for (int y = 1; y <= 10; y++) {
                if (edge) {
                    boolean gallery = (u == z && Math.abs(v) <= 6 && y >= 6 && y <= 8) || (y >= 6 && y <= 7 && Math.floorMod(u + v, 3) != 0);
                    set(u, v, y, pilaster ? DS : (y <= 2 ? DS : (y == 5 || y == 9 ? STEEL : (gallery ? GLASS : LGC))));
                }
            }
            set(u, v, 10, edge ? DS : LGC);
            if (edge) set(u, v, 11, PARAPET);
            if (u == z && Math.abs(v) <= 7) set(u + 1, v, 9, DS); // cantilevered observation brow over drydock
        }
        for (int y = 1; y <= 4; y++) for (int du = -1; du <= 1; du++) set((a + z) / 2 + du, 8, y, b(Blocks.AIR));      // framed service bay entrance
        for (int i = 0; i < 3; i++) {                                                                             // high-capacity dewatering pumps & manifolds
            int v = -5 + i * 5;
            fill(a + 2, v - 1, 1, a + 5, v + 1, 3, DS); fill(a + 3, v, 4, a + 4, v, 4, b(Blocks.LIGHTNING_ROD));
            fill(a + 6, v, 2, z, v, 2, b(Blocks.OXIDIZED_COPPER)); fill(z, v, 3, z, v, 8, b(Blocks.OXIDIZED_COPPER));
            set(a + 8, v, 3, b(Blocks.SEA_LANTERN));
        }
        for (int s = -1; s <= 1; s += 2) {
            for (int y = 11; y <= 20; y++) set(a + 2, s * 6, y, y >= 18 && y % 2 == 0 ? b(Blocks.RED_CONCRETE) : STEEL);
            set(a + 2, s * 6, 21, b(Blocks.REDSTONE_LAMP));
        }
    }

    // ---- floodlight towers, lamp posts, bollards
    private void yard(BlockState STEEL, BlockState YEL) {
        final int L = d.L, hw = d.hw;
        for (int u : new int[]{-(L + 4), -4}) for (int s = -1; s <= 1; s += 2) {
            int v = s * (hw + 5);
            fill(u, v, 1, u, v, 16, STEEL);
            fill(u - 1, v - 1, 17, u + 1, v + 1, 17, b(Blocks.SEA_LANTERN));
            fill(u, v, 18, u, v, 18, b(Blocks.SEA_LANTERN));
        }
        for (int u = -(L + 2); u <= -6; u += 12) { fill(u, hw + 4, 1, u, hw + 4, 5, b(Blocks.ANDESITE_WALL)); set(u, hw + 4, 6, b(Blocks.SEA_LANTERN)); }
        for (int v = d.v0() + 2; v <= d.v1() - 2; v += 6) if (Math.abs(v) > hw + 3) set(-1, v, 1, b(Blocks.POLISHED_BLACKSTONE_WALL));
        // a stack of containers by the hall for scenery
        BlockState[] cc = {b(Blocks.RED_CONCRETE), b(Blocks.BLUE_CONCRETE), b(Blocks.ORANGE_CONCRETE), b(Blocks.GREEN_CONCRETE), b(Blocks.LIGHT_GRAY_CONCRETE)};
        int cu = d.hallU0() - 6;
        for (int i = 0; i < 5 && cu - 6 * i - 5 > d.u0() + 2; i++) for (int lvl = 0; lvl <= (i & 1); lvl++)
            fill(cu - 6 * i - 5, templated ? d.hallV1() + 4 : d.hallV0() + 4, 1 + 3 * lvl, cu - 6 * i, templated ? d.hallV1() + 6 : d.hallV0() + 6, 3 + 3 * lvl, cc[(i + lvl) % cc.length]);
    }

    // ------------------------------------------------------------------ the sorted placement list
    long[] sortedKeys() { long[] k = blocks.keySet().toLongArray(); java.util.Arrays.sort(k); return k; }
}
