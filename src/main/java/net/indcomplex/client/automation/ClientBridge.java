package net.indcomplex.client.automation;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

public final class ClientBridge {
    private ClientBridge() {}
    public static void open(CompoundTag d) {
        Minecraft.getInstance().setScreen(new TaskScreen(d));
    }
}
