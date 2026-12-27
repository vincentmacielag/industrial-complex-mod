/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.moon2.Kinds;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceApi;
import net.indcomplex.space.SpaceData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

public final class Mission {
    private Mission() {}
    public static final String SAT = "sat", CREW = "crew", FLY = "fly";
    private static final String BAG = "mountplan";

    private static CompoundTag plan(SpaceData d, BlockPos mount, String owner) {
        CompoundTag t = d.bag(BAG).getCompound(Long.toString(mount.asLong()));
        return t.getString("owner").equals(owner) ? t : new CompoundTag();
    }
    private static void put(SpaceData d, BlockPos mount, String owner, String key, String value) {
        CompoundTag t = plan(d, mount, owner).copy();
        t.putString("owner", owner);
        t.putString(key, value);
        d.bag(BAG).put(Long.toString(mount.asLong()), t);
        d.changed();
    }
    /** The rocket picked for an empty mount, "" if none yet. */
    static String type(SpaceData d, BlockPos mount, String owner) { return plan(d, mount, owner).getString("type"); }
    static void setType(SpaceData d, BlockPos mount, String owner, String type) { put(d, mount, owner, "type", type); }
    /** The choice made on the mount screen, "" if none. */
    public static String chosen(SpaceData d, BlockPos mount, String owner) { return plan(d, mount, owner).getString("mission"); }
    static void choose(SpaceData d, BlockPos mount, String owner, String mission) { put(d, mount, owner, "mission", mission); }

    /** A job was accepted: every mount of this owner flies it again, whatever was chosen there before. */
    public static void jobTaken(SpaceData d, String owner) {
        for (SiteRec r : d.pieces())
            if (r.piece().equals("launch_mount") && r.owner().equals(owner) && !chosen(d, r.pos(), owner).isEmpty()) choose(d, r.pos(), owner, "");
    }

    static boolean crewKind(String kind) { return Kinds.crew(kind); }

    /** What the mount is set to, the accepted job included; "" when nothing says so. */
    public static String of(MinecraftServer s, SpaceData d, BlockPos mount, String owner) {
        String m = chosen(d, mount, owner);
        if (!m.isEmpty()) return m;
        CompoundTag job = SpaceApi.money.accepted(s, owner);
        String kind = job.getString("kind");
        return job.isEmpty() || Kinds.stack(kind) || Kinds.MOON_CARGO.equals(kind) ? "" : crewKind(kind) ? CREW : SAT;
    }

    /** Does a Heron with this choice fly this accepted job? A job it does not fly stays open. */
    public static boolean flies(String chosen, CompoundTag job) {
        if (job.isEmpty() || Kinds.stack(job.getString("kind")) || Kinds.moon(job.getString("kind"))) return false;
        return switch (chosen) {
            case FLY -> false;
            case CREW -> Kinds.CREW_ORBIT.equals(job.getString("kind"));
            case SAT -> !Kinds.CREW_ORBIT.equals(job.getString("kind"));
            default -> true;
        };
    }

    /** "" or why this Heron must not go yet: a crew flight without its capsule would earn nothing. */
    static String problem(MinecraftServer s, SpaceData d, BlockPos mount, String owner) {
        if (s == null || !net.indcomplex.space.crew.Trip.on()) return "";
        String m = chosen(d, mount, owner);
        boolean crew = m.equals(CREW) || m.isEmpty() && Kinds.CREW_ORBIT.equals(SpaceApi.money.accepted(s, owner).getString("kind"));
        if (!crew || net.indcomplex.moon2.Capsules.fitted(s, mount, owner)) return "";
        return net.indcomplex.space.crew.MountCrew.gantry(s, mount, owner) == null
                ? "This is a crew flight and there is no Crew Gantry within 48 blocks of the mount: place one and fit a Crew Capsule."
                : "This is a crew flight and no Crew Capsule is fitted: add one under Parts, or choose another mission.";
    }
}
