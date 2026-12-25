/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.factions.PlayerThings;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@EventBusSubscriber(modid = IndComplex.MODID)
public final class Facility {
    private Facility() {}

    /** Also the values of "looks" in refinery_layout.json. */
    public static final String[] LOOKS = {"steelworks", "brick", "concrete", "glasshouse"};
    public static final int PRICE = 350_000;

    private static final int RETRY = 20;
    private static final int COLUMNS_A_TICK = 64, SCAN_A_TICK = 3000, CLEAR_UP = 48, FILL_DOWN = 12, FLAGS = 2 | 16;

    /** Orders the whole facility. Null = ordered and paid, else the sentence to show. */
    public static String order(ServerPlayer p, RefinerySite s, String look) {
        if (!Lanes.on("oil")) return "Oil refineries are switched off on this server.";
        if (!OilStaff.member(p, s)) return "That is not your refinery.";
        if (!List.of(LOOKS).contains(look)) return "The builders do not know that look.";
        Orders orders = Orders.get(p.server);
        Order old = orders.sites.get(s.plot);
        if (s.facility || old != null && !old.cancelled) return "The refinery building is already ordered.";
        if (old != null && !old.look.equals(look)) return "Part of the " + old.look + " building already stands. Order the " + old.look + " look to finish it.";
        OilPlots.Plot plot = OilPlots.plot(s.plot);
        if (plot == null) return "This plot is not on the map.";
        ServerLevel lv = p.server.overworld();
        Integer floor = old != null ? Integer.valueOf(old.floor) : OilFlat.level(p.server, s.plot);
        if (floor == null) floor = ground(lv, plot);      // a levelled field sets the pad's height: no step between them
        if (floor == null) return "Stand on your oil plot to order the building: the crew has to see the ground.";
        if (occupied(lv, plot, floor, old == null ? java.util.Set.of() : builders(plot, old.look, floor)))
            return "Somebody's containers, machines or signs stand on the pad. Move them first.";
        long cost = price(p.server, s.plot);
        if (!charge(p, s, cost, "Refinery building")) return "The refinery building costs " + OilLand.money(cost) + " and the account cannot pay it.";
        Order o = old != null ? old : new Order(look, floor);
        o.cancelled = false;
        o.paid = cost;
        o.start = o.built.cardinality();
        orders.sites.put(s.plot, o);
        orders.setDirty();
        s.look = look;
        OilSites.get(p.server).setDirty();
        return null;
    }

    /** What ordering costs now: the whole price, or the unbuilt share of a cancelled building. */
    public static long price(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        if (o == null || !o.cancelled) return PRICE;
        Plan plan = plan(o.look);
        int size = plan.w * plan.d;
        return (long) PRICE * Math.max(0, size - o.built.cardinality()) / size;
    }

    /** What cancelling pays back now: the builders' refund share of what is not built yet. */
    public static long cancelBack(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        if (o == null || o.cancelled || o.complete) return 0;
        Plan plan = plan(o.look);
        return net.indcomplex.construct.Catalogue.refund(o.paid, o.built.cardinality() - o.start, plan.w * plan.d - o.start);
    }

    /** Stops a running building order: what stands stays, the unbuilt part is paid back. Null = nothing to cancel, else what happened. */
    public static String cancel(ServerPlayer p, RefinerySite s) {
        if (!OilStaff.manages(p, s)) return "Only the owner (or a partner of the company) can cancel the order.";
        Orders orders = Orders.get(p.server);
        Order o = orders.sites.get(s.plot);
        if (s.facility || o == null || o.cancelled || o.complete) return "No building order is running.";
        long back = cancelBack(p.server, s.plot);
        o.cancelled = true;
        if (o.built.isEmpty()) orders.sites.remove(s.plot);
        orders.setDirty();
        OilStaff.pay(p.server, s, back, "Refinery building cancelled");
        long equipment = OilInstall.refundAll(p.server, s);
        return "Cancelled. What is built stays. Refund " + OilLand.money(back) + (equipment > 0 ? " and " + OilLand.money(equipment) + " for the equipment." : ".");
    }

