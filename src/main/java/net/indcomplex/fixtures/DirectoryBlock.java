package net.indcomplex.fixtures;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class DirectoryBlock extends TallBlock {
    public DirectoryBlock(Properties p, Shapes4 shapes) { super(p, shapes, shapes); }
    @Override protected InteractionResult useWithoutItem(BlockState st, Level lv, BlockPos pos, Player p, BlockHitResult hit) {
        if (p instanceof ServerPlayer sp) Directory.send(sp, pos);
        return InteractionResult.sidedSuccess(lv.isClientSide);
    }
}
