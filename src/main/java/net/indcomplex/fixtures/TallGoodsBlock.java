package net.indcomplex.fixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Gondola shelf and wall display. */
public class TallGoodsBlock extends TallBlock implements FixtureBlock.Cycles {
    public static final EnumProperty<Goods> GOODS = GoodsBlock.GOODS;

    public TallGoodsBlock(Properties p, Shapes4 lower, Shapes4 upper) { super(p, lower, upper); registerDefaultState(defaultBlockState().setValue(GOODS, Goods.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, HALF, GOODS); }
    @Override public void cycle(Level lv, BlockPos pos, BlockState st, Player p) {
        Goods g = next(GOODS, st.getValue(GOODS));
        setBoth(lv, pos, st, GOODS, g);
        say(p, "fixtures.indcomplex.goods", g.getSerializedName());
    }
}
