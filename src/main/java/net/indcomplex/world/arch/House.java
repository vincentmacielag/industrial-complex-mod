/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world.arch;

import java.util.Random;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Lamps;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Front generator + shell + roof for one house (canonical frame, see Buf). */
public final class House {
    static final Direction OUT = Direction.SOUTH, IN = Direction.NORTH, E = Direction.EAST, W_ = Direction.WEST;
    final Buf b; final St st; final Random r; final int w, d, n; final String use, nation; final St.T tp; final boolean rural, corner;
    final int fv0, ci, ri, wh, pitch, cap; final boolean jetty; final int dc, p, ground; final int su; final boolean stairsLeft;
    final BlockState up, low, wood; final Mat roof; final Block[] cloth;
    final boolean[] winCol; // window columns
    int fvTop;

    public static int build(Arch.Put put, String nation, String useIn, int x, int y, int z, int width, int depth, int floors, Direction front, long seed) {
        House h = new House(nation, useIn, width, depth, Math.max(1, Math.min(5, floors)), seed);
        h.make();
        h.b.connect();
        h.b.flush(put, front, x, y, z);
        return h.height();
    }

    public House(String nation, String useIn, int width, int depth, int floors, long seed) {
        this.nation = nation; this.st = St.of(nation); String u0 = useIn == null ? "home" : useIn;
        corner = u0.endsWith("_corner"); if (corner) u0 = u0.substring(0, u0.length() - 7);
        rural = u0.equals("rural_home"); this.use = rural ? "home" : u0;
        r = new Random(seed * 0x9E3779B97F4A7C15L + 0x1234567L); w = Math.max(5, width); d = Math.max(7, depth); n = floors;
        St.T[] list = rural ? st.rural : st.town;
        St.T t0 = list[r.nextInt(list.length)];
        int roofK = t0.roof(); if (w > 11 && roofK == St.GFRONT) roofK = St.CROSS; if (w < 7 && roofK == St.CROSS) roofK = St.GSIDE;
        int fvT = t0.fv(); if (d < 10 && fvT == 2 && n > 1) fvT = 1;
        if (n >= 4 && (roofK == St.GFRONT || roofK == St.CROSS)) roofK = St.HIP;
        tp = new St.T(roofK, t0.pitch(), t0.cap(), fvT, t0.jetty() && fvT == 1 && n > 1, t0.bal(), t0.pat(), t0.ground(), t0.chim());
        fv0 = tp.fv(); jetty = tp.jetty(); pitch = tp.pitch(); cap = tp.cap();
        ci = r.nextInt(st.up.length); ri = r.nextInt(st.roofs.length);
        up = st.up[ci]; low = st.low[r.nextInt(st.low.length)]; roof = st.roofs[ri]; cloth = st.cloth;
        wood = switch (nation) { case "tarnfell", "kaldera" -> st.accent; case "sunreach" -> Buf.bs(new String[]{"white_concrete", "light_blue_terracotta", "white_terracotta", "lime_terracotta"}[r.nextInt(4)]); default -> up; };
        wh = r.nextInt(3) == 0 ? 1 : 2; dc = w / 2; p = w <= 8 ? 2 : 3;
        boolean arcOk = fv0 == 1;
        int g = switch (use) { case "shop", "cafe" -> St.G_SHOP; case "warehouse", "workshop" -> St.G_GATE; case "office", "inn" -> tp.ground() == St.G_ARCADE && arcOk ? St.G_ARCADE : St.G_PLAIN;
            default -> tp.ground() == St.G_ARCADE && arcOk ? St.G_ARCADE : St.G_PLAIN; };
        if (g == St.G_SHOP && fv0 == 2) g = St.G_PLAIN;
        ground = g;
        stairsLeft = r.nextBoolean(); su = stairsLeft ? 1 : w - 2;
        winCol = new boolean[w];
        for (int k = -w; k <= w; k++) { int c = dc + k * p; if (c >= 1 && c <= w - 2) winCol[c] = true; }
        b = new Buf(w, d, 4 * n + 18);
    }

    int fvOf(int f) { return f == 0 ? fv0 : (jetty || ground == St.G_ARCADE ? fv0 - 1 : fv0); }
    boolean hasStairsUp(int f) { return f < n - 1 || tp.roof() == St.FLAT; }
    int height() { int top = 0; for (int y = 0; y < b.H; y++) for (int i = 0; i < b.W * b.D; i++) if (b.a[y * b.W * b.D + i] != null && !b.a[y * b.W * b.D + i].isAir()) top = y; return top - Buf.YO + 1; }

