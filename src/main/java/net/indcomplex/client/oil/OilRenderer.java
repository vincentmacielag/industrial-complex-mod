package net.indcomplex.client.oil;

import net.indcomplex.client.machine.MultiblockRenderer;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Multiblock renderer with a taller box (flare stack and flame, pumpjack horse head) and a longer view distance for the tall plants. */
public class OilRenderer<T extends MultiblockBlockEntity> extends MultiblockRenderer<T> {
    public OilRenderer(BlockEntityRendererProvider.Context ctx) { super(ctx); }

    @Override
    public AABB getRenderBoundingBox(T be) {
        MachineType t = be.machineType();
        BlockPos a = be.getBlockPos(), b = Multiblock.cell(a, be.facing(), t.w - 1, t.h - 1, t.d - 1);
        return new AABB(a.getCenter(), b.getCenter()).inflate(2.5, 1.5, 2.5).expandTowards(0, 4, 0);
    }
    @Override public int getViewDistance() { return 160; }
}
