/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.launch;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LaunchData extends SavedData {
    /** ids = spots of the order's own buildings; yard/yardIds = turbines for a power yard that already stands. paid = bought, nothing left to charge. */
    record Plan(List<String> ids, int yard, List<String> yardIds) {}
    final Map<Integer, Plan> plans = new HashMap<>();

    static LaunchData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(LaunchData::new, LaunchData::load), "indcomplex_launch_plans");
    }
    private static ListTag list(List<String> l) { ListTag t = new ListTag(); for (String s : l) t.add(StringTag.valueOf(s)); return t; }
    private static List<String> list(ListTag t) { List<String> l = new ArrayList<>(); for (Tag s : t) l.add(s.getAsString()); return l; }

    static LaunchData load(CompoundTag t, HolderLookup.Provider reg) {
        LaunchData d = new LaunchData();
        for (Tag x : t.getList("plans", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            d.plans.put(c.getInt("order"), new Plan(list(c.getList("ids", Tag.TAG_STRING)), c.getInt("yard"), list(c.getList("yardIds", Tag.TAG_STRING))));
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        plans.forEach((id, p) -> {
            CompoundTag c = new CompoundTag();
            c.putInt("order", id); c.put("ids", list(p.ids)); c.putInt("yard", p.yard); c.put("yardIds", list(p.yardIds));
            all.add(c);
        });
        t.put("plans", all);
        return t;
    }
}