    BlockState upWall(int u, int ry, int f) {
        switch (tp.pat()) {
            case St.P_WOOD: return (ry == 0) ? st.beam : wood;
            case St.P_BAND: if (ry == 1) return st.accent; break;
            case St.P_QUOIN: if ((u == 0 || u == w - 1) && ((ry + f) & 1) == 0) return st.accent; break;
            case St.P_PAINT: if (ry == 3) return (u + f) % 2 == 0 ? st.accent : up; if (ry == 1 && (u % 4 == 1)) return st.accent; if (ry == 2 && (u % 4 == 2) && !winCol[u]) return st.accent; break;
            case St.P_PANEL: if (u % 4 == 0 || ry == 0) return st.accent; break;
            case St.P_LATTICE: if (u % 2 == 0 && !winCol[u]) return st.post; if (ry == 2 && !winCol[u]) return st.beam; break;
            case St.P_TIMBER: if (u == 0 || u == w - 1 || Math.floorMod(u - dc, p) == p - 1) return st.post; if (ry == 3 && r.nextInt(5) == 0) return st.post; break;
            default: break;
        }
        return up;
    }
    BlockState bandBlock(int f) { return switch (tp.pat()) { case St.P_TIMBER, St.P_WOOD, St.P_LATTICE -> Buf.log(st.beam.getBlock(), Direction.Axis.X); case St.P_BAND, St.P_QUOIN, St.P_PANEL -> st.accent; default -> st.trim.f(); }; }

