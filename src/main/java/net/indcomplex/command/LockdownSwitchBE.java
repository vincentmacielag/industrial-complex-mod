package net.indcomplex.command;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class LockdownSwitchBE extends BlockEntity {
    public BlockPos console;
    public LockdownSwitchBE(BlockPos pos, BlockState state) { super(Command.SWITCH_BE.get(), pos, state); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (console != null) tag.putLong("console", console.asLong());
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        console = tag.contains("console") ? BlockPos.of(tag.getLong("console")) : null;
    }
}
