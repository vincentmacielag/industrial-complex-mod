/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import io.netty.buffer.ByteBuf;
import net.indcomplex.IndComplex;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

public final class LanesNet {
    private LanesNet() {}

    public record Off(List<String> lanes) implements CustomPacketPayload {
        public static final Type<Off> TYPE = new Type<>(Reg.id("lanes_off"));
        static final StreamCodec<ByteBuf, Off> CODEC = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).map(Off::new, Off::lanes);
        @Override public Type<Off> type() { return TYPE; }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            e.registrar("1").optional().playToClient(Off.TYPE, Off.CODEC, (p, ctx) -> ctx.enqueueWork(() -> Lanes.remote(p.lanes())));
        }
    }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
    public static final class GameBus {
        @SubscribeEvent
        public static void joined(PlayerEvent.PlayerLoggedInEvent e) {
            if (e.getEntity() instanceof ServerPlayer p && p.connection.hasChannel(Off.TYPE))
                PacketDistributor.sendToPlayer(p, new Off(new ArrayList<String>(Config.lanesOff())));
        }
    }
}
