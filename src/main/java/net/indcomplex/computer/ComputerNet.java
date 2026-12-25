/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.computer;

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

/** The computer's two packets. Optional: a client or server without them can still connect, and nothing is sent to it. */
public final class ComputerNet {
    private ComputerNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<BlockPos, CompoundTag> clientHandler = (p, d) -> {};

    /** action: refresh, make (quick job, no computer needed), create, pause, cancel, ship, link, anywhere, set, use. */
    public record Req(BlockPos pos, String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("computer_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.action, 32); b.writeNbt(v.data); },
                b -> new Req(b.readBlockPos(), b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("computer_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new Snap(b.readBlockPos(), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.pos(), p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ComputerServer.handle(sp, p.pos(), p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }
}
