/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.business.BizData;
import net.indcomplex.chips.FabPipeline;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Away;
import net.indcomplex.manage.Crew;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/** Networking & server-side controller for the tabbed Data Center Console screen. */
public final class DcNet {
    private DcNet() {}

    static final double REACH = 10.0;
    public static Consumer<CompoundTag> clientHandler = d -> {};

    public record Req(BlockPos pos, String action, String arg) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("dc_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeBlockPos(v.pos); b.writeUtf(v.action, 24); b.writeUtf(v.arg, 64); },
                b -> new Req(b.readBlockPos(), b.readUtf(24), b.readUtf(64)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Snap(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Snap> TYPE = new Type<>(Reg.id("dc_state"));
        public static final StreamCodec<FriendlyByteBuf, Snap> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.data), b -> new Snap(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1").optional();
        r.playToClient(Snap.TYPE, Snap.CODEC, (p, ctx) -> clientHandler.accept(p.data() == null ? new CompoundTag() : p.data()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> handle(sp, p.pos(), p.action(), p.arg()));
        });
    }

    public static void open(ServerPlayer p, BlockPos pos) {
        if (p instanceof FakePlayer || p.connection == null || !p.connection.hasChannel(Snap.TYPE)) {
            Hosting.report(p, p.serverLevel(), pos);
            return;
        }
        String why = refuse(p, pos);
        if (why != null) { p.displayClientMessage(Component.literal(why), false); return; }
        CompoundTag t = snapshot(p, pos, "", true);
        t.putBoolean("open", true);
        PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    private static String refuse(ServerPlayer p, BlockPos pos) {
        if (!DataCenter.on()) return "Data centers are switched off on this server.";
        ServerLevel lv = p.serverLevel();
        if (p.isSpectator() || !p.isAlive() || p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH * REACH)
            return "Stand near the Data Center Console to use it.";
        if (!ChunkGate.has(lv, pos) || !(lv.getBlockEntity(pos) instanceof DcBE be) || be.kind() != DcBlock.Kind.CONSOLE)
            return "That Data Center Console is gone.";
        Claim c = lv == p.server.overworld() ? PropertyData.get(lv).claimAt(pos.getX(), pos.getZ()) : null;
        if (c == null || c.owner == null) return "A Data Center Console only works on land that you own.";
        if (!Hosting.mayUse(lv, pos, p.getUUID())) return "This Data Center belongs to someone else.";
        return null;
    }

    private static void send(ServerPlayer p, CompoundTag t) {
        if (!(p instanceof FakePlayer) && p.connection != null && p.connection.hasChannel(Snap.TYPE))
            PacketDistributor.sendToPlayer(p, new Snap(t));
    }

    static void handle(ServerPlayer p, BlockPos pos, String action, String arg) {
        String why = refuse(p, pos);
        if (why != null) {
            CompoundTag close = new CompoundTag();
            close.putLong("pos", pos.asLong());
            close.putBoolean("close", true);
            send(p, close);
            p.displayClientMessage(Component.literal(why), false);
            return;
        }
        ServerLevel lv = p.server.overworld();
        Claim c = PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        UUID ownerKey = Hosting.key(c);
        String account = c.company() ? "b:" + c.biz : "p:" + c.owner;
        DcData data = DcData.get(p.server);
        List<Hosting.Site> sites = Hosting.sites(p.server).getOrDefault(ownerKey, List.of());

        String msg = "";
        boolean ok = true;
        switch (action) {
            case "refresh" -> {}
            case "sign" -> {
                String err = Rentals.sign(p, ownerKey, sites, arg);
                if (err != null) { msg = err; ok = false; }
                else {
                    Rentals.Offer o = Rentals.offer(arg);
                    msg = "Signed " + (o != null ? o.title() : arg) + "! Servers allocated.";
                }
            }
            case "cancel" -> {
                if (Rentals.cancel(p.server, ownerKey, arg)) msg = "Hosting contract cancelled. Servers freed.";
                else { msg = "That contract is no longer active."; ok = false; }
            }
            case "pause" -> {
                long k = pos.asLong();
                int cur = data.paused.getOrDefault(k, 0);
                int next = cur == 0 ? 1 : 0;
                if (next == 0) data.paused.remove(k); else data.paused.put(k, next);
                data.setDirty();
                msg = next == 0 ? "Data center resumed." : "Data center paused (no power draw, payouts paused).";
            }
            case "repair" -> {
                int repaired = 0;
                long costPer = Prices.base("indcomplex:power_supply");
                for (var e : data.nodes.entrySet()) {
                    Claim nc = PropertyData.get(lv).claimAt(BlockPos.getX(e.getKey()), BlockPos.getZ(e.getKey()));
                    if (nc == null || !ownerKey.equals(Hosting.key(nc))) continue;
                    if (e.getValue().kind() != DcBlock.Kind.RACK || e.getValue().down() <= 0) continue;
                    BlockPos rp = BlockPos.of(e.getKey());
                    lv.getChunk(rp);
                    if (lv.getBlockEntity(rp) instanceof DcBE rbe) {
                        int b = rbe.broken();
                        if (b <= 0) continue;
                        long price = costPer * b;
                        if (Crew.debit(p.server, account, price, "Repair " + b + " broken servers")) {
                            rbe.repair(b);
                            repaired += b;
                        } else {
                            msg = "Need " + Money.fmt(price) + " to repair remaining broken servers.";
                            ok = false;
                            break;
                        }
                    }
                }
                if (repaired > 0) msg = "Repaired " + repaired + " broken server" + (repaired == 1 ? "" : "s") + ".";
                else if (ok) { msg = "No broken servers to repair."; ok = false; }
            }
            case "hire_tech" -> {
                String err = Roster.api.hire(p, account, StaffRole.TECHNICIAN);
                if (err != null) { msg = err; ok = false; }
                else msg = "Hired Data Center Technician ($350/day). Auto-repairs worn servers!";
            }
            case "hire_mgr" -> {
                String err = Roster.api.hire(p, account, StaffRole.MANAGER);
                if (err != null) { msg = err; ok = false; }
                else msg = "Hired Manager ($600/day). Enables offline data center earnings!";
            }
            default -> {}
        }
        send(p, snapshot(p, pos, msg, ok));
    }

    static CompoundTag snapshot(ServerPlayer p, BlockPos pos, String msg, boolean ok) {
        MinecraftServer server = p.server;
        ServerLevel lv = server.overworld();
        PropertyData pd = PropertyData.get(lv);
        Claim c = pd.claimAt(pos.getX(), pos.getZ());
        UUID ownerKey = Hosting.key(c);
        String account = c.company() ? "b:" + c.biz : "p:" + c.owner;
        DcData data = DcData.get(server);
        DcBE consoleBe = lv.getBlockEntity(pos) instanceof DcBE be ? be : null;

        int fiberHave = consoleBe != null ? consoleBe.count("fiber_cable") : 0;
        boolean uplinked = fiberHave >= DcBE.CABLES_NEEDED;

        // Scan all racks/nodes belonging to this owner
        int racksTotal = 0, racksNoSwitch = 0, brokenTotal = 0;
        int instCompute = 0, instStorage = 0, instAi = 0;
        int coolers = 0, chillers = 0, upsCount = 0;
        for (var e : data.nodes.entrySet()) {
            Claim nc = pd.claimAt(BlockPos.getX(e.getKey()), BlockPos.getZ(e.getKey()));
            if (nc == null || nc.owner == null || !ownerKey.equals(Hosting.key(nc))) continue;
            DcData.Node n = e.getValue();
            switch (n.kind()) {
                case RACK -> {
                    racksTotal++;
                    instCompute += n.compute();
                    instStorage += n.storage();
                    instAi += n.ai();
                    brokenTotal += n.down();
                    if (n.racked() > 0 && !n.sw()) racksNoSwitch++;
                }
                case COOLER -> coolers++;
                case CHILLER -> chillers++;
                case UPS -> upsCount++;
                default -> {}
            }
        }

        List<Hosting.Site> sites = Hosting.sites(server).getOrDefault(ownerKey, List.of());
        int[] cap = Hosting.cooledBreakdown(sites);
        int cooledCompute = cap[0], cooledStorage = cap[1], cooledAi = cap[2], totalCooled = cap[5];
        int totalInstalled = instCompute + instStorage + instAi + brokenTotal;

        double loadKw = 0, coolingKw = 0, baseGrossHr = 0, billHr = 0, upsKw = 0;
        boolean anyPower = false, anyGen = false, anyBackup = false, anyHot = false, anyAway = false;
        int pauseMode = data.paused.getOrDefault(pos.asLong(), 0);
        int upsChargePct = 0;
        for (Hosting.Site s : sites) {
            loadKw += s.load;
            coolingKw += s.coolers * Hosting.COOLER_KW + s.extraKw;
            baseGrossHr += s.gross;
            billHr += s.bill;
            upsKw += s.upsKw;
            anyPower |= s.power;
            anyGen |= s.generator;
            anyBackup |= s.backup;
            anyHot |= s.hot;
            anyAway |= s.away;
            if (s.key == pos.asLong() && s.upsKw > 0) {
                upsChargePct = (int) Math.round(100.0 * data.charge.getOrDefault(s.key, 0) / Hosting.BACKUP_TICKS);
            }
        }
        if (coolingKw <= 0.0 && (coolers > 0 || chillers > 0)) {
            coolingKw = (coolers + chillers * Hosting.CHILLER_COOLERS) * Hosting.COOLER_KW;
        }

        List<Rentals.Rental> rentals = data.rentals.getOrDefault(ownerKey, List.of());
        int[] alloc = Rentals.allocated(rentals);
        int allocTotal = alloc[3];
        int freeCooledTotal = Math.max(0, totalCooled - allocTotal);

        // Per in-game day (1 game day = 1/3 real hour)
        long baseNetDay = Math.round(Hosting.perHour(sites) / 3.0);
        long billDay = Math.round(billHr / 3.0);
        long rentalDay = Rentals.dailyTotal(rentals);
        long dailyNet = baseNetDay + rentalDay;

        // Average SLA across active rentals (or 100% if healthy and no rentals)
        int slaPct = 100;
        if (!rentals.isEmpty()) {
            int sum = 0;
            for (Rentals.Rental r : rentals) sum += r.slaPct();
            slaPct = sum / rentals.size();
        } else if (!uplinked || (!anyPower && loadKw > 0) || pauseMode == 1) {
            slaPct = 0;
        } else if (anyHot) {
            slaPct = totalInstalled > 0 ? (int) Math.round(totalCooled * 100.0 / totalInstalled) : 100;
        }

        // Plain-English actionable fix message
        String fix = "";
        if (pauseMode == 1) fix = "Data center is PAUSED. Click Resume below to restart servers and payouts.";
        else if (!uplinked) fix = "Connect " + (DcBE.CABLES_NEEDED - fiberHave) + " more Fiber Cable(s) to this Console (right-click console with Fiber Cable).";
        else if (racksTotal == 0) fix = "Place a Server Rack on this land, insert a Network Switch, and add Compute/Storage/AI Servers.";
        else if (racksNoSwitch > 0) fix = racksNoSwitch + " Server Rack" + (racksNoSwitch == 1 ? " has" : "s have") + " servers without a Network Switch — insert a Network Switch into each rack.";
        else if (totalInstalled == 0) fix = "Your racks are empty — right-click a rack with Compute, Storage, or AI Servers to start earning.";
        else if (anyAway) fix = "Your generator is in an unloaded chunk — move closer or build a generator on this site.";
        else if (!anyPower && loadKw > 0) fix = "No power (" + String.format(Locale.ROOT, "%.1f", loadKw) + " kW needed) — order Town Power in Tablet or run a Generator nearby.";
        else if (anyHot) {
            double shortKw = Math.max(1.0, loadKw - coolingKw);
            int needCoolers = (int) Math.ceil(shortKw / Hosting.COOLER_KW);
            fix = String.format(Locale.ROOT, "Cooling overloaded (%.1f kW load > %.0f kW cooled) — add %d Room Cooler(s), a Chiller Plant, or Liquid Cooling CDU.", loadKw, coolingKw, needCoolers);
        } else if (brokenTotal > 0) {
            fix = brokenTotal + " broken server" + (brokenTotal == 1 ? "" : "s") + " offline — click Repair below or hire a Data Center Technician.";
        }

        String status = pauseMode == 1 ? "PAUSED"
                : !uplinked ? "NO UPLINK"
                : (!anyPower && loadKw > 0) ? "NO POWER"
                : anyHot ? "OVERHEATING"
                : totalCooled == 0 ? "IDLE"
                : "ONLINE";

        String powerSrc = anyGen ? "Own Generator (FREE)"
                : anyBackup ? "UPS Backup (" + upsChargePct + "%)"
                : anyPower ? "Town Power (" + Money.fmt(billDay) + "/day)"
                : "NO POWER";

        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.putString("status", status);
        t.putString("msg", msg);
        t.putBoolean("ok", ok);
        t.putString("fix", fix);
        t.putInt("pause", pauseMode);

        // KPI & Hardware telemetry
        t.putInt("inst", totalInstalled);
        t.putInt("cooled", totalCooled);
        t.putInt("alloc", allocTotal);
        t.putInt("free", freeCooledTotal);
        t.putInt("maxSrv", Hosting.MAX_SERVERS);
        t.putInt("cCooled", cooledCompute);
        t.putInt("sCooled", cooledStorage);
        t.putInt("aCooled", cooledAi);
        t.putInt("cAlloc", alloc[0]);
        t.putInt("sAlloc", alloc[1]);
        t.putInt("aAlloc", alloc[2]);
        t.putInt("racks", racksTotal);
        t.putInt("noSw", racksNoSwitch);
        t.putInt("broken", brokenTotal);
        t.putInt("fiber", fiberHave);
        t.putInt("fiberMax", DcBE.CABLES_NEEDED);
        t.putInt("coolers", coolers);
        t.putInt("chillers", chillers);
        t.putInt("upsN", upsCount);
        t.putInt("upsPct", upsChargePct);
        t.putDouble("upsKw", upsKw);
        t.putDouble("loadKw", loadKw);
        t.putDouble("coolKw", coolingKw);
        t.putString("powerSrc", powerSrc);
        t.putBoolean("genFree", anyGen);
        t.putBoolean("powered", anyPower);
        t.putInt("sla", slaPct);
        t.putLong("baseDay", baseNetDay);
        t.putLong("rentDay", rentalDay);
        t.putLong("billDay", billDay);
        t.putLong("netDay", dailyNet);

        // Active rental contracts
        ListTag activeList = new ListTag();
        for (Rentals.Rental r : rentals) {
            CompoundTag rt = new CompoundTag();
            rt.putString("id", r.offer.id());
            rt.putString("title", r.offer.title());
            rt.putString("tenant", Rentals.tenantLabel(r.offer));
            rt.putBoolean("country", r.offer.country());
            rt.putInt("c", r.offer.compute());
            rt.putInt("s", r.offer.storage());
            rt.putInt("a", r.offer.ai());
            rt.putBoolean("ups", r.offer.ups());
            rt.putInt("days", r.daysLeft);
            rt.putInt("minSla", r.offer.minSla());
            rt.putInt("sla", r.slaPct());
            rt.putInt("misses", r.misses);
            rt.putLong("pay", r.lockedDailyPay);
            rt.putLong("earned", r.totalEarned);
            rt.putBoolean("fault", r.faulted);
            rt.putString("why", r.faultReason);
            activeList.add(rt);
        }
        t.put("active", activeList);

        // Available rental offers
        ListTag offerList = new ListTag();
        for (Rentals.Offer o : Rentals.OFFERS) {
            if (!o.available()) continue;
            if (rentals.stream().anyMatch(r -> r.offer.id().equals(o.id()))) continue;
            int st = Rentals.standing(p, o);
            long pay = Rentals.effectiveDailyPay(o, st);
            String cant = Rentals.canSign(p, sites, rentals, o);
            CompoundTag ot = new CompoundTag();
            ot.putString("id", o.id());
            ot.putString("title", o.title());
            ot.putString("tenant", Rentals.tenantLabel(o));
            ot.putBoolean("country", o.country());
            ot.putInt("st", st);
            ot.putInt("minSt", o.minStanding());
            ot.putInt("c", o.compute());
            ot.putInt("s", o.storage());
            ot.putInt("a", o.ai());
            ot.putBoolean("ups", o.ups());
            ot.putInt("days", o.days());
            ot.putInt("minSla", o.minSla());
            ot.putLong("pay", pay);
            ot.putString("sum", o.summary());
            ot.putString("cant", cant == null ? "" : cant);
            offerList.add(ot);
        }
        t.put("offers", offerList);

        String bizName = "Personal Account";
        long bizBal = Crew.balance(server, account);
        if (c.company()) {
            BizData.Biz b = BizData.get(server).biz.get(c.biz);
            if (b != null) bizName = b.name;
        }
        int techCount = Roster.api.count(server, account, StaffRole.TECHNICIAN);
        int mgrCount = Roster.api.count(server, account, StaffRole.MANAGER);
        boolean offlineOk = mgrCount > 0 && Away.working(server, account);

        t.putBoolean("isBiz", c.company());
        t.putString("bizName", bizName);
        t.putLong("bizBal", bizBal);
        t.putInt("techs", techCount);
        t.putInt("mgrs", mgrCount);
        t.putBoolean("offlineOk", offlineOk);
        t.put("pipe", FabPipeline.snapshot(server, p.getUUID(), c.company() ? c.biz : ""));
        return t;
    }
}
