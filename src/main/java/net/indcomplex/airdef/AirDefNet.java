/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

public final class AirDefNet {
    private AirDefNet() {}
    /** Set by the client at startup; stays a no-op on a dedicated server. kind: "scope" or "spots". */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    /** station = the control station it was sent from (BlockPos.ZERO for the spot pages, which need none). */
    public record Req(BlockPos station, String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("airdef_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.station); b.writeUtf(v.action, 24); b.writeNbt(v.data); },
                b -> new Req(b.readBlockPos(), b.readUtf(24), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("airdef_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 16); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp) || !AirDefServer.allow(sp)) return;
            CompoundTag d = p.data() == null ? new CompoundTag() : p.data();
            if (p.action().startsWith("spot")) AirSpots.handle(sp, p.action(), d); else AirDefServer.handle(sp, p.station(), p.action(), d);
        });
    }
}
