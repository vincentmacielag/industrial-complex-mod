/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;


public final class VersionGate {
    private VersionGate() {}
    private static final java.util.Map<String, String> ALSO_JOINS = java.util.Map.of("0.3.3", "0.3.2");
    public record Marker(CustomPacketPayload.Type<Marker> type) implements CustomPacketPayload {
        static CustomPacketPayload.Type<Marker> of(String version) {
            return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("indcomplex", "version/" + version));
        }
    }
    private static void register(net.neoforged.neoforge.network.registration.PayloadRegistrar r, CustomPacketPayload.Type<Marker> type) {
        StreamCodec<ByteBuf, Marker> codec = StreamCodec.unit(new Marker(type));
        r.configurationToClient(type, codec, (p, ctx) -> {});
    }
    /** Mod version, only with characters a channel name allows. */
    public static String version() {
        return ModList.get().getModContainerById("indcomplex").map(c -> c.getModInfo().getVersion().toString()).orElse("unknown").toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }
    public static Component refusal(java.util.Collection<ResourceLocation> channels) {
        String own = version();
        boolean mod = false;
        java.util.List<String> has = new java.util.ArrayList<>();
        for (ResourceLocation id : channels) {
            if (!id.getNamespace().equals("indcomplex")) continue;
            mod = true;
            if (id.getPath().startsWith("version/")) has.add(id.getPath().substring(8));
        }
        if (has.contains(own)) return null;
        java.util.Collections.sort(has);   // a game may carry a second marker for the older server it also joins: the newest is its own
        String mine = !mod ? "Your game does not have this version of Industrial Complex."
                : has.isEmpty() ? "You have an older version of Industrial Complex." : "You have Industrial Complex version " + has.get(has.size() - 1) + ".";
        return Component.literal("This server needs Industrial Complex version " + own + ".\n" + mine
                + "\n\nPut the " + own + " mod file in your mods folder, remove the old one, and start the game again.");
    }
    public static void init(IEventBus modBus) {
        net.indcomplex.orders.ScreensCheck.init();
        CustomPacketPayload.Type<Marker> own = Marker.of(version());
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            register(r, own);
            if (ALSO_JOINS.containsKey(version())) register(r, Marker.of(ALSO_JOINS.get(version())));
        });
        modBus.addListener(EventPriority.HIGHEST, (RegisterConfigurationTasksEvent e) -> {
            if (e.getListener().hasChannel(own)) return;
            // Right here, not as a task: tasks run after NeoForge compared blocks and items, and then an old game only sees "unknown keys".
            if (e.getListener() instanceof ServerCommonPacketListenerImpl l) l.disconnect(refusal(java.util.List.of()));
        });
    }
}
