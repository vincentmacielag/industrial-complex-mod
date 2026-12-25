package net.indcomplex.casino;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class SignBE extends BlockEntity {
    public SignBE(BlockPos pos, BlockState st) { super(Casino.SIGN_BE.get(), pos, st); }
    public boolean jackpot() { return getBlockState().getBlock() instanceof SignBlock s && s.jackpot; }
}
