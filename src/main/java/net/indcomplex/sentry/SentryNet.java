/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.sentry;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;

/** GUI buttons -> server (one command packet), and the friends' names -> the open screen. */
public final class SentryNet {
    private SentryNet() {}

    public record Cmd(BlockPos pos, int action, int arg, String text) implements CustomPacketPayload {
        public static final Type<Cmd> TYPE = new Type<>(Reg.id("sentry_cmd"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cmd> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Cmd::pos,
                ByteBufCodecs.INT, Cmd::action, ByteBufCodecs.INT, Cmd::arg, ByteBufCodecs.STRING_UTF8, Cmd::text, Cmd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Friends(BlockPos pos, List<String> names) implements CustomPacketPayload {
        public static final Type<Friends> TYPE = new Type<>(Reg.id("sentry_friends"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Friends> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Friends::pos,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Friends::names, Friends::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToServer(Cmd.TYPE, Cmd.CODEC, (p, c) -> {
            if (c.player() instanceof ServerPlayer sp && sp.containerMenu instanceof SentryMenu m && m.pos.equals(p.pos())
                    && sp.level().getBlockEntity(p.pos()) instanceof SentryBE be) { be.command(sp, p.action(), p.arg(), p.text()); sendFriends(sp, be); }
        });
        r.playToClient(Friends.TYPE, Friends.CODEC, (p, c) -> net.indcomplex.client.sentry.SentryClient.onFriends(p));
    }

    public static void sendFriends(ServerPlayer sp, SentryBE be) {
        PacketDistributor.sendToPlayer(sp, new Friends(be.getBlockPos(), new ArrayList<>(be.friends.values())));
    }
}
