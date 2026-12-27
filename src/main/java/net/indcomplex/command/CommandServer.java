/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.command;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.power.PowerGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class CommandServer {
    private CommandServer() {}

    private static final Map<UUID, long[]> RATE = new HashMap<>();

    static void open(ServerPlayer sp, BlockPos pos) {
        if (!Command.on()) { sp.displayClientMessage(Component.literal(Command.OFF_TEXT), true); return; }
        Site site = use(sp, pos);
        if (site == null) { sp.displayClientMessage(Component.literal("This console belongs to someone else."), true); return; }
        send(sp, site, 0, "", true);
    }

    /** The site of the console at pos, if this player stands at it and may use it. */
    static Site use(ServerPlayer sp, BlockPos pos) {
        ServerLevel lv = sp.serverLevel();
        if (sp.isSpectator() || !sp.isAlive() || sp.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 8 * 8) return null;
        if (!ChunkGate.has(lv, pos) || !(lv.getBlockEntity(pos) instanceof CommandConsoleBE be)) return null;
        if (be.owner == null) { be.owner = sp.getUUID(); be.setChanged(); }
        Site site = Site.of(lv, pos, be.owner);
        return sp.hasPermissions(2) || site.member(sp.getUUID()) || site.claim == null && sp.getUUID().equals(be.owner)
                ? site.forViewer(sp.getUUID(), sp.hasPermissions(2)) : null;
    }

    public static boolean powered(Site site) { return PowerGrid.powered(site.level, site.console); }

    static void handle(ServerPlayer sp, BlockPos pos, String action, CompoundTag d) {
        long sec = sp.serverLevel().getGameTime() / 20;
        long[] r = RATE.computeIfAbsent(sp.getUUID(), k -> new long[2]);
        if (r[0] != sec) { r[0] = sec; r[1] = 0; }
        if (++r[1] > 8) return;
        Site site = use(sp, pos);
        if (site == null || !Command.on()) return;
        int page = d.getInt("page");
        String msg = "";
        if (!action.equals("show")) msg = act(sp, site, action, d);
        send(sp, site, page, msg, false);
    }

    /** A button on the screen. Returns what to say. */
    static String act(ServerPlayer sp, Site site, String action, CompoundTag d) {
        String who = sp.getGameProfile().getName();
        boolean owner = site.isOwner(sp.getUUID()) || sp.hasPermissions(2);
        if (site.claim == null) return "The console has to stand on your own land.";
        if (!action.equals("lift") && !powered(site)) return "The console has no power.";   // lifting works without power
        if (action.equals("lockdown")) { Lockdown.start(site, who); return "Lockdown started."; }
        if (action.equals("lift")) {
            Lockdown.lift(site, who);
            return "Lockdown lifted. Doors stay shut.";
        }
        if (action.equals("automation")) {   // 043
            var base = net.indcomplex.garrison.GuardSites.at(sp.server, sp.getUUID(), site.console);
            if (base == null || !net.indcomplex.milbase.MilBase.on()) return "There is no base page for this land.";
            net.indcomplex.milbase.BaseNet.automation(sp, base);
            return "";
        }
        CommandData.Post post = CommandData.get(sp.server).find(site.level, site.console);
        CommandData.Link link = post == null ? null : post.link(BlockPos.of(d.getLong("at")));
        if (link == null || !site.contains(link.pos)) return "";
        if (action.equals("unlink")) {
            if (!owner) return "Only the owner can unlink.";
            if (post.locked) return "Lift the lockdown before changing links.";
            post.links.remove(link);
            CommandData.get(sp.server).setDirty();
            return link.name + " unlinked.";
        }
        if (action.equals("open") || action.equals("close")) {
            if (link.type != CommandData.DOOR || !site.contains(link.pos)) return "";
            if (!ChunkGate.has(site.level, link.pos)) return link.name + " is not loaded.";
            boolean open = action.equals("open");
            if (open && post.locked) return "Lockdown: the doors stay shut.";
            if (!Lockdown.usable(site, link.pos)) return link.name + " is not on your land.";
            String why = Lockdown.setDoor(site.level, link.pos, open);
            if (why != null) return link.name + ": " + why;
            post.log(site.level.getGameTime(), who + (open ? " opened " : " closed ") + link.name);
            CommandData.get(sp.server).setDirty();
            return link.name + (open ? " is opening." : " is closing.");
        }
        return "";
    }

    private static void send(ServerPlayer sp, Site site, int page, String msg, boolean open) {
        CompoundTag t = CommandStatus.snapshot(sp, site, page);
        t.putString("msg", msg);
        t.putBoolean("open", open);
        PacketDistributor.sendToPlayer(sp, new CommandNet.Snap(site.console, t));
    }
}
