/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.living.town;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Planned;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Houses;
import net.indcomplex.townlife.Plot;
import net.indcomplex.townlife.Residents;
import net.indcomplex.townlife.Style;
import net.indcomplex.townlife.TownData;
import net.indcomplex.townlife.Unfinished;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class LivingTowns {
    private LivingTowns() {}

    public static final String LANE = "living";
    private static final int NEAR = 224;
    /** The three claim boxes of the player: x0, z0, x1, z1. Nothing is ever built over them. */
    private static final int[][] OFF = {{95, -34, 128, -5}, {356, -475, 388, -446}, {401, -246, 444, -203}};

    public record Town(int x, int z, boolean market) {}
    public record Lot(String id, int[] box, boolean ready, int look, int size) {}
    public record Place(String id, String nation, List<Town> towns, List<Lot> lots) {
        /** steps: per town one for the streets, one per building, one for the trees; then one per lot. */
        int townSteps() { return LivingLayout.town(0, 0, false).size() + 2; }
        int steps() { return towns.size() * townSteps() + lots.size(); }
        String key() { return id + ":" + (towns.isEmpty() ? "" : towns.get(0).x() + "," + towns.get(0).z()); }
    }

    private static List<Place> places;
    /** Steps refused since the server started (water, somebody's blocks): tried again after the next start. */
    private static final Map<String, Long> REFUSED = new HashMap<>();
    private static String why = "";   // what refused the last plot, for the log

    public static void init() {
        Wild.init();
        TownFix.init();
        NeoForge.EVENT_BUS.addListener(LivingTowns::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> REFUSED.clear());
        LivingTownCheck.init();
    }

    public static List<Place> places() {
        if (places == null) {
            places = new ArrayList<>();
            try (InputStream in = LivingTowns.class.getResourceAsStream("/data/indcomplex/nations_map/living.json")) {
                if (in == null) IndComplex.LOG.info("living towns: no living.json, nothing to build");
                else places = parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (Exception e) { IndComplex.LOG.warn("living towns: living.json not read", e); }
        }
        return places;
    }

    public static List<Place> parse(JsonObject root) {
        List<Place> out = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("places")) {
            JsonObject p = e.getAsJsonObject();
            String id = p.get("id").getAsString(), c = p.has("country") ? p.get("country").getAsString() : "";
            if (c.isEmpty()) c = id.equals("spacecoast") ? "sunreach" : id.equals("quarryland") ? "ironhaven" : "valemont";
            List<Town> towns = new ArrayList<>();
            for (JsonElement t : p.getAsJsonArray("towns")) {
                JsonObject o = t.getAsJsonObject();
                towns.add(new Town(o.get("x").getAsInt(), o.get("z").getAsInt(), o.get("variant").getAsString().equals("market")));
            }
            List<Lot> lots = new ArrayList<>();
            for (JsonElement t : p.getAsJsonArray("lots")) {
                JsonObject o = t.getAsJsonObject();
                JsonArray b = o.getAsJsonArray("box");
                lots.add(new Lot(o.get("id").getAsString(), new int[]{b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(), b.get(3).getAsInt()},
                        o.get("kind").getAsString().equals("house"), o.get("look").getAsInt(), o.get("size").getAsInt()));
            }
            out.add(new Place(id, c, towns, lots));
        }
        return out;
    }

    // ------------------------------------------------------------------ what is done

    static final class State extends SavedData {
        final CompoundTag data;
        State(CompoundTag t) { data = t; }
        State() { this(new CompoundTag()); }
        static State of(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(State::new, (t, r) -> new State(t.getCompound("d"))), "indc_living_towns");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { t.put("d", data.copy()); return t; }
        CompoundTag place(String key) {
            if (!data.contains(key)) data.put(key, new CompoundTag());
            return data.getCompound(key);
        }
    }

    // ------------------------------------------------------------------ which step next

    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer sv = e.getServer();
        if (sv.getTickCount() % 10 != 3 || !Lanes.on(LANE) || Builder.pending() > 0) return;
        ServerLevel lv = sv.overworld();
        if (lv.players().isEmpty()) return;
        if (register(lv)) return;
        State st = State.of(sv);
        if (Wild.busy(lv) || wild(lv, st)) return;
        for (ServerPlayer p : lv.players()) {
            Place best = null;
            int step = -1;
            double bd = (double) NEAR * NEAR;
            for (Place pl : places()) {
                long done = st.data.getCompound(pl.key()).getLong("done") | REFUSED.getOrDefault(pl.key(), 0L);
                int per = pl.townSteps();
                for (int i = 0; i < pl.steps() && i < 64; i++) {
                    if ((done >>> i & 1) != 0) continue;
                    double d;
                    if (i < pl.towns().size() * per) {
                        Town t = pl.towns().get(i / per);
                        d = dist(p, t.x(), t.z());
                    } else {
                        int[] b = pl.lots().get(i - pl.towns().size() * per).box();
                        d = dist(p, (b[0] + b[2]) / 2, (b[1] + b[3]) / 2);
                    }
                    if (d < bd) { bd = d; best = pl; step = i; }
                }
            }
            if (best == null) continue;
            run(lv, best, step);
            return;
        }
    }

    static final int JUNGLE_R = 80;

    static boolean jungle(ServerLevel lv, int x, int z) {
        return lv.getUncachedNoiseBiome(x >> 2, 70 >> 2, z >> 2).is(net.minecraft.tags.BiomeTags.IS_JUNGLE);
    }

    private static boolean wild(ServerLevel lv, State st) {
        if (!Lanes.on(Wild.LANE)) return false;
        for (ServerPlayer p : lv.players()) for (Place pl : places()) {
            CompoundTag tag = st.data.getCompound(pl.key());
            int per = pl.townSteps(), townEnd = pl.towns().size() * per;
            for (int n = 0; n < pl.towns().size(); n++) {
                Town t = pl.towns().get(n);
                boolean jungle = jungle(lv, t.x(), t.z());
                String mark = "wild" + n;
                if (tag.getBoolean(mark) || dist(p, t.x(), t.z()) > (double) NEAR * NEAR) continue;
                int r = jungle && !tag.contains("h" + n) ? JUNGLE_R : 56;   // further back only round a town not built yet
                return clear(lv, st, pl, mark, t.x() - r, t.z() - r, t.x() + r, t.z() + r);
            }
            for (int i = townEnd; i < pl.steps() && i < 64; i++) {
                Lot lot = pl.lots().get(i - townEnd);
                int[] b = lot.box();
                if (tag.getBoolean("wild_" + lot.id()) || dist(p, (b[0] + b[2]) / 2, (b[1] + b[3]) / 2) > (double) NEAR * NEAR) continue;
                return clear(lv, st, pl, "wild_" + lot.id(), b[0] - 4, b[1] - 4, b[2] + 4, b[3] + 4);
            }
        }
        return false;
    }

    private static boolean clear(ServerLevel lv, State st, Place pl, String mark, int x0, int z0, int x1, int z1) {
        Wild.start(lv, pl.id() + " " + mark, x0, z0, x1, z1, q -> offLimits(new int[]{q.getX(), q.getZ(), q.getX(), q.getZ()}),
                () -> { st.place(pl.key()).putBoolean(mark, true); st.setDirty(); });
        return true;
    }

    private static double dist(ServerPlayer p, int x, int z) {
        double dx = p.getX() - x, dz = p.getZ() - z;
        return dx * dx + dz * dz;
    }

    /** One step. Nothing happens while its chunks are still generating; a refused step waits for the next server start. */
    static void run(ServerLevel lv, Place pl, int i) {
        State st = State.of(lv.getServer());
        CompoundTag tag = st.place(pl.key());
        int per = pl.townSteps(), townEnd = pl.towns().size() * per;
        Boolean ok;
        why = "";
        try {
            if (i < townEnd) {
                int n = i / per, k = i % per;
                Town t = pl.towns().get(n);
                if (!ChunkGate.ready(lv, t.x() - 56, t.z() - 56, t.x() + 56, t.z() + 56)) return;
                if (k == 0) ok = streets(lv, pl, t, tag, n);
                else if (!tag.contains("h" + n)) return;          // the streets come first: they give the heights
                else if (k == per - 1) ok = greenery(lv, pl, t);
                else ok = building(lv, pl, t, tag, n, k - 1);
            } else {
                Lot lot = pl.lots().get(i - townEnd);
                int[] b = lot.box();
                if (!ChunkGate.ready(lv, b[0] - 8, b[1] - 8, b[2] + 8, b[3] + 8)) return;
                ok = lot(lv, pl, lot, tag);
            }
        } catch (Exception ex) {
            IndComplex.LOG.warn("living towns: {} step {} failed", pl.id(), i, ex);
            ok = false;
        }
        if (ok) tag.putLong("done", tag.getLong("done") | 1L << i);
        else {
            REFUSED.merge(pl.key(), 1L << i, (a, b) -> a | b);
            String what = i < townEnd ? "town " + i / per + (i % per == 0 ? " streets" : " plot " + (i % per - 1)) + " at " + pl.towns().get(i / per).x() + " " + pl.towns().get(i / per).z()
                    : "sale lot " + pl.lots().get(i - townEnd).id();
            IndComplex.LOG.info("living towns: {} step {} ({}) left out: {}", pl.id(), i, what, why.isEmpty() ? "an error, see above" : why);
        }
        st.setDirty();
    }

    static long refused(Place pl) { return REFUSED.getOrDefault(pl.key(), 0L); }

    // ------------------------------------------------------------------ ground

    static boolean offFixed(int x, int z) {
        for (int[] o : OFF) if (x >= o[0] && x <= o[2] && z >= o[1] && z <= o[3]) return true;
        return false;
    }

    static boolean offLimits(int[] box) {
        for (int[] o : OFF) if (LivingLayout.overlap(o, box)) return true;
        BoundingBox b = new BoundingBox(box[0], -64, box[1], box[2], 320, box[3]);
        return Hooks.reserved(b) || Planned.onLand(b);
    }

    /**
     * The median ground of a plot, or MIN_VALUE when it may not be built on: water, a column whose top block nature does
     * not make, anybody's chest or land near the new floor, or a claim.
     */
    private static int level(ServerLevel lv, int[] box) {
        if (offLimits(box)) return refuse("plot " + box[0] + " " + box[1] + " is off limits");
        int[] hs = new int[(box[2] - box[0] + 1) * (box[3] - box[1] + 1)];
        int n = 0;
        for (int x = box[0]; x <= box[2]; x++) for (int z = box[1]; z <= box[3]; z++) {
            int g = Builder.ground(lv, x, z);
            if (g == Integer.MIN_VALUE) return refuse("water or ground nature did not make at " + x + " " + z);
            hs[n++] = g;
        }
        Arrays.sort(hs);
        int mid = hs[n / 2];
        PlayerThings keep = PlayerThings.find(lv, new BoundingBox(box[0], mid - 12, box[1], box[2], mid + 20, box[3]));
        if (keep.land()) return refuse("claimed land at plot " + box[0] + " " + box[1]);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = box[0]; x <= box[2]; x++) for (int z = box[1]; z <= box[3]; z++)
            for (int y = mid - 4; y <= mid + 10; y++) if (keep.keeps(m.set(x, y, z))) return refuse("something placed at " + x + " " + y + " " + z);
        return mid;
    }

    private static int refuse(String reason) { why = reason; return Integer.MIN_VALUE; }

    private static Style.Set set(String nation) { return Style.forNation(nation, "temperate"); }

    /** Four looks in every nation: its own, then temperate ones where it has fewer. */
    static Style.Variant look(String nation, int look) {
        Style.Set s = set(nation);
        int own = s.variants().length;
        return look % 4 < own ? s.variants()[look % 4] : Style.TEMPERATE.variants()[look % 4 - own];
    }

    // ------------------------------------------------------------------ town

    private static boolean streets(ServerLevel lv, Place pl, Town t, CompoundTag tag, int n) {
        int len = LivingLayout.STREET * 2 + 1, mid = LivingLayout.STREET;
        int[] gx = new int[len], gz = new int[len];
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; i < len; i++) {
            gx[i] = Builder.ground(lv, t.x() - mid + i, t.z());
            gz[i] = Builder.ground(lv, t.x(), t.z() - mid + i);
            if (gx[i] != Integer.MIN_VALUE) seen.add(gx[i]);
            if (gz[i] != Integer.MIN_VALUE) seen.add(gz[i]);
        }
        if (seen.isEmpty()) { why = "no buildable ground anywhere along the streets"; return false; }
        seen.sort(null);
        int h0 = seen.get(seen.size() / 2);
        int[] hx = LivingLayout.profile(gx, mid, h0), hz = LivingLayout.profile(gz, mid, h0);
        Style.Set set = set(pl.nation());
        Plot p = new Plot(lv, 0, h0, 0, 0, t.x() * 31L + t.z());
        List<int[]> traffic = new ArrayList<>();
        for (int u = -mid; u <= mid; u++) for (int v = -LivingLayout.WALK; v <= LivingLayout.WALK; v++) {
            boolean walk = Math.abs(v) == LivingLayout.WALK;
            // the crossing belongs to the carriageway of both streets
            if (!(walk && Math.abs(u) <= LivingLayout.ROAD)) column(lv, p, t.x() + u, t.z() + v, hx[u + mid], walk && Math.abs(u) > LivingLayout.WALK ? set.walk() : set.road());
            if (Math.abs(u) > LivingLayout.WALK) column(lv, p, t.x() + v, t.z() + u, hz[u + mid], walk ? set.walk() : set.road());
            if (v == 0) traffic.add(new int[]{t.x() + u, t.z(), hx[u + mid] + 1});
        }
        for (int u = -mid + 6; u <= mid; u += 14) {
            if (Math.abs(u) <= 8) continue;
            lamp(lv, p, set, t.x() + u, t.z() + LivingLayout.WALK, hx[u + mid]);
            lamp(lv, p, set, t.x() - LivingLayout.WALK, t.z() + u, hz[u + mid]);
        }
        CompoundTag spec = new CompoundTag();
        spec.putString("t", "road");
        spec.putInt("by", h0);
        Builder.writeOps(spec, "ops", p.ops);
        Builder.submit(lv, p, null, spec);
        net.indcomplex.traffic.RoadNet.captureStreet(lv, pl.nation(), "town street", traffic, LivingLayout.ROAD * 2 + 1);
        TownData.get(lv).addBox(new BoundingBox(t.x() - mid, -64, t.z() - LivingLayout.WALK, t.x() + mid, 320, t.z() + LivingLayout.WALK));
        TownData.get(lv).addBox(new BoundingBox(t.x() - LivingLayout.WALK, -64, t.z() - mid, t.x() + LivingLayout.WALK, 320, t.z() + mid));
        ListTag h = new ListTag();
        h.add(new net.minecraft.nbt.IntArrayTag(hx));
        h.add(new net.minecraft.nbt.IntArrayTag(hz));
        tag.put("h" + n, h);
        return true;
    }

    /** One street column: left out entirely where the ground is water or anybody's. */
    private static void column(ServerLevel lv, Plot p, int x, int z, int h, Block top) {
        int[] cell = {x, z, x, z};
        int g = Builder.ground(lv, x, z);
        if (g == Integer.MIN_VALUE || offLimits(cell)) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = Math.min(h, g) - 1; y <= Math.max(h, g) + 5; y++) {
            BlockState s = lv.getBlockState(m.set(x, y, z));
            if (!PlayerThings.natural(s)) return;
        }
        p.ops.add(new Plot.Op(new BlockPos(x, h, z), top.defaultBlockState(), null));
        for (int y = h - 1; y >= h - 8 && y > g; y--) p.ops.add(new Plot.Op(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState(), null));
        for (int y = h + 1; y <= Math.max(h, g) + 4; y++) p.ops.add(new Plot.Op(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), null));
    }

    private static void lamp(ServerLevel lv, Plot p, Style.Set set, int x, int z, int h) {
        if (Builder.ground(lv, x, z) == Integer.MIN_VALUE || offLimits(new int[]{x, z, x, z})) return;
        for (int y = 1; y <= 3; y++) p.ops.add(new Plot.Op(new BlockPos(x, h + y, z), set.lampPost().defaultBlockState(), null));
        p.ops.add(new Plot.Op(new BlockPos(x, h + 4, z), Blocks.LANTERN.defaultBlockState(), null));
    }

    private static boolean building(ServerLevel lv, Place pl, Town t, CompoundTag tag, int n, int k) {
        LivingLayout.Item it = LivingLayout.town(t.x(), t.z(), t.market()).get(k);
        int ground = level(lv, it.full());
        if (ground == Integer.MIN_VALUE) return false;
        int[] h = tag.getList("h" + n, 11).getIntArray(it.cross() ? 1 : 0);
        int along = it.cross() ? (it.z0() + it.z1()) / 2 - t.z() : (it.x0() + it.x1()) / 2 - t.x();
        int by = h[Math.max(0, Math.min(h.length - 1, along + LivingLayout.STREET))];
        if (Math.abs(by - ground) > 8) { why = "the street is at y" + by + ", the plot's ground at y" + ground; return false; }
        CompoundTag spec = spec(pl, it.type().name(), by, it.ox(), it.oz(), it.rot(), k % 4);
        submit(lv, spec, it.full(), by);
        return true;
    }

    private static boolean greenery(ServerLevel lv, Place pl, Town t) {
        List<LivingLayout.Item> items = LivingLayout.town(t.x(), t.z(), t.market());
        Style.Set set = set(pl.nation());
        Plot p = new Plot(lv, 0, 0, 0, 0, t.x() * 17L + t.z());
        for (int dx = -48; dx <= 48; dx += 8) for (int dz = -48; dz <= 48; dz += 8) {
            if (Math.abs(dx) <= 8 || Math.abs(dz) <= 8) continue;
            // scattered, not an orchard: a gap here and there and each tree a little off its place
            int mix = Math.floorMod((t.x() + dx) * 73428767 ^ (t.z() + dz) * 9122713, 75);
            if (mix % 3 == 0) continue;
            int x = t.x() + dx + mix / 3 % 5 - 2, z = t.z() + dz + mix / 15 % 5 - 2;
            int[] crown = {x - 3, z - 3, x + 3, z + 3};
            if (items.stream().anyMatch(it -> LivingLayout.overlap(it.full(), crown))) continue;
            tree(lv, p, set, x, z);
        }
        CompoundTag spec = new CompoundTag();
        spec.putString("t", "road");
        spec.putInt("by", p.oy);
        Builder.writeOps(spec, "ops", p.ops);
        Builder.submit(lv, p, null, spec);
        Residents.onDistrictBuilt(lv, new BlockPos(t.x(), Math.max(Builder.ground(lv, t.x() + 20, t.z() + 20), 64), t.z()), pl.nation(), "town");
        return true;
    }

    /** A tree on natural ground, only into air. */
    private static void tree(ServerLevel lv, Plot p, Style.Set set, int x, int z) {
        if (offLimits(new int[]{x - 2, z - 2, x + 2, z + 2})) return;
        int g = Builder.ground(lv, x, z);
        if (g == Integer.MIN_VALUE) return;
        Block log = set == Style.SNOW ? Blocks.SPRUCE_LOG : set == Style.JUNGLE ? Blocks.JUNGLE_LOG : set == Style.COAST ? Blocks.BIRCH_LOG
                : set == Style.DESERT || set == Style.MESA ? Blocks.ACACIA_LOG : Blocks.OAK_LOG;
        Block leaf = set == Style.SNOW ? Blocks.SPRUCE_LEAVES : set == Style.JUNGLE ? Blocks.JUNGLE_LEAVES : set == Style.COAST ? Blocks.BIRCH_LEAVES
                : set == Style.DESERT || set == Style.MESA ? Blocks.ACACIA_LEAVES : Blocks.OAK_LEAVES;
        BlockState leaves = leaf.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        int h = 4 + Math.floorMod(x * 7 + z, 2);
        for (int y = 1; y <= h + 1; y++) if (!PlayerThings.natural(lv.getBlockState(new BlockPos(x, g + y, z)))) return;
        for (int y = 1; y <= h; y++) p.ops.add(new Plot.Op(new BlockPos(x, g + y, z), log.defaultBlockState(), null));
        for (int dy = h - 2; dy <= h + 1; dy++) {
            int r = dy >= h + 1 ? 1 : 2;
            for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
                if (Math.abs(dx) == r && Math.abs(dz) == r || dx == 0 && dz == 0 && dy <= h) continue;
                BlockPos at = new BlockPos(x + dx, g + dy, z + dz);
                if (lv.getBlockState(at).isAir()) p.ops.add(new Plot.Op(at, leaves, null));
            }
        }
    }

    // ------------------------------------------------------------------ lots

    static LivingLayout.T house(int size) {
        return switch (size) { case 0 -> LivingLayout.T.COTTAGE; case 1 -> LivingLayout.T.HOUSE; default -> LivingLayout.T.ROW; };
    }

    public static int[] homeBox(Lot lot) {
        LivingLayout.T t = house(lot.size());
        int x0 = lot.box()[0] + (lot.box()[2] - lot.box()[0] + 1 - t.w) / 2, z0 = lot.box()[1] + 3;
        return new int[]{x0 - 1, z0 - 3, x0 + t.w, z0 + t.d - 1 + t.back};
    }

    /** The town-plan house price for the area sold; bare land the same rule at the land finish. */
    static long price(String nation, Lot lot) {
        int[] b = lot.ready() ? homeBox(lot) : lot.box();
        return LotPrice.of(nation, "house", (b[2] - b[0] + 1) * (b[3] - b[1] + 1), lot.ready() ? LotPrice.BUILT : LotPrice.LAND);
    }

    private static boolean lot(ServerLevel lv, Place pl, Lot lot, CompoundTag tag) {
        PropertyData pd = PropertyData.get(lv.getServer().overworld());
        for (Claim c : pd.exts) if (c.key.equals(lot.id())) return true;          // sold or on sale already
        int[] b = lot.box();
        int by = level(lv, b);
        if (by == Integer.MIN_VALUE) return false;
        int[] sale = lot.ready() ? homeBox(lot) : b;
        CompoundTag spec;
        if (lot.ready()) {
            spec = spec(pl, house(lot.size()).name(), by, sale[0] + 1, sale[1] + 3, 0, lot.look());
        } else spec = spec(pl, "BARE", by, b[0], b[1], 0, lot.look());
        spec.putIntArray("pad", b);
        submit(lv, spec, b, by);
        CompoundTag sell = new CompoundTag();
        sell.putString("id", lot.id());
        sell.putIntArray("box", sale);
        sell.putInt("y", by);
        sell.putLong("price", price(pl.nation(), lot));
        sell.putString("nation", pl.nation());
        sell.putBoolean("house", lot.ready());
        if (lot.ready()) sell.putLong("wall", new BlockPos(sale[0] + 1, by + 1, sale[1] + 3).asLong());
        CompoundTag sales = State.of(lv.getServer()).place("sales");
        sales.put(lot.id(), sell);
        return true;
    }

    /** Puts a lot on sale once its building job is over (the builder runs its jobs in turn). True when one was handled. */
    static boolean register(ServerLevel lv) {
        State st = State.of(lv.getServer());
        CompoundTag sales = st.data.getCompound("sales");
        if (sales.isEmpty()) return false;
        String id = sales.getAllKeys().iterator().next();
        CompoundTag s = sales.getCompound(id);
        int[] b = s.getIntArray("box");
        if (!ChunkGate.ready(lv, b[0], b[1], b[2], b[3])) return true;
        sales.remove(id);
        st.setDirty();
        // a house that was never built (somebody claimed the ground first) is not sold as one
        if (s.getBoolean("house") && lv.getBlockState(BlockPos.of(s.getLong("wall"))).isAir()) return true;
        int y = s.getInt("y");
        PropertyExt.register(lv, id, new BlockPos(b[0], y - 4, b[1]), new BlockPos(b[2], y + 40, b[3]), "house", s.getLong("price"), s.getString("nation"));
        return true;
    }

    // ------------------------------------------------------------------ the plot of one building

    private static CompoundTag spec(Place pl, String kind, int by, int ox, int oz, int rot, int look) {
        CompoundTag s = Unfinished.site("living", new BlockPos(ox, by, oz), pl.nation());
        s.putString("kind", kind);
        s.putString("town", Character.toUpperCase(pl.id().charAt(0)) + pl.id().substring(1).replace('_', ' '));
        s.putInt("by", by);
        s.putInt("ox", ox);
        s.putInt("oz", oz);
        s.putInt("rot", rot);
        s.putInt("look", look);
        s.putLong("seed", ox * 341873128712L + oz * 132897987541L);
        return s;
    }

    private static void submit(ServerLevel lv, CompoundTag spec, int[] box, int by) {
        BoundingBox full = new BoundingBox(box[0], -64, box[1], box[2], 320, box[3]);
        Builder.submit(lv, plot(lv, spec), full, spec);
        TownData.get(lv).addBox(full);
    }

    /** Also what townlife/Unfinished calls to take a half built plot up again. */
    public static Plot plot(ServerLevel lv, CompoundTag s) {
        String nation = s.getString("nation"), kind = s.getString("kind");
        Style.Set set = set(nation);
        Style.Variant v = look(nation, s.getInt("look"));
        Plot p = new Plot(lv, s.getInt("ox"), s.getInt("by"), s.getInt("oz"), s.getInt("rot"), s.getLong("seed"));
        boolean forSale = s.contains("pad");
        if (forSale) {
            int[] pad = s.getIntArray("pad");
            for (int x = pad[0]; x <= pad[2]; x++) for (int z = pad[1]; z <= pad[3]; z++)
                p.pre.add(new Plot.Op(new BlockPos(x, p.oy, z), (z - pad[1] < 2 ? set.walk() : set.yard()).defaultBlockState(), null));
            if (kind.equals("BARE")) for (int x : new int[]{pad[0], pad[2]}) for (int z : new int[]{pad[1] + 2, pad[3]})
                p.pre.add(new Plot.Op(new BlockPos(x, p.oy + 1, z), v.fence().defaultBlockState(), null));
        }
        Houses.Ctx c = new Houses.Ctx(set, v, nation, s.getString("town"));
        switch (kind) {
            case "COTTAGE" -> Houses.cottage(p, c);
            case "HOUSE" -> Houses.house2(p, c);
            case "ROW" -> Houses.townhouses(p, c);
            case "APART" -> Houses.apartments(p, c);
            case "STORE" -> Houses.store(p, c);
            case "CAFE" -> Houses.cafe(p, c);
            case "LAUNDRY" -> Houses.laundromat(p, c);
            case "PARK" -> Houses.park(p, c);
            default -> { }
        }
        if (forSale) p.npcs.clear();          // nobody lives in a house that is for sale
        return p;
    }
}
