/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.contracts;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * Pay waiting to be sent, and what was sent in the last real hour. Works on the two saved tags it is given, so the
 * self-check can use throwaway ones. owed: {owner: dollars}. window: {owner: [{ms, amt}]}.
 */
final class Ledger {
    private Ledger() {}
    static final long HOUR_MS = 3_600_000L;

    static long owed(CompoundTag owed, String owner) { return owed.getLong(owner); }
    static void add(CompoundTag owed, String owner, long amount) {
        if (amount > 0) owed.putLong(owner, owed.getLong(owner) + amount);
    }
    /** Paid to this owner in the hour before "now". Changes nothing. */
    static long used(CompoundTag window, String owner, long now) {
        long sum = 0;
        for (Tag t : window.getList(owner, Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            if (e.getLong("ms") > now - HOUR_MS) sum += e.getLong("amt");
        }
        return sum;
    }
    /** Takes what may be paid now off the waiting amount and books it in the hour. 0 = nothing to pay yet. */
    static long take(CompoundTag owed, CompoundTag window, String owner, long now, long cap) {
        return take(owed, window, owner, owner, now, cap);
    }
    /** The same, with the hour's limit booked on "person", so one person's companies share it. */
    static long take(CompoundTag owed, CompoundTag window, String owner, String person, long now, long cap) {
        long amount = Math.min(owed.getLong(owner), cap - used(window, person, now));
        if (amount <= 0) return 0;
        ListTag keep = new ListTag();
        for (Tag t : window.getList(person, Tag.TAG_COMPOUND)) if (((CompoundTag) t).getLong("ms") > now - HOUR_MS) keep.add(t);
        CompoundTag e = new CompoundTag();
        e.putLong("ms", now);
        e.putLong("amt", amount);
        keep.add(e);
        window.put(person, keep);
        long rest = owed.getLong(owner) - amount;
        if (rest > 0) owed.putLong(owner, rest); else owed.remove(owner);
        return amount;
    }
}
