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

public final class HangarNet {
    private HangarNet() {}

    /** Set by the client (client/estate); a no-op on a dedicated server. */
    public static Consumer<CompoundTag> handler = t -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("hangar_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 16); b.writeNbt(v.data); }, b -> new Req(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("hangar_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.tag), b -> new State(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> handler.accept(p.tag()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    private static void handle(ServerPlayer p, String action, CompoundTag d) {
        String account = d.getString("account");
        Hangars.Kind kind = null;
        for (Hangars.Kind k : Hangars.Kind.values()) if (k.name().equals(d.getString("kind"))) kind = k;
        Outcome o = switch (action) {
            case "rent", "buy" -> kind == null ? null : Hangars.take(p, account, d.getString("airport"), kind, action.equals("rent"));
            case "pay" -> Hangars.pay(p, account, d.getInt("id"));
            case "give" -> Hangars.give(p, account, d.getInt("id"));
            default -> null;
        };
        CompoundTag t = Hangars.state(p, account);
        if (o != null) { t.putString("msg", o.say()); t.putBoolean("ok", o.ok()); }
        PacketDistributor.sendToPlayer(p, new State(t));
    }
}
