package net.indcomplex.turnkey;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record Placed(int siteId, Spot spot, BlockPos min, BlockPos max, Direction facing) {
    public boolean has(BlockPos p) {
        return p.getX() >= min.getX() && p.getX() <= max.getX() && p.getY() >= min.getY() && p.getY() <= max.getY()
                && p.getZ() >= min.getZ() && p.getZ() <= max.getZ();
    }
}
