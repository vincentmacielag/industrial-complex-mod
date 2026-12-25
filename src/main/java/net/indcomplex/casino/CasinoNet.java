/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.casino;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Packets: server sends a state snapshot (opens/updates the game screen) and the jackpot; client sends actions. */
public final class CasinoNet {
    private CasinoNet() {}

    public record StatePayload(BlockPos pos, CompoundTag tag) implements CustomPacketPayload {
        public static final Type<StatePayload> TYPE = new Type<>(net.indcomplex.core.Reg.id("casino_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC =
                StreamCodec.composite(BlockPos.STREAM_CODEC, StatePayload::pos, ByteBufCodecs.COMPOUND_TAG, StatePayload::tag, StatePayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record ActPayload(BlockPos pos, String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<ActPayload> TYPE = new Type<>(net.indcomplex.core.Reg.id("casino_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActPayload> CODEC =
                StreamCodec.composite(BlockPos.STREAM_CODEC, ActPayload::pos, ByteBufCodecs.STRING_UTF8, ActPayload::action,
                        ByteBufCodecs.COMPOUND_TAG, ActPayload::args, ActPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record JackpotPayload(long amount) implements CustomPacketPayload {
        public static final Type<JackpotPayload> TYPE = new Type<>(net.indcomplex.core.Reg.id("casino_jackpot"));
        public static final StreamCodec<RegistryFriendlyByteBuf, JackpotPayload> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_LONG, JackpotPayload::amount, JackpotPayload::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.casino.CasinoClient.state(p.pos(), p.tag())));
        r.playToClient(JackpotPayload.TYPE, JackpotPayload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.casino.CasinoClient.jackpot = p.amount()));
        r.playToServer(ActPayload.TYPE, ActPayload.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p.pos(), p.action(), p.args()));
        });
    }

    static void act(ServerPlayer p, BlockPos pos, String action, CompoundTag args) {
        if (p.distanceToSqr(pos.getCenter()) > 100) return;
        if (!(p.level().getBlockEntity(pos) instanceof GameBE be)) return;
        Games.act(be, p, action, args);
    }

    public static CompoundTag snapshot(ServerPlayer p, GameBE be, String msg, boolean open) {
        CompoundTag t = new CompoundTag();
        CasinoData d = CasinoData.get(p.server);
        t.putString("kind", be.kind().name());
        t.putBoolean("open", open);
        t.putLong("chips", Chips.total(p));
        t.putLong("bank", Hooks.balance.balance(p));
        t.putLong("wag", d.wagered(p.getUUID()));
        t.putLong("vip", CasinoConfig.vipWager());
        t.putLong("jackpot", d.jackpot);
        t.putString("msg", msg);
        long lim = CasinoConfig.dailyLoss();
        t.putLong("limit", lim);
        if (lim > 0) t.putLong("loss", d.lossToday(p.getUUID(), Games.day(p.level())));
        return t;
    }

    public static void open(ServerPlayer p, GameBE be) {
        PacketDistributor.sendToPlayer(p, new StatePayload(be.getBlockPos(), snapshot(p, be, "", true)));
        PacketDistributor.sendToPlayer(p, new JackpotPayload(CasinoData.get(p.server).jackpot));
    }
    public static void refresh(ServerPlayer p, GameBE be) { PacketDistributor.sendToPlayer(p, new StatePayload(be.getBlockPos(), snapshot(p, be, "", false))); }
    public static void result(ServerPlayer p, GameBE be, String msg) { PacketDistributor.sendToPlayer(p, new StatePayload(be.getBlockPos(), snapshot(p, be, msg, false))); }
}
