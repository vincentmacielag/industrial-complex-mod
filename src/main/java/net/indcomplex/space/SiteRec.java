package net.indcomplex.space;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** One placed facility piece (overworld). piece = block path, e.g. "launch_mount". owner = OwnerKey of the land, refreshed now and then. */
public record SiteRec(BlockPos pos, String piece, Direction facing, String owner) {
    public SiteRec withOwner(String o) { return new SiteRec(pos, piece, facing, o); }
}
