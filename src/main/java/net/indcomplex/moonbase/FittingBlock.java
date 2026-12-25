package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.util.StringRepresentable;

/** n_visual: furniture of a finished module (bunk, locker, work table). Only the builders place it; it drops nothing and does nothing. */
public class FittingBlock extends Block {
    public enum Kind implements StringRepresentable {
        BUNK(7), LOCKER(16), TABLE(11);
        final int high;
        Kind(int high) { this.high = high; }
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);

    public FittingBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(KIND, Kind.BUNK)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(KIND); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return Block.box(0, 0, 0, 16, s.getValue(KIND).high, 16); }
}
