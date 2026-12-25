/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import net.indcomplex.core.Reg;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class DroneNet {
    private DroneNet() {}
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> mk(String id) { return new CustomPacketPayload.Type<>(Reg.id(id)); }

    /** C2S every tick while piloting: keys (fwd/strafe: +1 forward / left, up: +1 climb) and the player's look angles. flags bit0 = left click (action). */
    public record Input(float fwd, float strafe, float up, float yaw, float pitch, int flags) implements CustomPacketPayload {
        public static final Type<Input> TYPE = mk("drone_input");
        public static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Input::fwd, ByteBufCodecs.FLOAT, Input::strafe, ByteBufCodecs.FLOAT, Input::up,
                ByteBufCodecs.FLOAT, Input::yaw, ByteBufCodecs.FLOAT, Input::pitch, ByteBufCodecs.VAR_INT, Input::flags, Input::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** C2S: the exit key. */
    public record Exit() implements CustomPacketPayload {
        public static final Type<Exit> TYPE = mk("drone_exit");
        public static final StreamCodec<RegistryFriendlyByteBuf, Exit> CODEC = StreamCodec.unit(new Exit());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** S2C: switch the camera to this entity id (-1 = back to the body). reason: 0 none, 1 signal lost, 2 hurt, 3 battery/landed, 4 destroyed, 5 exited. */
    public record View(int entityId, int reason) implements CustomPacketPayload {
        public static final Type<View> TYPE = mk("drone_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, View::entityId, ByteBufCodecs.VAR_INT, View::reason, View::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Input.TYPE, Input.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer sp) DroneControl.onInput(sp, p); });
        r.playToServer(Exit.TYPE, Exit.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer sp) DroneControl.exit(sp, 5); });
        r.playToClient(View.TYPE, View.CODEC, (p, c) -> net.indcomplex.client.drones.DroneClient.onView(p));
    }
}
