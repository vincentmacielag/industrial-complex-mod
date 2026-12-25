/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shipyard;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.arch.Tpl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class DockSwap {
    private DockSwap() {}

    /** @return how many halls were put on SafeSwap's list */
    public static int register(ServerLevel ow) {
        int n = 0;
        DockData data = DockData.get(ow);
        for (DockDef d : DockDef.list()) {
            if (!data.st(d.id).built) continue;
            if (SafeSwap.version(ow, "lot030dock:" + d.id) >= 1) continue;   // nothing to swap: built with today's hall, or done already
            String name = "dock_hall_" + d.size;
            int[] size = Arch.landmarkSize(d.nation, name);
            if (size == null || !Tpl.hasOld("arch_old030", d.nation + "/landmark/" + name + ".nbt")) continue;
            BlockPos a = d.at(d.hallU0(), d.hallV0(), 0), b = d.at(d.hallU1(), d.hallV1(), 0);
            int x0 = Math.min(a.getX(), b.getX()), x1 = Math.max(a.getX(), b.getX()), z0 = Math.min(a.getZ(), b.getZ()), z1 = Math.max(a.getZ(), b.getZ());
            int y = ChunkGate.sea(ow) + 2, h = size.length > 2 ? size[2] : 40;
            SafeSwap.Frame frame = new SafeSwap.Frame(x0, y, z0, x1 - x0 + 1, z1 - z0 + 1, Rotation.NONE);
            SafeSwap.add(ow, "lot030dock:" + d.id, 1, new BoundingBox(x0, y, z0, x1, y + h, z1),
                    SafeSwap.plan(frame, draw(d, name, null, x0, y, z0), draw(d, name, "arch_old030", x0, y, z0)));
            n++;
        }
        return n;
    }

    /** The hall as DockPlan.stand and placeBoard draw it. */
    private static SafeSwap.Plan draw(DockDef d, String name, String folder, int x0, int y0, int z0) {
        Direction front = d.vdir.getOpposite();
        return (Canvas c) -> {
            c.skin = d.nation;
            Tpl.oldFolder = folder;
            try {
                var pl = Tpl.placeNamed((x, y, z, st) -> { if (st != null && !st.isAir()) c.set(x, y, z, st); }, d.nation, "landmark", name, 0, 0, 0, front, !d.mirror);
                if (pl == null) return;
                for (var m : pl.marks()) if (m.kind().equals("board"))
                    c.set(m.pos().getX(), m.pos().getY(), m.pos().getZ(), Shipyard.BOARD.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, m.facing()));
                if (folder == null) {
                    var world = Tpl.placeNamed((x, y, z, st) -> {}, d.nation, "landmark", name, x0, y0, z0, front, !d.mirror);
                    for (var l : world.labels()) c.labels.add(new Canvas.Label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color()));
                }
            } finally { Tpl.oldFolder = null; }
        };
    }
}
