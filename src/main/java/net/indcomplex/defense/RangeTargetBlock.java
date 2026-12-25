/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Props a missile can be scored against: a target board, an old tank hulk, a radar reflector. */
public class RangeTargetBlock extends PropBlock {
    public enum Kind {
        BOARD("range_target", "Target Board", 5.5), HULK("range_hulk", "Tank Hulk", 7.5), RADAR("range_radar", "Radar Reflector", 5.5);
        public final String id, label; public final double radius;
        Kind(String id, String label, double radius) { this.id = id; this.label = label; this.radius = radius; }
    }
    public final Kind kind;
    public RangeTargetBlock(Kind k, Properties p) { super(p); this.kind = k; }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new RangeTargetBlock(kind, p)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RangeTargetBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide ? tick(t, Defense.TARGET_BE.get(), RangeTargetBlockEntity::clientTick) : null;
    }
}
