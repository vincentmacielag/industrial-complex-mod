/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** One packet: what to draw around the player. */
public final class Moon2Net {
    private Moon2Net() {}

    public static volatile Consumer<CompoundTag> scene = t -> {};

    public record Scene(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Scene> TYPE = new Type<>(Reg.id("moon2_scene"));
        public static final StreamCodec<FriendlyByteBuf, Scene> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Scene(b.readNbt()));
        @Override public Type<Scene> type() { return TYPE; }
    }

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional()
                .playToClient(Scene.TYPE, Scene.CODEC, (p, c) -> scene.accept(p.data() == null ? new CompoundTag() : p.data())));
    }

    static void send(ServerPlayer p, ListTag ships, ListTag flags) {
        if (!p.connection.hasChannel(Scene.TYPE)) return;
        CompoundTag t = new CompoundTag();
        t.put("ships", ships);
        t.put("flags", flags);
        PacketDistributor.sendToPlayer(p, new Scene(t));
    }
}
