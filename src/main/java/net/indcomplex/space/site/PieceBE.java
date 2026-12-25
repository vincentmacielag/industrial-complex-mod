package net.indcomplex.space.site;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only so a block entity renderer can draw the big shape. The data lives in SpaceData. */
public class PieceBE extends BlockEntity {
    public PieceBE(BlockPos pos, BlockState state) { super(PieceReg.BE.get(), pos, state); }
}
