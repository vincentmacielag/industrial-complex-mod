/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shop;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.automation.Links;
import net.indcomplex.core.Hooks;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** One click: the robot finds the nearest machine, a supply chest, an output chest and a dock around it, and starts. */
public final class AutoAssign {
    private AutoAssign() {}

    /** Machines that open orders need move to the front (the ordered part's first); the rest stay nearest first. */
    private static void needed(ServerLevel lv, AutomatonEntity e, List<BlockPos> machines) {
        if (e.owner == null) return;
        List<BlockPos> first = new ArrayList<>();
        for (var item : net.indcomplex.orders.OrderManager.get(lv.getServer()).wanted(e.owner)) {
            if (first.size() >= e.maxMachines()) break;
            if (first.stream().anyMatch(q -> makes(lv, q, item))) continue;
            for (BlockPos q : machines) if (makes(lv, q, item)) { first.add(q); break; }
        }
        machines.removeAll(first);
        machines.addAll(0, first);
    }

    private static boolean makes(ServerLevel lv, BlockPos q, net.minecraft.world.item.Item item) {
        return lv.getBlockEntity(q) instanceof ProductionMachineBlockEntity be
                && be.jobs().stream().anyMatch(j -> j.output().get() == item && net.indcomplex.machine.brand.Sizing.fits(be.machineType(), j));
    }

    /** The Auto button: on turns off (Manual, stopped), off turns on. */
    public static String toggle(ServerPlayer p, AutomatonEntity e) {
        if (!e.isAuto()) return run(p, e);
        e.stopAuto();
        return e.label() + ": Auto off. It is Manual and stopped; its order is back in the queue.";
    }

    /** "All robots: Auto" (allauto), "All off" (alloff) and "Clear all robots" (allclear): the player's own robots that are loaded. */
    public static String all(ServerPlayer p, String what) {
        if (!Crew.on()) return "This is switched off on this server right now.";
        // robotsany: robots that are not loaded get the same as soon as their place loads
        List<net.indcomplex.orders.RobotList.Rec> far = net.indcomplex.orders.RobotList.far(p.server, r -> r.owner.equals(p.getUUID())
                && (what.equals("allclear") || r.max > 0 && (what.equals("alloff") ? r.auto || r.pending.equals("auto") : !r.auto || !r.pending.isEmpty())));
        var list = net.indcomplex.orders.RobotList.get(p.server);
        for (var r : far) list.ask(r, what.equals("allclear") ? "clear" : what.equals("alloff") ? "off" : "auto", p.getUUID());
        String later = far.isEmpty() ? "" : " " + far.size() + " far away: " + (far.size() == 1 ? "it follows" : "they follow") + " as the place loads.";
        if (what.equals("alloff")) {
            for (AutomatonEntity a : net.indcomplex.orders.Triggers.every(p.server)) if (p.getUUID().equals(a.owner)) list.drop(a.getUUID());
            int off = allOff(net.indcomplex.orders.Triggers.every(p.server), p.getUUID());
            return (off == 0 ? "None of your loaded robots is on Auto." : off + (off == 1 ? " robot" : " robots") + " switched off Auto: Manual and stopped.") + later;
        }
        int n = 0;
        for (AutomatonEntity a : net.indcomplex.orders.Triggers.every(p.server)) {
            if (!p.getUUID().equals(a.owner)) continue;
            list.drop(a.getUUID());   // robotsany
            if (what.equals("allclear")) a.clear();
            else if (a.maxMachines() <= 0) continue;
            else if (!a.isAuto()) run(p, a);
            n++;
        }
        String done = what.equals("allclear") ? "cleared" : "on Auto";
        return (n == 0 ? far.isEmpty() ? "You have no robot that can run on Auto." : "" : n + (n == 1 ? " robot " : " robots ") + done + ".") + later;
    }

    /** Switches off Auto on this owner's robots that are on it; hand-set ones go on as they were. Returns how many. */
    public static int allOff(java.util.List<AutomatonEntity> bots, java.util.UUID owner) {
        int n = 0;
        for (AutomatonEntity a : bots) if (owner.equals(a.owner) && a.isAuto()) { a.stopAuto(); n++; }
        return n;
    }

