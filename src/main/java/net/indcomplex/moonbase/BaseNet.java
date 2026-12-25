/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moonbase;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The console screen (server sends the lines and buttons) and the air gauge. */
public final class BaseNet {
    private BaseNet() {}

    public static BiConsumer<BlockPos, CompoundTag> viewHandler = (p, t) -> {};
    /** air ticks left (-1 = hide the gauge) and whether the suit is complete */
    public static Consumer<Air> airHandler = a -> {};

    public record View(BlockPos pos, CompoundTag data) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Reg.id("moonbase_view"));
        public static final StreamCodec<FriendlyByteBuf, View> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeNbt(v.data); }, b -> new View(b.readBlockPos(), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(BlockPos pos, String act, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("moonbase_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.act, 32); b.writeUtf(v.arg, 64); },
                b -> new Act(b.readBlockPos(), b.readUtf(32), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Air(int ticks, boolean suit) implements CustomPacketPayload {
        public static final Type<Air> TYPE = new Type<>(Reg.id("moonbase_air"));
        public static final StreamCodec<FriendlyByteBuf, Air> CODEC = StreamCodec.of(
                (b, v) -> { b.writeInt(v.ticks); b.writeBoolean(v.suit); }, b -> new Air(b.readInt(), b.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            r.playToClient(View.TYPE, View.CODEC, (p, ctx) -> viewHandler.accept(p.pos(), p.data() == null ? new CompoundTag() : p.data()));
            r.playToClient(Air.TYPE, Air.CODEC, (p, ctx) -> airHandler.accept(p));
            r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> {
                if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> Base.act(sp, p.pos(), p.act(), p.arg()));
            });
        });
    }
}
