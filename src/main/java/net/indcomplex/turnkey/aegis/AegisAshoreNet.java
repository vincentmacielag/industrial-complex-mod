/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.aegis;

import net.indcomplex.aegis.AegisNet;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.function.Consumer;

/** Network channel for the Aegis Ashore Coastal Defense Builder screen. */
public final class AegisAshoreNet {
    private AegisAshoreNet() {}

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("aegis_ashore_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 24); b.writeNbt(v.data); },
                b -> new Req(b.readUtf(24), safe(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Reg.id("aegis_ashore_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data),
                b -> new Sync(safe(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static CompoundTag safe(CompoundTag t) { return t == null ? new CompoundTag() : t; }
    public static Consumer<CompoundTag> clientHandler = t -> {};

    public static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data());
        }));
        r.playToClient(Sync.TYPE, Sync.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientHandler.accept(p.data())));
    }

    public static void open(ServerPlayer sp) {
        CompoundTag snap = state(sp, "");
        snap.putBoolean("open", true);
        PacketDistributor.sendToPlayer(sp, new Sync(snap));
    }

    private static void handle(ServerPlayer sp, String action, CompoundTag d) {
        ServerLevel lv = sp.server.overworld();
        String say = switch (action) {
            case "build" -> {
                int claimId = d.getInt("claim");
                Claim c = null;
                for (Claim x : PropertyData.get(lv).deeds) if (x.id == claimId && x.isMember(sp.getUUID())) { c = x; break; }
                yield AegisAshoreBuilder.buildOnClaim(lv, sp, c, true, true);
            }
            case "reload" -> AegisAshoreBuilder.reloadStation(lv, sp, d.getString("station"));
            case "scope" -> {
                AegisAshoreData.Station st = AegisAshoreData.get(sp.server).stations.get(d.getString("station"));
                if (st != null) AegisNet.openRadar(lv, sp, st.deckhousePos.getX() + 0.5, st.deckhousePos.getZ() + 0.5, st.name + " CIC");
                yield "";
            }
            default -> "";
        };
        if (!"scope".equals(action)) {
            CompoundTag snap = state(sp, say);
            if ("open".equals(action)) snap.putBoolean("open", true);
            PacketDistributor.sendToPlayer(sp, new Sync(snap));
        }
    }

    private static CompoundTag state(ServerPlayer sp, String say) {
        ServerLevel lv = sp.server.overworld();
        CompoundTag t = new CompoundTag();
        t.putLong("cost", AegisAshoreModule.COST);
        long bal = Business.balance(sp);
        if (bal < 0) bal = Hooks.balance.balance(sp);
        t.putLong("balance", bal);
        t.putString("say", say);

        AegisAshoreData data = AegisAshoreData.get(sp.server);
        ListTag stations = new ListTag();
        for (AegisAshoreData.Station st : data.stations.values()) {
            boolean mine = st.owner != null && (st.owner.equals(sp.getUUID()) || Business.isMember(st.company, sp.getUUID()));
            if (!mine) continue;
            CompoundTag s = new CompoundTag();
            s.putString("id", st.id);
            s.putString("name", st.name);
            s.putInt("x", st.deckhousePos.getX());
            s.putInt("z", st.deckhousePos.getZ());
            s.putInt("sm6", st.sm6Ammo);
            s.putInt("lrasm", st.lrasmAmmo);
            s.putInt("jassm", st.jassmAmmo);
            stations.add(s);
        }
        t.put("stations", stations);

        ListTag claims = new ListTag();
        net.indcomplex.map.NationMap nmap = null;
        try { nmap = net.indcomplex.map.NationMap.get(); } catch (Exception ignored) {}
        for (Claim c : PropertyData.get(lv).deeds) {
            if (!c.isMember(sp.getUUID())) continue;
            CompoundTag cl = new CompoundTag();
            int cx = (c.x0 + c.x1) / 2, cz = (c.z0 + c.z1) / 2;
            String nat = "";
            if (nmap != null) {
                String nid = nmap.nationAt(cx, cz);
                if (nid != null && !nid.isEmpty()) {
                    var n = net.indcomplex.factions.Nation.get(nid);
                    nat = n != null ? n.name() : nid;
                }
            }
            String label = !c.business.isEmpty() ? c.business : ("Plot #" + c.id);
            if (!nat.isEmpty()) label = label + " — " + nat;
            cl.putInt("id", c.id);
            cl.putString("name", label);
            cl.putInt("x", cx);
            cl.putInt("z", cz);
            cl.putInt("w", c.x1 - c.x0 + 1);
            cl.putInt("d", c.z1 - c.z0 + 1);
            cl.putBoolean("coastal", AegisAshoreBuilder.isCoastal(lv, c));
            cl.putBoolean("built", data.byClaim(c.id) != null);
            claims.add(cl);
        }
        t.put("claims", claims);
        return t;
    }
}
