package net.indcomplex.routines;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** Window glass that looks like plain glass by day and glows warm at night. Placed by the window pass over town glass; builders may also place it by id. */
public class LitWindowBlock extends TransparentBlock {
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    public LitWindowBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(LIT, false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LIT); }
    @Override protected boolean isRandomlyTicking(BlockState s) { return true; }
    @Override protected void randomTick(BlockState s, ServerLevel l, BlockPos p, RandomSource r) {
        boolean want = Glow.windowOn(Hours.tod(l), p);
        if (want != s.getValue(LIT)) l.setBlock(p, s.setValue(LIT, want), 2);
    }
}
