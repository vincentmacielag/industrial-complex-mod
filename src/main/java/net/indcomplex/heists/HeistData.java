/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Overworld save data: every NPC-site guard post (for respawn) and the heist sites already built. */
public final class HeistData extends SavedData {
    public static final class Post {
        public BlockPos pos; public String post, site; public UUID guard; public long missingSince = -1;
    }
    public record Site(String kind, String nation, String name, BlockPos pos, net.minecraft.world.level.levelgen.structure.BoundingBox box) {}

    public final List<Post> posts = new ArrayList<>();
    public final List<Site> sites = new ArrayList<>();
    public final Set<String> keys = new HashSet<>();
    public final Map<Long, Long> restock = new HashMap<>();

    public static HeistData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(HeistData::new, HeistData::load, null), "indc_heists");
    }

    public Post find(UUID g) { for (Post p : posts) if (g.equals(p.guard)) return p; return null; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Post p : posts) {
            CompoundTag c = new CompoundTag();
            c.putLong("pos", p.pos.asLong()); c.putString("post", p.post); c.putString("site", p.site == null ? "" : p.site);
            if (p.guard != null) c.putUUID("guard", p.guard);
            c.putLong("missing", p.missingSince);
            l.add(c);
        }
        tag.put("posts", l);
        ListTag s = new ListTag();
        for (Site x : sites) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", x.kind()); c.putString("nation", x.nation()); c.putString("name", x.name()); c.putLong("pos", x.pos().asLong());
            c.putIntArray("box", new int[]{x.box().minX(), x.box().minY(), x.box().minZ(), x.box().maxX(), x.box().maxY(), x.box().maxZ()});
            s.add(c);
        }
        tag.put("sites", s);
        ListTag k = new ListTag();
        for (String x : keys) { CompoundTag c = new CompoundTag(); c.putString("k", x); k.add(c); }
        tag.put("keys", k);
        ListTag rs = new ListTag();
        for (var e : restock.entrySet()) { CompoundTag c = new CompoundTag(); c.putLong("p", e.getKey()); c.putLong("t", e.getValue()); rs.add(c); }
        tag.put("restock", rs);
        return tag;
    }

    public static HeistData load(CompoundTag tag, HolderLookup.Provider reg) {
        HeistData d = new HeistData();
        int dropped = 0;
        for (Tag t : tag.getList("posts", 10)) {
            CompoundTag c = (CompoundTag) t;
            Post p = new Post();
            p.pos = BlockPos.of(c.getLong("pos")); p.post = c.getString("post"); p.site = c.getString("site");
            if (c.hasUUID("guard")) p.guard = c.getUUID("guard");
            p.missingSince = c.getLong("missing");
            if (net.indcomplex.security.LooseGuards.LOOSE.contains(p.post)) { dropped++; continue; }
            d.posts.add(p);
        }
        if (dropped > 0) { d.setDirty(); net.indcomplex.IndComplex.LOG.info("guards: dropped {} saved posts that belong to trucks, trains, ships or gang sites, {} real posts stay", dropped, d.posts.size()); }
        for (Tag t : tag.getList("sites", 10)) {
            CompoundTag c = (CompoundTag) t;
            int[] b = c.getIntArray("box");
            d.sites.add(new Site(c.getString("kind"), c.getString("nation"), c.getString("name"), BlockPos.of(c.getLong("pos")), b.length == 6 ? new net.minecraft.world.level.levelgen.structure.BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5]) : new net.minecraft.world.level.levelgen.structure.BoundingBox(BlockPos.of(c.getLong("pos")))));
        }
        for (Tag t : tag.getList("keys", 10)) d.keys.add(((CompoundTag) t).getString("k"));
        for (Tag t : tag.getList("restock", 10)) { CompoundTag c = (CompoundTag) t; d.restock.put(c.getLong("p"), c.getLong("t")); }
        return d;
    }
}
