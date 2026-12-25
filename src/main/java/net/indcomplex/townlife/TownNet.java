/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.indcomplex.core.Reg;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;

public final class TownNet {
    private TownNet() {}

    /** One screen of talk: portrait of entity, name/role, text, button labels. kind 0 talk, 1 transfer list. Empty choices + close=true closes. */
    public record PagePayload(int entityId, String name, String role, String text, List<String> choices, int kind, boolean close) implements CustomPacketPayload {
        public static final Type<PagePayload> TYPE = new Type<>(Reg.id("town_page"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PagePayload> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.entityId); buf.writeUtf(p.name); buf.writeUtf(p.role); buf.writeUtf(p.text, 4000); buf.writeVarInt(p.choices.size()); for (String c : p.choices) buf.writeUtf(c); buf.writeVarInt(p.kind); buf.writeBoolean(p.close); },
                buf -> { int id = buf.readVarInt(); String n = buf.readUtf(), r = buf.readUtf(), t = buf.readUtf(4000); int c = buf.readVarInt(); List<String> l = new java.util.ArrayList<>(); for (int i = 0; i < c; i++) l.add(buf.readUtf()); return new PagePayload(id, n, r, t, l, buf.readVarInt(), buf.readBoolean()); });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ChoicePayload(int index) implements CustomPacketPayload {
        public static final Type<ChoicePayload> TYPE = new Type<>(Reg.id("town_choice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ChoicePayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ChoicePayload::index, ChoicePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record FadePayload(int ticks, String text) implements CustomPacketPayload {
        public static final Type<FadePayload> TYPE = new Type<>(Reg.id("town_fade"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FadePayload> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, FadePayload::ticks, ByteBufCodecs.STRING_UTF8, FadePayload::text, FadePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(PagePayload.TYPE, PagePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.townlife.TownClient.page(p)));
        r.playToClient(FadePayload.TYPE, FadePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.townlife.TownClient.fade(p.ticks(), p.text())));
        r.playToServer(ChoicePayload.TYPE, ChoicePayload.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> Talk.choose(sp, p.index()));
        });
    }
    public static void send(ServerPlayer p, CustomPacketPayload pl) { PacketDistributor.sendToPlayer(p, pl); }
}
