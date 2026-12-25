/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** What each console has linked, whether it is locked down and what its guards were doing before. Saved with the world. */
public class CommandData extends SavedData {
    public static final int DOOR = 0, SIREN = 1;
    public static final int MAX_LINKS = 64, MAX_LOG = 30;

    public static final class Link {
        public BlockPos pos;
        public int type;
        public String name;
        Link(BlockPos pos, int type, String name) { this.pos = pos; this.type = type; this.name = name; }
    }

    public static final class Post {
        public ResourceKey<Level> dim;
        public BlockPos pos;
        public boolean locked;
        /** Who held the land when things were linked or locked (Site.holding). When that changes, the lockdown and the links end. */
        public String holding = "";
        /** A partner's lockdown reaches only the shared lot: {x0, z0, x1, z1}. Empty = the whole site. */
        public int[] scope = new int[0];
        /** Lights the lockdown switched on; they go off again when it is lifted. */
        public final List<Long> lights = new ArrayList<>();
        public final List<Link> links = new ArrayList<>();
        /** guard entity id -> {order, post, route} from before the lockdown. */
        public final Map<UUID, CompoundTag> guards = new LinkedHashMap<>();
        public final List<String> log = new ArrayList<>();

        public Link link(BlockPos p) { for (Link l : links) if (l.pos.equals(p)) return l; return null; }
        public void log(long gameTime, String what) {
            long t = gameTime + 6000;
            log.add(0, "Day " + (t / 24000 + 1) + ", " + String.format(Locale.ROOT, "%02d:%02d", t / 1000 % 24, t % 1000 * 60 / 1000) + "  " + what);
            while (log.size() > MAX_LOG) log.remove(log.size() - 1);
        }
    }

    public final Map<String, Post> posts = new LinkedHashMap<>();

    private static String key(ResourceKey<Level> dim, BlockPos p) { return dim.location() + "@" + p.asLong(); }

    public static CommandData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CommandData::new, CommandData::load), "indcomplex_command");
    }
    public Post find(Level lv, BlockPos console) { return posts.get(key(lv.dimension(), console)); }
    public Post post(Level lv, BlockPos console) {
        return posts.computeIfAbsent(key(lv.dimension(), console), k -> {
            Post p = new Post(); p.dim = lv.dimension(); p.pos = console.immutable(); setDirty(); return p;
        });
    }
    public void remove(Post p) { posts.remove(key(p.dim, p.pos)); setDirty(); }

    static CommandData load(CompoundTag tag, HolderLookup.Provider reg) {
        CommandData d = new CommandData();
        for (Tag x : tag.getList("posts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Post p = new Post();
            p.dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(c.getString("dim")));
            p.pos = BlockPos.of(c.getLong("pos"));
            p.locked = c.getBoolean("locked");
            p.holding = c.getString("holding");
            p.scope = c.getIntArray("scope");
            for (long l : c.getLongArray("lights")) p.lights.add(l);
            for (Tag y : c.getList("links", Tag.TAG_COMPOUND)) { CompoundTag l = (CompoundTag) y; p.links.add(new Link(BlockPos.of(l.getLong("p")), l.getInt("t"), l.getString("n"))); }
            for (Tag y : c.getList("guards", Tag.TAG_COMPOUND)) { CompoundTag g = (CompoundTag) y; p.guards.put(g.getUUID("id"), g.getCompound("was")); }
            for (Tag y : c.getList("log", Tag.TAG_STRING)) p.log.add(y.getAsString());
            d.posts.put(key(p.dim, p.pos), p);
        }
        return d;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        for (Post p : posts.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("dim", p.dim.location().toString());
            c.putLong("pos", p.pos.asLong());
            c.putBoolean("locked", p.locked);
            c.putString("holding", p.holding);
            c.putIntArray("scope", p.scope);
            c.putLongArray("lights", p.lights.stream().mapToLong(Long::longValue).toArray());
            ListTag links = new ListTag();
            for (Link l : p.links) { CompoundTag t = new CompoundTag(); t.putLong("p", l.pos.asLong()); t.putInt("t", l.type); t.putString("n", l.name); links.add(t); }
            c.put("links", links);
            ListTag guards = new ListTag();
            p.guards.forEach((id, was) -> { CompoundTag t = new CompoundTag(); t.putUUID("id", id); t.put("was", was); guards.add(t); });
            c.put("guards", guards);
            ListTag log = new ListTag();
            p.log.forEach(s -> log.add(StringTag.valueOf(s)));
            c.put("log", log);
            all.add(c);
        }
        tag.put("posts", all);
        return tag;
    }
}
