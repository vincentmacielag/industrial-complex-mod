package net.indcomplex.fixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** One cell high, shows goods: display case, table, bin, stack, hanging goods sign. */
public class GoodsBlock extends FixtureBlock implements FixtureBlock.Cycles {
    public static final EnumProperty<Goods> GOODS = EnumProperty.create("goods", Goods.class);

    public GoodsBlock(Properties p, Shapes4 shapes) { super(p, shapes); registerDefaultState(defaultBlockState().setValue(GOODS, Goods.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, GOODS); }
    @Override public void cycle(Level lv, BlockPos pos, BlockState st, Player p) {
        Goods g = next(GOODS, st.getValue(GOODS));
        lv.setBlock(pos, st.setValue(GOODS, g), 3);
        say(p, "fixtures.indcomplex.goods", g.getSerializedName());
    }
}
