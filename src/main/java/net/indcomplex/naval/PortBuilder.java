/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.function.BiConsumer;

/**
 * Draws a coastal port: concrete apron, three timber piers with piles and bollards, a gantry crane, warehouse,
 * harbor master office (with the kiosk block), container stacks, lamp posts. Coordinates are local:
 * u = toward the sea, v = lateral, h = height above the deck level (deck blocks are at h = 0).
 */
public final class PortBuilder {
    public static final int U_MIN = -24, U_MAX = 34, V_MIN = -66, V_MAX = 66;
    /** Ship berth: a 16-wide feeder moors alongside the quay edge (u=6), centre at u=16, heading +v; cranes at these v. */
    public static final int BERTH_U = 16, CRANE_A = -26, CRANE_B = 10, BOOM_H = 26;

    private final LevelAccessor lvl;
    private final BoundingBox clip;
    private final int ox, oz, deckY;
    private final Direction dir;
    private final int fx, fz, lx, lz;

    public PortBuilder(LevelAccessor lvl, BoundingBox clip, BlockPos origin, Direction dir, int deckY) {
        this.lvl = lvl; this.clip = clip; this.ox = origin.getX(); this.oz = origin.getZ(); this.dir = dir; this.deckY = deckY;
        fx = dir.getStepX(); fz = dir.getStepZ();
        Direction l = dir.getClockWise();
        lx = l.getStepX(); lz = l.getStepZ();
    }

