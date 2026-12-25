/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.world.B;
import net.indcomplex.world.Canvas;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Shared pieces for every heists building: paving, lamps, the vault room and the bank hall. */
final class Parts {
    private Parts() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    /** Place a registry block with FACING and one extra enum property (e.g. kind=gold). */
    static void put(Canvas c, int x, int y, int z, String id, Direction f, String prop, String val) {
        var opt = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id));
        if (opt.isEmpty() || opt.get() == Blocks.AIR) return;
        BlockState st = opt.get().defaultBlockState();
        for (Property<?> p : st.getProperties()) {
            if (f != null && p.getName().equals("facing") && p.getValue(f.getName()).isPresent()) st = withP(st, p, f.getName());
            if (prop != null && p.getName().equals(prop) && p.getValue(val).isPresent()) st = withP(st, p, val);
        }
        c.set(x, y, z, st);
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState withP(BlockState st, Property p, String v) { return st.setValue(p, (Comparable) p.getValue(v).get()); }

    static void checker(Canvas c, int x1, int z1, int x2, int z2, int y, BlockState a, BlockState b) {
        c.shape(x1, y, z1, x2, y, z2, (x, yy, z) -> ((x + z) & 1) == 0 ? a : b);
    }
    static void lamp(Canvas c, int x, int z, int h) {
        c.fill(x, 1, z, x, h, z, B.DARK_FENCE);
        c.set(x, h + 1, z, B.LANTERN);
    }
    static void bush(Canvas c, int x, int z) {
        c.set(x, 0, z, B.GRASS);
        c.set(x, 1, z, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
    }
    static void planterRow(Canvas c, int x1, int x2, int z) { for (int x = x1; x <= x2; x++) bush(c, x, z); }

    /** Level the footprint: clear, fill under, and pave the whole thing as a base. */
    static void ground(Canvas c, BlockState pave) {
        c.foundation(0, 0, c.sx - 1, c.sz - 1, B.DIRT, 44);
        c.fill(0, 0, 0, c.sx - 1, 0, c.sz - 1, pave);
        c.clear(0, 1, 0, c.sx - 1, 44, c.sz - 1);
    }

    /** Vault block at the back centre of a bank. Interior x cx-hw+1..cx+hw-1 (one wall each side), z z1+2..z1+1+vd. Door in the front wall, facing the lobby.
     *  Returns the z of the front wall. */
    static int vault(Canvas c, Design.Rec r, int cx, int z1, int hw, int vd) {
        int zf = z1 + 2 + vd;
        c.room(cx - hw, 0, z1 + 1, cx + hw, 5, zf, B.IRON);
        c.fill(cx - hw + 1, 0, z1 + 2, cx + hw - 1, 0, zf - 1, B.DEEP_P);
        c.fill(cx, 0, z1 + 2, cx, 0, zf - 1, B.GOLD);
        for (int x = cx - hw + 1; x <= cx + hw - 1; x += 2) c.set(x, 5, z1 + 3, B.SEA_LANTERN);
        for (int z = z1 + 3; z < zf; z += 3) { c.set(cx - 1, 5, z, B.SEA_LANTERN); c.set(cx + 1, 5, z, B.SEA_LANTERN); }
        c.fill(cx - 1, 1, zf, cx + 1, 3, zf, B.AIR);                 // opening the door fills in later
        r.late("indcomplex:vault_door", cx, 1, zf, S, true);
        // shelves along both side walls, crates on the back wall
        String[] west = {"cash", "gold", "cash"}, east = {"bonds", "cash", "gold"};
        int n = 0;
        for (int z = z1 + 3; z < zf - 1 && n < 3; z += 2, n++) {
            put(c, cx - hw + 1, 1, z, "indcomplex:vault_shelf", E, "kind", west[n]);
            put(c, cx + hw - 1, 1, z, "indcomplex:vault_shelf", W, "kind", east[n]);
        }
        put(c, cx - hw + 3, 1, z1 + 2, "indcomplex:secured_crate", S, "kind", "cash");
        put(c, cx + hw - 3, 1, z1 + 2, "indcomplex:secured_crate", S, "kind", "cash");
        c.regBlock(cx, 4, z1 + 2, "indcomplex:security_camera", S);
        c.regBlock(cx - hw + 1, 4, zf - 1, "indcomplex:security_camera", E);
        c.regBlock(cx + hw - 1, 4, zf - 1, "indcomplex:security_camera", W);
        c.regBlock(cx - hw + 2, 4, z1 + 2, "indcomplex:alarm_siren", S);
        c.regBlock(cx + hw - 2, 4, z1 + 2, "indcomplex:alarm_siren", S);
        return zf;
    }

    /** Teller counter line (z), with one staff gap, glass above, bankers behind, and the standard guard posts. */
    static void tellers(Canvas c, int x1, int x2, int z, int gapX, int h, String company) {
        for (int x = x1 + 1; x <= x2 - 1; x++) {
            if (x == gapX || x == gapX + 1) continue;
            c.set(x, 1, z, B.DARK_PLANKS); c.slab(x, 2, z, Blocks.DARK_OAK_SLAB, false);
            if (((x - x1) & 3) != 0) c.set(x, 3, z, B.GLASS_PANE); else c.set(x, 3, z, B.IRON_BARS);
            c.set(x, 4, z, B.IRON_BARS);
        }
        for (int x = x1 + 4; x <= x2 - 4; x += 6) c.npc(x, 1, z - 1, company, "banker");
    }

    static void bankGuards(Canvas c, int x1, int x2, int z1, int z2, int zf, int cx) {
        c.guard(x1 + 5, 1, z2 - 3, "bank");
        c.guard(x2 - 5, 1, z2 - 3, "bank");
        c.guard(cx + 4, 1, zf + 2, "bank");   // staff area, next to the vault door
        c.guard(cx, 1, zf + 3, "bank");
    }

    static void nameSign(Canvas c, int x, int y, int z, String... lines) { c.sign(x, y, z, S, Blocks.DARK_OAK_WALL_SIGN, lines); }
}
