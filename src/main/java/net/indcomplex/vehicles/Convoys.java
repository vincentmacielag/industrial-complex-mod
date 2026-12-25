/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Spawns armored cash truck convoys at the town bank on a timer and sends them to a port (or a point across the countryside). */
public final class Convoys {
    private Convoys() {}
    private static int timer;

    public static void tick(ServerTickEvent.Post e) {
        if (!Vehicles.convoysEnabled()) return;
        if (++timer < 100) return;
        timer = 0;
        ServerLevel level = e.getServer().overworld();
        if (level == null) return;
        long now = level.getGameTime();
        if (now % (Vehicles.convoySeconds() * 20L) > 120) return; // fire once per interval window
        BlockPos town = Hooks.townCenter.get(level);
        boolean near = false;
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(town.getX(), p.getY(), town.getZ()) < 150 * 150) { near = true; break; }
        if (!near || activeTrucks(level) >= 1) return;
        spawn(level, Hooks.townCenter.get(level).offset(24, 0, -17), null);   // from the east road, not from the fountain in the middle of the plaza
    }

    public static int activeTrucks(ServerLevel level) {
        int n = 0;
        for (Entity en : level.getAllEntities()) if (en instanceof CashTruck) n++;
        return n;
    }

    private static final Pattern NUM = Pattern.compile("(-?\\d+)");

    /** a port to drive to: from the structure finder if it lists one, else a random point 140-220 blocks away */
    private static Vec3 destination(ServerLevel level, BlockPos from) {
        try {
            for (String s : Hooks.findStructures.nearby(level, from, 700)) {
                if (!s.toLowerCase().contains("port")) continue;
                Matcher m = NUM.matcher(s);
                List<Integer> v = new ArrayList<>();
                while (m.find()) v.add(Integer.parseInt(m.group(1)));
                if (v.size() >= 3) return new Vec3(v.get(0), 0, v.get(2));
                if (v.size() == 2) return new Vec3(v.get(0), 0, v.get(1));
            }
        } catch (Exception ignored) {}
        double a = level.random.nextDouble() * Math.PI * 2, d = 140 + level.random.nextDouble() * 80;
        return new Vec3(from.getX() + Math.cos(a) * d, 0, from.getZ() + Math.sin(a) * d);
    }

    public static CashTruck spawn(ServerLevel level, BlockPos from, Vec3 dest) {
        if (dest == null) dest = destination(level, from);
        Vec3 dir = new Vec3(dest.x - from.getX(), 0, dest.z - from.getZ());
        double dist = dir.length();
        if (dist < 20) return null;
        dir = dir.normalize();
        List<Vec3> pts = new ArrayList<>();
        for (double d = 18; d < dist; d += 18) pts.add(new Vec3(from.getX() + dir.x * d, 0, from.getZ() + dir.z * d));
        pts.add(new Vec3(dest.x, 0, dest.z));
        double sx = from.getX() + dir.x * 3.0, sz = from.getZ() + dir.z * 3.0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(sx), Mth.floor(sz));
        CashTruck t = Vehicles.CASH_TRUCK.get().create(level);
        if (t == null) return null;
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG);
        t.moveTo(sx, y + 0.1, sz, yaw, 0);
        t.setRoute(pts);
        t.fillLoot(level.random);
        level.addFreshEntity(t);
        for (int i = 0; i < 2; i++) {
            Entity g = net.indcomplex.security.LooseGuards.spawn(level, t.blockPosition(), "truck");
            if (g != null) g.startRiding(t, true);
        }
        return t;
    }
}
