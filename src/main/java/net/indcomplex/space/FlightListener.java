package net.indcomplex.space;

import net.minecraft.server.MinecraftServer;

/** Told about flight events (server). Events: the names in MissionProfile.Event, plus "abort". The flight record is already updated. */
public interface FlightListener {
    void on(MinecraftServer s, Flight f, String event);
}
