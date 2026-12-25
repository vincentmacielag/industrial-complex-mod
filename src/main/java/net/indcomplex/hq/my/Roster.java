/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class Roster {
    private Roster() {}

    public interface Api {
        default int count(MinecraftServer s, String account, StaffRole role) { return 0; }
        /** Null = done, else the reason in plain words. */
        default String hire(ServerPlayer p, String account, StaffRole role) { return "Staff are not available."; }
        default String fire(ServerPlayer p, String account, StaffRole role) { return "Staff are not available."; }
        /** An online player who may act for the account (owner first, else a partner). Staff work only while this is not null. */
        default ServerPlayer boss(MinecraftServer s, String account) { return null; }
        /** A purchase by staff: inside the owner's daily spending limit and paid by the account. False = nothing was taken. */
        default boolean spend(MinecraftServer s, String account, long amount, String why) { return false; }
        /** Commission or crew share out of a job's pay, booked when the job pays. Not limited; takes at most what is there. */
        default void share(MinecraftServer s, String account, long amount, String why) {}
    }

    public static volatile Api api = new Api() {};
}
