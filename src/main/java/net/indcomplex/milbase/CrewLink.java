/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.command.CommandConsoleBE;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CrewLink {
    private CrewLink() {}
    /** A center a little apart from the one the crew works at still counts as theirs. */
    static final int NEAR = 48;

    public record Seat(BlockPos at, Direction facing, CrewRole role, boolean sit) {
        public Seat(BlockPos at, Direction facing, CrewRole role) { this(at, facing, role, true); }
    }
    public interface Seats {
        /** Free and taken seats of this center, loaded chunks only, in a fixed order. */
        List<Seat> of(ServerLevel lv, BlockPos center);
    }
    /** Set once by the control center side. Without it people stand beside the console. */
    public static Seats seats = (lv, center) -> List.of();

    public interface Centers {
        /** The main console of this site, loaded chunks only, or null. */
        BlockPos of(ServerLevel lv, GuardSites.Site site);
    }
    /** Who says which console is the main one. */
    public static Centers centers = CrewLink::console;

    public static boolean crewOnDuty(ServerLevel lv, BlockPos center) { return onDuty(lv, center, CrewRole.RADAR) > 0 && onDuty(lv, center, CrewRole.BATTERY) > 0; }

    /** "" = Automatic is allowed, else who is missing, as a sentence. */
    public static String missing(ServerLevel lv, BlockPos center) {
        if (!MilBase.on()) return "Hired crews are switched off on this server.";
        boolean radar = onDuty(lv, center, CrewRole.RADAR) > 0, battery = onDuty(lv, center, CrewRole.BATTERY) > 0;
        return radar && battery ? "" : (radar ? "No battery operator is" : battery ? "No radar operator is" : "No radar operator and no battery operator are") + " at work.";
    }
    public static Map<BlockPos, java.util.UUID> watch(ServerLevel lv) {
        Map<BlockPos, java.util.UUID> out = new HashMap<>();
        if (MilBase.on()) for (CrewMember m : CrewMember.LOADED) if (m.role() == CrewRole.OFFICER && m.level() == lv && m.onDuty() && m.center() != null) out.put(m.center(), m.ownerId());
        return out;
    }

    /** People of this role in their seats, paid and in loaded chunks. */
    public static int onDuty(ServerLevel lv, BlockPos center, CrewRole role) {
        if (!MilBase.on()) return 0;
        int n = 0;
        for (CrewMember m : CrewMember.LOADED) if (m.role() == role && serves(m, lv, center)) n++;
        return n;
    }
    public static boolean radarCrew(ServerLevel lv, String holder) {
        if (MilBase.on() && !holder.isEmpty()) for (CrewMember m : CrewMember.LOADED)
            if (m.role() == CrewRole.RADAR && m.level() == lv && m.onDuty() && m.center() != null && holder.equals(net.indcomplex.airdef.AirDefServer.holder(lv, m.center()))) return true;
        return false;
    }
    private static boolean serves(CrewMember m, ServerLevel lv, BlockPos center) {
        if (m.level() != lv || !m.onDuty() || m.center() == null) return false;
        return m.center().equals(center) || m.center().distSqr(center) <= NEAR * NEAR && GuardSites.owns(lv, center, m.ownerId());
    }

    /** Ticks between a confirmed track and an automatic launch: 100, less 15 for each operator after the first two (3 at most), less 25 with a watch officer. */
    public static int reactionTicks(ServerLevel lv, BlockPos center) {
        int more = Math.max(0, Math.min(3, onDuty(lv, center, CrewRole.RADAR) + onDuty(lv, center, CrewRole.BATTERY) - 2));
        return 100 - 15 * more - (onDuty(lv, center, CrewRole.OFFICER) > 0 ? 25 : 0);
    }

    public static boolean tell(ServerLevel lv, BlockPos center, String key, String text) {
        if (MilBase.on()) for (CrewMember m : CrewMember.LOADED) if (m.role() == CrewRole.OFFICER && serves(m, lv, center)) return m.report(key, text, 1200);
        return false;
    }

    // ------------------------------------------------------------------ which console
    private record Found(long at, BlockPos center) {}
    private static final Map<String, Found> CACHE = new HashMap<>();
    public static void forget() { CACHE.clear(); }

    public static BlockPos center(ServerLevel lv, GuardSites.Site site) {
        long now = lv.getGameTime();
        Found f = CACHE.get(site.key());
        if (f == null || now < f.at || now - f.at >= 100) {
            if (CACHE.size() > 500) CACHE.clear();
            CACHE.put(site.key(), f = new Found(now, centers.of(lv, site)));
        }
        return f.center;
    }
    /** The command console in the control center building, else in a command post, else the lowest one. Walks only block entities of loaded chunks. */
    private static BlockPos console(ServerLevel lv, GuardSites.Site site) {
        BlockPos best = null;
        int bestRank = 9;
        for (Claim c : site.land()) for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
            var chunk = lv.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (var e : chunk.getBlockEntities().entrySet()) {
                if (!(e.getValue() instanceof CommandConsoleBE) || !site.contains(e.getKey())) continue;
                int rank = rank(lv, e.getKey());
                if (best == null || rank < bestRank || rank == bestRank && e.getKey().compareTo(best) < 0) { best = e.getKey().immutable(); bestRank = rank; }
            }
        }
        return best;
    }
    /** 0 = in or at the control center hall, 1 = a Security Office, 2 = elsewhere. */
    public static int rank(ServerLevel lv, BlockPos p) {
        int out = 2;
        for (ConstructData.Site s : ConstructData.get(lv).sites.values()) {
            if (s.wall || !s.done) continue;
            int far = Math.max(Math.abs(s.cx - p.getX()), Math.abs(s.cz - p.getZ()));
            if (s.what.equals("command_center_hall") && far <= 24) return 0;
            if (s.what.equals("command_post") && (far <= 8 || p.getX() >= s.x0b && p.getX() <= s.x1b && p.getZ() >= s.z0b && p.getZ() <= s.z1b)) out = 1;
        }
        return out;
    }
}
