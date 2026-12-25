/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.naval;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Sends a Bluewater container ship to every known port once per in-game day. */
public final class ShipSchedule {
    private ShipSchedule() {}

    public static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        if (!PortBuilder.DEFERRED_NPCS.isEmpty() && server.getTickCount() % 10 == 3) PortBuilder.drainNpcs(server.overworld());
        if (server.getTickCount() % 40 != 7) return;
        ServerLevel level = server.overworld();
        NavalData data = NavalData.get(level);
        data.drainPending();
        long time = level.getDayTime();
        long day = net.indcomplex.core.Days.of(level), tod = time % 24000L;
        for (NavalData.Port p : data.ports.values()) {
            if (!p.hasLayout() || p.lastShipDay >= day) continue;
            if (tod < 1500 + (Math.abs(p.origin.hashCode()) % 3000)) continue;
            p.lastShipDay = day; data.setDirty();
            dispatch(level, p, false);
        }
    }

    /** Send a ship now. Returns the ship, or null when it was handled as an off-screen visit. */
    public static NpcShip dispatch(ServerLevel level, NavalData.Port p, boolean docked) {
        Vec3 berth = PortBuilder.berthCenter(p.origin, p.dir, p.deckY);
        double surface = surfaceY(level, berth);
        berth = new Vec3(berth.x, surface - 1.1, berth.z);
        BlockPos start = BlockPos.containing(berth.x + p.dir.getStepX() * 80, berth.y, berth.z + p.dir.getStepZ() * 80);
        final Vec3 bc = berth; boolean seen = level.players().stream().anyMatch(pl -> pl.distanceToSqr(bc.x, bc.y, bc.z) < 200 * 200);
        if (!docked && (!seen || !level.isPositionEntityTicking(start) || !level.isPositionEntityTicking(BlockPos.containing(berth)))) {
            // nobody around to see it: the visit happens off-screen, the economy still gets its departure
            for (Hooks.ShipDeparted l : Hooks.shipDeparted) { try { l.departed(level, p.dockBlock()); } catch (Exception ex) { /* ignore */ } }
            return null;
        }
        if (!level.getEntitiesOfClass(NpcShip.class, new AABB(berth, berth).inflate(200)).isEmpty()) return null;
        NpcShip s = Naval.NPC_SHIP.get().create(level);
        if (s == null) return null;
        if (docked) s.setDocked(berth, p.dir, 900); else s.setVisit(berth, p.dir);
        level.addFreshEntity(s);
        return s;
    }

    private static double surfaceY(ServerLevel level, Vec3 c) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(c.x, c.y + 3, c.z);
        for (int i = 0; i < 12; i++) {
            if (level.getFluidState(m).is(net.minecraft.tags.FluidTags.WATER) && !level.getFluidState(m.above()).is(net.minecraft.tags.FluidTags.WATER))
                return m.getY() + level.getFluidState(m).getHeight(level, m);
            m.move(0, -1, 0);
        }
        return c.y - 0.11;
    }
}