    public static String run(ServerPlayer p, AutomatonEntity e) {
        if (!(e.level() instanceof ServerLevel lv)) return "";
        BlockPos o = e.blockPosition();
        int R = 14;
        List<BlockPos> machines = new ArrayList<>(), boxes = new ArrayList<>();
        BlockPos dock = null; double dd = 1e9;
        for (BlockPos q : BlockPos.betweenClosed(o.offset(-R, -5, -R), o.offset(R, 5, R))) {
            if (!net.indcomplex.core.ChunkGate.has(lv, q)) continue;
            var bs = lv.getBlockState(q);
            if (bs.is(Automation.CHARGING_DOCK.get())) { double d = q.distSqr(o); if (d < dd) { dd = d; dock = q.immutable(); } continue; }
            if (!bs.hasBlockEntity()) continue;
            BlockEntity be = lv.getBlockEntity(q);
            if (be instanceof ProductionMachineBlockEntity) { if (Hooks.canBuild.can(p, q)) machines.add(q.immutable()); }
            else if (be instanceof Container && !(be instanceof HopperBlockEntity) && !(be instanceof MachinePartBlockEntity) && Links.handler(lv, q) != null) boxes.add(q.immutable());
        }
        machines.sort(Comparator.comparingDouble(q -> q.distSqr(o)));
        var om = net.indcomplex.orders.OrderManager.get(lv.getServer());
        boolean orders = e.owner != null && om.worksOnOrders(e.getUUID()) && om.orders(e.owner).stream().anyMatch(x -> !x.state.over());
        boolean auto = Crew.on() && e.owner != null && e.maxMachines() > 0;
        if (!auto && orders && machines.isEmpty()) {
            e.setMode(AutomatonEntity.Mode.TEND);
            return "Working on your orders by itself: it takes any open job in reach.";
        }
        if (auto || e.maxMachines() > 0 && !machines.isEmpty()) {
            BlockPos m = machines.isEmpty() ? o : machines.get(0);
            if (!auto) needed(lv, e, machines);
            if (!auto && orders) {   // spread the robots: machines no other one has come first
                var others = lv.getEntitiesOfClass(AutomatonEntity.class, new net.minecraft.world.phys.AABB(o).inflate(64), a -> a != e && e.owner.equals(a.owner));
                machines.sort(Comparator.comparingLong(q -> others.stream().filter(a -> a.machines.contains(q)).count()));
            }
            boxes.removeIf(b -> !Hooks.canBuild.can(p, b) || !net.indcomplex.orders.Sites.mayUse(lv, p.getUUID(), b));   // a chosen chest counts as marked: only ones that are yours to use
            boxes.sort(Comparator.comparingDouble(b -> b.distSqr(m)));
            if (net.indcomplex.orders.RobotList.on())   // robotsany: material comes out of a chest, the shipping crate only when there is nothing else
                boxes.sort(Comparator.comparing(b -> lv.getBlockEntity(b) instanceof net.indcomplex.ship.ShipCrateBE));
            if (auto) e.startAuto(); else e.clearLinks();
            StringBuilder sb = new StringBuilder();
            int n = auto ? 0 : Math.min(e.maxMachines(), machines.size());
            for (int i = 0; i < n; i++) e.machines.add(machines.get(i));
            if (auto) sb.append(e.label()).append(" is on Auto: it takes one order at a time and does it all the way through, on any machine within ").append(net.indcomplex.orders.OrderManager.RANGE).append(" blocks");
            else sb.append("Tending ").append(n).append(n == 1 ? " machine" : " machines");
            BlockPos supply = null, out = null;
            for (BlockPos b : boxes) { var h = Links.handler(lv, b); boolean has = false; if (h != null) for (int s = 0; s < h.getSlots(); s++) if (!h.getStackInSlot(s).isEmpty()) { has = true; break; } if (has) { supply = b; break; } }
            if (supply == null && !boxes.isEmpty()) supply = boxes.get(0);
            for (BlockPos b : boxes) if (!b.equals(supply)) { out = b; break; }
            e.posA = supply; e.posB = out != null ? out : supply;
            if (supply == null) sb.append(auto ? ". No chest found: put a chest of material next to the machines and switch Auto off and on" : ". No chest found: place a chest next to the machine and press Auto-assign again");
            else if (out == null) sb.append(". Taking stock from and returning parts to the chest at ").append(Links.fmt(supply)).append(". A second chest would keep parts apart");
            else sb.append(". Stock from ").append(Links.fmt(supply)).append(", parts to ").append(Links.fmt(out));
            if (dock != null) e.dock = dock; else sb.append(". Tip: place a Charging Dock near it");
            e.setMode(AutomatonEntity.Mode.TEND);
            if (!auto && orders) return "Working on your orders by itself: " + n + (n == 1 ? " machine" : " machines") + " first, then any other in reach.";
            return sb.toString() + ".";
        }
        // no machine around: say so. A hauling route is only ever set by hand.
        return "No machine within 14 blocks. Put the robot next to your machine, or set a hauling route with the Task Tablet.";
    }
}
