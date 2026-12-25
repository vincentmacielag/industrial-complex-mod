/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.Reg;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.function.Consumer;

public final class TrainsNet {
    private TrainsNet() {}

    public record Act(String action, CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("trains_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.COMPOUND_TAG, Act::tag, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Data(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<Data> TYPE = new Type<>(Reg.id("trains_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Data> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Data::tag, Data::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** set by the client side (client/trains) when the game starts; the server side never touches client classes */
    public static Consumer<CompoundTag> clientSink = t -> { };

    public static void init(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1").optional();
            r.playToServer(Act.TYPE, Act.CODEC, TrainsNet::onAct);
            r.playToClient(Data.TYPE, Data.CODEC, (m, ctx) -> ctx.enqueueWork(() -> clientSink.accept(m.tag())));
        });
    }

    static void onAct(Act m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            ServerLevel lv = sp.serverLevel(); RailNet n = RailNet.get(lv.getServer().overworld());
            CompoundTag t = m.tag(); String msg = "";
            RailNet.Station st = n.stations.get(t.contains("st") ? t.getInt("st") : -1);  // -1 = nearest to the player
            switch (m.action()) {
                case "buy" -> { RailNet.Line l = n.lines.get(t.getInt("line")); if (st != null && l != null && (l.stA == st.id || l.stB == st.id)) msg = Desks.sell(sp, n, st, l); }
                case "remind" -> {
                    if (st != null) for (Timetable.Row r : Timetable.rows(lv, n, st, 8)) if (r.lineId() == t.getInt("line") && r.k() == t.getInt("k")) { msg = Reminders.add(sp, r, st); break; }
                }
                default -> { }  // "open": just send the data
            }
            PacketDistributor.sendToPlayer(sp, new Data(build(sp, lv, n, st, msg)));
        });
    }

    static CompoundTag build(ServerPlayer sp, ServerLevel lv, RailNet n, RailNet.Station sel, String msg) {
        CompoundTag t = new CompoundTag();
        t.putDouble("clk", Timetable.clock(lv)); t.putString("msg", msg);
        ListTag ss = new ListTag(); RailNet.Station near = null; double bd = 1e18;
        for (RailNet.Station s : n.stations.values()) {
            if (Timetable.linesOf(n, s).isEmpty()) continue;
            CompoundTag c = new CompoundTag(); c.putInt("id", s.id); c.putString("name", s.name); c.putString("nation", s.nation); c.putInt("x", s.x); c.putInt("y", s.y); c.putInt("z", s.z);
            ss.add(c);
            double d = Math.hypot(s.x - sp.getX(), s.z - sp.getZ()); if (d < bd) { bd = d; near = s; }
        }
        t.put("stations", ss);
        if (sel == null || Timetable.linesOf(n, sel).isEmpty()) sel = near;
        if (sel == null) return t;
        t.putInt("sel", sel.id);
        ListTag rows = new ListTag();
        for (Timetable.Row r : Timetable.rows(lv, n, sel, 6)) {
            CompoundTag c = new CompoundTag(); c.putString("t", Timetable.fmt(r.minute())); c.putString("dest", r.dest()); c.putString("status", r.status()); c.putInt("col", r.colour());
            c.putBoolean("f", r.freight()); c.putInt("line", r.lineId()); c.putInt("k", r.k()); c.putInt("in", (int) Math.round(r.offMin()));
            RailNet.Line l = n.lines.get(r.lineId());
            c.putInt("price", l == null || l.track == null ? 0 : (int) Math.round(40 + 0.04 * l.track.length()));
            c.putBoolean("rem", Reminders.has(sp, r.lineId(), r.k(), sel.id));
            rows.add(c);
        }
        t.put("rows", rows);
        return t;
    }

    /** a player opened the app */
    static void open(ServerPlayer sp, int station) {
        ServerLevel lv = sp.serverLevel(); RailNet n = RailNet.get(lv.getServer().overworld());
        PacketDistributor.sendToPlayer(sp, new Data(build(sp, lv, n, n.stations.get(station), "")));
    }
}
