/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Persistent state: built boxes, one-shot flags. */
public final class TownData extends SavedData {
    public final List<int[]> boxes = new ArrayList<>();
    public final Set<String> flags = new HashSet<>();
    public final List<Long> bars = new ArrayList<>();
    public final List<CompoundTag> dead = new ArrayList<>();
    public void addBar(net.minecraft.core.BlockPos p) { bars.add(p.asLong()); setDirty(); }

    public static TownData get(ServerLevel lv) {
        return lv.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TownData::new, TownData::load, null), "indc_townlife");
    }
    public void addBox(BoundingBox b) { boxes.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()}); setDirty(); }
    public boolean overlaps(BoundingBox b) { for (int[] r : boxes) if (r[0] <= b.maxX() && r[2] >= b.minX() && r[1] <= b.maxZ() && r[3] >= b.minZ()) return true; return false; }
    public boolean flag(String f) { return flags.contains(f); }
    public void setFlag(String f) { if (flags.add(f)) setDirty(); }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (int[] r : boxes) { CompoundTag c = new CompoundTag(); c.putIntArray("r", r); l.add(c); }
        tag.put("boxes", l);
        tag.putLongArray("bars", bars.stream().mapToLong(i -> i).toArray());
        ListTag dl = new ListTag(); dl.addAll(dead); tag.put("dead", dl);
        ListTag f = new ListTag(); for (String s : flags) f.add(StringTag.valueOf(s)); tag.put("flags", f);
        return tag;
    }
    public static TownData load(CompoundTag tag, HolderLookup.Provider reg) {
        TownData d = new TownData();
        for (long b : tag.getLongArray("bars")) d.bars.add(b);
        for (Tag t : tag.getList("dead", 10)) d.dead.add((CompoundTag) t);
        for (Tag t : tag.getList("boxes", 10)) d.boxes.add(((CompoundTag) t).getIntArray("r"));
        for (Tag t : tag.getList("flags", 8)) d.flags.add(t.getAsString());
        return d;
    }
}
