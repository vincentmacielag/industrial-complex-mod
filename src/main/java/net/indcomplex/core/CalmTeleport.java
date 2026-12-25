/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class CalmTeleport {
    private record Move(ResourceKey<Level> level, double x, double y, double z, float yaw, float pitch, int deadline, Runnable instead) { }
    private static final Map<UUID, Move> WAITING = new HashMap<>();

    /** /tp and /teleport to typed coordinates only: the event has no dimension, and a player or entity target is loaded anyway. */
    private static final Pattern TP_XYZ = Pattern.compile("^/?(?:minecraft:)?(?:tp|teleport) +(?:\\S+ +)?(?:[~^][-.0-9]*|-?[.0-9]+)(?: +(?:[~^][-.0-9]*|-?[.0-9]+)){2}(?: +(-?[.0-9]+) +(-?[.0-9]+))? *$");
    private static ResourceKey<Level> commandLevel;
    private static float[] commandRot;

    private CalmTeleport() { }

    /** True while the player's move is still waiting. */
    public static boolean pending(ServerPlayer p) { return WAITING.containsKey(p.getUUID()); }

    /** The one entry point. Moves at once when the target is loaded, else in a moment. A second call replaces the first. */
    public static void teleport(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        WAITING.remove(p.getUUID());
        if (ready(level, x, z)) { p.teleportTo(level, x, y, z, yaw, pitch); return; }
        WAITING.put(p.getUUID(), new Move(level.dimension(), x, y, z, yaw, pitch, p.server.getTickCount() + 400, null));
        say(p, x, z);
    }

    /** The same for a move that has to read the target first (ground height): runs it when the chunks are there. */
    public static void whenReady(ServerPlayer p, ServerLevel level, double x, double z, Runnable move) {
        WAITING.remove(p.getUUID());
        if (ready(level, x, z)) { move.run(); return; }
        WAITING.put(p.getUUID(), new Move(level.dimension(), x, 0, z, 0, 0, p.server.getTickCount() + 400, move));
        say(p, x, z);
    }

    private static void say(ServerPlayer p, double x, double z) {
        p.displayClientMessage(Component.literal("Travelling to " + (int) Math.floor(x) + " " + (int) Math.floor(z) + " ..."), true);
    }

    private static boolean ready(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return ChunkGate.ready(level, bx - 16, bz - 16, bx + 16, bz + 16);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        commandLevel = null;   // a later teleport without a command line of its own (a function) must not reuse it
        if (WAITING.isEmpty()) return;
        var server = e.getServer();
        for (var it = new java.util.ArrayList<>(WAITING.entrySet()).iterator(); it.hasNext(); ) {
            var en = it.next();
            Move m = en.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(en.getKey());
            ServerLevel level = server.getLevel(m.level());
            if (p == null || level == null || p.isDeadOrDying()) { WAITING.remove(en.getKey()); continue; }
            if (ready(level, m.x(), m.z()) || server.getTickCount() >= m.deadline()) {
                WAITING.remove(en.getKey());
                if (m.instead() != null) { m.instead().run(); continue; }
                p.teleportTo(level, m.x(), m.y(), m.z(), m.yaw(), m.pitch());
                p.setDeltaMovement(0, 0, 0);
                p.fallDistance = 0;
            }
        }
    }

    @SubscribeEvent
    public static void command(CommandEvent e) {
        var src = e.getParseResults().getContext().getSource();
        var match = TP_XYZ.matcher(e.getParseResults().getReader().getString());
        boolean plain = match.matches();
        commandLevel = plain ? src.getLevel().dimension() : null;
        commandRot = plain && match.group(1) != null ? new float[]{Float.parseFloat(match.group(1)), Float.parseFloat(match.group(2))} : null;
    }

    @SubscribeEvent
    public static void tp(EntityTeleportEvent.TeleportCommand e) {
        if (commandLevel == null || !(e.getEntity() instanceof ServerPlayer p)) return;
        ServerLevel level = p.server.getLevel(commandLevel);
        if (level == null || ready(level, e.getTargetX(), e.getTargetZ())) { WAITING.remove(p.getUUID()); return; }
        e.setCanceled(true);
        teleport(p, level, e.getTargetX(), e.getTargetY(), e.getTargetZ(),
                commandRot != null ? commandRot[0] : p.getYRot(), commandRot != null ? commandRot[1] : p.getXRot());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        Move m = WAITING.remove(e.getEntity().getUUID());
        if (m == null || m.instead() != null || !(e.getEntity() instanceof ServerPlayer p) || p.level().dimension() != m.level()) return;
        p.stopRiding();
        p.moveTo(m.x(), m.y(), m.z(), m.yaw(), m.pitch());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { WAITING.clear(); }
}
