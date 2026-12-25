/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.core;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 040 paths2: "/indc check saves": every record of the mod in use on this server is written, read back and written again; both must be the same. Changes nothing. */
public final class SaveCheck {
    private SaveCheck() {}

    public static void run(Checks.Report r) throws Exception {
        Field f = net.minecraft.world.level.storage.DimensionDataStorage.class.getDeclaredField("cache");
        f.setAccessible(true);
        int seen = 0, unread = 0;
        String names = "";
        for (ServerLevel lv : r.server.getAllLevels()) for (var e : new TreeMap<>((Map<?, ?>) f.get(lv.getDataStorage())).entrySet()) {
            if (!(e.getValue() instanceof SavedData d) || !d.getClass().getName().startsWith("net.indcomplex.")) continue;
            Method load = loader(d.getClass());
            if (load == null) { unread++; names += e.getKey() + " "; continue; }
            CompoundTag one = d.save(new CompoundTag(), lv.registryAccess());
            Object back = load.getParameterCount() == 1 ? load.invoke(null, one.copy()) : load.invoke(null, one.copy(), lv.registryAccess());
            CompoundTag two = ((SavedData) back).save(new CompoundTag(), lv.registryAccess());
            String diff = diff("", one, two);
            r.check("saved and read back the same: " + e.getKey(), diff == null, "" + diff);
            seen++;
        }
        r.check("records were compared", seen > 20, seen + " compared, not readable here: " + unread + " " + names);
        r.done();
    }

    private static Method loader(Class<?> c) {
        for (Method m : c.getDeclaredMethods()) {
            Class<?>[] in = m.getParameterTypes();
            if (!Modifier.isStatic(m.getModifiers()) || !c.isAssignableFrom(m.getReturnType()) || in.length < 1 || in.length > 2 || in[0] != CompoundTag.class
                    || in.length == 2 && in[1] != HolderLookup.Provider.class) continue;
            m.setAccessible(true);
            return m;
        }
        return null;
    }

    private static boolean empty(Tag t) {
        return t instanceof net.minecraft.nbt.CollectionTag<?> c && c.isEmpty() || t instanceof CompoundTag n && n.isEmpty();
    }

    /** the first place where they differ, or null; the order inside a list does not count (sets and maps are written as lists) */
    static String diff(String at, Tag a, Tag b) {
        if (a == null && empty(b) || b == null && empty(a)) return null;   // an empty list is not written on every path, nothing is lost
        if (a == null || b == null) return at + ": " + (a == null ? "new after loading" : "lost");
        if (a.equals(b)) return null;
        if (a instanceof CompoundTag x && b instanceof CompoundTag y) {
            var keys = new java.util.TreeSet<>(x.getAllKeys());
            keys.addAll(y.getAllKeys());
            for (String k : keys) { String d = diff(at + "/" + k, x.get(k), y.get(k)); if (d != null) return d; }
            return null;
        }
        if (a instanceof ListTag x && b instanceof ListTag y && x.size() == y.size()) {
            List<String> l = new ArrayList<>(), m = new ArrayList<>();
            for (Tag t : x) l.add(t.toString());
            for (Tag t : y) m.add(t.toString());
            l.sort(null); m.sort(null);
            if (l.equals(m)) return null;
            for (int i = 0; i < x.size(); i++) { String d = diff(at + "[" + i + "]", x.get(i), y.get(i)); if (d != null) return d; }
        }
        if (a instanceof net.minecraft.nbt.LongArrayTag x && b instanceof net.minecraft.nbt.LongArrayTag y) {
            long[] l = x.getAsLongArray().clone(), m = y.getAsLongArray().clone();
            java.util.Arrays.sort(l); java.util.Arrays.sort(m);
            if (java.util.Arrays.equals(l, m)) return null;
        }
        String s = a.toString(), t = b.toString();
        return at + ": " + s.substring(0, Math.min(60, s.length())) + " -> " + t.substring(0, Math.min(60, t.length()));
    }
}
