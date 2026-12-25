/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class CargoNet {
    private CargoNet() {}

    /** The desk position the Tablet app sends: the same screen without standing at a Dispatch Desk. */
    public static final BlockPos TABLET = new BlockPos(0, -2000, 0);

    /** Set by the client at startup (client/cargo); no-ops on a dedicated server. */
    public static Consumer<DeskSnapshot> deskHandler = s -> {};
    public static Consumer<ShowSnapshot> showHandler = s -> {};

    public record Req(BlockPos desk, String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("cargo_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.desk); b.writeUtf(v.action, 32); b.writeNbt(v.data); },
                b -> new Req(b.readBlockPos(), b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Desk(DeskSnapshot snap) implements CustomPacketPayload {
        public static final Type<Desk> TYPE = new Type<>(Reg.id("cargo_desk"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Desk> CODEC = StreamCodec.of(
                (b, v) -> DeskSnapshot.CODEC.encode(b, v.snap), b -> new Desk(DeskSnapshot.CODEC.decode(b)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Show(ShowSnapshot snap) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(Reg.id("cargo_show"));
        public static final StreamCodec<FriendlyByteBuf, Show> CODEC = StreamCodec.of(
                (b, v) -> ShowSnapshot.CODEC.encode(b, v.snap), b -> new Show(ShowSnapshot.CODEC.decode(b)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Desk.TYPE, Desk.CODEC, (p, ctx) -> deskHandler.accept(p.snap()));
        r.playToClient(Show.TYPE, Show.CODEC, (p, ctx) -> showHandler.accept(p.snap()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) DeskServer.handle(sp, p.desk(), p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }
}
