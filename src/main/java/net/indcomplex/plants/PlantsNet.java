/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class PlantsNet {
    private PlantsNet() {}

    public static Consumer<CompoundTag> clientHandler = d -> {};

    /** What one screen shows. Lines are plain text; rows carry an action and a button label. */
    public static final class Menu {
        final CompoundTag t = new CompoundTag();
        private final ListTag rows = new ListTag();
        public Menu(String title) { t.putString("title", title); t.put("rows", rows); }
        public Menu text(String s) { return row(s, "", "", false); }
        public Menu row(String text, String action, String button, boolean on) {
            CompoundTag c = new CompoundTag();
            c.putString("t", text); c.putString("a", action); c.putString("b", button); c.putBoolean("on", on);
            rows.add(c);
            return this;
        }
        public int rows() { return rows.size(); }
    }

    public interface Handler {
        Menu menu(ServerPlayer p, BlockPos pos);
        /** Returns a line for the player, "" for none. Must check everything itself. */
        String act(ServerPlayer p, BlockPos pos, String action);
    }
    static final Map<String, Handler> HANDLERS = new HashMap<>();
    public static void handler(String kind, Handler h) { HANDLERS.put(kind, h); }

    public record Req(String kind, BlockPos pos, String action) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("plants_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 24); b.writeBlockPos(v.pos); b.writeUtf(v.action, 64); },
                b -> new Req(b.readUtf(24), b.readBlockPos(), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("plants_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of((b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer sp) || !Lanes.on("plants")) return;
            if (!p.pos().equals(BlockPos.ZERO) && (sp.blockPosition().distSqr(p.pos()) > 100 || !sp.level().isLoaded(p.pos()))) return;
            Handler h = HANDLERS.get(p.kind());
            if (h == null) return;
            String said = p.action().isEmpty() ? "" : h.act(sp, p.pos(), p.action());
            open(sp, p.kind(), p.pos(), said);
        });
    }

    public static void show(ServerPlayer sp, String kind, BlockPos pos) { open(sp, kind, pos, ""); }

    static void open(ServerPlayer sp, String kind, BlockPos pos, String said) {
        Handler h = HANDLERS.get(kind);
        Menu m = h == null || !Lanes.on("plants") ? null : h.menu(sp, pos);
        if (m == null) return;
        m.t.putString("kind", kind);
        m.t.putLong("pos", pos.asLong());
        m.t.putString("said", said);
        PacketDistributor.sendToPlayer(sp, new Snap(m.t));
    }
}
