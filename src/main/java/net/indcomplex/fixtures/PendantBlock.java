package net.indcomplex.fixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A shaded lamp hanging under a block. */
public class PendantBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(3, 3, 3, 13, 16, 13);
    public PendantBlock(Properties p) { super(p); }
    @Override protected VoxelShape getShape(BlockState st, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
}
