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

    private record FacilityInfo(String id, String name, BlockPos center, int radius, boolean pinned) {}

    private static List<FacilityInfo> ownedFacilities(ServerPlayer sp) {
        ServerLevel lv = sp.server.overworld();
        List<FacilityInfo> out = new ArrayList<>();
        if (sp.level() == lv) {
            BlockPos here = PatrolTick.findNearSpot(lv, sp.blockPosition(), 5);
            out.add(new FacilityInfo("here", "Here (" + here.getX() + ", " + here.getZ() + ")", here, 12, true));
        }
        // 1. Individual finished buildings on owned claims so patrols tightly guard ONE specific building
        PropertyData pd = PropertyData.get(lv);
        List<Claim> allClaims = new ArrayList<>(pd.deeds);
        allClaims.addAll(pd.lots.values());
        for (var cs : net.indcomplex.construct.ConstructData.get(lv).sites.values()) {
            if (cs.wall || !cs.done) continue;
            Claim ownerClaim = null;
            for (Claim c : allClaims) {
                if (c.isMember(sp.getUUID()) && c.contains(cs.cx, cs.cz)) { ownerClaim = c; break; }
            }
            if (ownerClaim == null) continue;
            var fp = net.indcomplex.estate.Estate.footprint(cs);
            int halfSpan = Math.max(10, Math.max(fp.x1() - fp.x0(), fp.z1() - fp.z0()) / 2);
            int bRad = Math.min(34, halfSpan + 5);
            BlockPos bCenter = new BlockPos(cs.cx, cs.floorY, cs.cz);
            String bName = net.indcomplex.estate.Estate.buildingName(cs) + " (building)";
            out.add(new FacilityInfo("bldg:" + cs.id, bName, bCenter, bRad, false));
        }
        // 2. Aegis Ashore stations
        for (AegisAshoreData.Station st : AegisAshoreData.get(sp.server).stations.values()) {
            if (st.owner != null && (st.owner.equals(sp.getUUID()) || Business.isMember(st.company, sp.getUUID()))) {
                out.add(new FacilityInfo("ashore:" + st.id, st.name, st.groundPadPos, 18, false));
            }
        }
        // 3. Owned property claims (whole parcel fallback)
        for (Claim c : allClaims) {
            if (!c.isMember(sp.getUUID())) continue;
            int cx = (c.x0 + c.x1) / 2, cz = (c.z0 + c.z1) / 2;
            int rad = Math.max(14, Math.min(48, Math.max(c.x1 - c.x0, c.z1 - c.z0) / 2));
            BlockPos rawCenter = new BlockPos(cx, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz), cz);
            BlockPos pad = PatrolTick.findGroundPad(lv, rawCenter, rad);
            BlockPos home = new BlockPos(cx, pad.getY(), cz);
            String what = !c.business.isEmpty() ? c.business : !c.lotKind.isEmpty() ? c.lotKind.replace('_', ' ') : "Site";
            String nm = what + " (whole lot) · " + net.indcomplex.hq.my.Places.where(cx, cz);
            out.add(new FacilityInfo("claim:" + c.id, nm, home, rad, false));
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
                PatrolData.Posture initPost = fac.pinned ? PatrolData.Posture.GUARD_POST : PatrolData.Posture.PERIMETER_PATROL;
                PatrolTick.stationVehicle(lv, sp.getUUID(), co, spec.id(), fac.id, fac.name, fac.center, fac.radius,
                        initPost, PatrolData.Roe.DEFEND_ONLY, fac.pinned);
                say = "Bought & stationed " + spec.label() + " at " + fac.name + " (" + initPost.label + ").";
            }
            case "assign_built" -> {
                FacilityInfo fac = findFacility(sp, d.getString("fac"));
                if (fac == null) { say = "Select an owned facility first."; break; }
                say = PatrolTick.assignBuiltFromInventory(lv, sp, d.getString("type"), fac.id, fac.name, fac.center, fac.radius);
            }
            case "post_here" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                if (sv != null && owns(sp, sv) && sp.level() == lv) {
                    BlockPos spot = PatrolTick.findNearSpot(lv, sp.blockPosition(), 5);
                    sv.facilityId = "here";
                    sv.facilityName = "Post (" + spot.getX() + ", " + spot.getZ() + ")";
                    sv.homePos = spot;
                    sv.radius = 12;
                    sv.pinnedPost = true;
                    sv.posture = PatrolData.Posture.GUARD_POST;
                    data.setDirty();
                    PatrolTick.relocateNow(lv, data, sv);
                    say = "Posted " + PatrolData.spec(sv.vehicleType).label() + " right here at (" + spot.getX() + ", " + spot.getZ() + ").";
                }
            }
            case "move_site" -> {
                PatrolData.StationedVehicle sv = data.vehicles.get(d.getString("id"));
                FacilityInfo fac = findFacility(sp, d.getString("fac"));
                if (sv != null && owns(sp, sv) && fac != null) {
                    sv.facilityId = fac.id;
                    sv.facilityName = fac.name;
                    sv.homePos = fac.center;
                    sv.radius = fac.radius;
                    sv.pinnedPost = fac.pinned;
                    sv.posture = fac.pinned ? PatrolData.Posture.GUARD_POST : PatrolData.Posture.PERIMETER_PATROL;
                    data.setDirty();
                    PatrolTick.relocateNow(lv, data, sv);
                    say = "Moved " + PatrolData.spec(sv.vehicleType).label() + " to " + fac.name + " (" + sv.posture.label + ").";
                }
            }
            case "all_post_here" -> {
                if (sp.level() == lv) {
                    int n = 0;
                    for (PatrolData.StationedVehicle sv : data.vehicles.values()) {
                        if (!owns(sp, sv)) continue;
                        BlockPos off = sp.blockPosition().offset((n % 3) * 4 - 4, 0, (n / 3) * 4);
                        BlockPos spot = PatrolTick.findNearSpot(lv, off, 6);
                        sv.facilityId = "here";
                        sv.facilityName = "Post (" + spot.getX() + ", " + spot.getZ() + ")";
                        sv.homePos = spot;
                        sv.radius = 12;
                        sv.pinnedPost = true;
                        sv.posture = PatrolData.Posture.GUARD_POST;
                        PatrolTick.relocateNow(lv, data, sv);
                        n++;
                    }
                    if (n > 0) { data.setDirty(); say = "Posted all " + n + " vehicles right here on Guard Post."; }
                }
            }
            case "all_move_site" -> {
                FacilityInfo fac = findFacility(sp, d.getString("fac"));
                if (fac != null) {
                    int n = 0;
                    for (PatrolData.StationedVehicle sv : data.vehicles.values()) {
                        if (!owns(sp, sv)) continue;
                        sv.facilityId = fac.id;
                        sv.facilityName = fac.name;
                        sv.homePos = fac.center;
                        sv.radius = fac.radius;
                        sv.pinnedPost = fac.pinned;
                        sv.posture = fac.pinned ? PatrolData.Posture.GUARD_POST : PatrolData.Posture.PERIMETER_PATROL;
                        sv.waypointIdx = n * 2;
                        PatrolTick.relocateNow(lv, data, sv);
                        n++;
                    }
                    if (n > 0) { data.setDirty(); say = "Assigned all " + n + " vehicles to " + fac.name + "."; }
                }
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
                    if (sv.entityUuid != null && lv.getEntity(sv.entityUuid) == null && sv.lastPos != null) {
                        lv.getChunk(sv.lastPos.getX() >> 4, sv.lastPos.getZ() >> 4);
                    }
                    if (sv.entityUuid != null) {
                        Entity e = lv.getEntity(sv.entityUuid);
                        if (e != null) e.discard();
                    }
                    for (Entity e : lv.getAllEntities()) {
                        if (!e.isRemoved() && sv.id.equals(e.getPersistentData().getString(PatrolTick.TAG_PATROL_ID))) {
                            e.discard();
                        }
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
            Entity ent = sv.entityUuid != null ? sp.server.overworld().getEntity(sv.entityUuid) : null;
            vt.putBoolean("live", ent != null && !ent.isRemoved());
            vt.putInt("ex", ent != null ? ent.getBlockX() : sv.homePos.getX());
            vt.putInt("ez", ent != null ? ent.getBlockZ() : sv.homePos.getZ());
            vehs.add(vt);
        }
        out.put("vehicles", vehs);
        out.putLong("totalWage", totalWage);
        return out;
    }
}
