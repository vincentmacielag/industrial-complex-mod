package net.indcomplex.rides;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Holds nothing: it is here so the ring can be drawn. */
public class CoasterLoopBlockEntity extends BlockEntity {
    public CoasterLoopBlockEntity(BlockPos pos, BlockState state) { super(Rides.LOOP_BE.get(), pos, state); }
}
