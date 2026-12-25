/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.report;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.business.BizData;
import net.indcomplex.core.CompanyKind;
import net.indcomplex.core.VersionGate;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.townlife.TownNpc;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** The text of one report. Only reads: nothing in the world or in saved data is changed here. */
final class Snapshot {
    private Snapshot() {}
    private static final double REACH = 24;
    private static final int NBT_MAX = 700;

    /** "key: value" header lines, then [sections]. tools read_reports.py reads this. */
    static String full(ServerPlayer p, int number, String text) {
        StringBuilder b = new StringBuilder("Industrial Complex bug report " + number + "\n");
        line(b, "time", () -> ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss xx")));
        line(b, "mod", VersionGate::version);
        line(b, "player", () -> p.getGameProfile().getName() + " (" + p.getUUID() + ")" + (p.isCreative() ? " creative" : p.isSpectator() ? " spectator" : ""));
        line(b, "text", () -> text);
        line(b, "where", () -> where(p));
        line(b, "server tick", () -> tickTime(p.server));
        line(b, "held", () -> stack(p.getMainHandItem()) + (p.getOffhandItem().isEmpty() ? "" : " | off hand " + stack(p.getOffhandItem())));
        line(b, "company", () -> company(p));
        line(b, "screen", () -> p.containerMenu == p.inventoryMenu ? "none open on the server" : p.containerMenu.getClass().getSimpleName());
        line(b, "riding", () -> p.getVehicle() == null ? "nothing" : entity(p.getVehicle()));
        line(b, "block", () -> block(p));
        line(b, "entity", () -> looked(p));
        section(b, "orders", () -> orders(p));
        section(b, "chat (oldest first)", () -> ChatLog.of(p.getUUID()));
        return b.toString();
    }

    private static void line(StringBuilder b, String key, Supplier<String> value) {
        String v;
        try { v = value.get(); }
        catch (Throwable t) { v = "could not tell (" + t + ")"; }
        b.append(key).append(": ").append(Reports.oneLine(v, 2000)).append('\n');
    }

    private static void section(StringBuilder b, String name, Supplier<List<String>> lines) {
        b.append('\n').append('[').append(name).append("]\n");
        try {
            List<String> l = lines.get();
            if (l.isEmpty()) b.append("none\n");
            for (String s : l) b.append(Reports.oneLine(s, 600)).append('\n');
        } catch (Throwable t) {
            b.append("could not tell (").append(t).append(")\n");
        }
    }

    static String where(ServerPlayer p) {
        BlockPos at = p.blockPosition();
        return p.level().dimension().location() + " " + at.getX() + " " + at.getY() + " " + at.getZ() + ", facing " + p.getDirection().getName();
    }

    private static String tickTime(MinecraftServer s) {
        long[] last = s.getTickTimesNanos();
        long worst = last.length == 0 ? 0 : Arrays.stream(last).max().getAsLong();
        return String.format(java.util.Locale.ROOT, "%.1f ms average, %.1f ms worst of the last %d (50 = full speed limit), game time %d",
                s.getAverageTickTimeNanos() / 1e6, worst / 1e6, last.length, s.overworld().getGameTime());
    }

    private static String stack(ItemStack st) {
        return st.isEmpty() ? "nothing" : st.getCount() + "x " + st.getHoverName().getString() + " (" + BuiltInRegistries.ITEM.getKey(st.getItem()) + ")";
    }

    /** The company the player is paying as, else the one they belong to. Reads the saved map directly: Business.active() may edit it. */
    private static String company(ServerPlayer p) {
        BizData bd = BizData.get(p.server);
        String paying = bd.payAs.get(p.getUUID()), member = bd.memberOf.get(p.getUUID());
        String id = paying != null ? paying : member;
        if (id == null) return "none (own money)";
        BizData.Biz b = bd.biz.get(id);
        String kind = CompanyKind.of(id);
        return (b == null ? "unknown" : b.name) + " (id " + id + (kind.isEmpty() ? "" : ", " + kind) + "), "
                + (paying != null ? "paying as the company" : "member, paying with own money") + (b == null ? "" : ", balance $" + b.balance);
    }

    private static BlockHitResult aim(ServerPlayer p) {
        // never load chunks for a report
        if (!p.level().isLoaded(p.blockPosition())) return null;
        return p.pick(REACH, 1f, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK ? h : null;
    }

    private static String block(ServerPlayer p) {
        BlockHitResult hit = aim(p);
        if (!p.level().isLoaded(p.blockPosition())) return "not looked: the player's chunk is not loaded";
        if (hit == null) return "none within " + (int) REACH + " blocks";
        ServerLevel level = p.serverLevel();
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        StringBuilder b = new StringBuilder(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())
                .append(" at ").append(pos.getX()).append(' ').append(pos.getY()).append(' ').append(pos.getZ());
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof MachinePartBlockEntity part && part.controller() != null && level.isLoaded(part.controller())) {
            be = level.getBlockEntity(part.controller());
            b.append(", part of the machine at ").append(part.controller().toShortString());
        }
        if (be instanceof ProductionMachineBlockEntity m) b.append(" | ").append(machine(m));
        if (be != null && BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getNamespace().equals("indcomplex"))
            b.append(" | data ").append(cut(be.saveWithoutMetadata(level.registryAccess()).toString(), NBT_MAX));
        return b.toString();
    }

    private static String machine(ProductionMachineBlockEntity m) {
        Job j = m.job();
        String job = m.jobId().isEmpty() ? "no part picked" : "job " + m.jobId() + (j == null ? " (unknown job)" : "");
        return "machine " + m.machineType() + ", " + m.status().text() + (m.running() ? ", switched on" : ", switched off") + ", " + job
                + (m.inProcess() ? ", " + Math.round(100 * m.progressTicks() / Math.max(1, m.totalTicks())) + "% through a cycle" : "")
                + ", cycles left " + (m.cyclesLeft < 0 ? "no limit" : m.cyclesLeft) + ", made " + m.partsMade;
    }

    private static String looked(ServerPlayer p) {
        if (!p.level().isLoaded(p.blockPosition())) return "not looked: the player's chunk is not loaded";
        Vec3 from = p.getEyePosition(), dir = p.getViewVector(1f), to = from.add(dir.scale(REACH));
        BlockHitResult wall = aim(p);
        double best = wall == null ? REACH * REACH : from.distanceToSqr(wall.getLocation()) + 0.01;
        Entity found = null;
        for (Entity e : p.level().getEntities(p, new AABB(from, to).inflate(2), x -> !x.isSpectator())) {
            AABB box = e.getBoundingBox().inflate(0.2);
            var at = box.clip(from, to);
            if (at.isEmpty() && !box.contains(from)) continue;
            double d = at.map(from::distanceToSqr).orElse(0.0);
            Entity whole = e instanceof PartEntity<?> part ? part.getParent() : e;
            if (d < best && whole != p && whole != p.getVehicle()) { best = d; found = whole; }
        }
        return found == null ? "none" : entity(found);
    }

    static String entity(Entity e) {
        // another player's name and position are not the reporter's to hand in
        if (e instanceof net.minecraft.world.entity.player.Player) return "another player";
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        BlockPos at = e.blockPosition();
        StringBuilder b = new StringBuilder(id + " \"" + e.getName().getString() + "\" at " + at.getX() + " " + at.getY() + " " + at.getZ());
        if (e instanceof AutomatonEntity r) {
            b.append(" | robot ").append(r.mode()).append(", ").append(switch (r.state()) {
                case AutomatonEntity.S_IDLE -> "idle"; case AutomatonEntity.S_MOVE -> "driving"; case AutomatonEntity.S_WORK -> "working";
                case AutomatonEntity.S_CHARGE -> "charging"; case AutomatonEntity.S_STUCK -> "stuck or no power"; default -> "state " + r.state(); })
             .append(", battery ").append(Math.round(100 * r.batteryFrac())).append("%, owner ").append(r.ownerName)
             .append(", carrying ").append(stack(r.carried()));
        } else if (e instanceof VehicleBase v) {
            b.append(" | vehicle health ").append(Math.round(v.health())).append('/').append(Math.round(v.maxHealth()))
             .append(", fuel ").append(Math.round(v.fuel())).append('/').append(Math.round(v.fuelCap()))
             .append(", damage bits ").append(v.dmg()).append(v.engineOut() ? ", engine out" : "")
             .append(v.faction().isEmpty() ? "" : ", faction " + v.faction()).append(v.owned ? ", owned" : "")
             .append(", riders ").append(v.getPassengers().size());
        } else if (e instanceof IndustrialNpc n) {
            b.append(" | worker ").append(n.role()).append(n.isHired() ? ", hired" : ", not hired").append(n.isPaused() ? ", paused" : "");
            if (n.machinePos() != null) b.append(", tends the machine at ").append(n.machinePos().toShortString());
            String job = n.isHired() && n.machinePos() == null ? n.jobText() : "";
            if (!job.isEmpty()) b.append(", ").append(job);
        } else if (e instanceof TownNpc n) {
            b.append(" | townsperson ").append(n.role()).append(", nation ").append(n.nationId());
        }
        if (id.startsWith("indcomplex:")) b.append(" | data ").append(cut(e.saveWithoutId(new net.minecraft.nbt.CompoundTag()).toString(), NBT_MAX));
        return b.toString();
    }

    private static List<String> orders(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        UUID u = p.getUUID();
        for (Order o : OrderManager.get(p.server).orders(u)) {
            if (o.state.over()) continue;
            out.add("robot order #" + o.id + ": " + o.qty + "x " + o.item + ", " + o.state + (o.paused ? " (paused)" : "")
                    + (o.note.isEmpty() ? "" : ", " + o.note) + (o.shipProblem.isEmpty() ? "" : ", shipping: " + o.shipProblem)
                    + (o.noWay.isEmpty() ? "" : ", " + o.noWay));
        }
        for (ContractBoard.Contract c : ContractBoard.get(p.server).contracts) {
            boolean won = u.equals(c.winner) && (c.state == ContractBoard.S_AWARDED || c.state == ContractBoard.S_LOADED);
            boolean bid = c.state == ContractBoard.S_BIDDING && c.bids.containsKey(u);
            if (won || bid) out.add("contract #" + c.id + ": " + c.qty + "x " + c.item + " for " + c.issuer + ", "
                    + (bid ? "bid placed" : c.state == ContractBoard.S_LOADED ? "loaded, on its way" : "won, delivered " + c.delivered + " of " + c.qty));
        }
        return out;
    }

    private static String cut(String s, int max) { return s.length() <= max ? s : s.substring(0, max) + "...(cut)"; }
}
