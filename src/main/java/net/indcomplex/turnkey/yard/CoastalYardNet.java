/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.shipyard.DockData;
import net.indcomplex.shipyard.DockDef;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** Network payloads and server handler for the Modular Coastal Shipyard & Naval Port Tablet app. */
public final class CoastalYardNet {
    private CoastalYardNet() {}

    public static Consumer<CompoundTag> clientHandler = d -> {};
    private static final Map<UUID, CoastalYardSurvey.Result> LAST_SURVEY = new WeakHashMap<>();

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("coastal_yard_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 32); b.writeNbt(v.data); },
                b -> new Req(b.readUtf(32), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("coastal_yard_snap"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1");
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp)
                handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String say = "";
        CoastalYardSurvey.Tier tier = CoastalYardSurvey.Tier.of(d.getString("tier"));
        boolean mirror = d.getBoolean("mirror");
        int dirIdx = d.contains("dir") ? d.getInt("dir") : -1;
        @Nullable Direction prefDir = (dirIdx >= 0 && dirIdx < 4) ? Direction.from2DDataValue(dirIdx) : null;
        String selYard = d.getString("yard");

        CoastalYardData data = CoastalYardData.get(p.server.overworld());
        CoastalYardData.Entry target = data.yards.get(selYard);

        switch (action) {
            case "survey" -> {
                CoastalYardSurvey.Result res = CoastalYardSurvey.survey(p.serverLevel(), p, p.blockPosition(), prefDir, tier, mirror);
                LAST_SURVEY.put(p.getUUID(), res);
                say = res.reason();
            }
            case "build" -> {
                CoastalYardSurvey.Result prev = LAST_SURVEY.get(p.getUUID());
                if (prev == null || !prev.ok() || prev.tier() != tier) {
                    prev = CoastalYardSurvey.survey(p.serverLevel(), p, p.blockPosition(), prefDir, tier, mirror);
                    LAST_SURVEY.put(p.getUUID(), prev);
                }
                if (!prev.ok()) {
                    say = prev.reason();
                } else {
                    boolean allWings = d.getBoolean("allWings");
                    CoastalYardBuilder.BuildOutcome out = CoastalYardBuilder.buildForPlayer(p, prev, d.getString("name"), d.getLong("shown"), allWings);
                    say = out.message();
                    if (out.ok() && out.entry() != null) {
                        selYard = out.entry().id;
                        LAST_SURVEY.remove(p.getUUID());
                    }
                }
            }
            case "add_wing" -> {
                CoastalYardBuilder.Wing wing = CoastalYardBuilder.Wing.of(d.getString("wing"));
                CoastalYardBuilder.BuildOutcome out = CoastalYardBuilder.addWingForPlayer(p, target, wing, d.getLong("shown"), d.getInt("subBloc"));
                say = out.message();
            }
            case "install_equip" -> {
                CoastalYardOps.EquipSlot slot = CoastalYardOps.EquipSlot.of(d.getString("slot"));
                CoastalYardOps.OpResult res = CoastalYardOps.installEquipment(p, target, slot, d.getLong("shown"));
                say = res.message();
            }
            case "install_defense" -> {
                CoastalYardOps.DefenseSlot slot = CoastalYardOps.DefenseSlot.of(d.getString("slot"));
                CoastalYardOps.OpResult res = CoastalYardOps.installDefense(p, target, slot, d.getLong("shown"));
                say = res.message();
            }
            case "hire_staff" -> {
                CoastalYardOps.StaffRole role = CoastalYardOps.StaffRole.of(d.getString("role"));
                CoastalYardOps.OpResult res = CoastalYardOps.hireStaff(p, target, role, d.getLong("shown"));
                say = res.message();
            }
            default -> { /* open / select_yard */ }
        }
        send(p, snapshot(p, tier, selYard, say));
    }

    private static CompoundTag snapshot(ServerPlayer p, CoastalYardSurvey.Tier selected, String selYard, String say) {
        ServerLevel ow = p.server.overworld();
        CompoundTag t = new CompoundTag();
        long bal = Business.balance(p);
        if (bal < 0) bal = Hooks.balance.balance(p);
        t.putString("payer", Business.payerOf(p).isEmpty() ? "Your money" : Business.payerName(p));
        t.putLong("balance", bal);
        t.putString("say", say == null ? "" : say);
        t.putString("tier", selected.size);
        t.putLong("allWingsPrice", CoastalYardBuilder.ALL_WINGS_PRICE);

        ListTag tiers = new ListTag();
        for (CoastalYardSurvey.Tier tr : CoastalYardSurvey.Tier.values()) {
            CompoundTag x = new CompoundTag();
            x.putString("size", tr.size);
            x.putString("title", tr.title);
            x.putLong("price", tr.price);
            x.putString("summary", tr.summary);
            x.putInt("len", tr.basinLen());
            x.putInt("welders", tr.maxWelders());
            tiers.add(x);
        }
        t.put("tiers", tiers);

        CoastalYardSurvey.Result s = LAST_SURVEY.get(p.getUUID());
        if (s != null) {
            CompoundTag st = new CompoundTag();
            st.putBoolean("ok", s.ok());
            st.putString("reason", s.reason());
            st.putString("tier", s.tier().size);
            st.putLong("price", s.tier().price);
            st.putInt("gx", s.gateX());
            st.putInt("gz", s.gateZ());
            st.putInt("deckY", s.deckY());
            st.putString("dir", s.seaDir().getName());
            st.putInt("waterPct", s.waterPct());
            st.putInt("depth", s.avgDepth());
            st.putInt("landPct", s.landPct());
            t.put("survey", st);
        }

        ListTag yards = new ListTag();
        CoastalYardData data = CoastalYardData.get(ow);
        DockData dd = DockData.get(ow);
        String chosenId = "";
        for (CoastalYardData.Entry e : data.yards.values()) {
            if (!CoastalYardOps.canManage(p, e)) continue;
            if (chosenId.isEmpty() || e.id.equals(selYard)) chosenId = e.id;
            DockDef def = DockDef.get(e.id);
            DockData.State ds = dd.docks.get(e.id);
            CompoundTag y = new CompoundTag();
            y.putString("id", e.id);
            y.putString("name", e.name);
            y.putString("size", e.size);
            y.putInt("x", e.gateX);
            y.putInt("z", e.gateZ);
            y.putInt("px", e.harborPos.getX());
            y.putInt("pz", e.harborPos.getZ());
            y.putInt("cx", e.controlFacilityPos.getX());
            y.putInt("cz", e.controlFacilityPos.getZ());
            y.putInt("nx", e.nuclearSubHallPos.getX());
            y.putInt("nz", e.nuclearSubHallPos.getZ());
            int effBloc = e.subBloc != 0 ? e.subBloc : (ds == null ? 0 : ds.subBloc);
            y.putInt("subBloc", effBloc);
            y.putString("ship", ds == null || ds.ship.isEmpty() ? "Empty slip" : ds.ship + " (stage " + (ds.stage + 1) + "/5)");
            y.putBoolean("wingMfg", e.wingManufacturing);
            y.putBoolean("wingPort", e.wingNavalPort);
            y.putBoolean("wingCtrl", e.wingNavalControl);
            y.putBoolean("wingNucSub", e.wingNuclearSub);

            // Wing catalog for this yard
            ListTag wings = new ListTag();
            for (CoastalYardBuilder.Wing w : CoastalYardBuilder.Wing.values()) {
                CompoundTag wt = new CompoundTag();
                wt.putString("id", w.id);
                wt.putString("title", w.title);
                wt.putString("desc", w.desc);
                wt.putLong("price", w.price);
                wt.putBoolean("built", w.has(e));
                wings.add(wt);
            }
            y.put("wings", wings);

            // Predesigned equipment pads for this yard
            ListTag equip = new ListTag();
            for (CoastalYardOps.EquipSlot eq : CoastalYardOps.EquipSlot.values()) {
                CompoundTag et = new CompoundTag();
                et.putString("id", eq.id);
                et.putString("title", eq.title);
                et.putString("note", eq.note);
                et.putLong("price", eq.price);
                et.putBoolean("installed", e.installedEquip.contains(eq.id));
                et.putBoolean("locked", !eq.unlocked(e));
                et.putString("lockLabel", eq.lockLabel());
                equip.add(et);
            }
            y.put("equip", equip);

            // Allocated coastal defense pads for this yard
            ListTag defs = new ListTag();
            for (CoastalYardOps.DefenseSlot df : CoastalYardOps.DefenseSlot.values()) {
                CompoundTag dt = new CompoundTag();
                dt.putString("id", df.id);
                dt.putString("title", df.title);
                dt.putString("note", df.note);
                dt.putLong("price", df.price);
                dt.putBoolean("installed", e.installedDefenses.contains(df.id));
                defs.add(dt);
            }
            y.put("defenses", defs);

            // Staff & security roster for this yard
            ListTag staff = new ListTag();
            for (CoastalYardOps.StaffRole sr : CoastalYardOps.StaffRole.values()) {
                CompoundTag st = new CompoundTag();
                st.putString("id", sr.id);
                st.putString("title", sr.title);
                st.putString("note", sr.note);
                st.putLong("fee", sr.fee);
                st.putInt("have", sr.current(e, ds));
                st.putInt("max", sr.cap(def));
                boolean locked = (sr == CoastalYardOps.StaffRole.HARBOR_CREW && !e.wingNavalPort)
                        || (sr == CoastalYardOps.StaffRole.CONTROL_OP && !e.wingNavalControl)
                        || ((sr == CoastalYardOps.StaffRole.NUCLEAR_ENG || sr == CoastalYardOps.StaffRole.ACOUSTIC_TECH) && !e.wingNuclearSub);
                st.putBoolean("locked", locked);
                staff.add(st);
            }
            y.put("staff", staff);

            ListTag eqIds = new ListTag();
            for (String s2 : e.installedEquip) eqIds.add(StringTag.valueOf(s2));
            y.put("eqIds", eqIds);
            yards.add(y);
        }
        t.put("yards", yards);
        t.putString("selectedYard", chosenId);
        return t;
    }

    static void send(ServerPlayer p, CompoundTag data) { PacketDistributor.sendToPlayer(p, new Snap(data)); }
}
