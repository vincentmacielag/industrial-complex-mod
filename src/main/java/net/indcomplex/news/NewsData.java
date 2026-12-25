/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.news;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** The world news feed: the last ~300 stories, plus how far each player has read. */
public final class NewsData extends SavedData {
    public static final class Story {
        public int id;
        public String kind = "town", headline = "", detail = "", nation = "", players = "", key = "";
        public long time, amount;
        public int color = 0xFFFFFFFF;
        public boolean hasPos, big;
        public int x, y, z;

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putInt("id", id); c.putString("kind", kind); c.putString("h", headline); c.putString("d", detail);
            c.putString("nat", nation); c.putString("pl", players); c.putString("key", key);
            c.putLong("t", time); c.putLong("amt", amount); c.putInt("col", color);
            c.putBoolean("pos", hasPos); c.putBoolean("big", big);
            c.putInt("x", x); c.putInt("y", y); c.putInt("z", z);
            return c;
        }
        static Story load(CompoundTag c) {
            Story s = new Story();
            s.id = c.getInt("id"); s.kind = c.getString("kind"); s.headline = c.getString("h"); s.detail = c.getString("d");
            s.nation = c.getString("nat"); s.players = c.getString("pl"); s.key = c.getString("key");
            s.time = c.getLong("t"); s.amount = c.getLong("amt"); s.color = c.getInt("col");
            s.hasPos = c.getBoolean("pos"); s.big = c.getBoolean("big");
            s.x = c.getInt("x"); s.y = c.getInt("y"); s.z = c.getInt("z");
            return s;
        }
    }

    /** Newest last. */
    public final List<Story> stories = new ArrayList<>();
    public final Map<UUID, Integer> seen = new HashMap<>();
    public int nextId = 1;

    public static NewsData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(NewsData::new, NewsData::load, null), "indc_news");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Story s : stories) l.add(s.save());
        tag.put("stories", l);
        ListTag sn = new ListTag();
        for (var e : seen.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("u", e.getKey()); c.putInt("i", e.getValue()); sn.add(c); }
        tag.put("seen", sn);
        tag.putInt("next", nextId);
        return tag;
    }
    public static NewsData load(CompoundTag tag, HolderLookup.Provider reg) {
        NewsData d = new NewsData();
        for (Tag t : tag.getList("stories", Tag.TAG_COMPOUND)) d.stories.add(Story.load((CompoundTag) t));
        for (Tag t : tag.getList("seen", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; d.seen.put(c.getUUID("u"), c.getInt("i")); }
        d.nextId = Math.max(1, tag.getInt("next"));
        return d;
    }
}
