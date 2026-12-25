/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import net.minecraft.nbt.CompoundTag;

public record Parcel(int claimId, String nation, LandSize size, boolean coast, long boughtAt) {
    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("claim", claimId); t.putString("nation", nation); t.putString("size", size.name()); t.putBoolean("coast", coast); t.putLong("boughtAt", boughtAt);
        return t;
    }
    public static Parcel load(CompoundTag t) {
        LandSize s = LandSize.S;
        for (LandSize v : LandSize.values()) if (v.name().equals(t.getString("size"))) s = v;
        return new Parcel(t.getInt("claim"), t.getString("nation"), s, t.getBoolean("coast"), t.getLong("boughtAt"));
    }
}
