package net.indcomplex.factions;

public final class BufAccess {
    private BufAccess() {}
    public static void later(BuildSlices.Buf b, Runnable r) { b.later.add(r); }
    public static void fixup(BuildSlices.Buf b, long pos) { b.fixups.add(pos); }
    /** Drop every recorded block for which keep returns false (the level keeps what stands there). */
    public static void filter(BuildSlices.Buf b, java.util.function.BiPredicate<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> keep) {
        b.map.long2ObjectEntrySet().removeIf(e -> !keep.test(net.minecraft.core.BlockPos.of(e.getLongKey()), e.getValue()));
    }
}
