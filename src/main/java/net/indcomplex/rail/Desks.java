/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Right-click handlers for the ticket desk (buy a seat) and the freight desk (take an escort contract). */
final class Desks {
    private Desks() {}
    static final Map<UUID, long[]> PENDING = new HashMap<>();   // player -> {station id, expiry tick}

    static RailNet.Station near(RailNet n, BlockPos p) {
        RailNet.Station best = null; double bd = 1e9;
        for (RailNet.Station s : n.stations.values()) { double d = Math.hypot(s.x - p.getX(), s.z - p.getZ()); if (d < bd && d < 60) { bd = d; best = s; } }
        return best;
    }
    static RailNet.Station other(RailNet n, RailNet.Station s) { RailNet.Line l = n.lines.get(s.line); return l == null ? null : n.stations.get(l.stA == s.id ? l.stB : l.stA); }
    static RailNet.TrainRec trainOf(RailNet n, RailNet.Line l) { for (RailNet.TrainRec t : n.trains.values()) if (t.line == l.id) return t; return null; }

    static void ticket(ServerPlayer sp, BlockPos pos) {
        RailNet n = RailNet.get(sp.serverLevel().getServer().overworld());
        RailNet.Station here = near(n, pos);
        if (here == null) { sp.displayClientMessage(Component.literal("This desk is not at a station."), true); return; }
        var ls = Timetable.linesOf(n, here);
        RailNet.Line line = ls.isEmpty() ? n.lines.get(here.line) : ls.get(0);
        sell(sp, n, here, line);
    }

    static String sell(ServerPlayer sp, RailNet n, RailNet.Station here, RailNet.Line line) {
        RailNet.Station there = line == null ? null : n.stations.get(line.stA == here.id ? line.stB : line.stA);
        if (there == null || line.track == null || !line.built) { sp.displayClientMessage(Component.literal("No service yet."), true); return "No service yet."; }
        int price = (int) Math.round(40 + 0.04 * line.track.length());
        var rows = Timetable.rows(sp.serverLevel(), n, here, 1);
        String when = rows.isEmpty() ? "" : " Next train " + Timetable.fmt(rows.get(0).minute()) + ", " + rows.get(0).status().toLowerCase() + ".";
        if (!Hooks.charge.charge(sp, price, "Rail ticket")) { String m = "Ticket to " + there.name + ": $" + price + " - you cannot afford it."; sp.displayClientMessage(Component.literal(m), true); return m; }
        ItemStack s = new ItemStack(Rail.TICKET.get());
        CompoundTag tag = new CompoundTag(); tag.putInt("line", line.id); tag.putString("to", there.name); tag.putString("from", here.name);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, Component.literal("Ticket: " + here.name + " > " + there.name));
        if (!sp.getInventory().add(s)) sp.drop(s, false);
        String m = "Ticket to " + there.name + " bought for $" + price + "." + when + " Walk up to the passenger coach or right-click it.";
        sp.sendSystemMessage(Component.literal(m));
        return m;
    }

    /** "14:30 (in 12 min)" for the next freight departure from this station */
    static String nextFreightText(ServerPlayer sp, RailNet n, RailNet.Station here, RailNet.Line line) {
        if (line == null) return "?";
        var rows = Timetable.rows(sp.serverLevel(), n, here, line.ttK + 1);
        for (var r : rows) if (r.freight()) return Timetable.fmt(r.minute()) + " (in " + Math.max(0, (int) Math.round(r.offMin())) + " min)";
        return "not scheduled";
    }

    static void freight(ServerPlayer sp, BlockPos pos) {
        RailNet n = RailNet.get(sp.serverLevel().getServer().overworld());
        RailNet.Station here = near(n, pos);
        if (here == null) { sp.displayClientMessage(Component.literal("This desk is not at a station."), true); return; }
        RailNet.Station there = other(n, here); RailNet.Line line = n.lines.get(here.line);
        RailNet.TrainRec t = line == null ? null : trainOf(n, line);
        if (there == null || t == null) { sp.displayClientMessage(Component.literal("No freight service yet."), true); return; }
        for (RailNet.Contract c : n.contracts.values()) if (c.state <= 1 && c.player.equals(sp.getUUID())) { sp.displayClientMessage(Component.literal("You already have an escort contract."), true); return; }
        boolean here0 = t.state == RailNet.DWELL && Math.abs(t.sc - here.s) < 4 && t.freightSvc;
        long pay = 1500 + Math.round(2.5 * line.track.length());
        long now = sp.serverLevel().getGameTime();
        long[] pend = PENDING.get(sp.getUUID());
        if (pend != null && pend[0] == here.id && pend[1] > now && here0) {
            PENDING.remove(sp.getUUID());
            RailNet.Contract c = new RailNet.Contract();
            c.id = n.newId(); c.train = t.id; c.fromStation = here.id; c.toStation = there.id; c.pay = pay; c.player = sp.getUUID(); c.cargo = "mixed freight"; c.state = 0;
            n.contracts.put(c.id, c); n.setDirty();
            sp.sendSystemMessage(Component.literal("Contract accepted: escort " + t.name + " to " + there.name + " for $" + pay + ". Stay within 100 m of the train when it leaves at " + nextFreightText(sp, n, here, line) + ", then stay with it. Bandits are rumoured on the line. Cargo lost to robbers cuts your pay."));
            return;
        }
        if (!here0) { sp.displayClientMessage(Component.literal("Freight desk: the next freight train is the " + nextFreightText(sp, n, here, line) + ". Come back when it stands at the platform."), true); return; }
        PENDING.put(sp.getUUID(), new long[]{here.id, now + 400});
        sp.sendSystemMessage(Component.literal("Escort offer: " + t.name + " to " + there.name + " (" + (int) line.track.length() + " m). Pay up to $" + pay + ", reduced by every cargo car lost. Leaves at " + nextFreightText(sp, n, here, line) + ". Right-click the desk again within 20 s to accept."));
    }
}
