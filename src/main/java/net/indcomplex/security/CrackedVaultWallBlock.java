package net.indcomplex.security;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;

public class CrackedVaultWallBlock extends Block {
    public CrackedVaultWallBlock(Properties p) { super(p); }
    @Override public boolean canDropFromExplosion(net.minecraft.world.level.block.state.BlockState s, BlockGetter l, BlockPos p, Explosion e) { return false; }
}