    void make() {
        BlockState air = Buf.AIR;
        // foundation and porch
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) {
            if (st.stilts) { if ((u == 0 || u == w - 1 || u == dc) && (v % 4 == 0 || v == d - 1)) for (int y = -1; y >= -4; y--) b.set(u, v, y, st.beam); b.set(u, v, -1, st.floorU); }
            else { for (int y = -1; y >= -2; y--) b.set(u, v, y, st.base); }
        }
        for (int u = 0; u < w; u++) for (int v = 0; v < fv0; v++) b.set(u, v, 0, ((u + v) & 1) == 0 || fv0 == 1 ? st.paving : st.paving2);
        for (int f = 0; f < n; f++) floor(f);
        for (int f = 0; f < n; f++) if (hasStairsUp(f)) stairs(f);
        roof();
        for (int f = 0; f < n; f++) { Furn.furnish(this, f); lamps(f); }
        entrance();
        if (!nation.equals("dust_reckoning") && st.vines) vines();
    }

    void floor(int f) {
        int y0 = 4 * f, fv = fvOf(f); boolean g = f == 0;
        for (int u = 0; u < w; u++) for (int v = fv; v < d; v++) {
            boolean edge = u == 0 || u == w - 1 || v == fv || v == d - 1;
            b.set(u, v, y0, edge ? (v == fv ? (g ? st.base : bandBlock(f)) : (g ? st.base : (u == 0 || u == w - 1) ? bandBlock(f) : bandBlock(f))) : (g ? st.floorG : st.floorU));
        }
        // jetty / arcade overhang: slab edge extends to fv (already), corbels below on f>=1 when jetty
        if (f >= 1 && fv < fv0 && ground != St.G_ARCADE) for (int u = 1; u < w - 1; u += 2) b.set(u, fv, y0 - 1, st.trim.stair(IN, true));
        // walls
        for (int ry = 1; ry <= 3; ry++) for (int u = 0; u < w; u++) for (int v = fv; v < d; v++) {
            boolean side = u == 0 || u == w - 1, back = v == d - 1, frontW = v == fv;
            if (!side && !back && !frontW) { b.set(u, v, y0 + ry, Buf.AIR); continue; }
            BlockState s;
            if (frontW) s = frontCell(f, u, ry); else if (g) s = (side && (u == 0 || u == w - 1) && ry <= 3) ? groundSide(u, v, ry) : groundSide(u, v, ry); else s = (tp.pat() == St.P_WOOD) ? wood : sideUp(u, v, ry, f);
            if (back && !side) { s = g ? groundSide(u, v, ry) : (tp.pat() == St.P_WOOD ? wood : upWall(u, ry, f)); if (ry == 2 && u >= 2 && u <= w - 3 && (u % 3 == 1)) s = st.pane.defaultBlockState(); }
            if (corner && side && ry == 2 && v >= fv + 2 && v <= d - 3 && (v % 3 == 0)) s = st.pane.defaultBlockState();
            b.set(u, v, y0 + ry, s);
        }
        if (g) groundFront();
        else upperFront(f);
    }
    BlockState groundSide(int u, int v, int ry) { if (tp.pat() == St.P_WOOD && st.id.equals("saltmarsh")) return wood; return (u == 0 || u == w - 1) && (v == d - 1 || v == fv0) ? st.post : low; }
    BlockState sideUp(int u, int v, int ry, int f) { return (v == d - 1 || v == fvOf(f)) && tp.pat() != St.P_PLAIN ? upWall(u, ry, f) : (tp.pat() == St.P_BAND && ry == 1 ? st.accent : up); }

    /** the wall cell of the front plane for floor f. */
    BlockState frontCell(int f, int u, int ry) {
        boolean g = f == 0;
        if (g) {
            if (u == 0 || u == w - 1) return st.post;
            return switch (ground) {
                case St.G_SHOP -> (u % 4 == 0) ? st.post : (ry == 1 ? low : st.pane.defaultBlockState());
                case St.G_GATE -> (u == 0 || u == w - 1) ? st.post : low;
                default -> low;
            };
        }
        if (u == 0 || u == w - 1) return tp.pat() == St.P_WOOD ? st.beam : (tp.pat() == St.P_PLAIN ? up : (tp.pat() == St.P_QUOIN ? upWall(u, ry, f) : st.post));
        return upWall(u, ry, f);
    }

    void groundFront() {
        int fv = fv0, y0 = 0; BlockState pane = st.pane.defaultBlockState();
        // plain windows
        if (ground == St.G_PLAIN || ground == St.G_ARCADE) {
            for (int c = 1; c <= w - 2; c++) if (winCol[c] && Math.abs(c - dc) >= 2 - (p == 3 ? 0 : 0)) win(0, c, fv, wh == 1 ? 1 : 2, true);
        }
        if (ground == St.G_ARCADE) {
            int pitch = 3;
            for (int u = 0; u < w; u += 1) if (u % pitch == 0 || u == w - 1) for (int ry = 1; ry <= 3; ry++) b.set(u, 0, ry, ry == 3 && false ? st.trim.f() : st.post);
            for (int u = 1; u < w - 1; u++) if (u % pitch != 0 && !(w - 1 - u < 1)) { int pr = u % pitch; int left = u - (u % pitch);
                if (pr == 1) b.set(u, 0, 3, st.trim.stair(W_, true)); else if (pr == 2 && u + 1 <= w - 1 && ((u + 1) % pitch == 0 || u + 1 == w - 1)) b.set(u, 0, 3, st.trim.stair(E, true)); else b.set(u, 0, 3, st.trim.slab(true)); }
            for (int u = 0; u < w; u++) b.set(u, 0, 4, bandBlock(0));
        }
        if (ground == St.G_SHOP) {
            // shop window run with sill, doors handled in entrance(); awning
            for (int u = 1; u <= w - 2; u++) if (Math.abs(u - dc) >= 2 && u % 4 != 0) { b.set(u, fv, 1, low); b.set(u, fv, 2, pane); b.set(u, fv, 3, pane); }
            awning(fv, 3, 1, w - 2);
        }
        if (ground == St.G_GATE) {
            // wide gate: 2 doors + transom, windows high
            for (int c = 1; c <= w - 2; c++) if (winCol[c] && Math.abs(c - dc) >= 2) { b.set(c, fv, 3, pane); b.set(c, fv, 2, pane); }
        }
        // planter beds / flower boxes in front of windows
        if (st.flowers && ground != St.G_SHOP) for (int c = 1; c <= w - 2; c++) if (winCol[c] && Math.abs(c - dc) >= 2) {
            if (fv0 >= 1 && b.empty(c, fv - 1, 1) && ground != St.G_ARCADE) { b.set(c, fv - 1, 1, Buf.bs("dark_oak_planks")); b.set(c, fv - 1, 2, Buf.bs(st.potted[r.nextInt(st.potted.length)])); }
        }
        if (fv0 == 2) porch(0);
    }

    void upperFront(int f) {
        int fv = fvOf(f), y0 = 4 * f; BlockState air = Buf.AIR;
        boolean balc = tp.bal() == St.B_WALK && fv0 == 2 && f == 1 && n >= 2;
        for (int c = 1; c <= w - 2; c++) if (winCol[c]) {
            boolean balcDoor = c == dc && (tp.bal() == St.B_JULIET || balc || tp.bal() == St.B_ESCAPE);
            win(f, c, fv, wh, !balcDoor);
            if (balcDoor && tp.bal() == St.B_JULIET) { b.set(c, fv - 1 < 0 ? fv : fv - 1, y0 + 1, st.trim.slab(true)); if (fv > 0) { for (int cc = c - 1; cc <= c + 1; cc++) { if (cc >= 1 && cc <= w - 2) { b.set(cc, fv - 1, y0, st.trim.slab(true)); b.set(cc, fv - 1, y0 + 1, st.rail); } } b.set(c, fv, y0 + 2, Buf.AIR); b.set(c, fv, y0 + 1, st.door.defaultBlockState().setValue(DoorBlock.FACING, IN).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)); b.set(c, fv, y0 + 2, st.door.defaultBlockState().setValue(DoorBlock.FACING, IN).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)); } }
        }
        if (balc) { // carved balcony: platform v=1, railing at v=0, posts to the roof
            for (int u = 1; u <= w - 2; u++) { b.set(u, 1, y0, st.trim.slab(true)); BlockState rl = (u % 2 == 0) ? st.rail : Buf.trap(st.shutter, OUT, true, false); b.set(u, 0, y0 + 1, (u == 1 || u == w - 2 || u % 2 == 0) ? st.rail : st.rail); if (u % 3 == 0 && st.flowers) b.set(u, 0, y0 + 2, Buf.bs(st.potted[r.nextInt(st.potted.length)])); }
            b.set(1, 0, y0 + 2, st.rail); b.set(w - 2, 0, y0 + 2, st.rail); b.set(1, 0, y0 + 3, st.rail); b.set(w - 2, 0, y0 + 3, st.rail);
            for (int u = 1; u <= w - 2; u++) b.set(u, 0, y0, st.beam == null ? st.post : Buf.log(st.beam.getBlock(), Direction.Axis.X));
            for (int u = 1; u <= w - 2; u += 2) b.set(u, 1, y0 - 1, st.trim.stair(IN, true));
        }
        if (tp.bal() == St.B_ESCAPE && fv > 0) { for (int u = 1; u <= w - 2; u++) { b.set(u, fv - 1, y0, Buf.bs("polished_blackstone_slab").setValue(SlabBlock.TYPE, SlabType.TOP)); } for (int u = 1; u <= w - 2; u++) b.set(u, fv - 1, y0 + 1, st.rail); }
        // shutters and flower boxes
        if (p == 3) for (int c = 1; c <= w - 2; c++) if (winCol[c] && !(c == dc && (tp.bal() == St.B_ESCAPE))) for (int sdir = -1; sdir <= 1; sdir += 2) { int s = c + sdir; if (s >= 1 && s <= w - 2 && !winCol[s] && fv > 0)
            for (int ry = 2; ry < 2 + wh; ry++) b.set(s, fv - 1, y0 + ry, Buf.trap(st.shutter, OUT, true, false)); }
        if ((tp.bal() == St.B_BOXES || st.flowers) && fv > 0 && !balc) for (int c = 1; c <= w - 2; c++) if (winCol[c] && !(c == dc && tp.bal() == St.B_JULIET)) {
            b.set(c, fv - 1, y0 + 1, Buf.trap(st.shutter, OUT, false, true)); if (st.flowers) b.set(c, fv - 1, y0 + 2, Buf.bs(st.potted[r.nextInt(st.potted.length)])); }
    }

    /** window of height h at floor f, column c, front plane fv; glass pane with set-back sill. */
    void win(int f, int c, int fv, int h, boolean glass) {
        int y0 = 4 * f; BlockState pane = st.pane.defaultBlockState();
        for (int ry = 2; ry < 2 + h; ry++) b.set(c, fv, y0 + ry, pane);
        b.set(c, fv, y0 + 1, tp.pat() == St.P_PLAIN || tp.pat() == St.P_PANEL ? st.accent : (f == 0 ? low : up));
        if (fv > 0 && tp.pat() != St.P_PANEL) b.set(c, fv - 1, y0 + 1, b.get(c, fv - 1, y0 + 1)); // keep
        // lintel stone above (ry = 2+h) when it is a wall row
        if (2 + h <= 3) b.set(c, fv, y0 + 2 + h, tp.pat() == St.P_QUOIN || tp.pat() == St.P_BAND ? st.accent : (f == 0 ? low : up));
    }

    void awning(int fv, int ry, int u0, int u1) {
        int c1 = r.nextInt(cloth.length), c2 = (c1 + 1 + r.nextInt(cloth.length - 1)) % cloth.length; if (cloth[c2] == cloth[c1]) c2 = (c1 + 1) % cloth.length;
        if (fv < 1) return;
        for (int u = u0; u <= u1; u++) { b.set(u, fv - 1, ry + 0, ((u + 1) / 1) % 2 == 0 ? cloth[c1].defaultBlockState() : cloth[c2].defaultBlockState()); }
        for (int u = u0; u <= u1; u++) if (u % 2 == 0) b.set(u, fv - 1, ry - 1, Buf.trap(Buf.blk("jungle_trapdoor"), OUT, true, true));
    }

    void porch(int y0) {
        // porch under the roof overhang: posts at the corners and every 3, railing between, gap for the door
        for (int u = 0; u < w; u++) { boolean postU = u == 0 || u == w - 1 || u % 4 == 2; if (postU && !(Math.abs(u - dc) <= 1)) for (int ry = 1; ry <= 3; ry++) b.set(u, 0, ry, st.post);
            else if (Math.abs(u - dc) > 1) b.set(u, 0, 1, st.rail); }
        for (int u = 1; u < w - 1; u++) { b.set(u, 1, 0, u % 2 == 0 ? st.floorU : st.paving2); }
        b.set(dc - 1, 0, 3, st.post); b.set(dc + 1, 0, 3, st.post);
        for (int ry = 1; ry <= 2; ry++) { b.set(dc - 1, 0, ry, st.post); b.set(dc + 1, 0, ry, st.post); }
        for (int u = 0; u < w; u++) b.set(u, 0, 4, st.trim.f());
        for (int u = 1; u < w; u += 2) if (st.flowers && u != dc && Math.abs(u - dc) > 1) b.set(u, 0, 2, Buf.bs("flowering_azalea_leaves").setValue(LeavesBlock.PERSISTENT, true));
    }

    void entrance() {
        int fv = fv0; boolean gate = ground == St.G_GATE;
        BlockState dl = st.door.defaultBlockState().setValue(DoorBlock.FACING, IN).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState du = dl.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        for (int ry = 1; ry <= 3; ry++) b.set(dc, fv, ry, Buf.AIR);
        b.set(dc, fv, 1, dl); b.set(dc, fv, 2, du);
        if (gate) { for (int ry = 1; ry <= 2; ry++) b.set(dc + 1, fv, ry, Buf.AIR); b.set(dc, fv, 1, dl.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT)); b.set(dc, fv, 2, du.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT)); b.set(dc + 1, fv, 1, dl.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT)); b.set(dc + 1, fv, 2, du.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT)); b.set(dc, fv, 3, st.pane.defaultBlockState()); b.set(dc + 1, fv, 3, st.pane.defaultBlockState()); }
        else { b.set(dc, fv, 3, st.pane.defaultBlockState()); }
        // door stoop, planters, lamp
        if (fv >= 1) { b.set(dc, fv - 1, 0, st.paving2); if (fv0 == 1) { b.set(dc - 1, fv - 1, 0, st.paving2); b.set(dc + 1, fv - 1, 0, st.paving2); } }
        if (fv0 == 1 && ground != St.G_ARCADE && ground != St.G_SHOP) { b.set(dc, 0, 3, st.trim.slab(false)); b.set(dc - 1, 0, 3, st.trim.stair(IN, true)); b.set(dc + 1, 0, 3, st.trim.stair(IN, true)); if (!gate) { b.set(dc - 1, 0, 2, st.post); b.set(dc + 1, 0, 2, st.post); b.set(dc - 1, 0, 1, st.post); b.set(dc + 1, 0, 1, st.post); b.set(dc - 1, 0, 3, st.trim.slab(false)); b.set(dc + 1, 0, 3, st.trim.slab(false)); } }
        BlockState lamp = Lamps.wall(OUT);
        int lx = gate ? dc - 2 : dc + 2; if (w >= 7 && fv >= 1) b.set(Math.max(1, Math.min(w - 2, gate ? dc - 2 : dc + (ground == St.G_PLAIN || ground == St.G_ARCADE ? 1 : 2))), fv0 == 1 && ground == St.G_ARCADE ? 1 : fv - 1 < 0 ? fv : (fv0 == 2 ? fv - 1 : fv - 1), 2, Lamps.wall(OUT));
    }

    void stairs(int f) {
        int y0 = 4 * f, fv = fvOf(f);
        for (int k = 0; k < 4; k++) { int v = d - 2 - k; BlockState s = Buf.stair(Buf.blk("spruce_stairs"), OUT, false); b.set(su, v, y0 + 1 + k, s); }
        // hole in the slab above (k=1,2); k=3 is the stair itself at slab level
        b.set(su, d - 3, y0 + 4, Buf.AIR); b.set(su, d - 4, y0 + 4, Buf.AIR);
        b.set(su, d - 5, y0 + 4, Buf.stair(Buf.blk("spruce_stairs"), OUT, false));
        // stairs side rail (inside, room side)
        int side = stairsLeft ? 2 : w - 3;
        if (f + 1 <= n) { b.set(side, d - 5, y0 + 5, st.rail); b.set(side, d - 6 + 0, y0 + 5, Buf.AIR); }
    }

    void lamps(int f) {
        int y0 = 4 * f, fv = fvOf(f); int iw = w - 2, id = d - 2 - fv;
        int nu = Math.max(1, Math.round(iw / 5f)), nv = Math.max(1, Math.round(id / 5f));
        for (int i = 0; i < nu; i++) for (int j = 0; j < nv; j++) {
            int u = 1 + (int) ((i + 0.5) * iw / nu), v = fv + 1 + (int) ((j + 0.5) * id / nv);
            if (u == su || !b.empty(u, v, y0 + 3) || b.get(u, v, y0 + 4) == null || b.get(u, v, y0 + 4).isAir() && f < n - 1) continue;
            b.set(u, v, y0 + 3, Lamps.ceiling());
        }
    }

    void vines() {
        for (int f = 0; f < n; f++) { int fv = fvOf(f); if (fv < 1) continue; if (r.nextInt(3) != 0) continue; int u = 1 + r.nextInt(w - 2); if (winCol[u]) continue;
            for (int ry = 1; ry <= 3 && b.empty(u, fv - 1, 4 * f + ry); ry++) b.set(u, fv - 1, 4 * f + ry, Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true)); }
    }

    // ----------------------------------------------------------------- roof
    int roofQ(int u, int v, int vf) {
        int vb = d - 1;
        switch (tp.roof()) {
            case St.GSIDE, St.STEP -> { return Math.min(v - vf, vb - v); }
            case St.GFRONT -> { return Math.min(u, w - 1 - u); }
            case St.HIP -> { return Math.min(Math.min(u, w - 1 - u), Math.min(v - vf, vb - v)); }
            case St.MONO -> { return Math.max(0, v - vf); }
            case St.CROSS -> { int s = Math.min(v - vf, vb - v); int c = dc, u0 = c - 2, u1 = c + 2; if (u >= u0 && u <= u1 && v <= d / 2) s = Math.max(s, Math.min(u - u0, u1 - u) * 1 + 1 + (pitch == 2 ? 1 : 0)); return s; }
            default -> { return -1; }
        }
    }

    void roof() {
        int y4 = 4 * n; fvTop = fvOf(n - 1);
        int kind = tp.roof();
        if (kind == St.FLAT) { flatRoof(y4); return; }
        int vf = kind == St.STEP ? 1 : 0;
        int capQ = cap * pitch;
        int[][] q = new int[w][d];
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) q[u][v] = (kind == St.STEP && v < vf) ? -1 : Math.min(capQ, roofQ(u, v, vf));
        Mat m = st.snow ? st.roofs[0] : roof; Mat tr = st.snow ? Mat.m("stone_bricks") : (nation.equals("ironhaven") || nation.equals("tarnfell") ? st.trim : st.trim);
        for (int u = 0; u < w; u++) for (int v = 0; v < d; v++) {
            int qq = q[u][v]; if (qq < 0) continue;
            Direction fd = null; int[] ord = (kind == St.GFRONT) ? new int[]{2, 3, 0, 1} : new int[]{0, 1, 2, 3};
            for (int o : ord) { int nu = u + (o == 2 ? 1 : o == 3 ? -1 : 0), nv = v + (o == 0 ? 1 : o == 1 ? -1 : 0); if (nu < 0 || nv < 0 || nu >= w || nv >= d) continue; if (q[nu][nv] == qq + 1) { fd = o == 0 ? IN : o == 1 ? OUT : o == 2 ? E : W_; break; } }
            boolean rake = ((kind == St.GSIDE || kind == St.STEP || kind == St.CROSS || kind == St.MONO) && (u == 0 || u == w - 1) && !st.snow) || ((kind == St.GFRONT) && (v == 0 || v == d - 1)) || (kind == St.CROSS && v == 0 && Math.abs(u - dc) <= 2);
            Mat mm = rake ? tr : m; if (st.snow && qq == 0 && st.eave != null) mm = st.eave; if (st.snow && ((kind == St.GFRONT && (v == 0 || v == d - 1)) || ((kind == St.GSIDE) && (u == 0 || u == w - 1)))) mm = st.snow && qq > 1 ? m : mm;
            int L = qq / pitch; boolean slabCell = pitch == 2 && qq % 2 == 0;
            BlockState s; int yy;
            if (fd != null) { if (slabCell) { s = mm.slab(false); yy = y4 + L; } else { s = mm.stair(fd, false); yy = y4 + L; } }
            else { if (pitch == 1) { if (qq == 0) { s = mm.slab(false); yy = y4; } else { s = mm.slab(true); yy = y4 + qq - 1; } } else { if (qq % 2 == 0) { s = mm.slab(false); yy = y4 + L; } else { s = mm.slab(true); yy = y4 + L; } } }
            if (st.snow && fd == null && qq > 0) s = Buf.slab(Buf.blk("snow_block").equals(null) ? Buf.blk("smooth_quartz_slab") : Buf.blk("smooth_quartz_slab"), s.getValue(SlabBlock.TYPE) == SlabType.TOP);
            b.set(u, v, yy, s);
        }
        // wall fill under the roof on the 4 wall lines
        for (int u = 0; u < w; u++) for (int v = fvTop; v < d; v++) {
            if (!(u == 0 || u == w - 1 || v == d - 1 || v == fvTop)) continue; int qq = q[u][v]; if (qq <= 0) continue; int L = qq / pitch;
            for (int y = y4; y < y4 + L; y++) b.set(u, v, y, gableCell(u, v, y - y4, L));
        }
        // gable windows
        if (kind == St.GFRONT || kind == St.CROSS) { int L = q[dc][fvTop] / pitch; if (L >= 3) { b.set(dc, fvTop, y4 + 1, st.pane.defaultBlockState()); if (L >= 4) b.set(dc, fvTop, y4 + 2, st.pane.defaultBlockState()); if (pitch == 1 && L >= 4 && tp.pat() != St.P_PLAIN) { b.set(dc, fvTop, y4 + 3, st.pane.defaultBlockState()); } } }
        if (kind == St.STEP) stepFront(y4, q);
        if (kind == St.GSIDE || kind == St.HIP || kind == St.CROSS) dormers(y4, q);
        if (kind != St.STEP || true) chimney(y4, q);
        if (tp.pat() == St.P_PANEL || kind == St.MONO) { /* plain */ }
    }
    BlockState gableCell(int u, int v, int ry, int L) { if (tp.pat() == St.P_TIMBER && ry == L - 1) return st.post; if (tp.pat() == St.P_TIMBER && u == dc) return st.post; if (tp.pat() == St.P_WOOD) return wood; return up; }

    void stepFront(int y4, int[][] q) {
        for (int u = 0; u < w; u++) { int dist = Math.min(u, w - 1 - u); int sg = Math.min(5, 1 + dist / 2 + (w > 9 ? 1 : 0)); sg = 6 - Math.min(5, 1 + (Math.max(0, (w - 1) / 2 - dist)) / 1); sg = Math.min(6, 2 + dist / 2 * 0 + (int) Math.round(dist * 0.75)); sg = Math.max(2, Math.min(6, 2 + dist / 2 + (dist > 1 ? 0 : 0)));
            sg = Math.max(2, Math.min(6, 6 - Math.max(0, (w / 2 - dist)) / 1)); sg = Math.min(sg, 6);
            int h = 1 + Math.min(4, dist <= 0 ? 4 : 0); h = 1 + Math.min(4, (int) Math.floor(dist / 2.0)); h = 1 + (w / 2 - Math.min(u, w - 1 - u)) / 2 * 0; // simple pyramid steps below
            int steps = (w / 2 - dist); h = Math.max(1, 5 - steps / 1); h = Math.min(h, 5);
            for (int y = 0; y < h; y++) b.set(u, 1, y4 + y, (y == h - 1 && tp.pat() != St.P_PLAIN) ? (u % 2 == 0 ? st.accent : up) : up);
            b.set(u, 1, y4 + h, st.trim.slab(false)); }
        int hc = Math.max(1, 5 - 0); b.set(dc, 1, y4 + 1, st.pane.defaultBlockState()); b.set(dc, 1, y4 + 2, st.pane.defaultBlockState());
    }

    void dormers(int y4, int[][] q) {
        if (!(tp.roof() == St.GSIDE || tp.roof() == St.HIP) || pitch != 1 || w < 9 || r.nextInt(3) == 0 || fv0 != 1 || d < 10) return;
        int[] cs = w >= 13 ? new int[]{dc - 4, dc + 4} : new int[]{dc};
        for (int c : cs) { if (c < 2 || c > w - 3) continue; if (q[c][1] != 1) continue;
            b.set(c - 1, 1, y4 + 1, up); b.set(c + 1, 1, y4 + 1, up); b.set(c, 1, y4 + 1, st.pane.defaultBlockState());
            b.set(c - 1, 1, y4 + 2, (st.snow ? Mat.m("snow_block") : roof).stair(E, false)); b.set(c + 1, 1, y4 + 2, (st.snow ? Mat.m("snow_block") : roof).stair(W_, false)); b.set(c, 1, y4 + 2, (st.snow ? Mat.m("snow_block") : roof).slab(false)); }
    }

    void chimney(int y4, int[][] q) {
        if (r.nextInt(100) >= tp.chim()) return;
        int cu = r.nextBoolean() ? 2 : w - 3, cv = d / 2 + 1; if (cu < 1 || cv >= d - 1 || q[cu][cv] < 0) return;
        int L = q[cu][cv] / pitch; int top = y4 + L + 3; BlockState br = Buf.bs(st.snow ? "stone_bricks" : (nation.equals("ostrand") ? "bricks" : "bricks"));
        for (int y = y4; y <= top; y++) b.set(cu, cv, y, br);
        b.set(cu, cv, top + 1, Buf.blk("stone_brick_slab").defaultBlockState());
        b.set(cu, cv, top + 2, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, false));
    }

    /** cells left open in the top ceiling of flat roofed houses of this nation, over floors 1..4 and many seeds (0 = every roof closes). */
    public static int openRoofCells(String nation) {
        int open = 0;
        for (long seed = 0; seed < 40; seed++) for (String use : new String[]{"home", "shop", "office", "warehouse", "home_corner"}) {
            House h = new House(nation, use, 5 + (int) (seed % 9), 7 + (int) (seed % 7), 1 + (int) (seed % 4), seed);
            h.make();
            if (h.tp.roof() != St.FLAT) continue;
            int y4 = 4 * h.n;
            for (int u = 0; u < h.w; u++) for (int v = h.fvTop; v < h.d; v++) if (h.b.empty(u, v, y4)) open++;
        }
        return open;
    }

    void flatRoof(int y4) {
        int fv = fvTop;
        BlockState pb = up, cop = st.trim.slab(false);
        // combbuild: the deck (there was none, rooms stood open and the parapet floated); the stair hole was set to air already and stays
        for (int u = 0; u < w; u++) for (int v = fv; v < d; v++) if (b.get(u, v, y4) == null) b.set(u, v, y4, u == 0 || u == w - 1 || v == fv || v == d - 1 ? up : st.floorU);
        for (int u = 0; u < w; u++) for (int v = fv; v < d; v++) {
            boolean e = u == 0 || u == w - 1 || v == d - 1 || v == fv; if (!e) continue;
            BlockState par = (tp.pat() == St.P_PAINT || tp.pat() == St.P_QUOIN) && (u + v) % 2 == 0 ? st.accent : (tp.pat() == St.P_BAND ? (u % 3 == 0 ? st.accent : pb) : pb);
            b.set(u, v, y4 + 1, par);
            boolean crenel = nation.equals("red_mesa") || nation.equals("dust_reckoning") ? (u % 2 == 0) : true;
            if (nation.equals("red_mesa") && v == fv) { if (u % 2 == 0) b.set(u, v, y4 + 2, st.accent); }
            else if (crenel) b.set(u, v, y4 + 2, cop);
        }
        // vigas: beam ends sticking out of the front for red mesa
        if (nation.equals("red_mesa") || nation.equals("dust_reckoning")) for (int f = 0; f < n; f++) { int fvf = fvOf(f); if (fvf >= 1) for (int u = 2; u < w - 1; u += 2) b.set(u, fvf - 1, 4 * f + 4 - 1 + 0, Buf.log(st.beam.getBlock(), Direction.Axis.Z)); }
        // cornice on top of the front
        for (int u = 0; u < w; u++) if (fv >= 1 && (nation.equals("ostrand") || nation.equals("sunreach") || nation.equals("spawn"))) b.set(u, fv - 1, y4, st.trim.stair(IN, true));
        // the stair hole keeps its way out as a closed hatch (it stood open to the sky); walk up and open it
        // facing into the room: an opened lid then lies against the outer wall, not across the climb. Iron cannot be opened by hand.
        Block lid = st.shutter == Blocks.IRON_TRAPDOOR ? Blocks.SPRUCE_TRAPDOOR : st.shutter;
        for (int v = d - 4; v <= d - 3; v++) b.set(su, v, y4, Buf.trap(lid, stairsLeft ? E : W_, false, true));
        // rooftop extras
        int ex = r.nextInt(4);
        if (nation.equals("sunreach") && ex < 2 && w >= 9 && d >= 10) Props.waterTank(b, w - 6, d - 7, y4 + 1, r.nextLong());
        else if (nation.equals("valemont") || nation.equals("kaldera") || nation.equals("spawn")) { for (int u = 2; u < w - 2; u += 3) b.set(u, d - 3, y4 + 1, Buf.bs(st.potted[r.nextInt(st.potted.length)])); if (nation.equals("valemont")) pergola(y4, fv); }
        else if (nation.equals("ostrand")) { b.set(w / 2, d / 2, y4 + 1, Buf.bs("iron_bars")); b.set(w / 2, d / 2, y4 + 2, Buf.bs("iron_bars")); }
        else if (nation.equals("red_mesa") || nation.equals("dust_reckoning")) { for (int u = 2; u < w - 2; u += 2) b.set(u, d / 2, y4 + 3, cloth[r.nextInt(cloth.length)].defaultBlockState()); for (int u = 2; u <= w - 3; u++) if (u % 2 == 1) b.set(u, d / 2, y4 + 3, st.rail);     for (int u : new int[]{2, w - 3}) for (int y = 1; y <= 2; y++) b.set(u, d / 2, y4 + y, st.rail); }
        if (r.nextInt(100) < 40) { int cu = w - 3, cv = d - 3; for (int y = y4 + 1; y <= y4 + 3; y++) b.set(cu, cv, y, Buf.bs("bricks")); b.set(cu, cv, y4 + 4, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, false)); }
    }
    void pergola(int y4, int fv) { int v0 = fv + 2; for (int u : new int[]{2, w - 3}) for (int v : new int[]{v0, v0 + 3}) for (int y = 1; y <= 3; y++) b.set(u, v, y4 + y, st.beam); for (int u = 2; u <= w - 3; u++) for (int v : new int[]{v0, v0 + 2, v0 + 3}) b.set(u, v, y4 + 4, st.trim.slab(false)); }
}