    /** World bounding box of a port at this origin/direction (generous vertical range). */
    public static BoundingBox bounds(BlockPos origin, Direction dir, int deckY) {
        Direction l = dir.getClockWise();
        int[][] c = {{U_MIN, V_MIN}, {U_MAX, V_MAX}};
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int[] p : c) {
            int x = origin.getX() + dir.getStepX() * p[0] + l.getStepX() * p[1], z = origin.getZ() + dir.getStepZ() * p[0] + l.getStepZ() * p[1];
            minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
        }
        return new BoundingBox(minX, deckY - 40, minZ, maxX, deckY + 42, maxZ);
    }

    public static BoundingBox blendBounds(BlockPos origin, Direction dir, int deckY) {
        BoundingBox b = bounds(origin, dir, deckY);
        int m = net.indcomplex.core.Ground.MARGIN;
        return new BoundingBox(b.minX() - m, b.minY(), b.minZ() - m, b.maxX() + m, b.maxY(), b.maxZ() + m);
    }

    public static void blendLand(net.minecraft.world.level.WorldGenLevel level, BoundingBox chunkBB, BlockPos origin, Direction dir, int deckY) {
        if (net.indcomplex.core.Ground.OFF) return;
        BlockPos a = worldPos(origin, dir, -22, -16, 0, deckY), b = worldPos(origin, dir, 6, 16, 0, deckY);
        int m = net.indcomplex.core.Ground.MARGIN;
        BoundingBox clip = new BoundingBox(chunkBB.minX(), chunkBB.minY(), chunkBB.minZ(), chunkBB.maxX(), chunkBB.maxY(), chunkBB.maxZ());
        new net.indcomplex.core.Ground.Blend(level, clip, deckY).landOnly()
                .ring(Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()));
    }

    /** World position of a local (u, v, h) block of a port. */
    public static BlockPos worldPos(BlockPos origin, Direction dir, int u, int v, int h, int deckY) {
        Direction l = dir.getClockWise();
        return new BlockPos(origin.getX() + dir.getStepX() * u + l.getStepX() * v, deckY + h, origin.getZ() + dir.getStepZ() * u + l.getStepZ() * v);
    }
    /** Centre of the NPC ship berth (ship centre, x/z): alongside the quay at u = BERTH_U, v = 0. */
    public static net.minecraft.world.phys.Vec3 berthCenter(BlockPos origin, Direction dir, int deckY) {
        BlockPos p = worldPos(origin, dir, BERTH_U, 0, 0, deckY);
        return new net.minecraft.world.phys.Vec3(p.getX() + 0.5, deckY, p.getZ() + 0.5);
    }
    /** Position (x/z) of a crane rig base for lateral offset cv. */
    public static net.minecraft.world.phys.Vec3 craneBase(BlockPos origin, Direction dir, int cv, int deckY) {
        BlockPos p = worldPos(origin, dir, 0, cv, 0, deckY);
        return new net.minecraft.world.phys.Vec3(p.getX() + 0.5, deckY + BOOM_H, p.getZ() + 0.5);
    }

    private void placeById(int u, int v, int h, String id) {
        var b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(id));
        if (b.isEmpty()) return;
        BlockState st = b.get().defaultBlockState();
        if (st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) st = st.setValue(BlockStateProperties.HORIZONTAL_FACING, dir.getOpposite());
        set(u, v, h, st);
    }

    // ------------------------------------------------------------------ primitives
    private int wx(int u, int v) { return ox + fx * u + lx * v; }
    private int wz(int u, int v) { return oz + fz * u + lz * v; }
    private boolean inClip(int x, int y, int z) { return clip == null || clip.isInside(x, y, z); }
    private BlockPos at(int u, int v, int h) { return new BlockPos(wx(u, v), deckY + h, wz(u, v)); }

    private void set(int u, int v, int h, BlockState s) {
        BlockPos p = at(u, v, h);
        if (inClip(p.getX(), p.getY(), p.getZ())) lvl.setBlock(p, s, 2 | 16);
    }
    private BlockState get(int u, int v, int h) {
        BlockPos p = at(u, v, h);
        return inClip(p.getX(), p.getY(), p.getZ()) ? lvl.getBlockState(p) : Blocks.STONE.defaultBlockState();
    }
    private boolean contains(int u, int v, int h) { BlockPos p = at(u, v, h); return inClip(p.getX(), p.getY(), p.getZ()); }
    private void box(int u0, int u1, int v0, int v1, int h0, int h1, BlockState s) {
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int h = h0; h <= h1; h++) set(u, v, h, s);
    }
    private static BlockState b(Block bl) { return bl.defaultBlockState(); }
    private BlockState rotated(Block bl, Direction local) { // local direction (u+ = dir) -> world facing
        return bl.defaultBlockState();
    }

    private boolean replaceable(BlockState s) { return s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced(); }

    /** Column of material from just below the deck down to solid ground (max 28). */
    private void support(int u, int v, BlockState fill) {
        if (!contains(u, v, 0)) return;
        for (int h = -1; h >= -28; h--) {
            if (!replaceable(get(u, v, h))) break;
            set(u, v, h, fill);
        }
    }
    private void pile(int u, int v) {
        support(u, v, b(Blocks.STRIPPED_DARK_OAK_LOG));
    }
    private void clearAbove(int u0, int u1, int v0, int v1, int hMax) {
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int h = 1; h <= hMax; h++)
            if (!get(u, v, h).isAir()) set(u, v, h, b(Blocks.AIR));
    }

    // ------------------------------------------------------------------ pieces
    private void apron() {
        clearAbove(-22, 6, -16, 16, 14);
        for (int u = -22; u <= 6; u++) for (int v = -16; v <= 16; v++) {
            boolean edge = u == 6 || Math.abs(v) == 16 || u == -22;
            boolean line = (u + 22) % 7 == 0 || (Math.abs(v) % 8 == 0);
            set(u, v, 0, b(edge ? Blocks.STONE_BRICKS : (line ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE)));
            support(u, v, b(Blocks.STONE_BRICKS));
        }
        // quay edge: black bollards + fender line
        for (int v = -14; v <= 14; v += 7) { set(6, v, 1, b(Blocks.POLISHED_BLACKSTONE_WALL)); }
        // yellow safety line along the quay edge
        for (int v = -15; v <= 15; v++) set(5, v, 0, b(Blocks.YELLOW_CONCRETE));
    }

    private void pier(int u0, int u1, int v0, int v1) {
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) {
            boolean edge = v == v0 || v == v1 || u == u1;
            set(u, v, 0, b(edge ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS));
            for (int h = 1; h <= 4; h++) if (!get(u, v, h).isAir()) set(u, v, h, b(Blocks.AIR));
        }
        int mid = (v0 + v1) / 2;
        for (int u = u0; u <= u1; u += 4) {
            pile(u, v0); pile(u, v1); pile(u, mid);
            // cross beam under the deck
            for (int v = v0; v <= v1; v++) if (replaceable(get(u, v, -1))) set(u, v, -1, b(Blocks.DARK_OAK_PLANKS));
        }
        pile(u1, v0); pile(u1, v1);
        // bollards and lamps on both edges
        for (int u = u0 + 3; u <= u1 - 1; u += 6) {
            set(u, v0, 1, b(Blocks.POLISHED_BLACKSTONE_WALL));
            set(u, v1, 1, b(Blocks.POLISHED_BLACKSTONE_WALL));
        }
        for (int u = u0 + 6; u <= u1; u += 12) { lamp(u, v0); lamp(u, v1); }
        lamp(u1, mid);
    }
    private void lamp(int u, int v) {
        for (int h = 1; h <= 3; h++) set(u, v, h, b(Blocks.DARK_OAK_FENCE));
        set(u, v, 4, b(Blocks.LANTERN));
    }

    /** Container gantry crane: portal legs on the quay (u -3 and 5), boom at h=26 from u=-8 (backreach) to u=28 over a 16-wide ship. */
    private void crane(int cv) {
        BlockState y = b(Blocks.YELLOW_CONCRETE), g = b(Blocks.GRAY_CONCRETE), bars = b(Blocks.IRON_BARS), d = b(Blocks.POLISHED_BLACKSTONE);
        int top = BOOM_H - 1;
        for (int u : new int[]{-3, 5}) for (int v : new int[]{cv - 4, cv + 4}) {
            set(u, v, 0, d);
            for (int h = 1; h <= top; h++) set(u, v, h, h <= 2 ? g : y);
        }
        for (int h : new int[]{8, 16, top}) {
            for (int u = -3; u <= 5; u++) { set(u, cv - 4, h, y); set(u, cv + 4, h, y); }
            for (int v = cv - 4; v <= cv + 4; v++) { set(-3, v, h, y); set(5, v, h, y); }
        }
        // diagonal bracing (iron bars) on the sides
        for (int i = 1; i < 8; i++) for (int v : new int[]{cv - 4, cv + 4}) {
            set(-3 + i, v, 8 + i, bars); set(-3 + i, v, 7 + i, bars);
            set(5 - i, v, 16 + i, bars); set(5 - i, v, 15 + i, bars);
        }
        // boom: box girder at h = BOOM_H, truss above
        for (int u = -8; u <= 28; u++) {
            set(u, cv, BOOM_H, y); set(u, cv - 1, BOOM_H, g); set(u, cv + 1, BOOM_H, g);
            if (u % 3 == 0) { set(u, cv - 1, BOOM_H + 1, bars); set(u, cv + 1, BOOM_H + 1, bars); }
            set(u, cv, BOOM_H + 1, y);
        }
        set(29, cv, BOOM_H, g);
        // A-frame pylon with stay bars to the boom tip and back
        for (int h = BOOM_H + 1; h <= BOOM_H + 9; h++) { set(1, cv, h, y); set(2, cv, h, y); }
        for (int i = 1; i <= 17; i++) for (int k = i - 1; k <= i; k++) { set(2 + i, cv, BOOM_H + 9 - Math.round(k * 9f / 17f), bars); }
        for (int i = 1; i <= 8; i++) for (int k = i - 1; k <= i; k++) { set(1 - i, cv, BOOM_H + 9 - Math.round(k * 9f / 8f), bars); }
        // machinery house + counterweight on the backreach
        box(-6, -3, cv - 1, cv + 1, BOOM_H + 1, BOOM_H + 3, g);
        box(-8, -7, cv - 1, cv + 1, BOOM_H - 3, BOOM_H - 1, b(Blocks.RED_CONCRETE));
        set(1, cv, BOOM_H + 10, b(Blocks.REDSTONE_LAMP));
        // operator cab under the boom on the quay side
        box(7, 9, cv - 1, cv + 1, BOOM_H - 4, BOOM_H - 1, g);
        set(9, cv, BOOM_H - 3, b(Blocks.GLASS)); set(9, cv, BOOM_H - 2, b(Blocks.GLASS));
        // rails on the quay
        for (int v = cv - 6; v <= cv + 6; v++) { set(-3, v, 0, b(Blocks.POLISHED_BLACKSTONE)); set(5, v, 0, b(Blocks.POLISHED_BLACKSTONE)); }
    }

    /** Long quay along the berth: concrete deck, safety line, bollards every 10, fenders, deep dredged water alongside. */
    private void quay() {
        int v0 = -62, v1 = 62;
        clearAbove(-2, 30, v0, v1, 30);
        for (int u = -2; u <= 6; u++) for (int v = v0; v <= v1; v++) {
            boolean edge = u == 6 || v == v0 || v == v1;
            set(u, v, 0, b(edge ? Blocks.STONE_BRICKS : (v % 12 == 0 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.GRAY_CONCRETE)));
            support(u, v, b(Blocks.STONE_BRICKS));
        }
        for (int v = v0; v <= v1; v++) set(5, v, 0, b(Blocks.YELLOW_CONCRETE));
        for (int v = v0 + 4; v <= v1 - 4; v += 10) { set(6, v, 1, b(Blocks.POLISHED_BLACKSTONE_WALL)); set(6, v + 1, 1, b(Blocks.POLISHED_BLACKSTONE_WALL)); }
        for (int v = v0 + 2; v <= v1 - 2; v += 8) { for (int h = -3; h <= -1; h++) set(7, v, h, b(Blocks.DARK_OAK_LOG)); set(7, v, 0, b(Blocks.DARK_OAK_FENCE)); }
        for (int v = v0 + 8; v <= v1 - 8; v += 20) lamp(3, v);
        // no land left standing at deck height beside the berth: it showed as a grass ledge in the water along the quay
        for (int u = 7; u <= 28; u++) for (int v = v0 - 4; v <= v1 + 4; v++) {
            BlockState st = get(u, v, 0);
            if (!st.isAir() && st.getFluidState().isEmpty() && (net.indcomplex.world.Natural.natural(st) || net.indcomplex.factions.PlayerThings.natural(st))) set(u, v, 0, b(Blocks.AIR));
        }
        // dredge: >= 7 deep alongside the whole berth (u 7..28) over the length of the quay +/- 4
        for (int u = 7; u <= 28; u++) for (int v = v0 - 4; v <= v1 + 4; v++) {
            for (int h = -1; h >= -8; h--) {
                if (deckY + h <= lvl.getMinBuildHeight()) break;
                BlockState st = get(u, v, h);
                if (st.is(Blocks.BEDROCK)) break;
                if (st.getFluidState().isEmpty() || !st.getFluidState().isSource()) set(u, v, h, b(Blocks.WATER));
            }
        }
        // service containers next to each crane (not under the lift point)
        containerStack(1, CRANE_A - 16, 2); containerStack(1, CRANE_A + 10, 3); containerStack(1, CRANE_B + 10, 2);
    }
    private void containerStack(int u0, int v0, int levels) {
        Block[] cols = {Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.YELLOW_CONCRETE};
        for (int lv = 0; lv < levels; lv++) {
            Block c = cols[(u0 + v0 + lv * 3 & 7) % cols.length];
            box(u0, u0 + 2, v0, v0 + 11, 1 + lv * 3, 3 + lv * 3, b(c));
            for (int v = v0 + 2; v <= v0 + 10; v += 4) for (int h = 1; h <= 3; h++) { set(u0 + 3 > u0 + 2 ? u0 + 2 : u0, v, h + lv * 3, b(Blocks.GRAY_CONCRETE)); }
        }
    }

    private void office() {
        // harbor master office u -21..-13, v -14..-6: white walls, blue roof, big windows, door facing the sea
        for (int u = -21; u <= -13; u++) for (int v = -14; v <= -6; v++) {
            boolean wall = u == -21 || u == -13 || v == -14 || v == -6;
            boolean corner = (u == -21 || u == -13) && (v == -14 || v == -6);
            for (int h = 1; h <= 4; h++) {
                BlockState st = b(Blocks.AIR);
                if (wall) {
                    st = (h <= 1 || h == 4 || corner) ? b(Blocks.WHITE_CONCRETE) : b(Blocks.GLASS_PANE);
                    if (!corner && h == 4) st = b(Blocks.BLUE_CONCRETE);
                }
                set(u, v, h, st);
            }
            set(u, v, 5, b(Blocks.SMOOTH_STONE_SLAB));
            boolean ring = u == -21 || u == -13 || v == -14 || v == -6;
            set(u, v, 5, ring ? b(Blocks.BLUE_CONCRETE) : b(Blocks.WHITE_CONCRETE));
            set(u, v, 0, b(Blocks.POLISHED_ANDESITE));
        }
        for (int v = -15; v <= -5; v++) { set(-22, v, 5, b(Blocks.BLUE_CONCRETE)); set(-12, v, 5, b(Blocks.BLUE_CONCRETE)); }
        for (int u = -22; u <= -12; u++) { set(u, -15, 5, b(Blocks.BLUE_CONCRETE)); set(u, -5, 5, b(Blocks.BLUE_CONCRETE)); }
        // door (sea side, u = -13) 2 high at v = -10
        set(-13, -10, 1, b(Blocks.AIR)); set(-13, -10, 2, b(Blocks.AIR)); set(-13, -10, 3, b(Blocks.AIR));
        set(-13, -11, 1, b(Blocks.AIR)); set(-13, -11, 2, b(Blocks.AIR)); set(-13, -11, 3, b(Blocks.AIR));
        // roof beacon
        for (int h = 6; h <= 8; h++) set(-17, -10, h, b(Blocks.IRON_BARS));
        set(-17, -10, 9, b(Blocks.SEA_LANTERN));
        // kiosk faces the door (east/sea side = dir)
        BlockState kiosk = Naval.HARBOR_MASTER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
        set(-15, -10, 1, kiosk);
        // (no barrels beside the desk: the harbor master ended up standing on one)
        set(-19, -13, 1, b(Blocks.BOOKSHELF)); set(-19, -12, 1, b(Blocks.BOOKSHELF)); set(-19, -7, 1, b(Blocks.BOOKSHELF)); set(-19, -8, 1, b(Blocks.BOOKSHELF));
        set(-17, -10, 4, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        set(-17, -10, 5, b(Blocks.WHITE_CONCRETE));
    }

    private void warehouse() {
        // u -22..-9, v 5..15
        box(-22, -9, 5, 15, 1, 6, b(Blocks.GRAY_CONCRETE));
        box(-21, -10, 6, 14, 1, 5, b(Blocks.AIR));
        box(-22, -9, 5, 15, 7, 7, b(Blocks.SMOOTH_STONE_SLAB));
        box(-23, -8, 4, 16, 7, 7, b(Blocks.SMOOTH_STONE_SLAB));
        box(-22, -9, 5, 15, 6, 6, b(Blocks.GRAY_CONCRETE));
        box(-21, -10, 6, 14, 6, 6, b(Blocks.GRAY_CONCRETE));
        // door: wide opening facing the sea (u = -9)
        box(-9, -9, 8, 12, 1, 4, b(Blocks.AIR));
        for (int v = 8; v <= 12; v++) set(-9, v, 5, b(Blocks.IRON_BARS));
        // warning stripes on door frame
        for (int h = 1; h <= 5; h++) { set(-9, 7, h, b(Blocks.YELLOW_CONCRETE)); set(-9, 13, h, b(Blocks.YELLOW_CONCRETE)); }
        // high windows
        for (int v = 7; v <= 13; v += 2) { set(-22, v, 5, b(Blocks.GLASS_PANE)); set(-22, v, 4, b(Blocks.GLASS_PANE)); }
        for (int u = -20; u <= -12; u += 2) { set(u, 15, 5, b(Blocks.GLASS_PANE)); set(u, 5, 5, b(Blocks.GLASS_PANE)); }
        // interior cargo
        for (int v = 7; v <= 13; v += 3) { set(-20, v, 1, b(Blocks.BARREL)); set(-20, v, 2, b(Blocks.BARREL)); set(-19, v, 1, b(Blocks.CHEST)); }
        set(-12, 6, 1, b(Blocks.CRAFTING_TABLE)); set(-12, 14, 1, b(Blocks.ANVIL));
        for (int v = 7; v <= 13; v += 3) set(-17, v, 6, b(Blocks.LANTERN));
    }

    private void containers() {
        Block[] cols = {Blocks.RED_CONCRETE, Blocks.BLUE_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.ORANGE_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.YELLOW_CONCRETE};
        int[][] spots = {{-9, -5, 3}, {-5, -5, 2}};
        int k = 0;
        for (int[] s : spots) {
            for (int lv = 0; lv < s[2]; lv++) {
                Block c = cols[(k * 2 + lv) % cols.length];
                for (int u = s[0]; u <= s[0] + 2; u++) for (int v = s[1]; v <= s[1] + 5; v++) {
                    set(u, v, 1 + lv * 2, b(c)); set(u, v, 2 + lv * 2, b(c));
                }
                for (int h = 1; h <= 2; h++) set(s[0] + 1, s[1], h + lv * 2, b(Blocks.GRAY_CONCRETE));
            }
            k++;
        }
    }

    private void shipyardShed() {
        // Bayside Shipyard boat shed on the apron: u -11..-3, v -17..-10, open to the sea (u = -3)
        box(-11, -3, -17, -10, 1, 5, b(Blocks.SPRUCE_PLANKS));
        box(-10, -4, -16, -11, 1, 4, b(Blocks.AIR));
        box(-10, -3, -16, -11, 1, 4, b(Blocks.AIR));
        box(-12, -2, -18, -9, 6, 6, b(Blocks.SPRUCE_SLAB));
        box(-11, -3, -17, -10, 5, 5, b(Blocks.SPRUCE_PLANKS));
        for (int u = -11; u <= -3; u += 4) for (int h = 1; h <= 5; h++) { set(u, -17, h, b(Blocks.STRIPPED_SPRUCE_LOG)); set(u, -10, h, b(Blocks.STRIPPED_SPRUCE_LOG)); }
        for (int h = 1; h <= 3; h++) set(-3, -13, h, b(Blocks.AIR));
        for (int v = -16; v <= -11; v++) for (int h = 1; h <= 3; h++) if (v != -14 && v != -13) set(-3, v, h, h == 2 ? b(Blocks.GLASS_PANE) : b(Blocks.SPRUCE_PLANKS));
        for (int v = -16; v <= -11; v += 1) for (int h = 1; h <= 3; h++) if (v == -14 || v == -13 || v == -12) set(-3, v, h, b(Blocks.AIR));
        set(-9, -16, 1, b(Blocks.ANVIL)); set(-7, -16, 1, b(Blocks.GRINDSTONE)); set(-5, -16, 1, b(Blocks.BARREL));
        set(-9, -11, 1, b(Blocks.CHEST)); set(-9, -12, 1, b(Blocks.BARREL));
        set(-6, -13, 4, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        for (int u = -9; u <= -5; u += 2) { set(u, -17, 3, b(Blocks.GLASS_PANE)); set(u, -10, 3, b(Blocks.GLASS_PANE)); }
    }

    private void flagPole() {
        for (int h = 1; h <= 14; h++) set(-1, 16, h, b(Blocks.IRON_BARS));
        for (int h = 11; h <= 13; h++) for (int u = -4; u <= -2; u++) set(u, 16, h, b(h == 12 ? Blocks.WHITE_WOOL : Blocks.BLUE_WOOL));
    }

    /** Draw everything inside the clip box. npcSpawner is called for positions inside the clip. */
    public void build(BiConsumer<String, BlockPos> npcSpawner) {
        apron();
        quay();
        crane(CRANE_A);
        crane(CRANE_B);
        office();
        warehouse();
        containers();
        shipyardShed();
        flagPole();
        placeById(2, -22, 1, "indcomplex:fuel_pump"); placeById(2, 22, 1, "indcomplex:fuel_pump");
        placeById(5, 6, 1, "indcomplex:export_dock");
        placeById(-20, 13, 1, "indcomplex:secured_crate"); placeById(-20, 10, 1, "indcomplex:secured_crate"); placeById(-20, 7, 1, "indcomplex:secured_crate");
        placeById(-19, 13, 1, "indcomplex:secured_crate"); placeById(-19, 10, 1, "indcomplex:secured_crate"); placeById(-18, 13, 2, "indcomplex:secured_crate");
        // NPCs
        if (npcSpawner != null) {
            if (contains(-9, 10, 1)) npcSpawner.accept("guard", at(-8, 10, 1));
            if (contains(3, -3, 1)) npcSpawner.accept("guard", at(3, -3, 1));
            if (contains(3, 12, 1)) npcSpawner.accept("guard", at(3, 12, 1));
            if (contains(-14, -10, 1)) npcSpawner.accept("harbormaster", at(-14, -10, 1));
            if (contains(-7, -13, 1)) npcSpawner.accept("shipwright", at(-7, -13, 1));
        }
    }

    /** Standard NPC hook: Hooks.spawnNpc (null result is fine when the NPC module isn't present). */
    public static final java.util.concurrent.ConcurrentLinkedQueue<Object[]> DEFERRED_NPCS = new java.util.concurrent.ConcurrentLinkedQueue<>();
    public static void drainNpcs(net.minecraft.server.level.ServerLevel level) {
        Object[] a; int n = 0;
        while (n++ < 8 && (a = DEFERRED_NPCS.peek()) != null) {
            BlockPos p = (BlockPos) a[1];
            if (!net.indcomplex.core.ChunkGate.has(level, p)) break;    // wait until the chunk is fully there
            DEFERRED_NPCS.poll();
            spawnNpcNow(level, (String) a[0], p);
        }
    }
    public static void spawnNpc(ServerLevelAccessor level, String kind, BlockPos pos) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel)) { DEFERRED_NPCS.add(new Object[]{kind, pos.immutable()}); return; }
        spawnNpcNow(level, kind, pos);
    }
    private static void spawnNpcNow(ServerLevelAccessor level, String kind, BlockPos pos) {
        try {
            if (level.getLevel() == null) return;
            if (kind.equals("guard")) Hooks.spawnGuard.spawn(level.getLevel(), pos, null, "port");
            else if (kind.equals("harbormaster")) Hooks.spawnNpc.spawn(level.getLevel(), pos, "port_authority", "harbormaster");
            else Hooks.spawnNpc.spawn(level.getLevel(), pos, "bayside_shipyard", "clerk");
        } catch (Exception ignored) {}
    }
}
