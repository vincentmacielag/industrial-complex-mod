/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public class ConstructData extends SavedData {
    /** One ordered structure; a running job while !done, afterwards the record used for upgrades and gates. */
    public static final class Site {
        public int id;
        public UUID owner;
        public String firm = "", what = "";
        public boolean wall, done;
        public int cleaning;
        public final java.util.Map<Long, Integer> evened = new java.util.HashMap<>();   // columns (y 0) it filled higher than the plain slope, and how high
        public boolean tidied;                  // the ground round it was levelled to its floor
        public int tier, style, rot, cx, cz, floorY;
        public int x1, z1, x2, z2;              // wall ends
        public BlockPos gateAt;
        public long paid;
        public String payer;
        public Site carry;                      // an upgrade: the finished record it replaces, back again when the job is stopped
        public List<Map.Entry<BlockPos, BlockState>> record;   // what stands when it is done
        /** ordered block changes; once done only the solid blocks that belong to the structure */
        public final List<BlockPos> pos = new ArrayList<>();
        public final List<BlockState> state = new ArrayList<>();
        public int next, elapsed, duration;
        public final List<BlockPos> scaffold = new ArrayList<>();
        public boolean care;
        public final it.unimi.dsi.fastutil.longs.LongOpenHashSet yes = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        public final List<UUID> crew = new ArrayList<>();
        public final List<BlockPos> gate = new ArrayList<>();
        public final List<BlockState> gateState = new ArrayList<>();
        public final Set<BlockPos> gateOpen = new HashSet<>();   // cells currently cleared
        public final Map<String, BlockPos> marks = new LinkedHashMap<>();
        public final Map<Long, Integer> grounds = new HashMap<>();
        public int x0b, z0b, x1b, z1b;          // footprint
        public int progress() { return done ? 100 : pos.isEmpty() ? 0 : Math.min(99, next * 100 / pos.size()); }
    }

    public int nextId = 1;
    public final Map<Integer, Site> sites = new LinkedHashMap<>();

    public static ConstructData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(ConstructData::new, ConstructData::load), "indcomplex_construct");
    }

    static long[] longs(Collection<BlockPos> l) { return l.stream().mapToLong(BlockPos::asLong).toArray(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextId", nextId);
        ListTag all = new ListTag();
        for (Site s : sites.values()) all.add(saveSite(s));
        t.put("sites", all);
        return t;
    }

    private static CompoundTag saveSite(Site s) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", s.id); c.putUUID("owner", s.owner); c.putString("firm", s.firm); c.putString("what", s.what);
            c.putBoolean("wall", s.wall); c.putBoolean("done", s.done);
            c.putIntArray("n", new int[]{s.tier, s.style, s.rot, s.cx, s.cz, s.floorY, s.x1, s.z1, s.x2, s.z2, s.next, s.elapsed, s.duration, s.x0b, s.z0b, s.x1b, s.z1b});
            if (s.gateAt != null) c.putLong("gateAt", s.gateAt.asLong());
            c.putLong("paid", s.paid);
            if (s.cleaning != 0) c.putInt("cleaning", s.cleaning);
            if (s.tidied) c.putBoolean("tidied", true);
            if (s.care && !s.done) c.putBoolean("care", true);
            if (!s.yes.isEmpty() && !s.done) c.putLongArray("yes", s.yes.toLongArray());
            if (!s.evened.isEmpty()) c.putLongArray("evened", s.evened.entrySet().stream().mapToLong(e -> BlockPos.asLong(BlockPos.getX(e.getKey()), e.getValue(), BlockPos.getZ(e.getKey()))).toArray());
            if (s.payer != null) c.putString("payer", s.payer);
            if (s.carry != null) c.put("carry", saveSite(s.carry));
            Map<BlockState, Integer> pal = new LinkedHashMap<>();
            int[] st = new int[s.state.size()], gs = new int[s.gateState.size()];
            for (int i = 0; i < st.length; i++) st[i] = pal.computeIfAbsent(s.state.get(i), k -> pal.size());
            for (int i = 0; i < gs.length; i++) gs[i] = pal.computeIfAbsent(s.gateState.get(i), k -> pal.size());
            if (s.record != null) {
                int[] rs = new int[s.record.size()];
                for (int i = 0; i < rs.length; i++) rs[i] = pal.computeIfAbsent(s.record.get(i).getValue(), k -> pal.size());
                c.putLongArray("rec", s.record.stream().mapToLong(e -> e.getKey().asLong()).toArray()); c.putIntArray("recst", rs);
            }
            ListTag pl = new ListTag(); for (BlockState b : pal.keySet()) pl.add(NbtUtils.writeBlockState(b));
            c.put("pal", pl);
            c.putLongArray("pos", longs(s.pos)); c.putIntArray("st", st);
            c.putLongArray("gate", longs(s.gate)); c.putIntArray("gst", gs);
            c.putLongArray("open", longs(s.gateOpen));
            c.putLongArray("scaf", longs(s.scaffold));
            ListTag cr = new ListTag(); for (UUID u : s.crew) cr.add(NbtUtils.createUUID(u)); c.put("crew", cr);
            CompoundTag mk = new CompoundTag(); s.marks.forEach((k, v) -> mk.putLong(k, v.asLong())); c.put("marks", mk);
            long[] gk = new long[s.grounds.size()]; int[] gv = new int[gk.length]; int i = 0;
            for (var e : s.grounds.entrySet()) { gk[i] = e.getKey(); gv[i++] = e.getValue(); }
            c.putLongArray("gk", gk); c.putIntArray("gv", gv);
            return c;
    }

    static ConstructData load(CompoundTag t, HolderLookup.Provider reg) {
        ConstructData d = new ConstructData();
        d.nextId = Math.max(1, t.getInt("nextId"));
        for (Tag x : t.getList("sites", Tag.TAG_COMPOUND)) { Site s = loadSite((CompoundTag) x); d.sites.put(s.id, s); }
        return d;
    }

    private static Site loadSite(CompoundTag c) {
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            Site s = new Site();
            s.id = c.getInt("id"); s.owner = c.getUUID("owner"); s.firm = c.getString("firm"); s.what = c.getString("what");
            s.wall = c.getBoolean("wall"); s.done = c.getBoolean("done");
            int[] n = c.getIntArray("n");
            s.tier = n[0]; s.style = n[1]; s.rot = n[2]; s.cx = n[3]; s.cz = n[4]; s.floorY = n[5]; s.x1 = n[6]; s.z1 = n[7]; s.x2 = n[8]; s.z2 = n[9];
            s.next = n[10]; s.elapsed = n[11]; s.duration = n[12]; s.x0b = n[13]; s.z0b = n[14]; s.x1b = n[15]; s.z1b = n[16];
            if (c.contains("gateAt")) s.gateAt = BlockPos.of(c.getLong("gateAt"));
            s.paid = c.getLong("paid");
            s.cleaning = c.getInt("cleaning"); s.tidied = c.getBoolean("tidied");
            s.care = c.getBoolean("care");
            for (long q : c.getLongArray("yes")) s.yes.add(q);
            for (long q : c.getLongArray("evened")) s.evened.put(BlockPos.asLong(BlockPos.getX(q), 0, BlockPos.getZ(q)), BlockPos.getY(q));
            if (c.contains("payer")) s.payer = c.getString("payer");
            if (c.contains("carry")) s.carry = loadSite(c.getCompound("carry"));
            List<BlockState> pal = new ArrayList<>();
            for (Tag p : c.getList("pal", Tag.TAG_COMPOUND)) pal.add(NbtUtils.readBlockState(blocks, (CompoundTag) p));
            if (c.contains("rec")) {
                long[] rp = c.getLongArray("rec"); int[] rs = c.getIntArray("recst");
                s.record = new ArrayList<>();
                for (int i = 0; i < rp.length; i++) s.record.add(Map.entry(BlockPos.of(rp[i]), pal.get(rs[i])));
            }
            for (long l : c.getLongArray("pos")) s.pos.add(BlockPos.of(l));
            for (int i : c.getIntArray("st")) s.state.add(pal.get(i));
            for (long l : c.getLongArray("gate")) s.gate.add(BlockPos.of(l));
            for (int i : c.getIntArray("gst")) s.gateState.add(pal.get(i));
            for (long l : c.getLongArray("open")) s.gateOpen.add(BlockPos.of(l));
            for (long l : c.getLongArray("scaf")) s.scaffold.add(BlockPos.of(l));
            for (Tag u : c.getList("crew", Tag.TAG_INT_ARRAY)) s.crew.add(NbtUtils.loadUUID(u));
            CompoundTag mk = c.getCompound("marks"); for (String k : mk.getAllKeys()) s.marks.put(k, BlockPos.of(mk.getLong(k)));
            long[] gk = c.getLongArray("gk"); int[] gv = c.getIntArray("gv");
            for (int i = 0; i < gk.length; i++) s.grounds.put(gk[i], gv[i]);
            return s;
    }
}
