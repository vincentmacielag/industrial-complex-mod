package net.indcomplex.hq;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public interface Provider {
    String id();
    Tab tab();
    default boolean shown() { return true; }
    List<Row> rows(ServerPlayer p);
    Outcome act(ServerPlayer p, String action, CompoundTag args);
    /** For queued actions: true when what the action touches is loaded, so it can run now. */
    default boolean ready(ServerPlayer p, String action, CompoundTag args) { return true; }
}
