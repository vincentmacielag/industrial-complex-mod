/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import net.minecraft.core.Direction;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class PlotDistricts {
    private PlotDistricts() {}

    static final int M = 10;          // OLD terrain blend ring around the district (kept for Blend.enabled == false)
    static final int MB = 48;         // r7-blend: the Blend ring may be this wide (it grows with the height difference, see world/Blend.java)
    record P(String kind, int x0, int z0, int x1, int z1, int sx, int sz) {}
    record D(String id, String nation, String name, int cx, int cz, int[] area, int y, int[] road, int[] walk, int[] entry, int[] conn, List<P> plots,
             List<int[]> conns, int[][] prof, List<int[]> oldConns, int[][] oldProf) {
        D old() { return new D(id, nation, name, cx, cz, area, y, road, walk, entry, oldConns.get(0), plots, oldConns, oldProf, null, null); }
    }
    private static List<D> all;
    private static final Map<String, List<Long>> CHUNKS = new HashMap<>();

    /** Each district's area and access road (core/Planned). */
    public static List<int[]> plannedFootprints() {
        List<int[]> out = new ArrayList<>();
        for (D d : load()) { out.add(d.area()); out.addAll(d.conns()); }
        return out;
    }

    static List<D> load() {
        if (all != null) return all;
        List<D> out = new ArrayList<>();
        try (InputStream in = PlotDistricts.class.getResourceAsStream("/data/indcomplex/plot_districts.json")) {
            if (in != null) {
                JsonArray a = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
                for (JsonElement e : a) {
                    JsonObject o = e.getAsJsonObject();
                    List<P> ps = new ArrayList<>();
                    for (JsonElement pe : o.getAsJsonArray("plots")) {
                        JsonObject p = pe.getAsJsonObject();
                        int[] r = ints(p.getAsJsonArray("r")), s = ints(p.getAsJsonArray("sign"));
                        ps.add(new P(p.get("kind").getAsString(), r[0], r[1], r[2], r[3], s[0], s[1]));
                    }
                    out.add(new D(o.get("id").getAsString(), o.get("nation").getAsString(), o.get("name").getAsString(), o.get("cx").getAsInt(), o.get("cz").getAsInt(),
                            ints(o.getAsJsonArray("area")), o.get("y").getAsInt(), ints(o.getAsJsonArray("road")), ints(o.getAsJsonArray("walk")),
                            ints(o.getAsJsonArray("entry")), ints(o.getAsJsonArray("conn")), ps, conns(o), prof(o, "prof"),
                            o.has("old_conns") ? rects(o.getAsJsonArray("old_conns")) : null, prof(o, "old_prof")));
                }
            }
        } catch (Exception ex) { IndComplex.LOG.warn("plot districts: load failed", ex); }
        return all = out;
    }
    private static List<int[]> conns(JsonObject o) {
        List<int[]> l = new ArrayList<>();
        if (o.has("conns")) return rects(o.getAsJsonArray("conns"));
        l.add(ints(o.getAsJsonArray("conn")));
        return l;
    }
    private static List<int[]> rects(JsonArray a) {
        List<int[]> l = new ArrayList<>();
        for (JsonElement e : a) l.add(ints(e.getAsJsonArray()));
        return l;
    }
    private static int[][] prof(JsonObject o, String key) {
        if (!o.has(key)) return null;
        JsonArray a = o.getAsJsonArray(key); int[][] r = new int[a.size()][];
        for (int i = 0; i < r.length; i++) r[i] = ints(a.get(i).getAsJsonArray());
        return r;
    }
    private static int[] ints(JsonArray a) { int[] r = new int[a.size()]; for (int i = 0; i < r.length; i++) r[i] = a.get(i).getAsInt(); return r; }
    private static boolean in(int[] r, int x, int z) { return x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3]; }

    /** Price: Industrial Park rates per square block (complex 900k/3072, factory 110k/1280, workshop 30k/672, warehouse 60) x nation, to $500. */
    static long price(String nation, P p) {
        return LotPrice.of(nation, p.kind(), (p.x1() - p.x0() + 1) * (p.z1() - p.z0() + 1), LotPrice.LAND);
    }

    private static boolean registered(PropertyData pd, D d) {
        String k = d.id() + "_p";
        for (Claim c : pd.exts) if (c.key.startsWith(k)) return true;
        return false;
    }
    private static boolean overlaps(Claim c, int x0, int z0, int x1, int z1) { return c.x0 <= x1 && c.x1 >= x0 && c.z0 <= z1 && c.z1 >= z0; }

    /** Somebody already owns land where the district would go: leave the district out (checked once, before it is first registered). */
    private static boolean blocked(PropertyData pd, D d) {
        int[] a = d.area();
        List<Claim> cs = new ArrayList<>(pd.deeds); cs.addAll(pd.lots.values());
        for (Claim q : pd.exts) if (q.owner != null) cs.add(q);
        for (Claim q : cs) {
            if (overlaps(q, a[0] - M, a[1] - M, a[2] + M, a[3] + M)) return true;
            for (int[] c : d.conns()) if (overlaps(q, c[0], c[1], c[2], c[3])) return true;
        }
        return false;
    }

    /** Called once ~10 s after the server starts (from CityLots.tick). Re-registering keeps owners and refreshes prices. */
    public static void registerAll(MinecraftServer server) {
        try {
            if (!net.indcomplex.map.NationMap.mapMode) return;
            ServerLevel ow = server.overworld();
            PropertyData pd = PropertyData.get(ow);
            int made = 0, districts = 0, skipped = 0;
            for (D raw : load()) {
                D d = placed(Data.get(ow), raw);
                if (!registered(pd, d) && blocked(pd, d)) { skipped++; IndComplex.LOG.info("plot districts: {} overlaps owned land, left out", d.id()); continue; }
                districts++;
                int k = 0;
                for (P p : d.plots()) {
                    String id = d.id() + "_p" + (k++);
                    Data data = Data.get(ow);   // left out or stopped: not offered
                    if ((data.out.contains(id) || data.stopped.contains(d.id())) && pd.exts.stream().noneMatch(q -> q.key.equals(id) && q.owner != null)) continue;
                    boolean isNew = pd.exts.stream().noneMatch(q -> q.key.equals(id));
                    offer(ow, pd, d, p, id);
                    if (isNew) made++;
                }
            }
            IndComplex.LOG.info("plot districts: {} districts, {} new lots, {} left out", districts, made, skipped);
            NationFactory.tick(server);
        } catch (Exception e) { IndComplex.LOG.warn("plot districts: register failed", e); }
    }

    private static void offer(ServerLevel ow, PropertyData pd, D d, P p, String id) {
        boolean isNew = pd.exts.stream().noneMatch(q -> q.key.equals(id));
        PropertyExt.register(ow, id, new BlockPos(p.x0(), d.y() - 4, p.z0()), new BlockPos(p.x1(), d.y() + 40, p.z1()), p.kind(), pd.exts.stream().filter(q -> q.key.equals(id) && q.owner != null).map(q -> q.price).findFirst().orElse(NationFactory.standing(ow, id) ? NationFactory.finished(d.nation(), p.kind(), id, (p.x1() - p.x0() + 1) * (p.z1() - p.z0() + 1)) : price(d.nation(), p)), d.nation());
        if (isNew) for (Claim q : pd.exts) if (q.key.equals(id)) { q.signPos = new BlockPos(p.sx(), d.y() + 1, p.sz()).asLong(); q.presetSign = true; pd.setDirty(); }
    }

    // ---- lots that moved off something standing ----

    static D placed(ServerLevel ow, D d) { return d == null ? null : placed(Data.get(ow), d); }
    /** The district as this world has it: moved lots sit at their new place and area and street are drawn out to them. */
    private static D placed(Data data, D d) {
        int[] way = data.detour.get(d.id());
        if (data.moved.isEmpty() && way == null) return d;
        List<P> ps = new ArrayList<>(d.plots());
        int[] a = d.area().clone(), r = d.road().clone(), w = d.walk().clone();
        boolean any = false;
        for (int k = 0; k < ps.size(); k++) {
            int[] m = data.moved.get(d.id() + "_p" + k);
            if (m == null) continue;
            any = true;
            ps.set(k, new P(ps.get(k).kind(), m[0], m[1], m[2], m[3], m[4], m[5]));
            a = new int[]{Math.min(a[0], m[0]), Math.min(a[1], m[1]), Math.max(a[2], m[2]), Math.max(a[3], m[3])};
        }
        if (!any && way == null) return d;
        if (any) { int i = longX(d.road()) ? 0 : 1; r[i] = w[i] = a[i]; r[i + 2] = w[i + 2] = a[i + 2]; }
        List<int[]> conns = new ArrayList<>(d.conns());
        if (way != null) for (int i = 0; i + 3 < way.length; i += 4) conns.add(new int[]{way[i], way[i + 1], way[i + 2], way[i + 3]});
        return new D(d.id(), d.nation(), d.name(), d.cx(), d.cz(), a, d.y(), r, w, d.entry(), d.conn(), ps, conns, d.prof(), d.oldConns(), d.oldProf());
    }

    /** Moves one left out lot a call to free ground at either end of its district. True when none is waiting. */
    private static boolean moveOut(ServerLevel ow, Data data, D d) {
        for (int k = 0; k < d.plots().size(); k++) {
            String id = d.id() + "_p" + k;
            if (!data.out.contains(id) || data.moved.containsKey(id) || data.noRoom.contains(id)) continue;
            obstacles(ow, d);
            long t0 = System.nanoTime();
            int[] to = slot(ow, d, k);
            if (to == WAIT) return false;
            IndComplex.LOG.info("plot districts: {} plot {} slot search {} ms, district centre {} {}", d.id(), k, (System.nanoTime() - t0) / 1_000_000, d.cx(), d.cz());
            if (to == null) { data.noRoom.add(id); IndComplex.LOG.warn("plot districts: {} plot {} stays out, no free ground next to the district", d.id(), k); continue; }
            boolean laid = !untouched(data, d);
            data.moved.put(id, to); data.out.remove(id); data.owed.remove(id); data.setDirty();
            D n = placed(data, d);
            offer(ow, PropertyData.get(ow), n, n.plots().get(k), id);
            IndComplex.LOG.info("plot districts: {} plot {} moved to {} {} .. {} {}", d.id(), k, to[0], to[1], to[2], to[3]);
            if (laid) {   // the new strip: chunks already passed are laid here, the rest as the district goes on
                Set<Long> done = data.done.computeIfAbsent(d.id(), x -> new HashSet<>());
                if (data.complete.remove(d.id())) done.addAll(chunks(d));
                obstacles(ow, n);
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
                int[] A = n.area();
                for (int x = A[0]; x <= A[2]; x++) for (int z = A[1]; z <= A[3]; z++)
                    if (!in(d.area(), x, z) && done.contains(ChunkPos.asLong(x >> 4, z >> 4))) column(ow, n, x, z, ChunkGate.sea(ow), m);
            }
            return false;
        }
        return true;
    }

    private static final int[] WAIT = new int[0];
    /** {x0, z0, x1, z1, sign x, sign z} of free ground for plot k beyond one end of the district, its side of the street first; the street
     *  up to it has to be free too. WAIT while that ground is not loaded, null when there is none within reach. */
    private static int[] slot(ServerLevel ow, D d, int k) {
        P p = d.plots().get(k);
        int[] A = d.area(), w = d.walk();
        boolean lx = longX(d.road());
        int i = lx ? 0 : 1, j = 1 - i;   // i = along the street, j = across
        int[] own = {p.x0(), p.z0(), p.x1(), p.z1()}, sign = {p.sx(), p.sz()};
        int len = own[i + 2] - own[i] + 1, mid = d.road()[j] + d.road()[j + 2];
        for (int far = 4; far <= 200; far += 8) for (int end = 0; end < 2; end++) for (int side = 0; side < 2; side++) {
            int[] c = new int[4];
            c[i] = end == 0 ? A[i + 2] + far : A[i] - far - len + 1;
            c[i + 2] = c[i] + len - 1;
            c[j] = side == 0 ? own[j] : mid - own[j + 2];
            c[j + 2] = side == 0 ? own[j + 2] : mid - own[j];
            int[] st = new int[4];
            st[i] = end == 0 ? A[i + 2] + 1 : c[i]; st[i + 2] = end == 0 ? c[i + 2] : A[i] - 1;
            st[j] = w[j]; st[j + 2] = w[j + 2];
            int[] all = st.clone();   // the district levels its whole width out to the new lot: nobody's land may lie there
            all[j] = A[j]; all[j + 2] = A[j + 2];
            if (taken(ow, d, k, c) || taken(ow, d, k, st) || held(ow, d, all)) continue;
            if (!ChunkGate.ready(ow, Math.min(c[0], all[0]) - 16, Math.min(c[1], all[1]) - 16, Math.max(c[2], all[2]) + 16, Math.max(c[3], all[3]) + 16)) return WAIT;
            if (!free(ow, d, st) || !free(ow, d, c) || standing(ow, d, all)) continue;   // nothing built in the whole width either
            int[] s = sign.clone();
            s[i] = c[i] + sign[i] - own[i];
            s[j] = side == 0 ? sign[j] : mid - sign[j];
            return new int[]{c[0], c[1], c[2], c[3], s[0], s[1]};
        }
        return null;
    }
    /** somebody's: a station, compound, city building, owned or offered land, another district, the city itself, another lot of this one */
    private static boolean taken(ServerLevel ow, D d, int k, int[] r) {
        if (held(ow, d, r)) return true;
        for (int q = 0; q < d.plots().size(); q++) { P p = d.plots().get(q); if (q != k && meets(r, new int[]{p.x0(), p.z0(), p.x1(), p.z1()}, 2)) return true; }
        for (D o : load()) if (!o.id().equals(d.id()) && meets(r, o.area(), M)) return true;
        return meets(r, new int[]{d.cx() - 104, d.cz() - 104, d.cx() + 104, d.cz() + 104}, 0);
    }
    private static boolean held(ServerLevel ow, D d, int[] r) {
        for (List<int[]> l : List.of(SITES, OTHERS)) for (int[] b : l) if (meets(r, b, 0)) return true;
        PropertyData pd = PropertyData.get(ow);
        List<Claim> cs = new ArrayList<>(pd.deeds); cs.addAll(pd.lots.values()); cs.addAll(pd.exts);
        for (Claim q : cs) if ((q.owner != null || q.key == null || !q.key.startsWith(d.id() + "_p")) && overlaps(q, r[0], r[1], r[2], r[3])) return true;
        return false;
    }
    private static boolean meets(int[] a, int[] b, int gap) { return a[0] <= b[2] + gap && a[2] >= b[0] - gap && a[1] <= b[3] + gap && a[3] >= b[1] - gap; }
    /** natural ground near the district's height with nothing built on it */
    private static boolean free(ServerLevel ow, D d, int[] r) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) {
            int g = ground(ow, x, z, ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, m);
            if (g == Integer.MIN_VALUE || Math.abs(g - d.y()) > 12 || !natural(ow.getBlockState(m.set(x, g, z)))) return false;
            if (ow.getFluidState(m.set(x, g + 1, z)).is(FluidTags.WATER)) return false;
            if (net.indcomplex.aviation.AirCheck.foreign(ow, x, z, Math.max(ow.getMinBuildHeight(), Math.min(d.y() - 4, g - 4)), (s, at) -> false) != null) return false;
        }
        return true;
    }

    /** something built in this box, whatever height its ground is */
    private static boolean standing(ServerLevel ow, D d, int[] r) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++) {
            int g = ground(ow, x, z, ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, m);
            int floor = g == Integer.MIN_VALUE ? d.y() - 4 : Math.min(d.y() - 4, g - 4);
            if (net.indcomplex.aviation.AirCheck.foreign(ow, x, z, Math.max(ow.getMinBuildHeight(), floor), (s, at) -> false) != null) return true;
        }
        return false;
    }

    // ---- round what stands across the access road ----

    /** Where the drawn road no longer gets from its far end to the district's street (3 wide), a 7 wide way round is looked for and kept.
     *  It keeps off offered and owned lots, stations, compounds, city buildings and everything built. True when nothing is waiting. */
    private static boolean detour(ServerLevel ow, Data data, D d) {
        if (d.prof() == null || data.detour.containsKey(d.id()) || data.noRoom.contains(d.id())) return true;
        int[] e = d.prof()[d.prof().length - 1], b = d.road().clone();
        for (int[] c : d.conns()) b = new int[]{Math.min(b[0], c[0]), Math.min(b[1], c[1]), Math.max(b[2], c[2]), Math.max(b[3], c[3])};
        b = new int[]{b[0] - 24, b[1] - 24, b[2] + 24, b[3] + 24};
        if (!ChunkGate.ready(ow, b[0] - 4, b[1] - 4, b[2] + 4, b[3] + 4)) return false;
        obstacles(ow, d);
        Map<Long, Boolean> seen = new HashMap<>();
        long t0 = System.nanoTime();
        boolean open = path(ow, data, d, e, b, 1, true, seen) != null;
        List<int[]> cells = open ? null : path(ow, data, d, e, b, 3, false, seen);
        IndComplex.LOG.info("plot districts: {} road search {} ms, from {} {}", d.id(), (System.nanoTime() - t0) / 1_000_000, e[0], e[1]);
        if (open) return true;
        if (cells == null) { data.noRoom.add(d.id()); IndComplex.LOG.warn("plot districts: {} no way round to its road; the road ends before what stands there", d.id()); return true; }
        List<int[]> rects = new ArrayList<>();
        for (int i = 0; i < cells.size(); ) {
            int[] from = cells.get(i);
            int j = i;
            while (j + 1 < cells.size() && (cells.get(j + 1)[0] == from[0] || cells.get(j + 1)[1] == from[1])) j++;
            int[] to = cells.get(j);
            rects.add(new int[]{Math.min(from[0], to[0]) - 3, Math.min(from[1], to[1]) - 3, Math.max(from[0], to[0]) + 3, Math.max(from[1], to[1]) + 3});
            i = j + 1;
        }
        int[] flat = new int[rects.size() * 4];
        for (int i = 0; i < rects.size(); i++) System.arraycopy(rects.get(i), 0, flat, i * 4, 4);
        boolean laid = !untouched(data, d);
        data.detour.put(d.id(), flat); data.setDirty();
        IndComplex.LOG.info("plot districts: {} access road goes round, {} pieces from {} {}", d.id(), rects.size(), cells.get(0)[0], cells.get(0)[1]);
        if (laid) {
            D n = placed(data, d);
            Set<Long> done = data.done.computeIfAbsent(d.id(), x -> new HashSet<>());
            if (data.complete.remove(d.id())) done.addAll(chunks(d));
            obstacles(ow, n);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int[] r : rects) for (int x = r[0]; x <= r[2]; x++) for (int z = r[1]; z <= r[3]; z++)
                if (done.contains(ChunkPos.asLong(x >> 4, z >> 4))) column(ow, n, x, z, ChunkGate.sea(ow), m);
        }
        return true;
    }
    /** Cells from the far end of the access road to the district's street, or null. half = clear blocks each side; drawn = only over the road as drawn. */
    private static List<int[]> path(ServerLevel ow, Data data, D d, int[] end, int[] b, int half, boolean drawn, Map<Long, Boolean> seen) {
        ArrayDeque<int[]> q = new ArrayDeque<>();
        Map<Long, int[]> back = new HashMap<>();
        for (int x = end[0] - 2; x <= end[0] + 2; x++) for (int z = end[1] - 2; z <= end[1] + 2; z++)
            if (wayOpen(ow, data, d, x, z, half, drawn, seen)) { back.put(ChunkPos.asLong(x, z), null); q.add(new int[]{x, z}); }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (in(d.road(), c[0], c[1])) {
                List<int[]> out = new ArrayList<>();
                for (int[] at = c; at != null; at = back.get(ChunkPos.asLong(at[0], at[1]))) out.add(at);
                Collections.reverse(out);
                return out;
            }
            for (int[] n : new int[][]{{c[0] + 1, c[1]}, {c[0] - 1, c[1]}, {c[0], c[1] + 1}, {c[0], c[1] - 1}}) {
                long key = ChunkPos.asLong(n[0], n[1]);
                if (!in(b, n[0], n[1]) || back.containsKey(key) || !wayOpen(ow, data, d, n[0], n[1], half, drawn, seen)) continue;
                back.put(key, c); q.add(n);
            }
        }
        return null;
    }
    private static boolean wayOpen(ServerLevel ow, Data data, D d, int x, int z, int half, boolean drawn, Map<Long, Boolean> seen) {
        if (drawn && !inConns(d, x, z) && !in(d.road(), x, z) && !in(d.walk(), x, z) && !in(d.entry(), x, z)) return false;
        for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) {
            int px = x + dx, pz = z + dz;
            if (!seen.computeIfAbsent(ChunkPos.asLong(px, pz), k -> clearColumn(ow, data, d, px, pz))) return false;
        }
        return true;
    }
    private static boolean clearColumn(ServerLevel ow, Data data, D d, int x, int z) {
        if (any(SITES.subList(OUT.size(), SITES.size()), x, z) || any(OTHERS, x, z)) return false;   // the first entries are the left out plots
        for (int k = 0; k < d.plots().size(); k++) { P p = d.plots().get(k); if (x >= p.x0() && x <= p.x1() && z >= p.z0() && z <= p.z1() && !data.out.contains(d.id() + "_p" + k)) return false; }
        int[] end = d.prof()[d.prof().length - 1];   // the road it was drawn to is in its own way there
        if (Math.abs(x - end[0]) <= 24 && Math.abs(z - end[1]) <= 24 && net.indcomplex.aviation.AirCheck.roadColumn(ow, x, z)) return true;
        int floor = Math.max(ow.getMinBuildHeight(), ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 8);
        return net.indcomplex.aviation.AirCheck.foreign(ow, x, z, floor, (s, at) -> paved(s) || s.is(Property.FOR_SALE_SIGN.get())) == null;
    }

    // ---- which road line this world has ----

    /** A world that already has the old access road whole keeps it (nothing is laid twice, no second road). Any other world gets the new
     *  line; chunks it had already done get only the road columns the old line never covered. A road that runs into a police station's lot
     *  is never whole (it ends in the yard), so that world gets the new line too, also when the district was finished or had chosen the
     *  old one. Saved; once a world has the new line it stays. */
    private static D line(ServerLevel ow, D d) { return placed(Data.get(ow), ownLine(ow, d)); }
    private static D ownLine(ServerLevel ow, D d) {
        if (d.oldConns() == null) return d;
        Data data = Data.get(ow);
        Boolean old = data.oldLine.get(d.id());
        if (old != null && !old) return d;
        boolean cut = DEAD_OLD.contains(d.id()) || throughStation(ow, d.oldConns());
        if (old != null && !cut) return d.old();
        boolean complete = data.complete.contains(d.id());
        Set<Long> done = data.done.getOrDefault(d.id(), Set.of());
        boolean keep = !cut && (complete || done.containsAll(connChunks(d.oldConns())));
        data.oldLine.put(d.id(), keep);
        if (!keep) {
            Set<Long> again = connChunks(d.conns());
            if (!complete) again.retainAll(done);
            if (!again.isEmpty()) data.redo.put(d.id(), again);
        }
        data.setDirty();
        IndComplex.LOG.info("plot districts: {} {}", d.id(), keep ? "keeps the old access road line" : cut ? "old access road runs into a police station or a compound, the new line is used" : "uses the new access road line");
        return keep ? d.old() : d;
    }
    private static final Set<String> DEAD_OLD = Set.of("tarnfell_capital_1_ind");   // the first line ended behind a military fence
    private static boolean throughStation(ServerLevel ow, List<int[]> conns) {
        for (var l : net.indcomplex.law.Stations.lots(ow))
            for (int[] c : conns) if (c[0] <= l.box().maxX() && c[2] >= l.box().minX() && c[1] <= l.box().maxZ() && c[3] >= l.box().minZ()) return true;
        return false;
    }
    private static Set<Long> connChunks(List<int[]> conns) {
        Set<Long> s = new LinkedHashSet<>();
        for (int[] c : conns) for (int x = c[0] >> 4; x <= c[2] >> 4; x++) for (int z = c[1] >> 4; z <= c[3] >> 4; z++) s.add(ChunkPos.asLong(x, z));
        return s;
    }

    // ---- what a district never touches ----

    private static final List<int[]> SITES = new ArrayList<>(), OTHERS = new ArrayList<>();   // {x0, z0, x1, z1}
    private static final Set<Integer> OUT = new HashSet<>();   // plots of the district in hand that are left out

    /** SITES (police station lots, military compounds) are left alone everywhere; OTHERS (city buildings, owned land) by the access road. */
    private static void obstacles(ServerLevel ow, D d) {
        SITES.clear(); OTHERS.clear(); OUT.clear();
        Data data = Data.get(ow);
        for (int k = 0; k < d.plots().size(); k++) if (data.out.contains(d.id() + "_p" + k)) { P p = d.plots().get(k); OUT.add(k); SITES.add(new int[]{p.x0(), p.z0(), p.x1(), p.z1()}); }
        for (var l : net.indcomplex.law.Stations.lots(ow)) SITES.add(new int[]{l.box().minX() - 1, l.box().minZ() - 1, l.box().maxX() + 1, l.box().maxZ() + 1});
        for (var s : net.indcomplex.military.MilData.get(ow).sites) {
            int rx = s.w / 2 + 4, rz = s.d / 2 + 4;
            SITES.add(new int[]{s.center.getX() - rx, s.center.getZ() - rz, s.center.getX() + rx, s.center.getZ() + rz});
        }
        OTHERS.addAll(net.indcomplex.townlife.TownData.get(ow).boxes);
        PropertyData pd = PropertyData.get(ow);
        List<Claim> cs = new ArrayList<>(pd.deeds); cs.addAll(pd.lots.values()); cs.addAll(pd.exts);
        for (Claim q : cs) if (q.owner != null) OTHERS.add(new int[]{q.x0, q.z0, q.x1, q.z1});
    }
    private static boolean any(List<int[]> l, int x, int z) { for (int[] r : l) if (in(r, x, z)) return true; return false; }

    /** True when the column holds something that is neither ground, plants nor the district's own work (as factions/Roads.built does). */
    private static boolean built(ServerLevel ow, int x, int z, int from, int to, BlockPos.MutableBlockPos m) {
        for (int y = from; y <= to; y++) {
            BlockState s = ow.getBlockState(m.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || natural(s) || net.indcomplex.townlife.Builder.natural(s) || net.indcomplex.townlife.Builder.passable(s)) continue;
            if (paved(s) || s.is(Property.FOR_SALE_SIGN.get())) continue;
            if (s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.POINTED_DRIPSTONE)
                    || s.is(Blocks.LILY_PAD)) continue;
            return true;
        }
        return false;
    }

    // ---- the airports' check: the district stops only where it would really change something that is not the generator's or its own ----

    /** Looked at before anything is laid. A district with ground laid, or re-levelled by an operator, is never stopped or thinned out. */
    private static boolean untouched(Data data, D d) {
        return !data.complete.contains(d.id()) && data.done.getOrDefault(d.id(), Set.of()).isEmpty() && !data.rebuild.contains(d.id());
    }

    /** The chunks holding ground a district lays. */
    private static ArrayDeque<Long> todo(D d) {
        Set<Long> s = connChunks(d.conns());
        int[] a = d.area();
        for (int x = a[0] >> 4; x <= a[2] >> 4; x++) for (int z = a[1] >> 4; z <= a[3] >> 4; z++) s.add(ChunkPos.asLong(x, z));
        return new ArrayDeque<>(s);
    }

    /** The whole look at once (operator paths). False when the district is stopped or a chunk is not there yet. */
    private static boolean passed(ServerLevel ow, D d) {
        Data data = Data.get(ow);
        if (data.stopped.contains(d.id())) return false;
        if (data.passed.contains(d.id())) return true;
        if (untouched(data, d) || data.relook.contains(d.id())) {
            ArrayDeque<Long> todo = todo(d);
            boolean ok = true;
            for (long c : todo) ok &= ChunkGate.ready(ow, ChunkPos.getX(c) * 16 - 16, ChunkPos.getZ(c) * 16 - 16, ChunkPos.getX(c) * 16 + 31, ChunkPos.getZ(c) * 16 + 31);
            if (!ok) return false;
            for (long c : todo) check(ow, d, ChunkPos.getX(c), ChunkPos.getZ(c));
            if (!moveOut(ow, data, d) || !detour(ow, data, d) || !anyLeft(data, d)) return false;
        }
        data.passed.add(d.id()); data.relook.remove(d.id()); data.setDirty();
        return true;
    }

    private static void look(ServerLevel ow) {
        Data data = Data.get(ow);
        if (data.looking.isEmpty()) return;
        String id = data.looking.keySet().iterator().next();
        ArrayDeque<Long> todo = data.looking.get(id);
        D raw = null;
        for (D r : load()) if (r.id().equals(id)) raw = r;
        if (raw == null || data.passed.contains(id)) { data.looking.remove(id); return; }
        D d = line(ow, raw);
        long t0 = System.nanoTime();
        for (int i = 0, n = Math.min(12, todo.size()); i < n; i++) {
            long c = todo.poll();
            int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
            // the chunk and its 8 neighbours: a boulder or a wall can cross the edge
            if (!ChunkGate.ready(ow, cx * 16 - 16, cz * 16 - 16, cx * 16 + 31, cz * 16 + 31) || System.nanoTime() - t0 > 6_000_000L) { todo.add(c); continue; }
            check(ow, d, cx, cz);
        }
        if (todo.isEmpty()) {
            if (!moveOut(ow, data, d) || !detour(ow, data, d)) return;
            if (!anyLeft(data, d)) { data.looking.remove(id); return; }
            data.looking.remove(id); data.passed.add(id); data.relook.remove(id); data.setDirty();
            IndComplex.LOG.info("plot districts: {} ground looked at", id);
        }
    }

    /** Goes through the cells one chunk would get written or cleared. Something foreign on a plot (or a station or compound standing on it)
     *  leaves that plot out; on the access road or the common ground only those columns stay as they are. Changes no block. */
    private static void check(ServerLevel ow, D d, int cx, int cz) {
        int[] A = d.area(), end = d.prof() == null ? null : d.prof()[d.prof().length - 1];
        int sea = ChunkGate.sea(ow);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        obstacles(ow, d);
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            boolean inArea = in(A, x, z), road = !inArea && !onPad(d, x, z) && inConns(d, x, z);
            if (!inArea && !road) continue;
            // where the access road meets the road it was drawn to, that road stays as it is
            if (road && end != null && Math.abs(x - end[0]) <= 24 && Math.abs(z - end[1]) <= 24 && net.indcomplex.aviation.AirCheck.roadColumn(ow, x, z)) continue;
            int r = plan(ow, d, x, z, sea, m), k = plot(d, x, z);
            if (r == SITE && k >= 0) { leave(ow, d, k, new BlockPos(x, d.y(), z), "a police station or compound"); continue; }
            BlockPos bad = null;
            if (r == PLANNED) bad = foreign(ow, x, z);
            else if (r == BLOCKED) {   // the road cannot be laid as drawn: unless what is in the way is road already
                int y = inArea ? d.y() : d.prof() == null ? d.y() : d.prof()[near(d, x, z)][2];
                int floor = Math.max(ow.getMinBuildHeight(), Math.min(y - 12, ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 5));
                bad = net.indcomplex.aviation.AirCheck.foreign(ow, x, z, floor, (s, p) -> paved(s) || s.is(Property.FOR_SALE_SIGN.get()));
            }
            if (bad == null) continue;
            String what = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ow.getBlockState(bad).getBlock()).toString();
            if (k < 0 && bad.getY() == d.y() + 1) for (int i = 0; i < d.plots().size(); i++) if (d.plots().get(i).sx() == x && d.plots().get(i).sz() == z) k = i;
            if (k >= 0) { leave(ow, d, k, bad, what); continue; }
            // on its road or common ground: those columns are never written (column()), the rest of the district is built
            if (KEPT.add(d.id() + " road")) IndComplex.LOG.info("plot districts: {} builds round {} at {} {} {} on its road or common ground", d.id(), what, bad.getX(), bad.getY(), bad.getZ());
        }
    }
    /** After the whole look: a district is paused only when no plot at all is left to offer. */
    private static boolean anyLeft(Data data, D d) {
        if (!untouched(data, d)) return true;
        for (int k = 0; k < d.plots().size(); k++) if (!data.out.contains(d.id() + "_p" + k)) return true;
        data.stopped.add(d.id()); data.passed.remove(d.id()); data.setDirty();
        IndComplex.LOG.warn("plot districts: {} paused, something stands on every plot; nothing changed, looked at again by a newer check", d.id());
        return false;
    }
    private static int plot(D d, int x, int z) {
        for (int i = 0; i < d.plots().size(); i++) { P p = d.plots().get(i); if (x >= p.x0() && x <= p.x1() && z >= p.z0() && z <= p.z1()) return i; }
        return -1;
    }
    /** A plot that is not offered: no sign, no lot, its ground stays as it is. A plot somebody bought keeps its lot. */
    private static void leave(ServerLevel ow, D d, int k, BlockPos at, String what) {
        Data data = Data.get(ow);
        String id = d.id() + "_p" + k;
        // ground already laid: a lot that was on offer stays on offer, whatever stands on it now (a finished factory, a player's work)
        if (!untouched(data, d) && !data.owed.contains(id)) return;
        if (data.out.contains(id) || !withdraw(ow, id)) return;
        data.out.add(id); data.setDirty();
        IndComplex.LOG.warn("plot districts: {} plot {} left out, {} at {} {} {}", d.id(), k, what, at.getX(), at.getY(), at.getZ());
    }
    /** Takes an unsold lot off the market. False when somebody owns it. */
    private static boolean withdraw(ServerLevel ow, String id) {
        PropertyData pd = PropertyData.get(ow);
        for (Claim q : pd.exts) if (q.key.equals(id) && q.owner != null) return false;
        if (pd.exts.removeIf(q -> q.key.equals(id))) pd.setDirty();
        return true;
    }
    private static boolean paved(BlockState s) {
        return s.is(ASPHALT.getBlock()) || s.is(LINE.getBlock()) || s.is(WALK.getBlock()) || s.is(CURB.getBlock()) || s.is(POST.getBlock())
                || s.is(LAMP.getBlock()) || s.is(PIER.getBlock()) || s.is(RAIL.getBlock());
    }
    /** road, sidewalk, lamp post, bridge: a block the district would replace with one of the same kind is no conflict */
    private static int kind(BlockState s) {
        if (s.is(ASPHALT.getBlock()) || s.is(LINE.getBlock())) return 1;
        if (s.is(WALK.getBlock()) || s.is(CURB.getBlock())) return 2;
        if (s.is(POST.getBlock()) || s.is(LAMP.getBlock())) return 3;
        if (s.is(PIER.getBlock()) || s.is(RAIL.getBlock())) return 4;
        String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return path.contains("asphalt") ? 1 : path.equals("sidewalk") ? 2 : path.equals("street_light") ? 3 : 0;
    }
    /** The first foreign block among the cells the planned column changes (the airports' test), or null. */
    private static BlockPos foreign(ServerLevel ow, int x, int z) {
        if (PLAN.isEmpty()) return null;
        int floor = Integer.MAX_VALUE;
        for (int y : PLAN.keySet()) floor = Math.min(floor, y);
        return net.indcomplex.aviation.AirCheck.foreign(ow, x, z, floor, (s, p) -> {
            BlockState n = PLAN.get(p.getY());
            return n == null || s == n || s.is(Property.FOR_SALE_SIGN.get()) || kind(s) != 0 && kind(s) == kind(n);
        });
    }

    // ---- building, chunk by chunk ----

    private static int ticks;
    private static final ArrayDeque<Object[]> QUEUE = new ArrayDeque<>();
    static void reset() { QUEUE.clear(); ringLevel = null; }

    public static void tick(MinecraftServer s) {
        if (!net.indcomplex.map.NationMap.mapMode) return;
        ServerLevel ow = s.overworld();
        try {
            if (++ticks % 20 == 0 && QUEUE.isEmpty()) scan(ow);
            long t0 = System.nanoTime();
            while (!QUEUE.isEmpty()) {
                Object[] q = QUEUE.poll();
                D d = (D) q[0]; long c = (Long) q[1];
                int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
                if (!ChunkGate.around(ow, new BlockPos(cx << 4, 0, cz << 4))) continue;   // also the next chunks: scan() queues it again
                if (needsRing(d, cx, cz) && !net.indcomplex.world.Blend.loaded3x3(ow, cx, cz)) continue;   // r7-blend: the ring reads its neighbours, never force-loads
                Data data = Data.get(ow);
                if (data.stopped.contains(d.id())) continue;
                if (q.length > 2) {   // a chunk that was done before the line changed: only the new road columns
                    Set<Long> again = data.redo.get(d.id());
                    if (again == null || !again.contains(c)) continue;
                    again.remove(c);
                    buildRoad(ow, d, cx, cz);
                    if (again.isEmpty()) data.redo.remove(d.id());
                } else {
                    Set<Long> done = data.done.computeIfAbsent(d.id(), k -> new HashSet<>());
                    if (done.contains(c)) continue;
                    buildChunk(ow, d, cx, cz);
                    done.add(c);
                }
                data.setDirty();
                if (System.nanoTime() - t0 > 6_000_000L) break;   // at least one chunk a tick, then stop at ~6 ms
            }
            look(ow);
        } catch (Exception e) { IndComplex.LOG.warn("plot districts: tick failed", e); QUEUE.clear(); }
    }

    /** True once every chunk under this box has had its district ground laid: a building put there is not levelled away again. */
    static boolean levelled(ServerLevel ow, String id, int x0, int z0, int x1, int z1) {
        Data data = Data.get(ow);
        if (data.complete.contains(id)) return true;
        Set<Long> done = data.done.getOrDefault(id, Set.of());
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) if (!done.contains(ChunkPos.asLong(cx, cz))) return false;
        return true;
    }

    /** An operator's build order: the ground under this box is laid now, in the chunks that are loaded with their neighbours. */
    static void level(ServerLevel ow, String id, int x0, int z0, int x1, int z1) {
        Data data = Data.get(ow);
        if (data.complete.contains(id) || data.stopped.contains(id)) return;
        for (D raw : load()) {
            if (!raw.id().equals(id)) continue;
            D d = line(ow, raw);
            if (!passed(ow, d)) return;
            Set<Long> done = data.done.computeIfAbsent(id, k -> new HashSet<>());
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (done.contains(ChunkPos.asLong(cx, cz)) || !ChunkGate.around(ow, new BlockPos(cx << 4, 0, cz << 4)) || needsRing(d, cx, cz) && !net.indcomplex.world.Blend.loaded3x3(ow, cx, cz)) continue;
                buildChunk(ow, d, cx, cz);
                done.add(ChunkPos.asLong(cx, cz)); data.setDirty();
            }
        }
    }

    private static List<Long> chunks(D d) {
        return CHUNKS.computeIfAbsent(key(d), k -> {
            Set<Long> s = new LinkedHashSet<>();
            int[] a = d.area();
            int mg = net.indcomplex.world.Blend.enabled ? MB : M;
            for (int x = (a[0] - mg) >> 4; x <= (a[2] + mg) >> 4; x++) for (int z = (a[1] - mg) >> 4; z <= (a[3] + mg) >> 4; z++) s.add(ChunkPos.asLong(x, z));
            for (int[] c : d.conns()) for (int x = c[0] >> 4; x <= c[2] >> 4; x++) for (int z = c[1] >> 4; z <= c[3] >> 4; z++) s.add(ChunkPos.asLong(x, z));
            return new ArrayList<>(s);
        });
    }

    /** Cache key: a district's old and new road line are different chunk lists and ring specs. */
    private static String key(D d) { return d.id() + (d.oldConns() == null ? "-old" : "") + Arrays.toString(d.area()) + d.conns().size(); }

    private static final String TEST_NEAR = System.getenv("INDC_PLOTS_NEAR");   // server-only tests: an id prefix that counts as visited
    private static void scan(ServerLevel ow) {
        Data data = Data.get(ow);
        PropertyData pd = PropertyData.get(ow);
        for (D d : load()) {
            unoffered(ow, data, d);
            if (!registered(pd, d)) continue;
            boolean complete = data.complete.contains(d.id());
            if (complete) {
                if (!data.marked.contains(d.id()) && retrofit(ow, pd, placed(data, d))) { data.marked.add(d.id()); data.setDirty(); }
                if (d.oldConns() == null && !data.relook.contains(d.id()) && !owes(data, d)) continue;
            }
            int[] a = placed(data, d).area();   // lots that moved make the district longer
            double mx = (a[0] + a[2]) / 2.0, mz = (a[1] + a[3]) / 2.0;
            boolean near = false;
            for (ServerPlayer p : ow.players()) { double dx = p.getX() - mx, dz = p.getZ() - mz; double far = 360 + (Math.max(a[2] - a[0], a[3] - a[1]) - Math.max(d.area()[2] - d.area()[0], d.area()[3] - d.area()[1])) / 2.0; if (dx * dx + dz * dz < far * far) { near = true; break; } }
            if (!near && !(TEST_NEAR != null && (TEST_NEAR.equals("*") || d.id().startsWith(TEST_NEAR)))) continue;
            if (data.stopped.contains(d.id())) continue;
            D v = line(ow, d);
            if (data.relook.contains(d.id())) { data.looking.computeIfAbsent(d.id(), k -> todo(v)); continue; }
            if (owes(data, d) && (complete || data.passed.contains(d.id()))) lay(ow, data, v);
            if (complete) {   // finished, but owed the new road line
                for (long c : data.redo.getOrDefault(d.id(), Set.of()))
                    if (ChunkGate.hasChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) QUEUE.add(new Object[]{v, c, true});
                continue;
            }
            Set<Long> done = data.done.computeIfAbsent(d.id(), k -> new HashSet<>());
            if (!data.passed.contains(d.id())) {
                if (untouched(data, d)) { data.looking.computeIfAbsent(d.id(), k -> todo(v)); continue; }
                data.passed.add(d.id()); data.setDirty();   // ground was laid before this check: never stopped or thinned out
            }
            int left = 0;
            for (long c : chunks(v)) {
                if (done.contains(c)) continue;
                left++;
                if (ChunkGate.hasChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) QUEUE.add(new Object[]{v, c});
            }
            for (long c : data.redo.getOrDefault(d.id(), Set.of())) {
                left++;
                if (ChunkGate.hasChunk(ow, ChunkPos.getX(c), ChunkPos.getZ(c))) QUEUE.add(new Object[]{v, c, true});
            }
            if (left == 0) { data.complete.add(d.id()); data.done.remove(d.id()); data.setDirty(); IndComplex.LOG.info("plot districts: {} industrial district finished", d.name());
                IndComplex.LOG.info("plot districts: {} terrain ring: {} columns left alone, something stands there", d.id(), RING_LEFT.getOrDefault(d.id(), Set.of()).size()); }
        }
    }

    /** A lot the district would not offer is not on the market, also not after its owner sold it back. */
    private static void unoffered(ServerLevel ow, Data data, D d) {
        if (data.out.isEmpty() && data.stopped.isEmpty()) return;
        boolean all = data.stopped.contains(d.id());
        for (int k = 0; k < d.plots().size(); k++) { String id = d.id() + "_p" + k; if (all || data.out.contains(id)) withdraw(ow, id); }
    }
    private static boolean owes(Data data, D d) {
        for (int k = 0; k < d.plots().size(); k++) if (data.owed.contains(d.id() + "_p" + k)) return true;
        return false;
    }
    /** A plot that an older check left out and a newer one lets through: its ground is laid now where the district already went past it. */
    private static void lay(ServerLevel ow, Data data, D d) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int k = 0; k < d.plots().size(); k++) {
            String id = d.id() + "_p" + k;
            if (!data.owed.contains(id)) continue;
            P p = d.plots().get(k);
            boolean ready = ChunkGate.hasChunk(ow, p.sx() >> 4, p.sz() >> 4);
            for (int cx = p.x0() >> 4; cx <= p.x1() >> 4; cx++) for (int cz = p.z0() >> 4; cz <= p.z1() >> 4; cz++) ready &= ChunkGate.hasChunk(ow, cx, cz);
            if (!data.out.contains(id)) {
                if (!ready) continue;
                obstacles(ow, d);
                Set<Long> done = data.done.getOrDefault(d.id(), Set.of());
                boolean all = data.complete.contains(d.id());
                int sea = ChunkGate.sea(ow);
                for (int x = p.x0(); x <= p.x1(); x++) for (int z = p.z0(); z <= p.z1(); z++)
                    if (all || done.contains(ChunkPos.asLong(x >> 4, z >> 4))) column(ow, d, x, z, sea, m);
                if (all || done.contains(ChunkPos.asLong(p.sx() >> 4, p.sz() >> 4))) column(ow, d, p.sx(), p.sz(), sea, m);
            }
            data.owed.remove(id); data.setDirty();
        }
    }

    /** Districts levelled before plots had posts: add them to the unsold ones, into air only. True once every unsold plot is done. */
    private static boolean retrofit(ServerLevel ow, PropertyData pd, D d) {
        boolean all = true;
        int k = 0;
        for (P p : d.plots()) {
            String id = d.id() + "_p" + (k++);
            if (NationFactory.taken(ow, id) || pd.exts.stream().noneMatch(q -> q.key.equals(id) && q.owner == null)) continue;
            if (!ChunkGate.hasChunk(ow, p.x0() >> 4, p.z0() >> 4) || !ChunkGate.hasChunk(ow, p.x1() >> 4, p.z1() >> 4)
                    || !ChunkGate.hasChunk(ow, p.x0() >> 4, p.z1() >> 4) || !ChunkGate.hasChunk(ow, p.x1() >> 4, p.z0() >> 4)
                    || !ChunkGate.hasChunk(ow, p.sx() >> 4, p.sz() >> 4)) { all = false; continue; }
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x : new int[]{p.x0(), p.x1()}) for (int z : new int[]{p.z0(), p.z1()})
                for (int y = 1; y <= 2; y++) if (ow.getBlockState(m.set(x, d.y() + y, z)).isAir()) ow.setBlock(m, POST, 2);
            BlockState s = ow.getBlockState(m.set(p.sx(), d.y() + 1, p.sz()));
            if (s.isAir() || s.is(Property.FOR_SALE_SIGN.get())) set(ow, m, board(p));
        }
        return all;
    }
    private static BlockState board(P p) {
        Direction face = p.sx() < p.x0() ? Direction.WEST : p.sx() > p.x1() ? Direction.EAST : p.sz() < p.z0() ? Direction.NORTH : Direction.SOUTH;
        return Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, face);
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(), STONE = Blocks.STONE.defaultBlockState(),
            DIRT = Blocks.DIRT.defaultBlockState(), GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), ASPHALT = Blocks.GRAY_CONCRETE.defaultBlockState(),
            LINE = Blocks.WHITE_CONCRETE.defaultBlockState(), WALK = Blocks.SMOOTH_STONE.defaultBlockState(), CURB = Blocks.POLISHED_ANDESITE.defaultBlockState(),
            POST = Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), LAMP = Blocks.LANTERN.defaultBlockState(),
            PIER = Blocks.STONE_BRICKS.defaultBlockState(), RAIL = Blocks.STONE_BRICK_WALL.defaultBlockState();

    static void buildChunk(ServerLevel ow, D d, int cx, int cz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int sea = ChunkGate.sea(ow);
        obstacles(ow, d);
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) column(ow, d, x, z, sea, m);
        if (needsRing(d, cx, cz)) {
            ringLevel = ow; RING_SEEN.clear();
            net.indcomplex.world.Blend.chunk(ow, ringSpec(d), cx, cz);
            ringLevel = null;
        }
    }
    private static void buildRoad(ServerLevel ow, D d, int cx, int cz) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int sea = ChunkGate.sea(ow);
        obstacles(ow, d);
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            boolean had = false;
            for (D raw : load()) if (raw.id().equals(d.id()) && raw.oldConns() != null) for (int[] r : raw.oldConns()) had |= in(r, x, z);
            if (in(d.area(), x, z) || !inConns(d, x, z)) continue;
            if (!had) column(ow, d, x, z, sea, m);
            else if (!any(SITES, x, z) && !sidewalk(d, x, z)) join(ow, d, x, z, m);
        }
    }

    /** Where the new line leaves the old stub: the district's own kerb and lamp post across the mouth of the turn go. Exact blocks only. */
    private static void join(ServerLevel ow, D d, int x, int z, BlockPos.MutableBlockPos m) {
        for (D raw : load()) {
            if (!raw.id().equals(d.id()) || raw.oldProf() == null) continue;
            D o = raw.old();
            int t = o.prof()[near(o, x, z)][2];
            if (!ow.getBlockState(m.set(x, t, z)).is(WALK.getBlock())) return;
            set(ow, m, ASPHALT);
            for (int y = t + 1; y <= t + 4; y++) {
                BlockState s = ow.getBlockState(m.set(x, y, z));
                if (s.is(POST.getBlock()) || s.is(LAMP.getBlock())) ow.setBlock(m, AIR, 3);
            }
        }
    }

    // ---- r7-blend: the terrain ring round the district is the shared Blend kit (cosine falloff, width grows with the height difference) ----
    private static final Map<String, net.indcomplex.world.Blend.Spec> RING = new HashMap<>();
    private static net.indcomplex.world.Blend.Spec ringSpec(D d) {
        return RING.computeIfAbsent(key(d), k -> {
            int[] a = d.area();
            net.indcomplex.world.Blend.Spec sp = new net.indcomplex.world.Blend.Spec(d.id(), a[0], a[1], a[2], a[3], d.y()).width(8, MB).seed(d.id().hashCode());
            sp.trees = false;   // chunk-at-a-time: a tree planted here could be half cut by the next chunk
            return sp.skip((x, z) -> inConns(d, x, z) || estateRoad(d, x, z) || any(SITES, x, z) || ringBuilt(d, x, z));   // SITES: filled by buildChunk just before
        });
    }
    /** what stands in the ring is left alone: a column with a man-made block, and the columns touching it. It never stops the district. */
    private static ServerLevel ringLevel;
    private static final Map<Long, Boolean> RING_SEEN = new HashMap<>();   // columns looked at for the chunk being graded
    private static final Map<String, Set<Long>> RING_LEFT = new HashMap<>();   // columns skipped, per district, this run
    private static boolean ringBuilt(D d, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int px = x + dx, pz = z + dz;
            if (in(d.area(), px, pz) || inConns(d, px, pz)) continue;   // our own street and lots
            if (RING_SEEN.computeIfAbsent(ChunkPos.asLong(px, pz), k -> standsOn(ringLevel, d, px, pz))) {
                RING_LEFT.computeIfAbsent(d.id(), k -> new HashSet<>()).add(ChunkPos.asLong(x, z));
                return true;
            }
        }
        return false;
    }
    private static boolean standsOn(ServerLevel ow, D d, int x, int z) {
        int floor = Math.max(ow.getMinBuildHeight(), Math.min(d.y() - 4, ow.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 8));
        return net.indcomplex.aviation.AirCheck.foreign(ow, x, z, floor, (st, pos) -> false) != null;
    }
    /** road_333 (Verdant capital to the estate district) leaves this district's north end and is usually laid first: the ring leaves it alone. */
    private static boolean estateRoad(D d, int x, int z) { return d.id().equals("verdant_capital_1_ind") && z < d.area()[1] && Math.abs(x + 6540) <= 5; }
    private static boolean needsRing(D d, int cx, int cz) {
        if (!net.indcomplex.world.Blend.enabled) return false;
        int[] a = d.area();
        return (cx << 4) + 15 >= a[0] - MB && (cx << 4) <= a[2] + MB && (cz << 4) + 15 >= a[1] - MB && (cz << 4) <= a[3] + MB;
    }
    public static boolean debugForce(ServerLevel ow, String id) {
        for (D d : load()) if (d.id().startsWith(id)) {
            D v = line(ow, d);
            Data data = Data.get(ow);
            boolean done = data.complete.contains(d.id());   // finished: only the road columns it is still owed
            List<Long> cs = done ? new ArrayList<>(data.redo.getOrDefault(d.id(), Set.of())) : chunks(v);
            boolean ok = true;
            for (long c : cs) ok &= ChunkGate.ready(ow, ChunkPos.getX(c) * 16 - 16, ChunkPos.getZ(c) * 16 - 16, ChunkPos.getX(c) * 16 + 31, ChunkPos.getZ(c) * 16 + 31);
            if (!ok) return false;
            if (!passed(ow, v)) return data.stopped.contains(v.id());
            for (long c : cs) if (done) buildRoad(ow, v, ChunkPos.getX(c), ChunkPos.getZ(c)); else buildChunk(ow, v, ChunkPos.getX(c), ChunkPos.getZ(c));
            if (done && data.redo.remove(d.id()) != null) data.setDirty();
            return true;
        }
        return true;
    }

    private static void set(ServerLevel ow, BlockPos p, BlockState s) { if (ow.getBlockState(p) != s) ow.setBlock(p, s, 2); }

    private static final int SKIP = 0, SITE = 1, BLOCKED = 2, PLANNED = 3;
    private static final LinkedHashMap<Integer, BlockState> PLAN = new LinkedHashMap<>();   // height -> block, of the column in hand
    private static final Set<String> KEPT = new HashSet<>();
    private static void put(int y, BlockState s) { PLAN.remove(y); PLAN.put(y, s); }

    /** Lays one column, unless that would change something that appeared there and is not the generator's or the district's own. */
    private static void column(ServerLevel ow, D d, int x, int z, int sea, BlockPos.MutableBlockPos m) {
        if (plan(ow, d, x, z, sea, m) != PLANNED) return;
        BlockPos bad = foreign(ow, x, z);
        if (bad != null) {
            if (KEPT.add(d.id())) IndComplex.LOG.info("plot districts: {} leaves built columns alone, first at {} {} {}", d.id(), bad.getX(), bad.getY(), bad.getZ());
            return;
        }
        for (var e : PLAN.entrySet()) set(ow, m.set(x, e.getKey(), z), e.getValue());
    }

    /** What the district would write in this column (into PLAN); nothing is changed. */
    private static int plan(ServerLevel ow, D d, int x, int z, int sea, BlockPos.MutableBlockPos m) {
        PLAN.clear();
        int[] A = d.area();
        int dOut = Math.max(Math.max(Math.max(A[0] - x, x - A[2]), 0), Math.max(Math.max(A[1] - z, z - A[3]), 0));
        boolean inArea = dOut == 0;
        boolean onPad = onPad(d, x, z);
        boolean inConn = !inArea && !onPad && inConns(d, x, z);
        if (!inArea && !inConn && (dOut > M || net.indcomplex.world.Blend.enabled)) return SKIP;   // r7-blend: the ring is Blend's now
        if (any(SITES, x, z) || inConn && any(OTHERS, x, z)) return SITE;   // somebody's station, compound, house or land: not ours to clear or pave
        int Y = d.y();
        int top = ow.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;   // plants and grass too, so they get cleared
        int g = ground(ow, x, z, top, m);
        if (g == Integer.MIN_VALUE) return SKIP;
        BlockState gs = ow.getBlockState(m.set(x, g, z));
        // outside the plots: never cut into something built (houses, map roads, rail beds, player builds) - leave that column alone
        if (!inArea && !natural(gs)) return BLOCKED;
        if (inConn && ow.getBlockState(m.set(x, g + 1, z)).getBlock() instanceof BaseRailBlock) return BLOCKED;   // never cut a railway
        boolean street = inConn || inArea && (in(d.road(), x, z) || in(d.walk(), x, z) || in(d.entry(), x, z));
        if (street && built(ow, x, z, g, Math.max(top, g), m)) return BLOCKED;
        boolean wet = ow.getFluidState(m.set(x, g + 1, z)).is(FluidTags.WATER);
        boolean sandy = gs.is(BlockTags.SAND);
        double f = dOut / (double) (M + 1);
        int t, pi = -1;
        if (inArea) t = Y;
        else if (inConn && d.prof() != null) { pi = near(d, x, z); t = d.prof()[pi][2]; if (wet && t <= sea) t = sea + 1; }
        else if (inConn) { int nat = wet ? Math.max(g, sea + 1) : g; t = dOut <= M ? (int) Math.round(Y + (nat - Y) * f) : nat; }
        else t = (int) Math.round(Y + (g - Y) * f);
        boolean bridge = inConn && wet && t > g + 1;       // a deck on piers, the water stays under it
        boolean side = inConn && sidewalk(d, x, z);

        BlockState surf;
        if (inArea) surf = areaSurface(d, x, z, sandy ? gs : GRASS);
        else if (inConn) surf = side ? WALK : centre(d, x, z, pi) ? LINE : ASPHALT;
        else surf = (t == g && !wet) ? null : wet && t <= sea ? Blocks.SAND.defaultBlockState() : sandy ? gs : GRASS;
        BlockState fill = !sandy ? DIRT : gs.is(Blocks.RED_SAND) ? Blocks.RED_SANDSTONE.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();

        if (!bridge) for (int y = g + 1; y < t; y++) put(y, y < t - 3 ? STONE : fill);
        else if (side && pi >= 0 && pi % 6 == 0) for (int y = g + 1; y < t; y++) put(y, PIER);   // a pier every 12 blocks
        if (surf != null) put(t, surf);
        boolean keepWater = !inArea && !inConn && wet;
        for (int y = t + 1; y <= Math.max(top, g); y++) {
            BlockState s = ow.getBlockState(m.set(x, y, z));
            if (s.is(Property.FOR_SALE_SIGN.get())) continue;
            if (keepWater && y <= sea) { if (!s.getFluidState().is(FluidTags.WATER)) put(y, WATER); continue; }
            if (!s.isAir()) put(y, AIR);
        }
        if (lamp(d, x, z, inArea, inConn && side)) {
            for (int k = 1; k <= 3; k++) put(t + k, POST);
            put(t + 4, LAMP);
        } else if (bridge && side) put(t + 1, RAIL);
        if (inArea) landMarks(d, x, z, t);
        return PLANNED;
    }

    /** Land for sale reads as such: a post at each corner of the plot and the board turned to the road. */
    private static void landMarks(D d, int x, int z, int t) {
        for (int i = 0; i < d.plots().size(); i++) {
            if (OUT.contains(i)) continue;
            P p = d.plots().get(i);
            if ((x == p.x0() || x == p.x1()) && (z == p.z0() || z == p.z1()))
                for (int k = 1; k <= 2; k++) put(t + k, POST);
            if (x == p.sx() && z == p.sz()) put(t + 1, board(p));
        }
    }

    /** Ground that is safe to reshape: soil, sand, stone, gravel, clay, terracotta, snow, ice. Anything else under the surface was built. */
    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.ICE)
                || s.is(BlockTags.SNOW) || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.OBSIDIAN) || s.is(Blocks.DRIPSTONE_BLOCK);
    }
    private static boolean inConns(D d, int x, int z) { for (int[] r : d.conns()) if (in(r, x, z)) return true; return false; }
    private static boolean onPad(D d, int x, int z) { return Math.abs(x - d.cx()) <= 104 && Math.abs(z - d.cz()) <= 104; }
    private static boolean open(D d, int x, int z) {     // part of the paved network: the road, the district, the city
        int[] A = d.area();
        return inConns(d, x, z) || onPad(d, x, z) || (x >= A[0] && x <= A[2] && z >= A[1] && z <= A[3]);
    }
    /** Outer column of the road: a neighbour is neither road, district nor city. */
    private static boolean sidewalk(D d, int x, int z) { return !open(d, x + 1, z) || !open(d, x - 1, z) || !open(d, x, z + 1) || !open(d, x, z - 1); }
    /** Nearest centreline point (the profile is a few hundred points: a linear scan is fine). */
    private static int near(D d, int x, int z) {
        int[][] p = d.prof(); int bi = 0; long bd = Long.MAX_VALUE;
        for (int i = 0; i < p.length; i++) { long dx = p[i][0] - x, dz = p[i][1] - z, q = dx * dx + dz * dz; if (q < bd) { bd = q; bi = i; } }
        return bi;
    }
    /** Dashed white centre line on the straight runs (not in the junctions where two legs overlap). */
    private static boolean centre(D d, int x, int z, int pi) {
        int[][] p = d.prof();
        if (p == null || pi < 0) { int[] c = d.conn(); boolean lx = longX(c); int mid = lx ? (c[1] + c[3]) / 2 : (c[0] + c[2]) / 2; return (lx ? z == mid && Math.floorMod(x, 6) < 3 : x == mid && Math.floorMod(z, 6) < 3); }
        int legs = 0; for (int[] r : d.conns()) if (in(r, x, z)) legs++;
        if (legs > 1) return false;
        for (int j = Math.max(0, pi - 1); j <= Math.min(p.length - 2, pi); j++) {
            int[] a = p[j], b = p[j + 1];
            if (a[0] == b[0] && x == a[0] && z >= Math.min(a[1], b[1]) && z <= Math.max(a[1], b[1])) return Math.floorMod(z, 6) < 3;
            if (a[1] == b[1] && z == a[1] && x >= Math.min(a[0], b[0]) && x <= Math.max(a[0], b[0])) return Math.floorMod(x, 6) < 3;
        }
        return false;
    }

    /** Highest natural ground block: skips air, water, leaves, logs, plants, snow layers, cactus and For Sale boards. */
    private static int ground(ServerLevel ow, int x, int z, int top, BlockPos.MutableBlockPos m) {
        int min = Math.max(ow.getMinBuildHeight(), top - 60);
        for (int y = top; y >= min; y--) {
            BlockState s = ow.getBlockState(m.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.canBeReplaced() || !s.blocksMotion()
                    || s.is(Blocks.CACTUS) || s.is(Property.FOR_SALE_SIGN.get())) continue;
            return y;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean longX(int[] r) { return r[2] - r[0] >= r[3] - r[1]; }

    private static BlockState areaSurface(D d, int x, int z, BlockState plain) {
        int[] r = d.road(), w = d.walk(), e = d.entry();
        if (in(r, x, z)) {
            boolean lx = longX(r);
            int mid = lx ? (r[1] + r[3]) / 2 : (r[0] + r[2]) / 2;
            return (lx ? z == mid && Math.floorMod(x, 6) < 3 : x == mid && Math.floorMod(z, 6) < 3) ? LINE : ASPHALT;
        }
        if (in(w, x, z)) return WALK;
        if (in(e, x, z)) return edge(e, x, z) ? WALK : ASPHALT;
        if (inConns(d, x, z)) return ASPHALT;
        for (P p : d.plots()) if (x >= p.x0() && x <= p.x1() && z >= p.z0() && z <= p.z1())
            return (x == p.x0() || x == p.x1() || z == p.z0() || z == p.z1()) ? CURB : plain;
        return plain;
    }
    /** The two outer columns of a 9-wide street (entry street or connector) are sidewalk. */
    private static boolean edge(int[] r, int x, int z) {
        boolean lx = longX(r);
        return lx ? (z == r[1] || z == r[3]) : (x == r[0] || x == r[2]);
    }

    /** Lamp posts: on the plot-side sidewalk of the main street every 16 blocks, and on one side of the connector every 20. Never on a sign spot or a crossing. */
    private static boolean lamp(D d, int x, int z, boolean inArea, boolean inConn) {
        if (inArea) {
            int[] w = d.walk(), r = d.road();
            if (!in(w, x, z) || in(r, x, z) || in(d.entry(), x, z)) return false;
            boolean lx = longX(w);
            boolean outer = lx ? (z == w[1] || z == w[3]) : (x == w[0] || x == w[2]);
            if (!outer || Math.floorMod(lx ? x : z, 16) != 8) return false;
            for (P p : d.plots()) if (Math.abs(p.sx() - x) <= 2 && Math.abs(p.sz() - z) <= 2) return false;
            return true;
        }
        if (inConn) return Math.floorMod(x + z, 20) == 0;   // called only for sidewalk columns of the connector
        return false;
    }

    /** Op test hook: forget a district's build progress so it is levelled again (\"/indc property district reset <id>\"). */
    public static String reset(ServerLevel ow, String id) {
        Data data = Data.get(ow);
        for (D d : load()) if (d.id().startsWith(id) || d.nation().equals(id)) { line(ow, d);
            if (!data.stopped.remove(d.id()) && (data.complete.contains(d.id()) || data.done.containsKey(d.id()))) data.rebuild.add(d.id());
            data.passed.remove(d.id()); data.looking.remove(d.id()); data.complete.remove(d.id()); data.done.remove(d.id()); data.redo.remove(d.id()); data.out.removeIf(o -> o.startsWith(d.id() + "_p")); data.moved.keySet().removeIf(o -> o.startsWith(d.id() + "_p")); data.detour.remove(d.id()); data.setDirty(); CHUNKS.remove(key(d)); return d.id(); }
        return null;
    }
    public static int[] entry(String id) {
        for (D d : load()) if (d.id().startsWith(id) || d.nation().equals(id)) { int[] e = d.entry(); return new int[]{(e[0] + e[2]) / 2, d.y() + 1, (e[1] + e[3]) / 2}; }
        return null;
    }
    public static int[][] profile(String id) { for (D d : load()) if (d.id().startsWith(id) || d.nation().equals(id)) return d.prof(); return null; }

    /** Which chunks of which district are levelled; districts drop out once finished. */
    static final class Data extends SavedData {
        final Map<String, Set<Long>> done = new HashMap<>();
        final Set<String> complete = new HashSet<>(), marked = new HashSet<>(), out = new HashSet<>();
        final Map<String, Boolean> oldLine = new HashMap<>();      // districts whose access road changed: true = this world keeps the old one
        final Map<String, Set<Long>> redo = new HashMap<>();       // chunks done before that, still owed the new road columns
        final Set<String> passed = new HashSet<>(), stopped = new HashSet<>(), rebuild = new HashSet<>();   // the ground check
        final Map<String, ArrayDeque<Long>> looking = new LinkedHashMap<>();   // checks in progress (not saved)
        final Map<String, int[]> moved = new HashMap<>();   // lots that moved: {x0, z0, x1, z1, sign x, sign z}; kept for good
        final Set<String> noRoom = new HashSet<>();   // not saved
        final Map<String, int[]> detour = new HashMap<>();   // the way round: rects, four numbers each; kept for good
        /** Raise it when the check changes: what an older one paused or left out is forgotten, looked at again and offered again. */
        static final int CHECK = 3;
        final Set<String> relook = new HashSet<>(), owed = new HashSet<>();   // districts with ground laid to look at again; plots to lay if they pass
        private void forget() {
            for (String id : stopped) passed.remove(id);
            Set<String> laid = new HashSet<>(complete);   // every district with ground down, the finished ones too
            for (var e : done.entrySet()) if (!e.getValue().isEmpty()) laid.add(e.getKey());
            for (String id : laid) { relook.add(id); passed.remove(id); }
            for (String plot : out) {
                String id = plot.substring(0, plot.lastIndexOf("_p"));
                passed.remove(id);
                if (laid.contains(id)) owed.add(plot);
            }
            if (!stopped.isEmpty() || !out.isEmpty()) IndComplex.LOG.info("plot districts: newer ground check, {} paused districts and {} left out plots are looked at again", stopped.size(), out.size());
            stopped.clear(); out.clear(); setDirty();
        }
        static Data get(ServerLevel ow) { return ow.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_plot_districts"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag c = new ListTag(); for (String s : complete) c.add(StringTag.valueOf(s)); t.put("complete", c);
            ListTag mk = new ListTag(); for (String s : marked) mk.add(StringTag.valueOf(s)); t.put("marked", mk);
            CompoundTag d = new CompoundTag();
            for (var e : done.entrySet()) d.put(e.getKey(), new LongArrayTag(e.getValue().stream().mapToLong(Long::longValue).toArray()));
            t.put("done", d);
            CompoundTag ol = new CompoundTag(); for (var e : oldLine.entrySet()) ol.putBoolean(e.getKey(), e.getValue()); t.put("oldLine", ol);
            CompoundTag rd = new CompoundTag();
            for (var e : redo.entrySet()) rd.put(e.getKey(), new LongArrayTag(e.getValue().stream().mapToLong(Long::longValue).toArray()));
            t.put("redo", rd);
            ListTag ot = new ListTag(); for (String s : out) ot.add(StringTag.valueOf(s)); t.put("out", ot);
            t.putInt("check", CHECK);
            CompoundTag mv = new CompoundTag(); for (var e : moved.entrySet()) mv.putIntArray(e.getKey(), e.getValue()); t.put("moved", mv);
            CompoundTag dt = new CompoundTag(); for (var e : detour.entrySet()) dt.putIntArray(e.getKey(), e.getValue()); t.put("detour", dt);
            for (var e : Map.of("passed", passed, "stopped", stopped, "rebuild", rebuild, "relook", relook, "owed", owed).entrySet()) {
                ListTag l = new ListTag(); for (String s : e.getValue()) l.add(StringTag.valueOf(s)); t.put(e.getKey(), l);
            }
            return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data x = new Data();
            for (Tag s : t.getList("complete", Tag.TAG_STRING)) x.complete.add(s.getAsString());
            for (Tag s : t.getList("marked", Tag.TAG_STRING)) x.marked.add(s.getAsString());
            CompoundTag d = t.getCompound("done");
            for (String k : d.getAllKeys()) { Set<Long> s = new HashSet<>(); for (long l : d.getLongArray(k)) s.add(l); x.done.put(k, s); }
            CompoundTag ol = t.getCompound("oldLine");
            for (String k : ol.getAllKeys()) x.oldLine.put(k, ol.getBoolean(k));
            CompoundTag rd = t.getCompound("redo");
            for (String k : rd.getAllKeys()) { Set<Long> s = new HashSet<>(); for (long l : rd.getLongArray(k)) s.add(l); x.redo.put(k, s); }
            for (Tag s : t.getList("out", Tag.TAG_STRING)) x.out.add(s.getAsString());
            for (Tag s : t.getList("passed", Tag.TAG_STRING)) x.passed.add(s.getAsString());
            for (Tag s : t.getList("stopped", Tag.TAG_STRING)) x.stopped.add(s.getAsString());
            for (Tag s : t.getList("rebuild", Tag.TAG_STRING)) x.rebuild.add(s.getAsString());
            for (Tag s : t.getList("relook", Tag.TAG_STRING)) x.relook.add(s.getAsString());
            for (Tag s : t.getList("owed", Tag.TAG_STRING)) x.owed.add(s.getAsString());
            CompoundTag mv = t.getCompound("moved");
            for (String k : mv.getAllKeys()) x.moved.put(k, mv.getIntArray(k));
            CompoundTag dt = t.getCompound("detour");
            for (String k : dt.getAllKeys()) x.detour.put(k, dt.getIntArray(k));
            if (t.getInt("check") < CHECK) x.forget();
            return x;
        }
    }
}
