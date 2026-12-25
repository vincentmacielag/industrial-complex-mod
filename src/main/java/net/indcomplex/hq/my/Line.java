/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq.my;

import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public interface Line {
    /** The four pages, the same for every line, in this order. */
    enum Page {
        JOBS("Jobs"), NEEDS("Needs"), STAFF("Staff"), MONEY("Money");
        public final String label;
        Page(String label) { this.label = label; }
    }

    String id();
    /** The heading over this line's rows. */
    String label();
    /** Its off switch. */
    default boolean on() { return true; }
    /** Does this account run this line at all? */
    boolean runs(ServerPlayer p, String account);
    List<Row> rows(ServerPlayer p, String account, Page page);
    Outcome act(ServerPlayer p, String account, String action, CompoundTag args);
}
