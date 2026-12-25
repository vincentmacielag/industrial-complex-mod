/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.estate;

import java.util.function.Consumer;
import net.indcomplex.campus.Campus;
import net.indcomplex.core.Reg;
import net.indcomplex.hq.Outcome;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class BuildNet {
    private BuildNet() {}

    /** Set by the client at startup; a no-op on a dedicated server. */
    public static Consumer<CompoundTag> handler = t -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("estate_build_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 16); b.writeNbt(v.data); }, b -> new Req(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("estate_build_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> handler.accept(p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    /** /indc estate build: the build screen for the parcel you stand on. */
    public static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("indc").then(net.minecraft.commands.Commands.literal("estate")
                .then(net.minecraft.commands.Commands.literal("build").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    CompoundTag t = Buildings.view(p, -1, "", "", 0);
                    t.putBoolean("open", true);
                    PacketDistributor.sendToPlayer(p, new Snap(t));
                    return 1;
                }))));
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        int claim = d.contains("claim") ? d.getInt("claim") : -1, skip = Math.max(0, Math.min(200, d.getInt("skip")));
        Outcome out = action.equals("order") ? Buildings.order(p, claim, d.getString("piece"), d.getString("firm"), skip, d.getInt("look")) : null;
        if (out != null && out.ok()) {
            Campus.showLast(p, out);   // the builders' own page takes over: survey, price, confirm
            return;
        }
        CompoundTag t = Buildings.view(p, claim, d.getString("piece"), d.getString("firm"), skip);
        if (out != null) t.putString("say", out.say());
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }
}
