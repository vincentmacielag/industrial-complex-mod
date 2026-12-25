/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.core.Hooks;
import net.indcomplex.world.B;
import net.indcomplex.world.Canvas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** The Golden Spindle count room: vault door at the back of the cashier cage, iron tunnel into the north tower, plaques, carts, guards.
 *  Coordinates are CasinoBuilder's (origin = centre of the front facade at floor level; +x out the front, +z south). One call from CasinoBuilder.build. */
public final class CasinoVault {
    private CasinoVault() {}
    private static final int K = 70;
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    public static void build(ServerLevel lv, BlockPos origin) {
        BoundingBox clip = new BoundingBox(origin.getX() - K, origin.getY() - 3, origin.getZ() - K, origin.getX() + K - 1, origin.getY() + 30, origin.getZ() + K - 1);
        Canvas c = new Canvas(lv, clip, origin.getX() - K, origin.getY(), origin.getZ() - K, 2 * K, 2 * K, Rotation.NONE, origin.asLong());
        Design.Rec rec = new Design.Rec();
        paint(c, rec);
        c.finish();
        for (Design.Rec.Late l : rec.late) {
            c.clear(l.x() - 1, l.y(), l.z(), l.x() + 1, l.y() + 2, l.z());
            c.regBlock(l.x(), l.y(), l.z(), l.id(), l.f());
        }
        c.finish();
        try { net.indcomplex.security.HeistUpgrade.scanBox(lv, clip); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("casino vault: upgrade hook failed", ex); }
        GuardPosts.currentSite = "Golden Spindle Casino";
        for (Canvas.GuardSpawn g : c.guards) Hooks.spawnGuard.spawn(lv, g.pos(), null, g.post());
        GuardPosts.currentSite = "";
    }

    // local helpers: CasinoBuilder coords -> canvas coords
    private static int X(int x) { return x + K; }
    private static int Z(int z) { return z + K; }

    static void paint(Canvas c, Design.Rec r) {
        // ---- tunnel x -18..-16, z -25..-23, iron-lined
        c.fill(X(-19), 1, Z(-25), X(-19), 4, Z(-23), B.IRON); c.fill(X(-15), 1, Z(-25), X(-15), 4, Z(-23), B.IRON);
        c.fill(X(-19), 4, Z(-25), X(-15), 4, Z(-23), B.IRON);
        c.fill(X(-19), 0, Z(-25), X(-15), 0, Z(-23), B.DEEP_P);
        c.fill(X(-18), 1, Z(-25), X(-16), 3, Z(-23), B.AIR);
        c.fill(X(-17), 0, Z(-25), X(-17), 0, Z(-23), B.GOLD);
        c.set(X(-17), 4, Z(-24), B.SEA_LANTERN);
        // ---- count room: iron walls, interior x -21..-14, z -32..-27
        c.fill(X(-22), 0, Z(-33), X(-13), 4, Z(-26), B.IRON);
        c.fill(X(-21), 1, Z(-32), X(-14), 3, Z(-27), B.AIR);
        c.fill(X(-21), 0, Z(-32), X(-14), 0, Z(-27), B.DEEP_P);
        for (int x = -21; x <= -14; x += 2) c.set(X(x), 0, Z(-29), B.GOLD);
        c.fill(X(-18), 1, Z(-26), X(-16), 3, Z(-26), B.AIR);          // opening from the tunnel
        for (int x : new int[]{-19, -16}) for (int z : new int[]{-30, -28}) c.set(X(x), 4, Z(z), B.SEA_LANTERN);
        // plaque racks, shelves (cash x2, gold x1), carts, counting table
        for (int x : new int[]{-21, -20, -15, -14}) put(c, x, 1, -32, "indcomplex:plaque_rack", S, null, null);
        put(c, -19, 1, -32, "indcomplex:vault_shelf", S, "kind", "cash");
        put(c, -16, 1, -32, "indcomplex:vault_shelf", S, "kind", "gold");
        put(c, -21, 1, -31, "indcomplex:plaque_rack", E, null, null);
        put(c, -21, 1, -29, "indcomplex:vault_shelf", E, "kind", "cash");
        put(c, -14, 1, -31, "indcomplex:plaque_rack", W, null, null);
        put(c, -14, 1, -29, "indcomplex:plaque_rack", W, null, null);
        put(c, -18, 1, -32, "indcomplex:plaque_rack", S, null, null); put(c, -17, 1, -32, "indcomplex:plaque_rack", S, null, null);
        for (int[] k : new int[][]{{-19, -31}, {-16, -31}, {-20, -27}, {-15, -27}}) put(c, k[0], 1, k[1], "indcomplex:secured_crate", S, "kind", "cash");
        for (int x = -19; x <= -16; x++) { c.set(X(x), 1, Z(-29), B.DARK_PLANKS); c.slab(X(x), 2, Z(-29), Blocks.DARK_OAK_SLAB, false); }
        c.set(X(-18), 3, Z(-29), B.GOLD);
        c.regBlock(X(-17), 3, Z(-31), "indcomplex:security_camera", S);
        c.regBlock(X(-21), 3, Z(-27), "indcomplex:security_camera", E);
        c.regBlock(X(-14), 3, Z(-27), "indcomplex:security_camera", W);
        c.regBlock(X(-21), 3, Z(-30), "indcomplex:alarm_siren", E);
        c.regBlock(X(-14), 3, Z(-30), "indcomplex:alarm_siren", W);
        // ---- vault door in the cage's back wall (cells x -18..-16, y1-3 at z=-22), facing SOUTH = the robbers' side
        c.fill(X(-18), 1, Z(-22), X(-16), 3, Z(-22), B.AIR);
        r.late("indcomplex:vault_door", X(-17), 1, Z(-22), S, true);
        // ---- STAFF ONLY door in the cage's east wall (x=-10, z=-19)
        c.clear(X(-10), 1, Z(-19), X(-10), 2, Z(-19));
        c.door(X(-10), 1, Z(-19), Blocks.DARK_OAK_DOOR, E);
        c.sign(X(-9), 2, Z(-18), E, Blocks.DARK_OAK_WALL_SIGN, "STAFF", "ONLY", "", "");
        // ---- guards: 2 lobby (replacing the company ones), 2 cage, 1 tunnel, 2 on the floor
        for (int[] g : new int[][]{{-9, -2}, {-9, 3}, {-21, -19}, {-13, -19}, {-17, -24}, {-14, -12}, {-14, -8}}) c.guard(X(g[0]), 1, Z(g[1]), "casino");
    }
    static void put(Canvas c, int x, int y, int z, String id, Direction f, String p, String v) { Parts.put(c, X(x), y, Z(z), id, f, p, v); }
}
