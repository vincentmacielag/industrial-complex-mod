/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.groundpatrol;

import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.aegis.AegisAshoreData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Network protocol for the Ground Patrol Vehicle Manager (buy/station, posture, ROE, daily wages). */
public final class PatrolNet {
    private PatrolNet() {}

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("ground_patrol_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 24); b.writeNbt(v.data); },
                b -> new Req(b.readUtf(24), safe(b.readNbt())));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Reg.id("ground_patrol_sync"));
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
        CompoundTag s = state(sp, "");
        s.putBoolean("open", true);
        PacketDistributor.sendToPlayer(sp, new Sync(s));
    }

    private record FacilityInfo(String id, String name, BlockPos center, int radius) {}

    private static List<FacilityInfo> ownedFacilities(ServerPlayer sp) {
        ServerLevel lv = sp.server.overworld();
        List<FacilityInfo> out = new ArrayList<>();
        // 1. Aegis Ashore stations
        for (AegisAshoreData.Station st : AegisAshoreData.get(sp.server).stations.values()) {
            if (st.owner != null && (st.owner.equals(sp.getUUID()) || Business.isMember(st.company, sp.getUUID()))) {
                out.add(new FacilityInfo("ashore:" + st.id, st.name, st.groundPadPos, 18));
            }
        }
        // 2. Owned property claims (facilities, military bases, shipyards)
        for (Claim c : PropertyData.get(lv).deeds) {
            if (!c.isMember(sp.getUUID())) continue;
            int cx = (c.x0 + c.x1) / 2, cz = (c.z0 + c.z1) / 2;
            int rad = Math.max(12, Math.min(48, Math.min(c.x1 - c.x0, c.z1 - c.z0) / 2));
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz);
            String nm = c.business.isEmpty() ? "Facility #" + c.id : c.business;
            out.add(new FacilityInfo("claim:" + c.id, nm, new BlockPos(cx, y, cz), rad));
        }
        return out;
    }

    private static FacilityInfo findFacility(ServerPlayer sp, String fid) {
        for (FacilityInfo f : ownedFacilities(sp)) if (f.id.equals(fid)) return f;
        return null;
    }

    private static void handle(ServerPlayer sp, String action, CompoundTag d) {
        ServerLevel lv = sp.server.overworld();
        PatrolData data = PatrolData.get(sp.server);
        String say = "";

        switch (action) {
            case "buy" -> {
                FacilityInfo fac = findFacility(sp, d.getString("fac"));
                if (fac == null) { say = "Select an owned facility, military base, shipyard, or Aegis Ashore station first."; break; }
                PatrolData.VehicleSpec spec = PatrolData.spec(d.getString("type"));
                String co = Business.payerOf(sp);
                if (!sp.getAbilities().instabuild) {
                    Account paid = Account.charge(sp, spec.buyCost(), "Station ground vehicle: " + spec.label());
                    if (paid == null) { say = "Need " + Money.fmt(spec.buyCost()) + " to buy & station " + spec.label() + "."; break; }
                    co = paid.bizId();
                }
                PatrolTick.stationVehicle(lv, sp.getUUID(), co, spec.id(), fac.id, fac.name, fac.center, fac.radius,
                        PatrolData.Posture.PERIMETER_PATROL, PatrolData.Roe.DEFEND_ONLY);
                say = "Bought & stationed " + spec.label() + " at " + fac.name + " (Wage: " + Money.fmt(spec.dailyWage()) + "/day).";
            }
            case "assign_built" -> {
                FacilityInfo fac = findFacility(sp, d.getString("fac"));
                if (fac == null) { say = "Select an owned facility first."; break; }
                say = PatrolTick.assignBuiltFromInventory(lv, sp, d.getString("type"), fac.id, fac.name, fac.center, fac.radius);
            }
            case "posture" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                if (sv != null && owns(sp, sv)) {
                    sv.posture = sv.posture.next();
                    data.setDirty();
                    say = PatrolData.spec(sv.vehicleType).label() + " posture -> " + sv.posture.label;
                }
            }
            case "roe" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                if (sv != null && owns(sp, sv)) {
                    sv.roe = sv.roe.next();
                    data.setDirty();
                    say = PatrolData.spec(sv.vehicleType).label() + " ROE -> " + sv.roe.label;
                }
            }
            case "fac_posture" -> {
                String fid = d.getString("fac");
                PatrolData.Posture p = PatrolData.Posture.byName(d.getString("val"));
                int n = 0;
                for (PatrolData.StationedVehicle sv : data.vehicles.values()) {
                    if (owns(sp, sv) && sv.facilityId.equals(fid)) { sv.posture = p; n++; }
                }
                if (n > 0) { data.setDirty(); say = "Set " + n + " vehicles to " + p.label + "."; }
            }
            case "fac_roe" -> {
                String fid = d.getString("fac");
                PatrolData.Roe r = PatrolData.Roe.byName(d.getString("val"));
                int n = 0;
                for (PatrolData.StationedVehicle sv : data.vehicles.values()) {
                    if (owns(sp, sv) && sv.facilityId.equals(fid)) { sv.roe = r; n++; }
                }
                if (n > 0) { data.setDirty(); say = "Set " + n + " vehicles ROE to " + r.label + "."; }
            }
            case "pay" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                if (sv != null && owns(sp, sv)) {
                    boolean ok = PatrolTick.runDailyWage(sp.server, data, sv, Bank.day(sp.server));
                    say = ok ? "Paid crew wages — vehicle resumed patrol!" : "Still insufficient funds for daily crew wage (" + Money.fmt(sv.dailyWage) + ").";
                }
            }
            case "recall" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                if (sv != null && owns(sp, sv)) {
                    if (sv.entityUuid != null) {
                        Entity e = lv.getEntity(sv.entityUuid);
                        if (e != null) e.discard();
                    }
                    data.remove(sv.id);
                    say = "Recalled & de-stationed " + PatrolData.spec(sv.vehicleType).label() + ".";
                }
            }
            default -> {}
        }

        CompoundTag snap = state(sp, say);
        if ("open".equals(action)) snap.putBoolean("open", true);
        PacketDistributor.sendToPlayer(sp, new Sync(snap));
    }

    private static boolean owns(ServerPlayer sp, PatrolData.StationedVehicle sv) {
        return sv.owner != null && (sv.owner.equals(sp.getUUID()) || Business.isMember(sv.company, sp.getUUID()));
    }

    private static CompoundTag state(ServerPlayer sp, String say) {
        CompoundTag out = new CompoundTag();
        long bal = Business.balance(sp);
        if (bal < 0) bal = Hooks.balance.balance(sp);
        out.putLong("balance", bal);
        out.putString("say", say);

        ListTag facs = new ListTag();
        for (FacilityInfo f : ownedFacilities(sp)) {
            CompoundTag ft = new CompoundTag();
            ft.putString("id", f.id);
            ft.putString("name", f.name);
            ft.putInt("x", f.center.getX());
            ft.putInt("z", f.center.getZ());
            facs.add(ft);
        }
        out.put("facilities", facs);

        ListTag vehs = new ListTag();
        long totalWage = 0;
        for (PatrolData.StationedVehicle sv : PatrolData.get(sp.server).vehicles.values()) {
            if (!owns(sp, sv)) continue;
            totalWage += sv.dailyWage;
            CompoundTag vt = new CompoundTag();
            vt.putString("id", sv.id);
            vt.putString("type", sv.vehicleType);
            vt.putString("label", PatrolData.spec(sv.vehicleType).label());
            vt.putString("facId", sv.facilityId);
            vt.putString("facName", sv.facilityName);
            vt.putString("posture", sv.posture.label);
            vt.putString("roe", sv.roe.label);
            vt.putLong("wage", sv.dailyWage);
            vt.putBoolean("paused", sv.paused);
            vt.putString("reason", sv.pauseReason);
            vehs.add(vt);
        }
        out.put("vehicles", vehs);
        out.putLong("totalWage", totalWage);
        return out;
    }
}
