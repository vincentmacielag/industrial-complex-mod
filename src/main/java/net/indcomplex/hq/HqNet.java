/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.indcomplex.core.Reg;
import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.function.BiConsumer;

public final class HqNet {
    private HqNet() {}

    /** Set by the client at startup; stays a no-op on a dedicated server. */
    public static BiConsumer<String, CompoundTag> clientHandler = (k, d) -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("hq_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 64); b.writeNbt(v.data); }, b -> new Req(b.readUtf(64), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(String kind, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("hq_snap"));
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

    private static final double REACH = 8;
    private static final int MAX_ROWS = 200;

    /** The desk opens the screen. */
    public static void open(ServerPlayer p, BlockPos desk) {
        if (!Hq.on()) { p.displayClientMessage(Component.literal(HqConfig.OFF), false); return; }
        send(p, "open", state(p, desk, Tab.ATTENTION, "", true));
    }

    public static boolean atDesk(ServerPlayer p, BlockPos desk) {
        return desk.distToCenterSqr(p.getX(), p.getY(), p.getZ()) <= REACH * REACH && ChunkGate.has(p.level(), desk)
                && p.level().getBlockState(desk).is(HqBlocks.DESK.get()) && !p.isSpectator();
    }

    /** Every action checks the switch and the player's rights on the server. */
    static void handle(ServerPlayer p, String action, CompoundTag d) {
        if (!action.equals("tab") && !action.equals("act")) return;
        BlockPos desk = BlockPos.of(d.getLong("desk"));
        if (!atDesk(p, desk)) { refuse(p, "Stand at your headquarters desk to use it."); return; }
        if (!Hq.on()) { refuse(p, HqConfig.OFF); return; }
        Tab tab = Tab.ATTENTION;
        for (Tab t : Tab.values()) if (t.name().equals(d.getString("tab"))) tab = t;
        String say = "";
        boolean ok = true;
        if (action.equals("act")) {
            Outcome o = run(p, d.getString("provider"), d.getString("do"), d.getCompound("args"));
            say = o.say();
            ok = o.ok();
            if (ok && say.isEmpty()) return;           // the action opened another screen
        }
        send(p, "rows", state(p, desk, tab, say, ok));
    }

    /** An action from the screen: a second click while the same thing still waits in the queue does nothing. */
    static Outcome run(ServerPlayer p, String provider, String action, CompoundTag args) {
        for (HqQueue.Queued q : HqQueue.get(p.server).waiting)
            if (q.player().equals(p.getUUID()) && q.provider().equals(provider) && q.action().equals(action) && q.args().equals(args))
                return Outcome.no("Already queued: it runs when that site is loaded.");
        return HqQueue.run(p, provider, action, args);
    }

    private static void refuse(ServerPlayer p, String why) {
        CompoundTag t = new CompoundTag();
        t.putString("say", why);
        send(p, "no", t);
    }

    static CompoundTag state(ServerPlayer p, BlockPos desk, Tab tab, String say, boolean ok) {
        CompoundTag t = new CompoundTag();
        t.putLong("desk", desk.asLong());
        List<Tab> tabs = Hq.tabs();
        if (!tabs.contains(tab)) tab = Tab.ATTENTION;
        ListTag names = new ListTag();
        for (Tab x : tabs) names.add(StringTag.valueOf(x.name()));
        t.put("tabs", names);
        t.putString("tab", tab.name());
        List<Row> all = Hq.rows(p, tab);
        ListTag rows = new ListTag();
        for (Row r : all.subList(0, Math.min(MAX_ROWS, all.size()))) rows.add(r.toTag());
        t.put("rows", rows);
        t.putInt("more", Math.max(0, all.size() - MAX_ROWS));
        t.putInt("attention", tab == Tab.ATTENTION ? all.size() : Hq.rows(p, Tab.ATTENTION).size());
        t.putString("who", Business.payerName(p));
        long bal = Business.balance(p);
        t.putLong("bal", bal >= 0 ? bal : Bank.balance(p));
        t.putInt("queued", (int) HqQueue.get(p.server).waiting.stream().filter(q -> q.player().equals(p.getUUID())).count());
        t.putString("say", say);
        t.putBoolean("ok", ok);
        return t;
    }
}
