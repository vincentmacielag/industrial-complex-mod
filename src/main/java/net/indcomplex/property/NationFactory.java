/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.property;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.property.FinishedPlan.Rect;
import net.indcomplex.property.FinishedPlan.Site;
import net.indcomplex.world.Arch;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.SafeSwap;
import net.indcomplex.world.SpawnRoads;
import net.indcomplex.world.arch.Tpl;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class NationFactory {
    private NationFactory() {}
    private static final int VERSION = 1;

    /** Lot ids (as of this server) with the building standing, and the picked ones still waiting. */
    private static final Set<String> STANDING = new HashSet<>(), WAITING = new HashSet<>();
    private static final Set<String> NO_TEMPLATE = new HashSet<>();
    private static final ArrayDeque<String> ORDERED = new ArrayDeque<>();
    /** Lots of this run that got nothing because something stands on them, and who ordered which lot: for the operator's answer. */
    private static final Map<String, String> REFUSED = new HashMap<>();
    private static final Map<String, CommandSourceStack> ASKED = new HashMap<>();
    private static boolean ordering;
    private static int ticks = -1;

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            STANDING.clear(); WAITING.clear(); NO_TEMPLATE.clear(); ORDERED.clear(); REFUSED.clear(); ASKED.clear(); ordering = false; ticks = 0;
            Data d = Data.get(e.getServer().overworld());   // known from the last session: no moment after a restart when a pending lot can be bought
            STANDING.addAll(d.built); WAITING.addAll(d.picked);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (ticks >= 0 && ++ticks >= 260 && ticks % 40 == 0) tick(e.getServer()); });   // after CityLots (200)
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("finished")
                        .then(Commands.literal("list").executes(c -> list(c.getSource())))
                        .then(Commands.literal("build").then(Commands.argument("lot", StringArgumentType.word())
                                .executes(c -> order(c.getSource(), StringArgumentType.getString(c, "lot"))))))));
    }

    /** {width, depth} of the finished building standing on this lot, else null. */
    public static int[] size(Claim c) {
        if (c.key == null || !STANDING.contains(c.key)) return null;
        Site s = FinishedPlan.of(c.key);
        return s == null ? null : new int[]{s.w(), s.d()};
    }
    /** Picked for a building that is not there yet: must not be sold as it is. */
    public static boolean waiting(Claim c) { return c.key != null && WAITING.contains(c.key); }
    /** For PlotDistricts' price refresh. */
    static boolean standing(ServerLevel ow, String lot) { return Data.get(ow).built.contains(lot); }
    static long finished(String nation, String kind, String lot, int lotArea) {
        Site s = FinishedPlan.of(lot);
        return LotPrice.list(nation, kind, false, lotArea, s == null ? 0 : s.w(), s == null ? 0 : s.d());
    }
    /** Any lot a building is or may be on: the district's own posts and boards stay off it. */
    static boolean taken(ServerLevel ow, String lot) { Data d = Data.get(ow); return d.built.contains(lot) || d.picked.contains(lot); }

    /** Also called right after the district lots are registered, so a lot that gets a building is never on sale as bare land first. */
    static void tick(MinecraftServer server) {
        try {
            if (!net.indcomplex.map.NationMap.mapMode) return;
            ServerLevel ow = server.overworld();
            PropertyData pd = PropertyData.get(ow);
            Data data = Data.get(ow);
            for (Site s : FinishedPlan.sites()) site(ow, pd, data, s);
        } catch (Exception e) { IndComplex.LOG.warn("finished lots: tick failed", e); ticks = -1; }
    }

    private static void site(ServerLevel ow, PropertyData pd, Data data, Site s) {
        PlotDistricts.D dist = PlotDistricts.placed(ow, district(s));
        if (dist == null) return;
        int[] tpl = Arch.landmarkSize(s.folder(), s.art());
        if (tpl == null && NO_TEMPLATE.add(s.folder() + "/" + s.art())) IndComplex.LOG.info("finished lots: no template {}/{}, {} has no finished {} yet", s.folder(), s.art(), s.nation(), s.kind());
        int need = tpl == null ? 0 : s.count();
        for (int i : s.lots()) if (data.built.contains(s.lot(i))) {
            need--; STANDING.add(s.lot(i));
            for (Claim c : pd.exts) if (c.key.equals(s.lot(i)) && c.owner == null && c.bw == 0) price(pd, s, dist, c);   // built before lots kept the building's size
        }
        for (int i : s.lots()) {
            String id = s.lot(i);
            if (data.built.contains(id)) continue;
            Claim c = claim(pd, id);
            PlotDistricts.P p = dist.plots().get(i);
            // version done but not built = SafeSwap found something else than bare land there and left it: take the next one
            FinishedPlan.Fit fit = need > 0 && c != null && c.owner == null && !owned(pd, c) && SafeSwap.version(ow, key(id)) < VERSION ? fit(pd, s, dist, p, c, tpl) : null;
            if (fit == null) { release(pd, data, id, c, p); continue; }
            need--;
            if (data.picked.add(id)) {
                data.copy.put(id, freeCopy(data, s, id)); data.setDirty();
                IndComplex.LOG.info("finished lots: {}: {} lot {} at {},{} picked", s.nation(), s.kind(), id, c.x0, c.z0);
            }
            WAITING.add(id);
            Rect r = fit.claim();
            if (c.x0 != r.x0() || c.x1 != r.x1() || c.z0 != r.z0() || c.z1 != r.z1()) { c.x0 = r.x0(); c.x1 = r.x1(); c.z0 = r.z0(); c.z1 = r.z1(); pd.setDirty(); }
            if (PlotDistricts.levelled(ow, dist.id(), c.x0, c.z0, c.x1, c.z1)) add(ow, dist, s, id, p, fit, data.copy.getOrDefault(id, 0));   // the district's ground comes first
        }
    }

    /** A picked lot that gets no building after all is sold as the land it was. */
    private static void release(PropertyData pd, Data data, String id, Claim c, PlotDistricts.P p) {
        WAITING.remove(id);
        if (!data.picked.remove(id)) return;
        data.copy.remove(id); data.setDirty();
        if (c != null && c.owner == null) { c.x0 = p.x0(); c.x1 = p.x1(); c.z0 = p.z0(); c.z1 = p.z1(); pd.setDirty(); }
        IndComplex.LOG.info("finished lots: {} gets no building, sold as land", id);
    }

    private static int freeCopy(Data data, Site s, String id) {
        Set<Integer> used = new HashSet<>();
        for (int i : s.lots()) { String o = s.lot(i); if (!o.equals(id) && (data.built.contains(o) || data.picked.contains(o))) used.add(data.copy.getOrDefault(o, 0)); }
        int n = 0;
        while (used.contains(n)) n++;
        return n;
    }

    private static FinishedPlan.Fit fit(PropertyData pd, Site s, PlotDistricts.D dist, PlotDistricts.P p, Claim own, int[] tpl) {
        Rect lot = new Rect(p.x0(), p.z0(), p.x1(), p.z1());
        List<Rect> claims = new ArrayList<>();
        for (Claim q : all(pd)) if (q != own) claims.add(new Rect(q.x0, q.z0, q.x1, q.z1));
        List<Rect> never = new ArrayList<>();
        for (int[] r : new int[][]{dist.road(), dist.walk(), dist.entry()}) never.add(new Rect(r[0], r[1], r[2], r[3]));
        return FinishedPlan.fit(lot, FinishedPlan.front(lot, p.sx(), p.sz()), tpl[0], tpl[1], s.keep(), claims, never);
    }

    private static PlotDistricts.D district(Site s) {
        for (PlotDistricts.D d : PlotDistricts.load()) if (d.id().equals(s.district())) return d;
        return null;
    }
    private static Claim claim(PropertyData pd, String id) {
        for (Claim q : pd.exts) if (q.key.equals(id)) return q;
        return null;
    }
    private static List<Claim> all(PropertyData pd) {
        List<Claim> cs = new ArrayList<>(pd.deeds); cs.addAll(pd.lots.values()); cs.addAll(pd.exts);
        return cs;
    }
    private static String key(String lot) { return "factory032:" + lot; }   // the name the first factories were saved under

    private static boolean owned(PropertyData pd, Claim lot) {
        for (Claim q : all(pd)) if (q.owner != null && q.x0 <= lot.x1 && q.x1 >= lot.x0 && q.z0 <= lot.z1 && q.z1 >= lot.z0) return true;
        return false;
    }

    private static void add(ServerLevel ow, PlotDistricts.D dist, Site s, String id, PlotDistricts.P p, FinishedPlan.Fit fit, int copy) {
        int y = dist.y();
        Rect r = fit.claim();
        Direction front = FinishedPlan.front(new Rect(p.x0(), p.z0(), p.x1(), p.z1()), p.sx(), p.sz());
        FinishedPlan.Copy look = FinishedPlan.look(s, copy);
        BoundingBox box = new BoundingBox(r.x0(), y, r.z0(), r.x1(), y + 40, r.z1());
        SafeSwap.add(ow, key(id), VERSION, box, new SafeSwap.Plan() {
            @Override public void draw(Canvas c) {
                Map<Block, Block> swap = blocks(look.swap());
                Arch.Placed made = Tpl.landmark((x, yy, z, st) -> {
                    if (!fit.window().contains(r.x0() + x, r.z0() + z)) return;
                    Block to = swap.get(st.getBlock());
                    c.set(x, yy, z, cutBack(to == null ? st : to.withPropertiesOf(st), fit.window(), r.x0() + x, r.z0() + z));
                }, s.folder(), s.art(), fit.ox() - r.x0(), 0, fit.oz() - r.z0(), front, look.mirror(), look.sign());
                if (made == null) throw new IllegalStateException("no " + s.folder() + " template for " + s.nation());
                if (!s.kind().equals("workshop")) for (var l : made.labels()) c.label(l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
            }
            // the district's own corner posts: emptied where the building does not use the cell
            @Override public List<SafeSwap.Plan> old() {
                return List.of(c -> {
                    for (int x : new int[]{p.x0() - r.x0(), p.x1() - r.x0()}) for (int z : new int[]{p.z0() - r.z0(), p.z1() - r.z0()})
                        for (int k = 1; k <= 2; k++) c.set(x, k, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                });
            }
            @Override public boolean ours(BlockPos at, Block b) { return at.getY() == y && ground(b.defaultBlockState()); }
            @Override public void after(ServerLevel lv) { built(lv, s, dist, id); if (s.kind().equals("workshop")) nameBoard(lv, id, s, y, fit, front, look.mirror()); }
            @Override public String would() { return "get the finished " + s.nation() + " " + s.kind(); }
            @Override public boolean onlyBare() { return true; }
            @Override public void refused(String found) {
                REFUSED.put(id, found);
                CommandSourceStack src = ASKED.remove(id);
                if (src != null) src.sendFailure(Component.literal(nothingBuilt(id)));
            }
        });
    }

    /** A fence, wall or pane at the edge of what is drawn keeps no arm toward the part that was cut off. */
    private static BlockState cutBack(BlockState s, Rect window, int x, int z) {
        Block b = s.getBlock();
        if (!(b instanceof FenceBlock || b instanceof WallBlock || b instanceof IronBarsBlock)) return s;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (window.contains(x + d.getStepX(), z + d.getStepZ())) continue;
            var arm = b.getStateDefinition().getProperty(d.getSerializedName());
            if (arm == null) continue;
            s = without(s, arm);
            if (b instanceof WallBlock) s = s.setValue(WallBlock.UP, true);
        }
        return s;
    }
    private static <T extends Comparable<T>> BlockState without(BlockState s, Property<T> arm) {
        return arm.getValue(arm.getValueClass() == Boolean.class ? "false" : "none").map(v -> s.setValue(arm, v)).orElse(s);
    }

    private static Map<Block, Block> blocks(Map<String, String> ids) {
        Map<Block, Block> out = new HashMap<>();
        ids.forEach((a, b) -> {
            var from = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(a));
            var to = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(b));
            if (from.isPresent() && to.isPresent()) out.put(from.get(), to.get());
            else IndComplex.LOG.warn("finished lots: unknown block in swap {} -> {}", a, b);
        });
        return out;
    }

    private static boolean ground(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(net.minecraft.tags.BlockTags.SAND) || s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                || s.is(Blocks.POLISHED_ANDESITE) || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.SNOW_BLOCK) || s.is(net.minecraft.tags.BlockTags.TERRACOTTA);
    }

    /** The building stands: from now on a finished one, at the finished price. */
    private static void built(ServerLevel ow, Site s, PlotDistricts.D dist, String id) {
        Data data = Data.get(ow);
        data.built.add(id); data.picked.remove(id); data.setDirty();
        STANDING.add(id); WAITING.remove(id);
        PropertyData pd = PropertyData.get(ow);
        for (Claim c : pd.exts) if (c.key.equals(id) && c.owner == null) {
            price(pd, s, dist, c);
            IndComplex.LOG.info("finished lots: {}: finished {} on {} at {},{}, ${}", s.nation(), s.kind(), id, c.x0, c.z0, c.price);
        }
    }

    /** A workshop's name stands on the dark panel of its front, like an estate workshop's: the lot remembers the panel's two end cells. */
    private static void nameBoard(ServerLevel ow, String id, Site s, int y, FinishedPlan.Fit fit, Direction front, boolean mirror) {
        double[] l = Tpl.label(s.folder(), s.art());
        int[] panel = net.indcomplex.factions.Estate.panel(s.nation()), tpl = Arch.landmarkSize(s.folder(), s.art());
        PropertyData pd = PropertyData.get(ow);
        Claim c = claim(pd, id);
        if (l == null || panel == null || tpl == null || c == null) return;
        c.signs.clear();
        for (int dx : panel) {
            int lx = (int) Math.floor(l[0] + dx), lz = (int) Math.floor(l[2]);
            if (mirror) lx = tpl[0] - 1 - lx;
            Rect w = FinishedPlan.world(tpl[0], tpl[1], front, lx, lz, lx, lz);
            c.signs.add(new BlockPos(fit.ox() + w.x0(), y + (int) Math.floor(l[1]), fit.oz() + w.z0()).asLong());
        }
        pd.setDirty();
    }
    /** The name a finished workshop's board shows while it is for sale; null = the design's own. */
    static String sign(ServerLevel ow, Claim c) {
        Site s = c.key == null ? null : FinishedPlan.of(c.key);
        Data d = Data.get(ow);
        return s == null || !d.built.contains(c.key) ? null : FinishedPlan.look(s, d.copy.getOrDefault(c.key, 0)).sign();
    }

    /** Priced by the building, not the lot: the same as when it is relisted after a sell-back. */
    private static void price(PropertyData pd, Site s, PlotDistricts.D dist, Claim c) {
        PlotDistricts.P p = dist.plots().get(Integer.parseInt(c.key.substring(c.key.lastIndexOf('p') + 1)));
        boolean turned = p.sz() >= p.z0() && p.sz() <= p.z1();   // the street is west or east: the building's width runs north-south
        PropertyExt.building(c, turned ? s.d() : s.w(), turned ? s.w() : s.d());
        c.land = false;   // no longer bare land: it must never be listed at the land rate again
        c.price = PropertyExt.listPrice(c);
        pd.setDirty();
    }

    // ---- the operator's "build it now" ----

    private static String nothingBuilt(String lot) { return lot + ": nothing built, the lot is not bare (" + REFUSED.get(lot) + "); it is sold as land"; }

    private static int list(CommandSourceStack src) {
        Data d = Data.get(src.getServer().overworld());
        for (Site s : FinishedPlan.sites()) for (int i : s.lots()) {
            String id = s.lot(i);
            if (d.built.contains(id) || d.picked.contains(id)) src.sendSuccess(() -> Component.literal(id + " " + s.kind() + (d.built.contains(id) ? " built" : " waiting")), false);
        }
        return 1;
    }

    private static int order(CommandSourceStack src, String lot) {
        Data d = Data.get(src.getServer().overworld());
        List<String> add = new ArrayList<>();
        for (String id : d.picked) if (lot.equals("all") || id.equals(lot)) add.add(id);
        Collections.sort(add);
        add.removeIf(ORDERED::contains);
        if (add.isEmpty() && REFUSED.containsKey(lot)) { src.sendFailure(Component.literal(nothingBuilt(lot))); return 0; }
        if (add.isEmpty()) { src.sendFailure(Component.literal(d.built.contains(lot) ? lot + " already stands" : "no lot is waiting for a building under " + lot + " (/indc finished list)")); return 0; }
        ORDERED.addAll(add);
        for (String id : add) ASKED.put(id, src);
        src.sendSuccess(() -> Component.literal("building " + add.size() + " lot(s), one at a time; the server log says when each stands"), true);
        if (!ordering) next(src.getServer());
        return add.size();
    }

    private static final int LOADS_PER_TICK = 4;

    /** Loads the next ordered lot's chunks, a few per tick, lays its ground, lets SafeSwap build, then unloads what it loaded. */
    private static void next(MinecraftServer server) {
        String id = ORDERED.peek();
        ordering = id != null;
        if (id == null) return;
        ServerLevel ow = server.overworld();
        Claim c = claim(PropertyData.get(ow), id);
        Site s = FinishedPlan.of(id);
        if (c == null || s == null) { ORDERED.poll(); next(server); return; }
        List<ChunkPos> forced = new ArrayList<>();
        ArrayDeque<ChunkPos> toLoad = new ArrayDeque<>();
        // one chunk more on every side: the district's edge blends with its neighbours
        for (int cx = (c.x0 >> 4) - 1; cx <= (c.x1 >> 4) + 1; cx++) for (int cz = (c.z0 >> 4) - 1; cz <= (c.z1 >> 4) + 1; cz++)
            toLoad.add(new ChunkPos(cx, cz));
        int[] t = {0};
        SpawnRoads.poll(() -> {
            if (!server.isRunning()) return true;
            if (!toLoad.isEmpty()) {
                for (int n = 0; n < LOADS_PER_TICK && !toLoad.isEmpty(); n++) {
                    ChunkPos p = toLoad.poll();
                    if (ow.setChunkForced(p.x, p.z, true)) forced.add(p);
                }
                return false;
            }
            Data d = Data.get(ow);
            boolean done = d.built.contains(id) || !d.picked.contains(id);
            if (!done && ++t[0] < 2400) {
                if (t[0] % 20 == 0) PlotDistricts.level(ow, s.district(), c.x0, c.z0, c.x1, c.z1);
                return false;
            }
            if (d.built.contains(id)) IndComplex.LOG.info("finished lots: ordered lot {} stands", id);
            else IndComplex.LOG.warn("finished lots: ordered lot {} was not built (see the lines above)", id);
            for (ChunkPos p : forced) ow.setChunkForced(p.x, p.z, false);
            ASKED.remove(id);
            ORDERED.poll(); next(server);
            return true;
        });
    }

    static final class Data extends SavedData {
        final Set<String> built = new HashSet<>(), picked = new HashSet<>();
        /** Which of the city's looks a lot has; missing = the first. */
        final Map<String, Integer> copy = new HashMap<>();
        static Data get(ServerLevel ow) { return ow.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_nation_factories"); }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag b = new ListTag(); for (String s : built) b.add(StringTag.valueOf(s)); t.put("built", b);
            ListTag p = new ListTag(); for (String s : picked) p.add(StringTag.valueOf(s)); t.put("picked", p);
            CompoundTag c = new CompoundTag(); copy.forEach(c::putInt); t.put("copy", c);
            return t;
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data x = new Data();
            for (Tag s : t.getList("built", Tag.TAG_STRING)) x.built.add(s.getAsString());
            for (Tag s : t.getList("picked", Tag.TAG_STRING)) x.picked.add(s.getAsString());
            CompoundTag c = t.getCompound("copy"); for (String k : c.getAllKeys()) x.copy.put(k, c.getInt(k));
            return x;
        }
    }
}
