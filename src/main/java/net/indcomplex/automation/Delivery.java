/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Hooks.deliver replacement: purchases fly in by drone to the buyer's nearest drone pad (within 500 blocks). */
public final class Delivery {
    private Delivery() {}
    private static Hooks.Deliver fallback = (p, s, f) -> {};

    public static void install() {
        fallback = Hooks.deliver;
        Hooks.deliver = Delivery::deliver;
    }

    public static void deliver(ServerPlayer player, List<ItemStack> stacks, String from) {
        BlockPos pad = findPad(player);
        if (pad == null || stacks.isEmpty()) { fallback.deliver(player, stacks, from); return; }
        if (!launch((ServerLevel) player.level(), pad, stacks)) { fallback.deliver(player, stacks, from); return; }
        said(player, stacks.size(), pad);
    }

    private static final class Flight { long until; int drones, stacks; String pad; }
    private static final java.util.Map<java.util.UUID, Flight> FLIGHTS = new java.util.HashMap<>();
    private static final long BUNDLE_MS = 60_000;

    public static void said(ServerPlayer player, int stacks, BlockPos pad) {
        String at = pad.getX() + " " + pad.getY() + " " + pad.getZ();
        Flight f = net.indcomplex.core.Lanes.on("crewfix") ? FLIGHTS.get(player.getUUID()) : null;
        if (f != null) { f.drones++; f.stacks += stacks; f.pad = at; return; }
        player.sendSystemMessage(Component.translatable("message.indcomplex.drone_launched", stacks, at));
        if (net.indcomplex.core.Lanes.on("crewfix")) {
            Flight n = new Flight();
            n.until = System.currentTimeMillis() + BUNDLE_MS;
            FLIGHTS.put(player.getUUID(), n);
        }
    }

    public static void flush(net.minecraft.server.MinecraftServer s) {
        if (FLIGHTS.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (var it = FLIGHTS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Flight f = e.getValue();
            if (f.until > now) continue;
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            if (p != null && f.drones > 0) p.sendSystemMessage(Component.literal("[Delivery] " + f.drones + (f.drones == 1 ? " more cargo drone" : " more cargo drones")
                    + " brought " + f.stacks + " stack(s) to your pad at " + f.pad + "."));
            it.remove();
        }
    }

    public static int padStatus(ServerPlayer player) { return padStatus(player.serverLevel(), player.getUUID(), player.blockPosition()); }
    public static int padStatus(ServerLevel level, java.util.UUID owner, BlockPos at) {
        int st = 0;
        for (BlockPos p : PadRegistry.get(level).padsOf(owner)) {
            if (p.distSqr(at) > 500.0 * 500.0 || !level.isPositionEntityTicking(p) || !(level.getBlockEntity(p) instanceof DronePadBE be)) continue;
            st = Math.max(st, be.drones <= 0 ? 1 : be.inbound >= be.drones ? 2 : 3);
        }
        return st;
    }

    /** the nearest pad of the player (any state) within 500 blocks, or null */
    public static BlockPos anyPad(ServerPlayer player) { return anyPad(player.serverLevel(), player.getUUID(), player.blockPosition()); }
    public static BlockPos anyPad(ServerLevel level, java.util.UUID owner, BlockPos at) { return pick(level, owner, at, false); }
    /** the nearest pad with a free owned drone, or null */
    public static BlockPos findPad(ServerPlayer player) { return findPad(player.serverLevel(), player.getUUID(), player.blockPosition()); }
    public static BlockPos findPad(ServerLevel level, java.util.UUID owner, BlockPos at) { return pick(level, owner, at, true); }

    private static BlockPos pick(ServerLevel level, java.util.UUID owner, BlockPos at, boolean needDrone) {
        BlockPos best = null; double bd = 500.0 * 500.0;
        for (BlockPos p : PadRegistry.get(level).padsOf(owner)) {
            double d = p.distSqr(at);
            if (d > bd || !level.isPositionEntityTicking(p) || !(level.getBlockEntity(p) instanceof DronePadBE be)) continue;
            if (needDrone && (be.drones <= 0 || be.inbound >= be.drones)) continue;
            best = p; bd = d;
        }
        return best;
    }

    /** Spawn a drone that flies in to the pad. */
    public static boolean launch(ServerLevel level, BlockPos pad, List<ItemStack> stacks) { return launch(level, pad, stacks, false); }

    /** pickup = true: the drone arrives empty, lands, takes the crate that waits there (contract goods) and flies away with it. */
    public static boolean launch(ServerLevel level, BlockPos pad, List<ItemStack> stacks, boolean pickup) {
        double ang = level.random.nextDouble() * Math.PI * 2;
        Vec3 start = null;
        for (double dist : new double[]{26, 16, 8}) {
            Vec3 s = new Vec3(pad.getX() + .5 + Math.cos(ang) * dist, pad.getY() + 16, pad.getZ() + .5 + Math.sin(ang) * dist);
            if (level.isPositionEntityTicking(BlockPos.containing(s))) { start = s; break; }
        }
        if (start == null) return false;
        CargoDroneEntity d = Automation.DRONE.get().create(level);
        if (d == null) return false;
        d.pad = pad.immutable();
        d.home = start;
        d.pickup = pickup;
        if (pickup) d.setNoCrate();
        for (ItemStack s : stacks) d.cargo.add(s.copy());
        d.setPos(start);
        if (!level.addFreshEntity(d)) return false;
        if (level.getBlockEntity(pad) instanceof DronePadBE be) { be.inbound++; d.speedMul = 1f + 0.4f * Math.min(3, be.drones); be.sync(); }
        level.playSound(null, BlockPos.containing(start), net.minecraft.sounds.SoundEvents.BEE_LOOP_AGGRESSIVE, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 0.6f);
        return true;
    }
}
