/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import net.indcomplex.core.Reg;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;

public final class CampusNet {
    private CampusNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("campus_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 64); b.writeNbt(v.data); }, b -> new Req(b.readUtf(64), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("campus_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.kind, 32); b.writeNbt(v.data); }, b -> new Snap(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.kind(), p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    public static void send(ServerPlayer p, String kind, CompoundTag data) { PacketDistributor.sendToPlayer(p, new Snap(kind, data)); }

    /** Every action checks the switch and the player's rights on the server. */
    static void handle(ServerPlayer p, String action, CompoundTag d) {
        int id = d.getInt("id");
        Outcome out = switch (action) {
            case "survey" -> Campus.survey(p, d.getInt("claim"), d.getString("layout"), d.getString("firm"), d.getInt("front"), d.getInt("look"));
            case "single" -> Campus.surveySingle(p, "EXT".equals(d.getString("kind")) ? Claim.Kind.EXT : Claim.Kind.DEED, d.getInt("claim"),
                    d.getString("layout"), d.getString("firm"), p.blockPosition().getX(), p.blockPosition().getZ(), d.getInt("front"), d.getInt("look"));
            case "confirm" -> Campus.confirm(p, id, d.getBoolean("tall"));
            case "topup" -> Campus.topUp(p, id, d.getLong("amount"));
            case "skip" -> Campus.skip(p, id, d.getInt("slot"));
            case "cancel" -> Campus.cancel(p, id);
            case "clear" -> Campus.clearRow(p, id);
            default -> null;
        };
        Order o = CampusData.get(p.server).orders.get(id);
        if ((action.equals("survey") || action.equals("single")) && out.ok()) {
            o = CampusData.get(p.server).orders.get(CampusData.get(p.server).nextId - 1);
        }
        boolean detail = o != null && Campus.canSee(p, o) && !action.equals("open") && !action.equals("clear");
        if (detail && o.state == Order.State.REVIEW && !o.seen && Campus.canManage(p, o)) { o.seen = true; CampusData.get(p.server).setDirty(); }
        CompoundTag t = detail ? CampusView.order(o) : CampusView.list(p);
        if (detail) t.putBoolean("mine", Campus.canManage(p, o));
        if (out != null) t.putString("say", out.say());
        if (action.equals("open") && d.getBoolean("new")) t.putBoolean("new", true);
        if (action.equals("open") && d.contains("pickKind")) t.putString("pickKind", d.getString("pickKind"));
        if (action.equals("open") && d.contains("claim")) t.putInt("pick", d.getInt("claim"));   // "Builders" on a parcel in the headquarters
        t.putBoolean("quiet", d.getBoolean("quiet"));
        send(p, detail ? "order" : "list", t);
    }
}
