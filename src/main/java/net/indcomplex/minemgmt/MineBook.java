/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minemgmt;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

public final class MineBook extends SavedData {
    public static final int KEEP = 0, SELL = 1, DELIVER = 2, MILL = 3;
    public static final long[] LIMITS = {250, 500, 1_000, 2_500, 5_000, 10_000, 25_000};

    public static final class Cfg {
        public String account = "", pad = "";
        /** the mill: which ingots ("" = same metal), where they go, who set it up, and what is still to be sent */
        public String millChoice = "", millName = "";
        public boolean millToMe = true;
        public long millPos;
        public java.util.UUID millBy;
        public final Map<String, Integer> toMill = new LinkedHashMap<>();
        public int mode = KEEP;
        /** item id to its own choice; no entry: as the plot */
        public final Map<String, Integer> items = new LinkedHashMap<>();
        public boolean hasTarget, supply, tools;
        public long target, limit = 1_000, day, spent, lastAt;
        public String targetName = "", told = "", note = "", problem = "";
        /** item id to number: the last load, and what is still to be taken to the facility */
        public final Map<String, Integer> last = new LinkedHashMap<>(), owed = new LinkedHashMap<>();

        public int mode(String item) { return items.getOrDefault(item, mode); }
    }

    public final Map<String, Cfg> plots = new LinkedHashMap<>();

    public static MineBook get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MineBook::new, MineBook::load), "indc_minemgmt");
    }

    /** The choices of a plot; a plot that changed hands starts afresh. */
    public Cfg cfg(String pad, String account) {
        Cfg c = plots.get(pad);
        if (c == null || !c.account.equals(account)) {
            c = new Cfg();
            c.account = account;
            plots.put(pad, c);
            setDirty();
        }
        c.pad = pad;
        return c;
    }

    private static CompoundTag ints(Map<String, Integer> m) {
        CompoundTag t = new CompoundTag();
        m.forEach(t::putInt);
        return t;
    }

    private static void ints(CompoundTag t, Map<String, Integer> m) { for (String k : t.getAllKeys()) m.put(k, t.getInt(k)); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        plots.forEach((pad, c) -> {
            CompoundTag t = new CompoundTag();
            t.putString("acc", c.account); t.putInt("mode", c.mode); t.put("items", ints(c.items));
            t.putBoolean("has", c.hasTarget); t.putLong("target", c.target); t.putString("tname", c.targetName);
            t.putBoolean("supply", c.supply); t.putBoolean("tools", c.tools); t.putLong("limit", c.limit); t.putLong("day", c.day); t.putLong("spent", c.spent);
            t.putLong("lastAt", c.lastAt); t.putString("told", c.told); t.putString("note", c.note); t.putString("problem", c.problem);
            t.put("last", ints(c.last)); t.put("owed", ints(c.owed));
            t.putString("mchoice", c.millChoice); t.putString("mname", c.millName); t.putBoolean("mchest", !c.millToMe); t.putLong("mpos", c.millPos); t.put("tomill", ints(c.toMill));
            if (c.millBy != null) t.putUUID("mby", c.millBy);
            all.put(pad, t);
        });
        tag.put("plots", all);
        return tag;
    }

    public static MineBook load(CompoundTag tag, HolderLookup.Provider reg) {
        MineBook b = new MineBook();
        CompoundTag all = tag.getCompound("plots");
        for (String pad : all.getAllKeys()) {
            CompoundTag t = all.getCompound(pad);
            Cfg c = new Cfg();
            c.account = t.getString("acc"); c.mode = t.getInt("mode"); ints(t.getCompound("items"), c.items);
            c.hasTarget = t.getBoolean("has"); c.target = t.getLong("target"); c.targetName = t.getString("tname");
            c.supply = t.getBoolean("supply"); c.tools = t.getBoolean("tools"); c.limit = t.contains("limit") ? t.getLong("limit") : 1_000; c.day = t.getLong("day"); c.spent = t.getLong("spent");
            c.lastAt = t.getLong("lastAt"); c.told = t.getString("told"); c.note = t.getString("note"); c.problem = t.getString("problem");
            ints(t.getCompound("last"), c.last); ints(t.getCompound("owed"), c.owed);
            c.pad = pad; c.millChoice = t.getString("mchoice"); c.millName = t.getString("mname"); c.millToMe = !t.getBoolean("mchest"); c.millPos = t.getLong("mpos");
            ints(t.getCompound("tomill"), c.toMill);
            if (t.hasUUID("mby")) c.millBy = t.getUUID("mby");
            b.plots.put(pad, c);
        }
        return b;
    }
}
