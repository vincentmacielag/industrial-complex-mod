/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.drones;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server side of "being the pilot": who is flying which drone, input packets, and the reasons a pilot drops back to their body. */
public final class DroneControl {
    private DroneControl() {}

    /** player uuid -> drone uuid */
    static final Map<UUID, UUID> PILOT = new ConcurrentHashMap<>();

    public static DroneEntity droneOf(ServerPlayer sp) {
        UUID id = PILOT.get(sp.getUUID());
        if (id == null) return null;
        Entity e = sp.serverLevel().getEntity(id);
        return e instanceof DroneEntity d && d.isAlive() ? d : null;
    }

    /** checks ownership, range and state, tells the player why not */
    public static boolean tryEnter(ServerPlayer sp, DroneEntity d) {
        if (d.owner == null || (!d.owner.equals(sp.getUUID()) && !net.indcomplex.property.CompanyLand.shared(d.level(), d.blockPosition(), d.owner, sp.getUUID()))) { sp.displayClientMessage(Component.literal("That is not your drone"), true); return false; }
        if (d.pilot() != null && !d.pilot().equals(sp.getUUID())) { sp.displayClientMessage(Component.literal("Someone else is flying it"), true); return false; }
        if (d.droneType().fixedWing && d.isLanded()) { sp.displayClientMessage(Component.literal("The UAV is down: sneak + right-click to pick it up, then throw it to relaunch"), true); return false; }
        if (d.battery() <= 0.001f) { sp.displayClientMessage(Component.literal("Battery is empty"), true); return false; }
        if (d.distanceToHome() > d.range()) { sp.displayClientMessage(Component.literal("Out of range: walk closer"), true); return false; }
        enter(sp, d);
        return true;
    }

    public static void enter(ServerPlayer sp, DroneEntity d) {
        exit(sp, 0);
        PILOT.put(sp.getUUID(), d.getUUID());
        Drones.log("ENTER " + d.droneType() + " pilot=" + sp.getName().getString() + " bat=" + Math.round(d.battery() * 100) + "%");
        d.setPilot(sp.getUUID());
        PacketDistributor.sendToPlayer(sp, new DroneNet.View(d.getId(), 0));
    }

    public static void exit(ServerPlayer sp, int reason) {
        UUID did = PILOT.remove(sp.getUUID());
        if (did != null) Drones.log("EXIT reason=" + reason);
        if (did == null) { PacketDistributor.sendToPlayer(sp, new DroneNet.View(-1, 0)); return; }
        Entity e = sp.serverLevel().getEntity(did);
        if (e instanceof DroneEntity d && sp.getUUID().equals(d.pilot())) d.setPilot(null);
        PacketDistributor.sendToPlayer(sp, new DroneNet.View(-1, reason));
    }

    static void onInput(ServerPlayer sp, DroneNet.Input in) {
        DroneEntity d = droneOf(sp);
        if (d == null) { if (PILOT.containsKey(sp.getUUID())) exit(sp, 4); return; }
        d.setInput(in.fwd(), in.strafe(), in.up(), in.yaw(), in.pitch(), (in.flags() & 1) != 0);
    }

    // ------------------------------------------------------------------ events
    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || !PILOT.containsKey(sp.getUUID())) return;
        if (!sp.isAlive() || sp.isSpectator() || droneOf(sp) == null) exit(sp, 4);
    }

    @SubscribeEvent
    public static void damaged(LivingDamageEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer sp && PILOT.containsKey(sp.getUUID()) && e.getNewDamage() > 0) exit(sp, 2);
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) {
            UUID did = PILOT.remove(sp.getUUID());
            if (did != null && sp.serverLevel().getEntity(did) instanceof DroneEntity d) d.setPilot(null);
        }
    }

    @SubscribeEvent
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e) { PILOT.clear(); }

    // ------------------------------------------------------------------ dev commands (op): /drone spawn <quad|fpv|uav>, /drone battery <percent>, /drone info
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("drone").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn").then(Commands.argument("type", StringArgumentType.word()).executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    DroneType t = switch (StringArgumentType.getString(c, "type")) { case "fpv" -> DroneType.FPV; case "uav" -> DroneType.UAV; default -> DroneType.QUAD; };
                    DroneEntity d = new DroneEntity(Drones.DRONE.get(), sp.serverLevel());
                    d.setup(t, sp, 1f);
                    var look = sp.getLookAngle();
                    d.moveTo(sp.getX() + look.x * 2, sp.getY() + 0.3, sp.getZ() + look.z * 2, sp.getYRot(), 0);
                    if (t.fixedWing) { d.moveTo(sp.getX() + look.x * 2, sp.getY() + 1.5, sp.getZ() + look.z * 2, sp.getYRot(), 0); d.launch(); } else d.setLanded(true);
                    sp.serverLevel().addFreshEntity(d);
                    if (t.fixedWing) enter(sp, d);
                    return 1;
                })))
                .then(Commands.literal("battery").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    int n = 0;
                    for (DroneEntity d : sp.serverLevel().getEntitiesOfClass(DroneEntity.class, new AABB(sp.blockPosition()).inflate(400)))
                        if (sp.getUUID().equals(d.owner)) { d.setBattery(IntegerArgumentType.getInteger(c, "percent") / 100f); n++; }
                    int cnt = n;
                    c.getSource().sendSuccess(() -> Component.literal("Set battery on " + cnt + " drone(s)"), false);
                    return n;
                })))
                .then(Commands.literal("info").executes(c -> {
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    for (DroneEntity d : sp.serverLevel().getEntitiesOfClass(DroneEntity.class, new AABB(sp.blockPosition()).inflate(400))) {
                        String s = d.droneType() + " owner=" + (d.owner == null ? "-" : d.owner.toString().substring(0, 4)) + " bat=" + Math.round(d.battery() * 100) + "% pos="
                                + d.blockPosition().toShortString() + " landed=" + d.isLanded() + " piloted=" + (d.pilot() != null) + " range=" + d.range() + " dist=" + Math.round(d.distanceToHome());
                        c.getSource().sendSuccess(() -> Component.literal(s), false);
                        Drones.log("INFO " + s);
                    }
                    return 1;
                }))
                .then(Commands.literal("fly").executes(c -> {   // dev: take over the nearest of your own drones from anywhere (like a controller)
                    ServerPlayer sp = c.getSource().getPlayerOrException();
                    DroneEntity best = null; double bd = 1e18;
                    for (DroneEntity d : sp.serverLevel().getEntitiesOfClass(DroneEntity.class, new AABB(sp.blockPosition()).inflate(400)))
                        if (d.owner != null && d.owner.equals(sp.getUUID()) && d.distanceToSqr(sp) < bd) { bd = d.distanceToSqr(sp); best = d; }
                    if (best == null) return 0;
                    tryEnter(sp, best);
                    return 1;
                })));
    }
}
