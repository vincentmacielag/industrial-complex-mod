/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.property.Claim;
import net.indcomplex.ship.Helipads;
import net.indcomplex.ship.ShipData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

/** 042 milsite: a helipad that is part of a builders' order. The pad crew lays it as if it had been bought here; when it cannot, it pays the payer back. */
public final class SitePad {
    private SitePad() {}
    public static final int HALF = PadBuy.HALF;
    public static boolean on() { return Heli.on(); }

    /** null = handed to the pad crew with its money, else why it cannot be laid there now. */
    public static String lay(ServerLevel lv, int x, int z, int floorY, UUID payer, String payBiz, long amount) {
        MinecraftServer sv = lv.getServer();
        if (!Heli.on()) return "helicopters are switched off on this server";
        BlockPos base = new BlockPos(x, floorY, z);
        Claim c = Heli.claimAt(sv, base);
        if (c == null || c.owner == null) return "the land changed hands";
        if (PadBuy.overlaps(sv, x - HALF, z - HALF, x + HALF, z + HALF)) return "another helipad or flight terminal is there";
        // the crew gives up at the first thing in its way, so look first: like a building, the pad waits until it is gone
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            int y = PadBuy.ground(lv, x + dx, z + dz);
            var s = lv.getBlockState(new BlockPos(x + dx, y, z + dz));
            if (!PadBuy.natural(s)) return s.getBlock().getName().getString() + " at " + (x + dx) + ", " + y + ", " + (z + dz) + " is in the way";
            if (y > floorY && Math.abs(dx) <= 6 && Math.abs(dz) <= 6) return "the ground at " + (x + dx) + ", " + (z + dz) + " is higher than the pad";
        }
        FlightData d = FlightData.get(sv);
        d.builds.put(base.asLong(), new FlightData.Build(base.asLong(), c.kind.name(), c.id, c.owner, c.biz, payer, payBiz, amount, false, 0, new int[0]));
        d.setDirty();
        return null;
    }
    /** the self-check: is the pad with its middle at x, y, z in the records */
    public static boolean stands(MinecraftServer sv, int x, int y, int z) {
        return Helipads.deck(0, 0).equals(sv.overworld().getBlockState(new BlockPos(x, y, z))) && PadBuy.overlaps(sv, x, z, x, z) && !FlightData.get(sv).builds.containsKey(new BlockPos(x, y, z).asLong());
    }
    public static void finishNow(MinecraftServer sv) { PadJob.finishNow(sv); }
    /** the self-check: forget the pads it made there */
    public static void forget(MinecraftServer sv, int x, int z) {
        FlightData d = FlightData.get(sv);
        d.builds.keySet().removeIf(k -> BlockPos.of(k).getX() == x && BlockPos.of(k).getZ() == z);
        d.sites.keySet().removeIf(k -> BlockPos.of(k).getX() == x && BlockPos.of(k).getZ() == z);
        d.setDirty();
        ShipData ships = ShipData.get(sv);
        if (ships.pads.removeIf(q -> BlockPos.of(q.pos()).getX() == x && BlockPos.of(q.pos()).getZ() == z)) ships.setDirty();
    }
}
