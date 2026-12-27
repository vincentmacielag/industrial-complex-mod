/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Network protocol for the Tactical Air & Surface (Aegis CEC) Radar Console and Air BVR Launch. */
public final class AegisNet {
    private AegisNet() {}

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("aegis_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); },
                b -> new Req(b.readUtf(32), safeNbt(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Reg.id("aegis_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data),
                b -> new Sync(safeNbt(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static CompoundTag safeNbt(CompoundTag t) { return t == null ? new CompoundTag() : t; }

    /** Set by client AegisClient on FMLClientSetupEvent. */
    public static Consumer<CompoundTag> clientHandler = t -> {};

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToServer(Req.TYPE, Req.CODEC, (pkt, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, pkt.action(), pkt.data());
        }));
        r.playToClient(Sync.TYPE, Sync.CODEC, (pkt, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(pkt.data())));
    }

    public static void openRadar(ServerLevel lv, ServerPlayer sp, double cx, double cz, String title) {
        CompoundTag snap = AegisNetwork.snapshot(lv, sp, cx, cz, title);
        snap.putBoolean("open", true);
        PacketDistributor.sendToPlayer(sp, new Sync(snap));
    }

    private static void handle(ServerPlayer sp, String action, CompoundTag d) {
        ServerLevel lv = sp.server.overworld();
        double cx = d.contains("cx") ? d.getDouble("cx") : sp.getX();
        double cz = d.contains("cz") ? d.getDouble("cz") : sp.getZ();
        String title = d.contains("title") ? d.getString("title") : "AEGIS CEC TACTICAL SCOPE";
        String msg = "";
        switch (action) {
            case "open", "refresh" -> {}
            case "fire" -> {
                int trackId = d.getInt("trackId");
                BvrMissile.Type wt = BvrMissile.Type.byName(d.getString("weapon"));
                msg = AegisNetwork.fireAtTrack(lv, sp, trackId, wt, cx, cz);
            }
            case "air_bvr" -> {
                msg = AirStandoff.fireFromJet(lv, sp, d.contains("trackId") ? d.getInt("trackId") : 0);
            }
            default -> {}
        }
        CompoundTag snap = AegisNetwork.snapshot(lv, sp, cx, cz, title);
        if ("open".equals(action)) snap.putBoolean("open", true);
        if (!msg.isEmpty()) snap.putString("say", msg);
        PacketDistributor.sendToPlayer(sp, new Sync(snap));
    }
}
