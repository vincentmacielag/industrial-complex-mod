/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.IndComplex;
import net.indcomplex.computer.ComputerServer;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Economy;
import net.indcomplex.hq.HqNet;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineDeskBlock;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class MineNet {
    private MineNet() {}

    public static Consumer<CompoundTag> clientHandler = d -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("minemgmt_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); }, b -> new Req(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("minemgmt_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    /** The claim desk opens the page. */
    public static void open(ServerPlayer p, Claim c, BlockPos desk) {
        CompoundTag asked = new CompoundTag();
        asked.putLong("mdesk", desk.asLong());
        send(p, MinePage.state(p, c, "", "", true), asked, true);
    }

    private static void send(ServerPlayer p, CompoundTag state, CompoundTag asked, boolean open) {
        for (String k : new String[]{"desk", "computer", "mdesk"}) if (asked.contains(k)) state.putLong(k, asked.getLong(k));
        state.putBoolean("open", open);
        PacketDistributor.sendToPlayer(p, new Snap(state));
    }

    private static boolean atClaimDesk(ServerPlayer p, CompoundTag d) {
        if (!d.contains("mdesk")) return false;
        BlockPos q = BlockPos.of(d.getLong("mdesk"));
        return p.distanceToSqr(q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5) <= 100 && p.serverLevel() == p.server.overworld()
                && p.serverLevel().isLoaded(q) && p.serverLevel().getBlockState(q).getBlock() instanceof MineDeskBlock;
    }

    private static boolean allowed(ServerPlayer p, CompoundTag d) {
        if (p.isSpectator() || !p.isAlive()) return false;
        if (p.getInventory().countItem(Economy.TABLET.get()) > 0 || atClaimDesk(p, d)) return true;
        if (d.contains("desk") && HqNet.atDesk(p, BlockPos.of(d.getLong("desk")))) return true;
        return d.contains("computer") && ComputerServer.at(p, BlockPos.of(d.getLong("computer")));
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String pad = d.getString("pad"), view = d.getString("view"), say = "";
        boolean ok = true;
        Claim c = MineBridge.claim(p.server, pad);
        if (!MineMgmt.on() || !allowed(p, d)) {
            CompoundTag t = new CompoundTag();
            t.putString("no", MineMgmt.on() ? "You need your Tablet, the claim desk or your shop computer for this." : "The Mines page is switched off on this server.");
            t.putString("pad", pad);
            send(p, t, d, false);
            return;
        }
        boolean at = atClaimDesk(p, d);
        boolean elsewhere = p.getInventory().countItem(Economy.TABLET.get()) > 0 || d.contains("desk") && HqNet.atDesk(p, BlockPos.of(d.getLong("desk")))
                || d.contains("computer") && ComputerServer.at(p, BlockPos.of(d.getLong("computer")));
        if (at && !elsewhere) {
            BlockPos q = BlockPos.of(d.getLong("mdesk"));
            if (c == null || !c.contains(q.getX(), q.getZ())) return;
        }
        switch (action) {
            case "open" -> {}
            case "pick" -> {
                String id = d.getCompound("args").getString("id");
                view = id.isEmpty() ? "pick" : "pick:" + id;
            }
            case "mill" -> view = "mill";
            case "millroute" -> {
                String id = d.getCompound("args").getString("id");
                view = id.isEmpty() ? "mill" : "millroute:" + id;
            }
            case "back" -> view = view.startsWith("millroute:") ? "mill" : "";
            default -> {
                try {
                    MineOps.Result r = MineOps.act(p, c, at ? BlockPos.of(d.getLong("mdesk")) : null, action, d.getCompound("args"));
                    say = r.say();
                    ok = r.ok();
                    if (action.equals("target") && ok) view = "";
                    if ((action.equals("rack") || action.equals("store")) && ok) return;   // a chest is open now
                } catch (Exception ex) {
                    IndComplex.LOG.error("[minemgmt] {} failed", action, ex);
                    say = "Something went wrong.";
                    ok = false;
                }
            }
        }
        send(p, MinePage.state(p, MineBridge.claim(p.server, pad), view, say, ok), d, action.equals("open") && d.getBoolean("first"));
    }
}
