/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Overworld save data: forced (dev) deposits, and the gas stations / NPC oil fields already built. */
public final class OilData extends SavedData {
    public record Site(String kind, String nation, String name, int x, int y, int z, BoundingBox box) {}
    public final List<OilField.Deposit> forced = new ArrayList<>();
    public void addForced(OilField.Deposit d) { forced.add(d); setDirty(); }
    public final List<Site> sites = new ArrayList<>();
    public final Set<String> keys = new HashSet<>();
    public final List<net.minecraft.core.BlockPos> signs = new ArrayList<>();

    public static OilData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OilData::new, OilData::load, null), "indc_oil");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag f = new ListTag();
        for (OilField.Deposit d : forced) { CompoundTag c = new CompoundTag(); c.putInt("x", d.x()); c.putInt("z", d.z()); c.putInt("r", d.r()); c.putDouble("p", d.peak()); f.add(c); }
        tag.put("forced", f);
        ListTag s = new ListTag();
        for (Site x : sites) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", x.kind()); c.putString("nation", x.nation()); c.putString("name", x.name());
            c.putIntArray("pos", new int[]{x.x(), x.y(), x.z()});
            c.putIntArray("box", new int[]{x.box().minX(), x.box().minY(), x.box().minZ(), x.box().maxX(), x.box().maxY(), x.box().maxZ()});
            s.add(c);
        }
        tag.put("sites", s);
        ListTag k = new ListTag();
        for (String x : keys) { CompoundTag c = new CompoundTag(); c.putString("k", x); k.add(c); }
        tag.put("keys", k);
        tag.putLongArray("signs", signs.stream().mapToLong(net.minecraft.core.BlockPos::asLong).toArray());
        return tag;
    }

    public static OilData load(CompoundTag tag, HolderLookup.Provider reg) {
        OilData d = new OilData();
        for (Tag t : tag.getList("forced", 10)) { CompoundTag c = (CompoundTag) t; d.forced.add(new OilField.Deposit(c.getInt("x"), c.getInt("z"), c.getInt("r"), c.getDouble("p"))); }
        for (Tag t : tag.getList("sites", 10)) {
            CompoundTag c = (CompoundTag) t;
            int[] p = c.getIntArray("pos"), b = c.getIntArray("box");
            if (p.length < 3 || b.length < 6) continue;
            d.sites.add(new Site(c.getString("kind"), c.getString("nation"), c.getString("name"), p[0], p[1], p[2], new BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5])));
        }
        for (Tag t : tag.getList("keys", 10)) d.keys.add(((CompoundTag) t).getString("k"));
        for (long l : tag.getLongArray("signs")) d.signs.add(net.minecraft.core.BlockPos.of(l));
        return d;
    }
}
