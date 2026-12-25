/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.guide;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Per player: finished guide steps (and a few latches starting with "_"), who got the welcome line, who opened the guide. */
public final class GuideData extends SavedData {
    public final Map<UUID, Set<String>> done = new HashMap<>();
    public final Set<UUID> welcomed = new HashSet<>();
    public final Set<UUID> opened = new HashSet<>();

    public static GuideData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(GuideData::new, GuideData::load, null), "indc_guide");
    }
    public Set<String> of(UUID id) { return done.computeIfAbsent(id, k -> new HashSet<>()); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag d = new CompoundTag();
        for (var e : done.entrySet()) { ListTag l = new ListTag(); for (String s : e.getValue()) l.add(StringTag.valueOf(s)); d.put(e.getKey().toString(), l); }
        t.put("done", d);
        t.put("welcomed", ids(welcomed));
        t.put("opened", ids(opened));
        return t;
    }
    private static ListTag ids(Set<UUID> s) { ListTag l = new ListTag(); for (UUID u : s) l.add(StringTag.valueOf(u.toString())); return l; }

    public static GuideData load(CompoundTag t, HolderLookup.Provider reg) {
        GuideData g = new GuideData();
        CompoundTag d = t.getCompound("done");
        for (String k : d.getAllKeys()) {
            try { Set<String> s = new HashSet<>(); for (Tag x : d.getList(k, Tag.TAG_STRING)) s.add(x.getAsString()); g.done.put(UUID.fromString(k), s); } catch (IllegalArgumentException ignored) { }
        }
        for (Tag x : t.getList("welcomed", Tag.TAG_STRING)) try { g.welcomed.add(UUID.fromString(x.getAsString())); } catch (IllegalArgumentException ignored) { }
        for (Tag x : t.getList("opened", Tag.TAG_STRING)) try { g.opened.add(UUID.fromString(x.getAsString())); } catch (IllegalArgumentException ignored) { }
        return g;
    }
}
