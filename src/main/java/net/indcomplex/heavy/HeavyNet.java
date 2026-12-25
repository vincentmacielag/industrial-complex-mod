/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

import io.netty.buffer.ByteBuf;
import net.indcomplex.core.Reg;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class HeavyNet {
    private HeavyNet() {}
    /** target = entity id or -1 (no lock); prog = 0..30 ticks of lock progress; 30 = locked. */
    public record SamState(int target, int prog) implements CustomPacketPayload {
        public static final Type<SamState> TYPE = new Type<>(Reg.id("sam_state"));
        public static final StreamCodec<ByteBuf, SamState> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, SamState::target, ByteBufCodecs.VAR_INT, SamState::prog, SamState::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(SamState.TYPE, SamState.CODEC, (p, c) -> net.indcomplex.client.heavy.HeavyClient.onSam(p));
    }
}
