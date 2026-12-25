/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.travel;

import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Travel {
    private Travel() {}
    private static final int COUNTDOWN = 100, COOLDOWN = 1200;
    private static final double MOVE_LIMIT = 1.0;

    private static final class Pending { Vec3 start; ResourceKey<Level> dim; int ticks = COUNTDOWN; boolean back; }
    private record Mark(ResourceKey<Level> dim, Vec3 pos, float yaw, float pitch) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Mark> BACK = new HashMap<>();
    private static final Map<UUID, Long> COOL_UNTIL = new HashMap<>();   // game time of overworld

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(Travel::commands);
        NeoForge.EVENT_BUS.addListener(Travel::onTick);
        NeoForge.EVENT_BUS.addListener(Travel::onHurt);
        NeoForge.EVENT_BUS.addListener(Travel::onLogout);
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("spawn").requires(s -> s.hasPermission(0)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException(); start(p, false); return 1; }));
        e.getDispatcher().register(Commands.literal("back").requires(s -> s.hasPermission(0)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException(); start(p, true); return 1; }));
    }

    private static long now(MinecraftServer sv) { return sv.overworld().getGameTime(); }

    private static void msg(ServerPlayer p, String s, ChatFormatting f) { p.sendSystemMessage(Component.literal(s).withStyle(f)); }

    private static void start(ServerPlayer p, boolean back) {
        MinecraftServer sv = p.getServer();
        if (PENDING.containsKey(p.getUUID())) { msg(p, "Already travelling. Stand still.", ChatFormatting.RED); return; }
        if (Hooks.isWanted.is(p)) { msg(p, "Can't fast travel while wanted.", ChatFormatting.RED); return; }
        if (p.isPassenger() || p.getVehicle() != null) { msg(p, "Get out of the vehicle first.", ChatFormatting.RED); return; }
        if (back && !BACK.containsKey(p.getUUID())) { msg(p, "Nowhere to go back to: use /spawn first.", ChatFormatting.RED); return; }
        Long cu = COOL_UNTIL.get(p.getUUID());
        if (!back && cu != null && cu > now(sv)) {
            msg(p, "Fast travel cooling down: " + ((cu - now(sv) + 19) / 20) + " s left.", ChatFormatting.RED); return;
        }
        Pending pd = new Pending();
        pd.start = p.position(); pd.dim = p.level().dimension(); pd.back = back;
        PENDING.put(p.getUUID(), pd);
        p.displayClientMessage(Component.literal("Travelling in 5 s. Stand still...").withStyle(ChatFormatting.GOLD), true);
    }

    private static void cancel(ServerPlayer p, String why) {
        if (PENDING.remove(p.getUUID()) != null) {
            p.displayClientMessage(Component.literal("Travel cancelled: " + why).withStyle(ChatFormatting.RED), true);
            msg(p, "Travel cancelled: " + why, ChatFormatting.RED);
        }
    }

    private static void onHurt(LivingDamageEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer p && PENDING.containsKey(p.getUUID())) cancel(p, "you took damage.");
    }
    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID id = e.getEntity().getUUID();
        PENDING.remove(id); BACK.remove(id); COOL_UNTIL.remove(id);
    }

    private static void onTick(ServerTickEvent.Post e) {
        if (PENDING.isEmpty()) return;
        MinecraftServer sv = e.getServer();
        for (Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            ServerPlayer p = sv.getPlayerList().getPlayer(en.getKey());
            Pending pd = en.getValue();
            if (p == null || !p.isAlive()) { it.remove(); continue; }
            if (p.level().dimension() != pd.dim || p.position().distanceTo(pd.start) > MOVE_LIMIT) { it.remove(); notify(p, "you moved."); continue; }
            if (Hooks.isWanted.is(p)) { it.remove(); notify(p, "you are wanted."); continue; }
            if (p.getVehicle() != null) { it.remove(); notify(p, "you got in a vehicle."); continue; }
            if (--pd.ticks > 0) {
                if (pd.ticks % 20 == 0) p.displayClientMessage(Component.literal("Travelling in " + (pd.ticks / 20) + " s. Stand still...").withStyle(ChatFormatting.GOLD), true);
                continue;
            }
            it.remove();
            if (pd.back) goBack(p, sv); else goSpawn(p, sv);
        }
    }
    private static void notify(ServerPlayer p, String why) {
        p.displayClientMessage(Component.literal("Travel cancelled: " + why).withStyle(ChatFormatting.RED), true);
        msg(p, "Travel cancelled: " + why, ChatFormatting.RED);
    }

    /** Plaza spot in front of the Market Hall and the Hartmann showroom, south of the fountain (site-local x 56, z 62). */
    public static Vec3 plazaSpot(ServerLevel ow) {
        BlockPos c = Hooks.townCenter.get(ow);
        int x = c.getX(), z = c.getZ() + 10;
        ow.getChunk(x >> 4, z >> 4);
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    private static void goSpawn(ServerPlayer p, MinecraftServer sv) {
        ServerLevel ow = sv.overworld();
        BlockPos town = Hooks.townCenter.get(ow);
        net.indcomplex.core.CalmTeleport.whenReady(p, ow, town.getX(), town.getZ() + 10, () -> {
            Vec3 dest = plazaSpot(ow);
            BACK.put(p.getUUID(), new Mark(p.level().dimension(), p.position(), p.getYRot(), p.getXRot()));
            p.teleportTo(ow, dest.x, dest.y, dest.z, 180f, 0f);   // face north: the showroom and market ahead
            p.resetFallDistance();
        });
        COOL_UNTIL.put(p.getUUID(), now(sv) + COOLDOWN);
        p.displayClientMessage(Component.literal("Welcome to the Industrial Exchange. /back returns you.").withStyle(ChatFormatting.GREEN), true);
        msg(p, "Welcome to the Industrial Exchange. /back returns you to where you left.", ChatFormatting.GREEN);
    }

    private static void goBack(ServerPlayer p, MinecraftServer sv) {
        Mark m = BACK.remove(p.getUUID());
        if (m == null) return;
        ServerLevel lv = sv.getLevel(m.dim());
        if (lv == null) lv = sv.overworld();
        net.indcomplex.core.CalmTeleport.teleport(p, lv, m.pos().x, m.pos().y, m.pos().z, m.yaw(), m.pitch());
        p.resetFallDistance();
        COOL_UNTIL.put(p.getUUID(), now(sv) + COOLDOWN);
        p.displayClientMessage(Component.literal("Back where you were.").withStyle(ChatFormatting.GREEN), true);
        msg(p, "Back where you were: " + (int) m.pos().x + ", " + (int) m.pos().y + ", " + (int) m.pos().z, ChatFormatting.GREEN);
    }
}
