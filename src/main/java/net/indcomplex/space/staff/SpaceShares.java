/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.staff;

import net.indcomplex.core.Lanes;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.space.SpaceData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

public final class SpaceShares {
    private SpaceShares() {}
    static final int CREW_PERCENT = 20, MANAGER_PERCENT = 10;
    /** Marks on the accepted job. */
    static final String CREWED = "crewed", BY_MANAGER = "mgr";

    static long cut(long fee, boolean crewed, boolean manager) {
        return fee * ((crewed ? CREW_PERCENT : 0) + (manager ? MANAGER_PERCENT : 0)) / 100;
    }

    public static long of(MinecraftServer s, String account, CompoundTag job) {
        return !Lanes.on("manage") ? 0 : cut(job.getLong("fee"), job.getBoolean(CREWED)
                || !job.getBoolean("self") && !SpaceCrew.ownFlight(job) && SpaceCrew.works(s, account), job.getBoolean(BY_MANAGER));
    }

    /** job = the settled offer. */
    public static void book(SpaceData d, String owner, CompoundTag job) {
        long n = cut(job.getLong("fee"), job.getBoolean(CREWED), job.getBoolean(BY_MANAGER));
        if (n <= 0 || !Lanes.on("manage")) return;
        CompoundTag bag = SpaceCrew.bag(d, "share");
        bag.putLong(owner, bag.getLong(owner) + n);
        d.changed();
    }

    /** How much of what is due goes with this payment; left = pay still waiting after it. */
    static long part(long due, long amount, long left) {
        if (due <= 0 || amount <= 0) return 0;
        return left <= 0 ? due : Math.min(due, (long) ((double) due * amount / (amount + left)));
    }

    public static void release(MinecraftServer s, SpaceData d, String owner, long amount, long left) {
        CompoundTag bag = SpaceCrew.bag(d, "share");
        long due = bag.getLong(owner), now = part(due, amount, left);
        if (now <= 0 || !Lanes.on("manage")) return;
        if (due == now) bag.remove(owner); else bag.putLong(owner, due - now);
        d.changed();
        Roster.api.share(s, owner, now, "Launch crew share");
    }

    public static void rename(SpaceData d, String from, String to) {
        CompoundTag bag = SpaceCrew.bag(d, "share");
        if (!bag.contains(from)) return;
        bag.putLong(to, bag.getLong(to) + bag.getLong(from));
        bag.remove(from);
        d.changed();
    }
}
