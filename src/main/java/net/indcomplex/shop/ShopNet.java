/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shop;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

/** Two payloads for the Shop floor app: the client asks (action + data), the server answers with a snapshot. */
public final class ShopNet {
    private ShopNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("shop_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 64); b.writeNbt(v.data); }, b -> new Req(b.readUtf(64), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** kind: "shop" (refresh), "hire" (open on the Hire tab), "auto" (Automate checklist). */
    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("shop_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 16); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    static void handle(ServerPlayer sp, String action, CompoundTag d) {
        String view = d.getString("view");
        if (action.equals("autoinfo") || view.equals("auto")) {
            // the machine screen sends its position; the dimension is the player's own
            String key = d.contains("key") ? d.getString("key") : sp.level().dimension().location() + "|" + net.minecraft.core.BlockPos.asLong(d.getInt("x"), d.getInt("y"), d.getInt("z"));
            d.putString("key", key);
            var reg = ShopRegistry.get(sp.server);
            var rec = reg.recs.get(key);
            if (rec == null && sp.level().getBlockEntity(new net.minecraft.core.BlockPos(d.getInt("x"), d.getInt("y"), d.getInt("z"))) instanceof net.indcomplex.machine.ProductionMachineBlockEntity be) {
                ShopRegistry.touchNow(be); rec = reg.recs.get(key);
            }
            String msg = action.equals("autoinfo") ? "" : ShopServer.act(sp, action, d);
            PacketDistributor.sendToPlayer(sp, new Snap("auto", ShopServer.automate(sp, rec, msg)));
            return;
        }
        String msg = ShopServer.act(sp, action, d);
        if (!msg.isEmpty() && !action.equals("refresh")) sp.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
        PacketDistributor.sendToPlayer(sp, new Snap("shop", ShopServer.snapshot(sp, d.getString("sel"), msg)));
    }
}
