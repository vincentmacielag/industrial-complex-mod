package net.indcomplex.bigrides;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A brass sextant on a wooden stand: the lucky find in a wreck, for a shelf. */
public class SextantBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 11, 13);
    public SextantBlock(Properties p) { super(p); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
}
