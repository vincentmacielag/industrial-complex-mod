/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

final class Boarding {
    private Boarding() {}
    /** players that logged in while riding: {train id, give up at game tick} */
    static final java.util.Map<java.util.UUID, long[]> RESTORE = new java.util.HashMap<>();

    static void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && sp.getPersistentData().getInt("indc_ride") > 0)
            RESTORE.put(sp.getUUID(), new long[]{sp.getPersistentData().getInt("indc_ride"), sp.serverLevel().getGameTime() + 900});
    }

    /** riders that were on the train when the server stopped get back on it (or onto the platform when it stands at a station) */
    static void restore(ServerLevel lv, RailNet n, long gt) {
        for (ServerPlayer sp : lv.players()) {
            var pd = sp.getPersistentData(); int rid = pd.getInt("indc_ride");
            if (rid <= 0 || sp.getVehicle() instanceof TrainEntity) continue;
            long[] rs = RESTORE.get(sp.getUUID());
            if (rs == null || gt > rs[1]) { RESTORE.remove(sp.getUUID()); pd.remove("indc_ride"); pd.remove(FROM); GOT_OFF.put(sp.getUUID(), rid); continue; }    // got off by hand
            RailNet.TrainRec r = n.trains.get(rid); RailNet.Line line = r == null ? null : n.lines.get(r.line);
            if (r == null || line == null || line.track == null) { RESTORE.remove(sp.getUUID()); pd.remove("indc_ride"); continue; }
            Entity en = r.entity == null ? null : lv.getEntity(r.entity);
            if (en instanceof TrainEntity e && !e.isRemoved() && e.pose.length > 0) {
                RESTORE.remove(sp.getUUID());
                TrainPose.Car c = e.pose[Math.min(e.seatCar(), e.pose.length - 1)];
                sp.teleportTo(c.x, c.y + 1, c.z);
                sp.startRiding(e, true);
                sp.displayClientMessage(Component.literal("You are back on the train."), true);
            } else {
                double[] o = new double[5]; line.track.at(r.sc, o);
                if (Math.hypot(sp.getX() - o[0], sp.getZ() - o[2]) > 60 && net.indcomplex.core.ChunkGate.has(lv, BlockPos.containing(o[0], o[1], o[2]))) sp.teleportTo(o[0], o[1] + 2, o[2]);
            }
        }
    }

    /** the station a rider got on at (0 = between stations); the arrival at that same station must not put them off again */
    static final String FROM = "indc_ride_from";
    /** players who got off by hand: {train id}; they are not pulled back in until they have walked away from the coach (right-click always works) */
    static final java.util.Map<java.util.UUID, Integer> GOT_OFF = new java.util.HashMap<>();

    /** where a waiting train stands, or null while it is under way */
    static RailNet.Station standingAt(RailNet n, RailNet.Line line, RailNet.TrainRec r) {
        if (r.state != RailNet.DWELL || line == null) return null;
        RailNet.Station sa = n.stations.get(line.stA), sb = n.stations.get(line.stB);
        if (sa == null || sb == null) return null;
        RailNet.Station here = r.sc < (sa.s + sb.s) / 2 ? sa : sb;
        return Math.abs(r.sc - here.s) > 4 ? null : here;
    }

    /** Takes a seat. At a station the ticket stays in the pocket until the train leaves (see punch); between stations it is used up at once. */
    static void board(ServerPlayer sp, TrainEntity e, RailNet n, RailNet.Line line, RailNet.TrainRec r, ItemStack ticket) {
        if (!sp.startRiding(e, true)) return;
        GOT_OFF.remove(sp.getUUID());
        RailNet.Station here = standingAt(n, line, r);
        sp.getPersistentData().putInt("indc_ride", r.id);
        sp.getPersistentData().putInt(FROM, here == null ? 0 : here.id);
        if (here == null) { ticket.shrink(1); sp.displayClientMessage(Component.literal("Ticket punched. You get off at the next station."), true); return; }
        RailNet.Station to = n.stations.get(line.stA == here.id ? line.stB : line.stA);
        var rows = Timetable.rows(sp.serverLevel(), n, here, 1);
        String m = "On board to " + (to == null ? "the next station" : to.name) + "." + (rows.isEmpty() ? "" : rows.get(0).offMin() <= 0 ? " Leaves in a few seconds." : " Leaves by " + Timetable.fmt(rows.get(0).minute()) + ".") + " Stay seated, your ticket is used when it leaves.";
        sp.displayClientMessage(Component.literal(m), true); sp.sendSystemMessage(Component.literal(m));
    }

    /** the train leaves: every rider pays with one ticket; whoever has none any more is put off */
    static void punch(ServerLevel lv, RailNet.TrainRec r) {
        if (r.entity == null || !(lv.getEntity(r.entity) instanceof TrainEntity e)) return;
        for (Entity p : new java.util.ArrayList<>(e.getPassengers())) {
            if (!(p instanceof ServerPlayer sp)) continue;
            ItemStack t = ticketFor(sp, r.line);
            if (t.isEmpty()) { sp.stopRiding(); clear(sp); sp.displayClientMessage(Component.literal("No ticket, no ride."), true); continue; }
            t.shrink(1);
            sp.displayClientMessage(Component.literal("Ticket punched. You get off at the next station."), true);
        }
    }

    static void clear(ServerPlayer sp) { sp.getPersistentData().remove("indc_ride"); sp.getPersistentData().remove(FROM); RESTORE.remove(sp.getUUID()); }

    /** the first ticket in the inventory for this line, or empty */
    static ItemStack ticketFor(ServerPlayer sp, int line) {
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() != Rail.TICKET.get()) continue;
            var cd = s.get(DataComponents.CUSTOM_DATA);
            if (cd != null && cd.copyTag().getInt("line") == line) return s;
        }
        return ItemStack.EMPTY;
    }

    static void tick(ServerLevel lv, RailNet n, long gt) {
        if (lv.players().isEmpty()) return;
        restore(lv, n, gt);
        for (RailNet.TrainRec r : n.trains.values()) {
            if (r.state != RailNet.DWELL || r.entity == null) continue;
            RailNet.Line line = n.lines.get(r.line);
            if (line == null || line.track == null || !line.built) continue;
            RailNet.Station sa = n.stations.get(line.stA), sb = n.stations.get(line.stB);
            if (sa == null || sb == null) continue;
            RailNet.Station here = r.sc < (sa.s + sb.s) / 2 ? sa : sb;
            if (Math.abs(r.sc - here.s) > 4) continue;
            Entity en = lv.getEntity(r.entity);
            if (!(en instanceof TrainEntity e) || e.isRemoved() || e.pose.length == 0 || e.getPassengers().size() >= 8) continue;
            TrainPose.Car c = e.pose[Math.min(e.seatCar(), e.pose.length - 1)];
            double yaw = Math.toRadians(c.yaw), fx = -Math.sin(yaw), fz = Math.cos(yaw), sx = Math.cos(yaw), sz = Math.sin(yaw);
            for (ServerPlayer sp : lv.players()) {
                if (sp.getVehicle() != null || sp.isSpectator() || Math.abs(sp.getY() - c.y) > 4) continue;
                double dx = sp.getX() - c.x, dz = sp.getZ() - c.z, along = dx * fx + dz * fz, lat = dx * sx + dz * sz;
                if (Math.abs(along) > c.len / 2 + 1 || Math.abs(lat) > 5.2) {
                    if (GOT_OFF.getOrDefault(sp.getUUID(), 0) == r.id && (Math.abs(along) > c.len / 2 + 3 || Math.abs(lat) > 7)) GOT_OFF.remove(sp.getUUID());
                    continue;
                }
                if (GOT_OFF.getOrDefault(sp.getUUID(), 0) == r.id) continue;
                ItemStack t = ticketFor(sp, r.line);
                if (t.isEmpty()) {
                    if (gt % 100 == 0) sp.displayClientMessage(Component.literal("Passenger coach. You need a ticket for this line (ticket desk or the Tablet)."), true);
                    continue;
                }
                board(sp, e, n, line, r, t);
            }
        }
    }
}
