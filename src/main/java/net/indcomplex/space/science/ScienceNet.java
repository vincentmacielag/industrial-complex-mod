/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** The contract board: the client asks, the server answers with everything the screen shows. */
public final class ScienceNet {
    private ScienceNet() {}

    /** set by the client at startup */
    public static Consumer<CompoundTag> clientHandler = t -> {};

    public record View(CompoundTag data) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Reg.id("moonjobs_view"));
        public static final StreamCodec<FriendlyByteBuf, View> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new View(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String act, String owner, int id) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("moonjobs_act"));
        public static final StreamCodec<FriendlyByteBuf, Act> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.act, 16); b.writeUtf(v.owner, 64); b.writeVarInt(v.id); }, b -> new Act(b.readUtf(16), b.readUtf(64), b.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            r.playToClient(View.TYPE, View.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
            r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> {
                if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> act(sp, p));
            });
        });
    }
    public static void open(ServerPlayer p) {
        CompoundTag v = Board.view(p, "", "");
        v.putBoolean("open", true);
        PacketDistributor.sendToPlayer(p, new View(v));
    }
    private static void act(ServerPlayer p, Act a) {
        String note = switch (a.act) {
            case "accept" -> or(Board.accept(p, a.owner, a.id), "Contract taken. See My contracts.");
            case "drop" -> or(Board.drop(p, a.owner, a.id), "Contract given up.");
            case "handin" -> or(Board.handIn(p, a.owner, a.id), "Handed in. The pay is on its way.");
            case "send" -> or(Trips.send(p, a.owner, a.id), "On their way. The samples go into the base store.");
            default -> "";
        };
        PacketDistributor.sendToPlayer(p, new View(Board.view(p, a.owner, note)));
    }
    private static String or(String no, String yes) { return no.isEmpty() ? yes : no; }
}
