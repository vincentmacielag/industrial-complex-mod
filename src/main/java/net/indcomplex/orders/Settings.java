/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** One owner's order settings (the shop computer screen edits them). Overworld positions; null = pick one by itself. */
public final class Settings {
    public String shipMethod = "";     // "" = cheapest that arrives in time
    public boolean buyMissing, pauseAll;
    public BlockPos crate, dock;

    public Settings copy() {
        Settings s = new Settings();
        s.shipMethod = shipMethod; s.buyMissing = buyMissing; s.pauseAll = pauseAll; s.crate = crate; s.dock = dock;
        return s;
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("ship", shipMethod); t.putBoolean("buy", buyMissing); t.putBoolean("pause", pauseAll);
        if (crate != null) t.putLong("crate", crate.asLong());
        if (dock != null) t.putLong("dock", dock.asLong());
        return t;
    }

    static Settings load(CompoundTag t) {
        Settings s = new Settings();
        s.shipMethod = t.getString("ship"); s.buyMissing = t.getBoolean("buy"); s.pauseAll = t.getBoolean("pause");
        s.crate = t.contains("crate") ? BlockPos.of(t.getLong("crate")) : null;
        s.dock = t.contains("dock") ? BlockPos.of(t.getLong("dock")) : null;
        return s;
    }
}
