/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Ticket counter screen payloads: the server sends the menu, the client sends "go" with a destination id. */
public final class TravelNet {
    private TravelNet() {}

    public record Menu(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Menu> TYPE = new Type<>(Reg.id("travel_menu"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Menu> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Menu::tag, Menu::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Go(long counter, long dest) implements CustomPacketPayload {
        public static final Type<Go> TYPE = new Type<>(Reg.id("travel_go"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Go> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Go::counter, ByteBufCodecs.VAR_LONG, Go::dest, Go::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Menu.TYPE, Menu.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.ship.TravelScreen.show(p.tag())));
        r.playToServer(Go.TYPE, Go.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> go(sp, p)); });
    }

    public static void open(ServerPlayer p, BlockPos counter) {
        CompoundTag t = Travel.menu(p, counter);
        t.putBoolean("open", true);
        PacketDistributor.sendToPlayer(p, new Menu(t));
    }

    private static void go(ServerPlayer p, Go g) {
        BlockPos counter = BlockPos.of(g.counter());
        String err = Travel.go(p, counter, g.dest());
        if (err != null) {
            CompoundTag t = Travel.menu(p, counter);
            t.putString("msg", "Cannot travel: " + err + "."); t.putBoolean("open", false);
            PacketDistributor.sendToPlayer(p, new Menu(t));
        } else {
            CompoundTag t = new CompoundTag(); t.putBoolean("close", true);
            PacketDistributor.sendToPlayer(p, new Menu(t));
        }
    }
}
