/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.power.LightData;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.HashSet;
import java.util.Set;

public final class ParcelPower {
    private ParcelPower() {}

    static long daily(long area) { return Math.max(10, 10 + area / 25); }
    /** The fee of a parcel with nothing on it yet. */
    static long empty(Area a) { return daily(HqConfig.footprintPower() ? 256 : (long) a.width() * a.depth()); }

    /** -1 = not a parcel (or switched off in the config): bill it as before. */
    public static long fee(Claim c) {
        MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
        if (s == null || !s.isSameThread() || c.kind != Claim.Kind.DEED || !HqConfig.footprintPower() || !LandData.get(s).isParcel(c.id)) return -1;
        long area = 0;
        Set<Long> taken = new HashSet<>();
        for (var site : ConstructData.get(s.overworld()).sites.values()) {
            int x0 = Math.max(c.x0, Math.min(site.x0b, site.x1b)), x1 = Math.min(c.x1, Math.max(site.x0b, site.x1b));
            int z0 = Math.max(c.z0, Math.min(site.z0b, site.z1b)), z1 = Math.min(c.z1, Math.max(site.z0b, site.z1b));
            if (x0 > x1 || z0 > z1) continue;
            area += (long) (x1 - x0 + 1) * (z1 - z0 + 1);
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) taken.add((long) cx << 32 ^ (cz & 0xffffffffL));
        }
        for (long l : LightData.get(s.overworld()).snapshot()) {
            int x = BlockPos.getX(l), z = BlockPos.getZ(l);
            if (x >= c.x0 && x <= c.x1 && z >= c.z0 && z <= c.z1 && taken.add((long) (x >> 4) << 32 ^ ((z >> 4) & 0xffffffffL))) area += 256;
        }
        return daily(Math.min((long) (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1), Math.max(256, area)));
    }
}
