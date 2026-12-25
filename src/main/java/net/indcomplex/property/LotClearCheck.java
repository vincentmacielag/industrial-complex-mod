/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** 040 paths2: "/indc check lotclear": a sold park lot is cleared also after a server stop, on made-up park records far out. */
final class LotClearCheck {
    private LotClearCheck() {}
    private static final int AT = 32000;

    static void run(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        PropertyData d = new PropertyData();
        d.ox = AT; d.oz = AT; d.groundY = 100; d.parkState = PropertyData.STATE_DONE; d.extrasPlaced = true;
        d.initLots();
        Claim lot = d.lots.get(1);
        lot.owner = new java.util.UUID(40, 2); lot.built = true;
        BuildQueue.lotWork(ow, d);
        r.check("a lot that is owned and built is left alone", !lot.clearing && lot.built);
        lot.owner = null;                    // what a sale does
        BuildQueue.queueClear(ow, d, lot);
        int waiting = BuildQueue.queued();
        BuildQueue.lotWork(ow, d);
        r.check("a sold lot nobody is near does not hold up the others", BuildQueue.queued() == waiting && lot.clearing);
        // the server stops here: only the saved records are left
        PropertyData back = PropertyData.load(d.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess());
        Claim sold = back.lots.get(1);
        if (!r.check("the sold lot still waits for its clearing after a restart", sold != null && sold.clearing && sold.built && sold.owner == null)) { r.done(); return; }
        Claim was = back.lots.get(2);        // sold before this version: no mark in the save
        was.built = true;
        BlockPos in = new BlockPos((sold.x0 + sold.x1) / 2, 104, (sold.z0 + sold.z1) / 2), in2 = new BlockPos((was.x0 + was.x1) / 2, 104, (was.z0 + was.z1) / 2);
        force(ow, sold, was, true);
        wait(r, ow, back, sold, was, in, in2, 0);
    }

    private static void wait(Checks.Report r, ServerLevel ow, PropertyData d, Claim a, Claim b, BlockPos in, BlockPos in2, int tries) {
        r.after(20, () -> {
            if (tries == 2) { ow.setBlockAndUpdate(in, Blocks.STONE_BRICKS.defaultBlockState()); ow.setBlockAndUpdate(in2, Blocks.STONE_BRICKS.defaultBlockState()); }
            if (tries >= 2) BuildQueue.lotWork(ow, d);
            if (tries < 60 && (tries < 3 || a.clearing || a.built || b.clearing || b.built)) { wait(r, ow, d, a, b, in, in2, tries + 1); return; }
            r.check("its building is gone and it is for sale again", !a.clearing && !a.built && ow.getBlockState(in).isAir()
                    && ow.getBlockState(BuildQueue.forSalePos(d, ParkLayout.lot(1))).is(Property.FOR_SALE_SIGN.get()), "after " + tries * 20 + " ticks");
            r.check("a lot left standing by an older version is cleared too", !b.clearing && !b.built && ow.getBlockState(in2).isAir());
            force(ow, a, b, false);
            r.done();
        });
    }

    private static void force(ServerLevel ow, Claim a, Claim b, boolean on) {
        for (int x = Math.min(a.x0, b.x0) - 32 >> 4; x <= Math.max(a.x1, b.x1) + 32 >> 4; x++)
            for (int z = Math.min(a.z0, b.z0) - 32 >> 4; z <= Math.max(a.z1, b.z1) + 32 >> 4; z++) ow.setChunkForced(x, z, on);
    }
}
