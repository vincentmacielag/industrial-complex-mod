/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tank;

import net.indcomplex.core.Reg;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server: gun trigger bits of a tank rider (1 = main gun, 2 = coax MG). */
public final class TankNet {
    private TankNet() {}
    public record Fire(int bits) implements CustomPacketPayload {
        public static final Type<Fire> TYPE = new Type<>(Reg.id("tank_fire"));
        public static final StreamCodec<FriendlyByteBuf, Fire> CODEC = StreamCodec.of((b, v) -> b.writeByte(v.bits), b -> new Fire(b.readByte() & 255));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static void register(RegisterPayloadHandlersEvent e) {
        e.registrar("1").playToServer(Fire.TYPE, Fire.CODEC, TankNet::handle);
    }
    private static void handle(Fire f, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p && p.getVehicle() instanceof TankEntity t) t.setGunBits(p, f.bits()); });
    }
}
