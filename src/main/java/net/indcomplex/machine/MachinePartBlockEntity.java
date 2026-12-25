package net.indcomplex.machine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class MachinePartBlockEntity extends BlockEntity {
    private BlockPos offset = BlockPos.ZERO;
    public MachinePartBlockEntity(BlockPos pos, BlockState state) { super(Machines.PART_BE.get(), pos, state); }
    public void setController(BlockPos ctrl) { offset = ctrl.subtract(worldPosition); setChanged(); }
    public BlockPos controller() { return offset.equals(BlockPos.ZERO) ? null : worldPosition.offset(offset); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("cx", offset.getX()); tag.putInt("cy", offset.getY()); tag.putInt("cz", offset.getZ());
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        offset = new BlockPos(tag.getInt("cx"), tag.getInt("cy"), tag.getInt("cz"));
    }
}
