package net.indcomplex.client.casino;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Client-side state: the shared jackpot and the open game screen. */
public final class CasinoClient {
    private CasinoClient() {}
    public static long jackpot = 500;

    public static void state(BlockPos pos, CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (tag.getBoolean("open") || !(mc.screen instanceof CasinoScreen)) {
            if (!tag.getBoolean("open")) return;
            mc.setScreen(new CasinoScreen(pos, tag));
        } else ((CasinoScreen) mc.screen).update(tag);
    }
}