    /** True for a block the builders put up on a refinery pad. */
    static boolean part(ServerLevel lv, BlockPos pos, BlockState state) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD || state.isAir()) return false;
        OilPlots.Plot plot = OilPlots.at(pos.getX(), pos.getZ());
        if (plot == null || !plot.pad().has(pos.getX(), pos.getZ())) return false;
        Order o = Orders.get(lv.getServer()).sites.get(plot.id());
        if (o == null) return false;
        OilPlots.Rect r = plot.pad();
        int x = pos.getX(), z = pos.getZ(), u, v;
        switch (plot.rot() & 3) {
            case 1 -> { u = z - r.z0(); v = r.x1() - x; }
            case 2 -> { u = r.x1() - x; v = r.z1() - z; }
            case 3 -> { u = r.z1() - z; v = x - r.x0(); }
            default -> { u = x - r.x0(); v = z - r.z0(); }
        }
        Plan plan = plan(o.look);
        if (u < 0 || v < 0 || u >= plan.w || v >= plan.d || !o.built.get(v * plan.w + u)) return false;
        BlockState[] col = plan.columns[v * plan.w + u];
        int y = pos.getY() - o.floor;
        return col != null && y >= 0 && y < col.length && col[y] != null && !col[y].isAir() && state.is(col[y].getBlock());
    }

    /** Orders tank number 0..7 for one product. OilPlant puts it on its pad. */
    public static String orderTank(ServerPlayer p, RefinerySite s, int number, Product holds) {
        if (!Lanes.on("oil")) return "Oil refineries are switched off on this server.";
        if (!OilStaff.member(p, s)) return "That is not your refinery.";
        if (!s.facility) return "The builders put up the refinery first.";
        if (number < 0 || number >= RefinerySite.TANKS || s.tanks.containsKey(number)) return "That tank is already ordered.";
        int price = UnitKind.TANK.price;
        if (!charge(p, s, price, "Refinery storage tank")) return "A storage tank costs " + OilLand.money(price) + " and the account cannot pay it.";
        s.tanks.put(number, holds);
        OilSites.get(p.server).setDirty();
        return null;
    }

    /** The floor height an order was made for, finished or not. */
    static Integer orderedFloor(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        return o == null ? null : o.floor;
    }

    /** The floor the finished building stands on, or null while it is not complete. */
    static Integer floor(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        return o == null || !o.complete ? null : o.floor;
    }

    /** True once the building has been ordered and paid, built or not. */
    static boolean ordered(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        return o != null && !o.cancelled;
    }

    /** True when any of the building stands, also after the order was cancelled. */
    static boolean started(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        return o != null && !o.built.isEmpty();
    }

    /** How much of the ordered building stands, 0..100. */
    static int percent(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        if (o == null) return 0;
        Plan plan = plan(o.look);
        return 100 * o.built.cardinality() / (plan.w * plan.d);
    }

    /** The look a cancelled order has to be finished in, else "". */
    static String oldLook(MinecraftServer server, String plot) {
        Order o = Orders.get(server).sites.get(plot);
        return o == null || !o.cancelled ? "" : o.look;
    }

    /** Where the builders' own blocks with a block entity stand on an ordered pad (signs, unit and tank cores). Empty = no order. */
    static java.util.Set<Long> builders(MinecraftServer server, OilPlots.Plot plot) {
        Order o = Orders.get(server).sites.get(plot.id());
        return o == null ? java.util.Set.of() : builders(plot, o.look, o.floor);
    }

    static java.util.Set<Long> builders(OilPlots.Plot plot, String look, int floor) {
        Plan plan = plan(look);
        java.util.Set<Long> set = new java.util.HashSet<>();
        for (int i = 0; i < plan.columns.length; i++) {
            BlockState[] col = plan.columns[i];
            for (int y = 0; col != null && y < col.length; y++)
                if (col[y] != null && col[y].hasBlockEntity()) set.add(plot.at(i % plan.w, i / plan.w, floor + y).asLong());
        }
        for (OilPlots.Spot s : OilPlots.spots()) set.add(OilPlant.anchor(plot, s, floor).asLong());
        return set;
    }

    /** The plot is sold: remember the tanks that stand on it. */
    static void keep(MinecraftServer server, RefinerySite s) {
        Orders orders = Orders.get(server);
        Order o = orders.sites.get(s.plot);
        if (o == null) return;
        o.tanks.clear();
        o.tanks.putAll(s.tanks);
        o.paid = 0;   // the next owner paid the seller's order nothing: it finishes, and cancelling it pays back nothing
        orders.setDirty();
    }

    /** A plot bought again: the building and the (empty) tanks on it belong to the new owner. */
    static void restore(MinecraftServer server, RefinerySite s) {
        Order o = Orders.get(server).sites.get(s.plot);
        if (o == null) return;
        s.look = o.look;
        s.facility = o.complete;
        s.tanks.putAll(o.tanks);
    }

    /** Nothing to do: OilPlant draws the units from the site record. */
    public static void unit(ServerLevel lv, RefinerySite s, OilPlots.Spot spot, boolean on) {}

    /** The site pays: the company that bought the plot, else the owner. */
    static boolean charge(ServerPlayer p, RefinerySite s, long amount, String why) {
        MinecraftServer server = p.server;
        if (!s.biz.isEmpty()) {
            BizData bd = BizData.get(server);
            BizData.Biz b = bd.biz.get(s.biz);
            return b != null && BizOps.spend(bd, b, p.getUUID(), amount, why, Bank.day(server), new String[1]);
        }
        EconData d = EconData.get(server);
        if (d.balance(s.owner) < amount) return false;
        d.add(s.owner, -amount, why, Bank.day(server));
        return true;
    }

    // ------------------------------------------------------------------ the ground

    /** The middle height of the loaded part of the pad, not below the sea. Null when less than a third of it is loaded. */
    private static Integer ground(ServerLevel lv, OilPlots.Plot plot) {
        List<Integer> heights = new ArrayList<>();
        int asked = 0;
        for (int u = 0; u < 128; u += 6)
            for (int v = 0; v < 208; v += 6) {
                asked++;
                BlockPos at = plot.at(u, v, 0);
                if (!ChunkGate.hasBlock(lv, at.getX(), at.getZ())) continue;
                BlockPos g = at.atY(lv.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1);
                while (g.getY() > lv.getMinBuildHeight()) {   // down through trees
                    BlockState st = lv.getBlockState(g);
                    if (!st.isAir() && !st.is(BlockTags.LOGS) && !st.is(BlockTags.LEAVES)) break;
                    g = g.below();
                }
                heights.add(g.getY());
            }
        if (heights.size() * 3 < asked) return null;
        heights.sort(null);
        return Math.max(heights.get(heights.size() / 2), ChunkGate.sea(lv) - 1);
    }

    /** A block entity (chest, machine, sign) inside the loaded part of the pad's space. */
    private static boolean occupied(ServerLevel lv, OilPlots.Plot plot, int floor, java.util.Set<Long> ours) {
        OilPlots.Rect r = plot.pad();
        for (int cx = r.x0() >> 4; cx <= r.x1() >> 4; cx++)
            for (int cz = r.z0() >> 4; cz <= r.z1() >> 4; cz++) {
                var ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockPos q : ch.getBlockEntities().keySet())
                    if (!ours.contains(q.asLong()) && r.has(q.getX(), q.getZ()) && q.getY() >= floor - 2 && q.getY() <= floor + CLEAR_UP) return true;
            }
        return false;
    }

    // ------------------------------------------------------------------ the builders

    @SubscribeEvent
    static void tick(ServerTickEvent.Post e) {
        if (!Lanes.on("oil")) return;
        MinecraftServer server = e.getServer();
        Orders orders = Orders.get(server);
        for (Map.Entry<String, Order> x : orders.sites.entrySet()) {
            Order o = x.getValue();
            if (o.complete || o.cancelled) continue;
            OilPlots.Plot plot = OilPlots.plot(x.getKey());
            RefinerySite s = OilSites.get(server).sites.get(x.getKey());
            Plan plan = plot == null || s == null ? null : plan(o.look);
            long now = server.overworld().getGameTime();
            if (plan == null || now < o.retry && o.retry - now <= RETRY) continue;
            // nothing loaded to build on: look again in a second, not every tick
            if (slice(server.overworld(), plot, plan, o)) orders.setDirty();
            else o.retry = now + RETRY;
            if (o.built.cardinality() < plan.w * plan.d) continue;
            o.complete = true;
            orders.setDirty();
            s.facility = true;
            OilSites.get(server).setDirty();
            for (ServerPlayer p : server.getPlayerList().getPlayers())
                if (OilStaff.member(p, s)) p.sendSystemMessage(Component.literal("[Refinery] The builders have finished. Set your units on the marked spots."));
        }
    }

    /** A few more columns. True when something was built. */
    private static boolean slice(ServerLevel lv, OilPlots.Plot plot, Plan plan, Order o) {
        int size = plan.w * plan.d, done = 0;
        for (int n = 0; n < SCAN_A_TICK && done < COLUMNS_A_TICK; n++) {
            int i = o.cursor;
            o.cursor = (o.cursor + 1) % size;
            if (o.built.get(i)) continue;
            int u = i % plan.w, v = i / plan.w;
            if (!ChunkGate.around(lv, plot.at(u, v, o.floor))) continue;
            column(lv, plot, plan, o.floor, u, v);
            o.built.set(i);
            done++;
        }
        return done > 0;
    }

    private static void column(ServerLevel lv, OilPlots.Plot plot, Plan plan, int floor, int u, int v) {
        BlockPos base = plot.at(u, v, floor);
        Rotation turn = Rotation.values()[plot.rot() & 3];
        int top = Math.min(floor + CLEAR_UP, lv.getHeight(Heightmap.Types.WORLD_SURFACE, base.getX(), base.getZ()));
        for (int y = top; y > floor; y--) {
            BlockPos at = base.atY(y);
            BlockState was = lv.getBlockState(at);
            if (!was.isAir() && !was.hasBlockEntity() && (PlayerThings.natural(was) || OilClear.plant(was))) lv.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        for (int y = floor - 1; y >= floor - FILL_DOWN && lv.getBlockState(base.atY(y)).canBeReplaced(); y--)
            lv.setBlock(base.atY(y), Blocks.DIRT.defaultBlockState(), FLAGS);
        BlockState[] col = plan.columns[v * plan.w + u];
        if (col == null) return;
        for (int y = 0; y < col.length; y++) {
            BlockState st = col[y];
            if (st == null) continue;
            BlockPos at = base.above(y);
            BlockState was = lv.getBlockState(at);
            if (y == 0 ? was.hasBlockEntity() || !PlayerThings.natural(was) : !was.canBeReplaced()) continue;
            lv.setBlock(at, st.rotate(turn), FLAGS);
            if (lv.getBlockEntity(at) instanceof SignBlockEntity sign) label(sign, u, v);
        }
    }

    /** The name of the spot whose sign stands in this column. */
    private static void label(SignBlockEntity sign, int u, int v) {
        for (OilPlots.Spot s : OilPlots.spots()) {
            if (s.u() + s.w() / 2 != u || s.v() + s.d() != v) continue;
            SignText text = new SignText().setMessage(0, Component.literal("Spot for")).setMessage(1, Component.literal(s.kind().title))
                    .setMessage(2, Component.literal("Unit " + s.id().replaceAll("\\D", "")));
            sign.setText(text, true);
            sign.setWaxed(true);
        }
    }

    // ------------------------------------------------------------------ the plans

    /** columns[v * w + u][y] = the block at height y above the floor, null = leave it */
    private record Plan(int w, int d, BlockState[][] columns) {}

    private static final Map<String, Plan> PLANS = new HashMap<>();

    private static synchronized Plan plan(String look) {
        return PLANS.computeIfAbsent(look, k -> {
            int w = 128, d = 208;
            Map<Integer, Map<Integer, BlockState>> cells = new HashMap<>();
            for (String name : new String[]{"site", "look_" + k}) {
                JsonObject o = read("/data/indcomplex/oil/build/" + name + ".json");
                w = o.get("w").getAsInt();
                d = o.get("d").getAsInt();
                List<BlockState> palette = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("palette")) palette.add(state(e.getAsString()));
                JsonArray b = o.getAsJsonArray("boxes");
                for (int i = 0; i + 6 < b.size(); i += 7) {
                    BlockState st = palette.get(b.get(i + 6).getAsInt());
                    for (int x = b.get(i).getAsInt(); x <= b.get(i + 3).getAsInt(); x++)
                        for (int z = b.get(i + 2).getAsInt(); z <= b.get(i + 5).getAsInt(); z++)
                            for (int y = b.get(i + 1).getAsInt(); y <= b.get(i + 4).getAsInt(); y++)
                                cells.computeIfAbsent(z * w + x, q -> new HashMap<>()).put(y, st);
                }
            }
            BlockState[][] columns = new BlockState[w * d][];
            for (var c : cells.entrySet()) {
                BlockState[] col = new BlockState[1 + c.getValue().keySet().stream().mapToInt(Integer::intValue).max().orElse(0)];
                c.getValue().forEach((y, st) -> col[y] = st);
                columns[c.getKey()] = col;
            }
            return new Plan(w, d, columns);
        });
    }

    private static BlockState state(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException("oil refinery plan: unknown block " + text, e);
        }
    }

    private static JsonObject read(String path) {
        try (InputStream in = Facility.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing " + path);
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) { return JsonParser.parseReader(r).getAsJsonObject(); }
        } catch (IOException e) { throw new IllegalStateException(path, e); }
    }

    // ------------------------------------------------------------------ saved orders

    private static final class Order {
        final String look;
        final int floor;
        final BitSet built = new BitSet();
        boolean complete;
        /** stopped by the player: what stands stays, ordering again finishes it */
        boolean cancelled;
        /** paid for the running order, and how many columns already stood then */
        long paid = PRICE;
        int start;
        int cursor;
        /** not saved: no columns are scanned before this game time */
        long retry;
        /** tanks left standing when the plot was sold */
        final Map<Integer, Product> tanks = new HashMap<>();

        Order(String look, int floor) { this.look = look; this.floor = floor; }
    }

    /** overworld saved data "indc_oil_buildings": what the builders were paid for and how far they are */
    private static final class Orders extends SavedData {
        final Map<String, Order> sites = new LinkedHashMap<>();

        static Orders get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Orders::new, Orders::load, null), "indc_oil_buildings");
        }

        static Orders load(CompoundTag t, HolderLookup.Provider reg) {
            Orders d = new Orders();
            for (String plot : t.getAllKeys()) {
                CompoundTag c = t.getCompound(plot);
                Order o = new Order(c.getString("look"), c.getInt("floor"));
                o.complete = c.getBoolean("complete");
                o.built.or(BitSet.valueOf(c.getLongArray("built")));
                o.cancelled = c.getBoolean("cancelled");
                if (c.contains("paid")) o.paid = c.getLong("paid");
                o.start = c.getInt("start");
                CompoundTag k = c.getCompound("tanks");
                for (String i : k.getAllKeys()) o.tanks.put(Integer.parseInt(i), Product.valueOf(k.getString(i)));
                d.sites.put(plot, o);
            }
            return d;
        }

        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            sites.forEach((plot, o) -> {
                CompoundTag c = new CompoundTag();
                c.putString("look", o.look);
                c.putInt("floor", o.floor);
                c.putBoolean("complete", o.complete);
                c.putLongArray("built", o.built.toLongArray());
                c.putBoolean("cancelled", o.cancelled);
                c.putLong("paid", o.paid);
                c.putInt("start", o.start);
                CompoundTag k = new CompoundTag();
                o.tanks.forEach((i, p) -> k.putString(Integer.toString(i), p.name()));
                c.put("tanks", k);
                t.put(plot, c);
            });
            return t;
        }
    }

    // ------------------------------------------------------------------ /indc check oil

    static void check(Checks.Report r) {
        for (String look : LOOKS) {
            for (OilPlots.Plot p : OilPlots.all().subList(0, 1)) {
                java.util.Set<Long> ours = builders(p, look, 70);
                int signs = 0;
                for (OilPlots.Spot s : OilPlots.spots())
                    if (s.kind() != UnitKind.TANK && ours.contains(p.at(s.u() + s.w() / 2, s.v() + s.d(), 71).asLong())) signs++;
                long units = OilPlots.spots().stream().filter(s -> s.kind() != UnitKind.TANK).count();
                r.check("sell and buy again, " + look + ": the builders' signs and unit blocks do not count", signs == units
                        && OilPlots.spots().stream().allMatch(s -> ours.contains(OilPlant.anchor(p, s, 70).asLong())), signs + " signs of " + units);
            }
            Plan plan = null;
            String bad = null;
            try {
                plan = plan(look);
            } catch (RuntimeException e) {
                bad = e.getMessage();
            }
            r.check("refinery plan " + look + " loads", plan != null, bad);
            if (plan == null) continue;
            String blocked = null, lamps = null;
            for (OilPlots.Spot s : OilPlots.spots()) {
                for (int u = s.u(); u < s.u() + s.w(); u++)
                    for (int v = s.v(); v < s.v() + s.d(); v++) {
                        BlockState[] col = plan.columns[v * plan.w + u];
                        for (int y = 1; col != null && y <= s.h() && y < col.length; y++)
                            if (col[y] != null && !col[y].isAir()) blocked = s.id();
                    }
                if (s.kind() == UnitKind.TANK) continue;
                BlockState[] post = plan.columns[(s.v() + s.d()) * plan.w + s.u() - 1];
                if (post == null || post.length < 3 || post[2] == null || !post[2].is(OilPlant.LAMP.get())) lamps = s.id();
            }
            r.check("refinery " + look + ": marked spots are free", blocked == null, blocked);
            r.check("refinery " + look + ": every unit spot has its lamp post", lamps == null, lamps);
        }
    }
}
