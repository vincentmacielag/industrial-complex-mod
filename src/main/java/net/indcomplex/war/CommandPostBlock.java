/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class CommandPostBlock extends Block {
    public CommandPostBlock(Properties p) { super(p); }

    @Override protected void onPlace(BlockState st, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!(level instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD || old.is(this)) return;
        Claim c = PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.kind != Claim.Kind.DEED || c.owner == null) return;
        WarData data = WarData.get(lv.getServer());
        data.of(c.owner).posts.add(pos.asLong()); data.setDirty();
    }
    @Override protected void onRemove(BlockState st, Level level, BlockPos pos, BlockState now, boolean moving) {
        if (level instanceof ServerLevel lv && !now.is(this)) {
            WarData data = WarData.get(lv.getServer());
            for (WarData.P p : data.players.values()) if (p.posts.remove(pos.asLong())) data.setDirty();
        }
        super.onRemove(st, level, pos, now, moving);
    }
}
