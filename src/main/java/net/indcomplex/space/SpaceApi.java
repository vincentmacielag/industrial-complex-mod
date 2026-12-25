/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class SpaceApi {
    private SpaceApi() {}

    /** MONEY. Offer tag: {id:int, customer, kind, vehicle, fee, pay, sat (item id of YOUR satellite to supply, "" = theirs), supply (text), state}. */
    public interface Money {
        default ListTag offers(ServerPlayer p, String owner) { return new ListTag(); }
        /** "" = accepted, else one sentence why not. */
        default String accept(ServerPlayer p, String owner, int offerId) { return "Government jobs are not open yet."; }
        /** The accepted offer, or an empty tag. */
        default CompoundTag accepted(MinecraftServer s, String owner) { return new CompoundTag(); }
        /** For the countdown screen: {pay, cap, used, held, lines: list of strings}. */
        default CompoundTag quote(MinecraftServer s, String owner) { return new CompoundTag(); }
    }

    /** SIM. Every method returns "" for ok, else one plain sentence saying what is missing and how to get it. */
    public interface Launch {
        /** Is the vehicle on this mount good to go? Changes nothing. */
        default String poll(ServerPlayer p, BlockPos mount) { return "Launching is not built into this version yet."; }
        /** Start the countdown. */
        default String go(ServerPlayer p, BlockPos mount) { return poll(p, mount); }
        /** Stop a countdown (only before ignition; nothing is lost). */
        default String abort(ServerPlayer p, BlockPos mount) { return "There is no countdown to stop."; }
        /** Engine test site: burn the chosen vehicle's engines at "at" (a Flight with profile static_fire, mountPos = at). */
        default String testFire(ServerPlayer p, java.util.UUID vehicle, BlockPos at) { return "Test firing is not built into this version yet."; }
        /** For the mount and countdown screens: {lines: list of strings, t: ticks since ignition, running: boolean}. */
        default CompoundTag status(MinecraftServer s, BlockPos mount) { return new CompoundTag(); }
    }

    public static volatile Money money = new Money() {};
    public static volatile Launch launch = new Launch() {};
}
