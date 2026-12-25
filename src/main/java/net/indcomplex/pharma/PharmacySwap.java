/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.map.NationMap;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.arch.Tpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class PharmacySwap {
    private PharmacySwap() {}
    public static final int VERSION = 1;
    private static final String OLD = "arch_old030_pharm";

    static String key(int ox, int oz) { return "pharm031:" + ox + "_" + oz; }

    /** @return how many pharmacies are waiting to be checked */
    public static int register(ServerLevel ow) {
        int n = 0;
        for (PharmaData.Placed pp : new java.util.ArrayList<>(PharmaData.get(ow.getServer()).placed)) {
            if (!"pharmacy".equals(pp.kind) || !pp.hasBox) continue;
            BoundingBox b = pp.box();
            if (b.getXSpan() != PharmaBuild.TPL_W + 2) continue;   // the plain code shell of a nation without a template
            int ox = b.minX() + 1, oy = b.minY() + 3, oz = b.minZ() + 1;
            BlockPos centre = BlockPos.of(pp.centre);
            var site = NationMap.get().siteAt(centre.getX(), centre.getZ(), 48);
            String nat = site != null ? site.nation() : Hooks.nationAt.at(ow, centre);
            long seed = BlockPos.asLong(ox, oy, oz);
            var ch = PharmaBuild.pharmChoice(nat, seed);
            if (ch == null) continue;
            // some fronts (porches, steps) reach a little past the lot
            BoundingBox box = new BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), Math.max(b.maxZ(), oz + 19));
            // the canvas stands on the box (a canvas with no footprint of its own draws nothing)
            SafeSwap.Plan now = c -> draw(c, box, nat, ch, ox, oy, oz, null);
            SafeSwap.add(ow, key(ox, oz), VERSION, box, SafeSwap.plan(null, now, c -> draw(c, box, nat, ch, ox, oy, oz, OLD)));
            n++;
        }
        return n;
    }

    private static void set(Canvas c, BoundingBox b, int x, int y, int z, BlockState s) { c.set(x - b.minX(), y - b.minY(), z - b.minZ(), s); }

    /** The same pieces PharmaBuild.pharmacy puts down, in world coordinates. folder = an earlier set of templates. */
    private static void draw(Canvas c, BoundingBox b, String nat, Arch.Choice ch, int ox, int oy, int oz, String folder) {
        for (int x = 0; x < PharmaBuild.TPL_W; x++) for (int z = 0; z < PharmaBuild.TPL_D; z++) set(c, b, ox + x, oy, oz + z, Blocks.STONE_BRICKS.defaultBlockState());
        Arch.Placed pl;
        Tpl.oldFolder = folder;
        try { pl = Arch.place((x, y, z, s) -> set(c, b, x, y, z, s), PharmaBuild.tplNation(nat), ch, ox + 1, oy, oz + 1, Direction.SOUTH, BlockPos.asLong(ox, oy, oz), "CityCare Pharmacy"); }
        finally { Tpl.oldFolder = null; }
        if (pl == null) return;
        for (var l : pl.labels()) c.label(l.x() - b.minX(), l.y() - b.minY(), l.z() - b.minZ(), l.facing(), l.scale(), l.text(), l.color());
        for (var m : PharmaBuild.pharmacyMarks(pl)) {
            var s = PharmaWire.state(m.kind(), m.f());
            if (s == null) continue;
            // the old counter was two high: its buy counter stood one higher (the mark file only knows the new height)
            int up = folder != null && m.kind().equals("counter") ? 1 : 0;
            set(c, b, m.pos().getX(), m.pos().getY() + up, m.pos().getZ(), s);
        }
    }
}
