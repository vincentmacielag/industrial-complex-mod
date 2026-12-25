/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Which railway line runs a player's locomotive. One per line. */
public final class LocoData extends SavedData {
    /** paint = a dye id or -1 for the maker's crimson; title = the name painted on its side */
    public record Owned(UUID owner, String name, int paint, String title) {
        public Owned(UUID owner, String name) { this(owner, name, -1, ""); }
    }
    final Map<Integer, Owned> lines = new HashMap<>();

    public static LocoData get(ServerLevel lv) {
        return lv.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(LocoData::new, LocoData::load, null), "indc_bigrides_loco");
    }
    public Owned owner(int line) { return lines.get(line); }
    void put(int line, UUID owner, String name) { lines.put(line, new Owned(owner, name)); setDirty(); }
    void set(int line, Owned o) { lines.put(line, o); setDirty(); }
    void remove(int line) { if (lines.remove(line) != null) setDirty(); }

    static LocoData load(CompoundTag t, HolderLookup.Provider r) {
        LocoData d = new LocoData();
        for (Tag x : t.getList("lines", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (c.hasUUID("owner")) d.lines.put(c.getInt("line"), new Owned(c.getUUID("owner"), c.getString("name"),
                    c.contains("paint") ? c.getInt("paint") : -1, c.getString("title")));
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        lines.forEach((line, o) -> {
            CompoundTag c = new CompoundTag(); c.putInt("line", line); c.putUUID("owner", o.owner()); c.putString("name", o.name());
            c.putInt("paint", o.paint()); c.putString("title", o.title()); l.add(c);
        });
        t.put("lines", l);
        return t;
    }
}
