/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Plans;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Shops;
import net.indcomplex.landsale.Busy;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

final class Stepper {
    private Stepper() {}

    /** What is only worked out, never saved: rebuilt after a restart. */
    static final class Memory {
        final Map<Integer, Long> retry = new HashMap<>();
        final Map<Slot, List<int[]>> columns = new HashMap<>();
        final Map<Slot, List<Work.Cell>> cells = new HashMap<>();
        final Set<Slot> checked = new HashSet<>();
        LongOpenHashSet logs;
        long sleep;
        BlockPos at;            // where the crew is busy right now, for the people and the crane
        String onPlot = "";     // the sentence "somebody stands on the plot": the crew stays in sight and looks again at once
    }
    private static final Map<Order, Memory> MEMORY = new WeakHashMap<>();
    static Memory memory(Order o) { return MEMORY.computeIfAbsent(o, k -> new Memory()); }
    static void forget() { MEMORY.clear(); Survey.forget(); }

    /** fast (the self check): chunks are loaded at once and a job does as much as the tick's budget allows. */
    static final class Run {
        final ServerLevel lv;
        final boolean fast;
        final long now, deadline;
        int blocks = CrewRates.BLOCKS_PER_TICK;
        Run(ServerLevel lv, boolean fast) {
            this.lv = lv; this.fast = fast; now = lv.getGameTime();
            deadline = System.nanoTime() + (fast ? 1_000_000_000L : CrewRates.NANOS_PER_TICK);
        }
        boolean spent() { return blocks <= 0 || System.nanoTime() > deadline; }
        boolean ready(int x0, int z0, int x1, int z1) {
            if (fast) {
                for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) lv.getChunk(cx, cz);
                return true;
            }
            return ChunkGate.ready(lv, x0, z0, x1, z1);
        }
        boolean entities(int x0, int z0, int x1, int z1) {
            if (fast) return true;
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
                if (!lv.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return false;
            return true;
        }
    }

    static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        CampusData d = CampusData.get(server);
        if (d.orders.isEmpty() && d.later.isEmpty() || !Campus.on()) return;
        Run run = new Run(lv, false);
        int working = 0;
        if (run.now % 20 == 0) Flat.tick(server, d);
        if (run.now % 200 == 0 && d.orders.values().removeIf(o -> (o.state == Order.State.SURVEY || o.state == Order.State.REVIEW) && !ownsStill(lv, o))) d.setDirty();
        List<Order> surveys = d.orders.values().stream().filter(o -> o.state == Order.State.SURVEY).toList();
        if (!surveys.isEmpty()) { Survey.step(run, surveys.get((int) (run.now / 40 % surveys.size()))); d.setDirty(); }
        for (Order o : d.orders.values()) {
            if (!o.open()) { if (o.crane.length > 0 && run.now % 40 == 0) { Crew.takeDown(lv, o); d.setDirty(); } continue; }
            if (o.state != Order.State.ACTIVE || o.flat()) continue;
            Memory m = memory(o);
            if (run.now < m.sleep) continue;
            if (working >= CrewRates.CREWS) { say(server, o, "Waiting: the crew is on another site.", false); continue; }
            if (step(run, o)) working++;
            d.setDirty();
        }
        for (Order o : List.copyOf(d.orders.values())) if (o.state == Order.State.ACTIVE && o.flat() && run.now >= memory(o).sleep && !run.spent()) {
            boolean busy = step(run, o);
            d.setDirty();
            if (busy) break;
        }
        Crew.tick(lv, d);
    }

    private static int order(String kind) {
        return switch (kind) { case "clear" -> 0; case "level", "fill", "smooth" -> 1; case "road", "parking", "power" -> 2; case "foundation" -> 3; case "building", "block", "pad" -> 4; default -> 5; };
    }
    static Stage stageOf(String kind) { return Stage.values()[order(kind)]; }
    private static boolean over(Slot s) { return s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED; }

    /** A slot may start when what it stands on is finished. */
    private static boolean unlocked(Order o, Slot s) {
        int k = order(s.kind);
        for (Slot b : o.slots) {
            if (b == s || over(b)) continue;
            int bk = order(b.kind);
            if (k >= 1 && bk == 0 || k >= 2 && bk == 1) return false;
            if (s.kind.equals("building") && b.kind.equals("foundation") && b.cx == s.cx && b.cz == s.cz) return false;
        }
        return true;
    }

    static boolean ownsStill(ServerLevel lv, Order o) {
        List<Claim> land = Campus.land(lv.getServer(), o);   // 042 milsite: every plot it stands on
        return land.size() == 1 + o.land.length && land.stream().allMatch(c -> c.isMember(o.account.player()) || (!o.account.bizId().isEmpty() && o.account.bizId().equals(c.biz)));
    }

    /** Works on one order for one tick. False = it only waits, so it takes no crew and no chunk ticket. */
    static boolean step(Run run, Order o) {
        Memory m = memory(o);
        MinecraftServer server = run.lv.getServer();
        if (!run.fast && !ownsStill(run.lv, o)) {
            say(server, o, "Waiting: you no longer own this land. Press Cancel to get the unused money back.", true);
            m.sleep = run.now + CrewRates.RETRY_TICKS;
            return false;
        }
        if (m.logs == null) m.logs = new LongOpenHashSet(o.logs);
        List<Slot> todo = new ArrayList<>(o.slots);
        todo.removeIf(Stepper::over);
        if (todo.isEmpty()) { finishOrder(server, o); return false; }
        todo.sort(Comparator.comparingInt(s -> order(s.kind)));
        o.stage = stageOf(todo.get(0).kind);
        String waits = "";
        long next = run.now + CrewRates.RETRY_TICKS;
        for (Slot s : todo) {
            if (!unlocked(o, s)) continue;
            int i = o.slots.indexOf(s);
            if (run.now < m.retry.getOrDefault(i, 0L)) {
                if (waits.isEmpty()) waits = s.waiting;
                next = Math.min(next, m.retry.get(i));
                continue;
            }
            boolean paidFor = s.paid >= s.price;
            if (!paidFor && o.siteAccount < s.price) {
                String why = "Waiting: stage " + (order(s.kind) + 1) + " (" + stageOf(s.kind).label + ") needs " + money(s.price) + " and the site account has " + money(o.siteAccount) + ".";
                say(server, o, why, true);
                m.sleep = run.now + CrewRates.RETRY_TICKS;
                return false;
            }
            m.onPlot = "";
            String why = work(run, o, m, s);
            if (why == null) {
                o.waiting = "";
                o.stage = stageOf(s.kind);
                return true;
            }
            s.state = Slot.State.WAITING;
            s.waiting = why;
            long again = why.equals(m.onPlot) ? 20 : CrewRates.RETRY_TICKS;
            m.retry.put(i, run.now + again);
            next = Math.min(next, run.now + again);
            m.checked.remove(s);
            if (waits.isEmpty()) waits = why;
        }
        if (o.slots.stream().allMatch(Stepper::over)) { finishOrder(server, o); return false; }
        say(server, o, waits.isEmpty() ? "Waiting: an earlier step has to finish first." : waits, true);
        m.sleep = next;
        return false;
    }

    private static void pay(Order o, Slot s) {
        if (s.paid >= s.price) return;
        long due = s.price - s.paid;
        o.siteAccount -= due; o.spent += due; s.paid = s.price;
    }

    private static String name(Slot s) {
        Catalogue.Piece p = Catalogue.piece(s.piece);
        if (SiteWalls.is(s)) return "wall";   // 042 milsite
        return p != null ? p.label().toLowerCase(Locale.ROOT) : switch (s.kind) { case "power" -> "power yard"; case "parking" -> "parking"; case "pad" -> "helipad"; default -> s.kind.equals("block") ? Campus.blockName(s.piece) : s.kind; };
    }

    /** One tick of one slot. null = it is working (or done), else the one sentence it waits for. */
    private static String work(Run run, Order o, Memory m, Slot s) {
        if (s.kind.equals("block")) return block(run, o, s);
        if (s.kind.equals("pad")) {   // 042 milsite: handed to the pad crew together with its money
            if (!run.ready(s.x0 - 16, s.z0 - 16, s.x1 + 16, s.z1 + 16)) return null;
            Work.padTop(run.lv, o, s);
            String no = net.indcomplex.ship.heli.SitePad.lay(run.lv, s.cx, s.cz, s.floorY, o.account.player(), o.account.bizId(), s.price);
            if (no != null) return "Waiting: the helipad cannot be laid, " + no + ". Press Skip to leave it out.";
            pay(o, s);
            s.state = Slot.State.DONE; s.waiting = "";
            return null;
        }
        if (s.kind.equals("building") || s.kind.equals("foundation")) return building(run, o, m, s);
        List<int[]> cols = m.columns.computeIfAbsent(s, Work::columns);
        pay(o, s);
        s.size = cols.size();
        s.state = Slot.State.BUILDING; s.waiting = "";
        int max = run.fast ? Integer.MAX_VALUE : Math.min(CrewRates.COLUMNS_PER_TICK, Math.max(4, cols.size() / CrewRates.GROUND_TICKS));
        for (int n = 0; n < max && s.cursor < cols.size() && !run.spent(); n++, s.cursor++) {
            int[] c = cols.get(s.cursor);
            if (!run.ready(c[0] - 16, c[1] - 16, c[0] + 16, c[1] + 16) || !run.entities(c[0], c[1], c[0], c[1])) return null;
            m.at = new BlockPos(c[0], o.floorY + 1, c[1]);
            if (column(run, o, m, s, c) != null) {
                s.left = Arrays.copyOf(s.left, s.left.length + 1);
                s.left[s.left.length - 1] = s.cursor;
            }
        }
        if (s.cursor < cols.size()) return null;
        if (s.left.length > 0) {
            if (o.flat()) {
                // Free plot flattening: attempt any loaded leftover columns once, then finish instead of locking the plot at 100% done forever
                for (int k : s.left) {
                    int[] c = cols.get(k);
                    if (run.ready(c[0] - 16, c[1] - 16, c[0] + 16, c[1] + 16) && run.entities(c[0], c[1], c[0], c[1])) column(run, o, m, s, c);
                }
                s.left = new int[0];
            } else {
                int[] still = new int[s.left.length];
                int n = 0;
                Entity first = null;
                for (int k : s.left) {
                    int[] c = cols.get(k);
                    if (!run.ready(c[0] - 16, c[1] - 16, c[0] + 16, c[1] + 16) || !run.entities(c[0], c[1], c[0], c[1])) return null;
                    Entity e = column(run, o, m, s, c);
                    if (e == null) continue;
                    still[n++] = k;
                    if (first == null) first = e;
                }
                s.left = Arrays.copyOf(still, n);
                if (first != null) return "Waiting: " + first.getName().getString() + " at " + first.blockPosition().toShortString()
                        + " is in the way of the " + name(s) + " work. Move it away and the crew carries on.";
            }
        }
        finishGround(run, o, s, cols);
        return null;
    }

    /** Does one column of ground work. A parked vehicle, an animal or a hung item there is returned and the column is not touched. */
    static Entity column(Run run, Order o, Memory m, Slot s, int[] c) {
        if (Work.inBox(o, c[0], c[1]) && Work.kept(o, Work.index(o, c[0], c[1]))) return null;
        if (net.indcomplex.ship.heli.PadBuy.keep(run.lv.getServer(), c[0], c[1])) return null;
        AABB box = new AABB(c[0] - 1, s.floorY - 6, c[1] - 1, c[0] + 2, s.floorY + 40, c[1] + 2);
        if (o.works() && (s.kind.equals("fill") || s.kind.equals("level") || s.kind.equals("smooth"))) {
            if (net.indcomplex.land.PlotRoads.onRoad(run.lv, c[0], c[1]) || Work.idle(run.lv, o, s.kind, c[0], c[1])) return null;
            int top = Ground.top(run.lv, c[0], c[1]), gen = Work.inBox(o, c[0], c[1]) ? o.gen[Work.index(o, c[0], c[1])] : top;
            box = new AABB(c[0], Math.min(top, gen) - 1, c[1], c[0] + 1, Math.max(top, gen) + 3, c[1] + 1);
        }
        Entity e = Ground.clearWay(run.lv, box, false, new AABB(s.x0, s.floorY, s.z0, s.x1 + 1, s.floorY + 1, s.z1 + 1));
        if (e != null) return e;
        run.blocks -= switch (s.kind) {
            case "clear" -> Work.clear(run.lv, o, m.logs, c[0], c[1]);
            case "level" -> Work.level(run.lv, o, m.logs, s, c[0], c[1]);
            case "fill" -> Work.fillHole(run.lv, o, m.logs, c[0], c[1]);
            case "smooth" -> Work.smooth(run.lv, o, m.logs, c[0], c[1]);
            case "lamps" -> Works.lampColumn(run.lv, o, m.logs, c[0], c[1]);
            default -> Work.surface(run.lv, o, m.logs, s, c[0], c[1]);
        };
        return null;
    }

    private static String block(Run run, Order o, Slot s) {
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(s.piece)).orElse(null);
        if (b == null) return "Waiting: " + s.piece + " is not on this server. Press Skip to get its money back.";
        ServerPlayer owner = run.lv.getServer().getPlayerList().getPlayer(o.account.player());
        if (owner == null) return "Waiting: the " + name(s) + " is registered to you, so it goes in when you are online.";
        if (!run.ready(s.cx - 16, s.cz - 16, s.cx + 16, s.cz + 16)) return null;
        BlockPos at = new BlockPos(s.cx, s.floorY + 1, s.cz);
        BlockState now = run.lv.getBlockState(at);
        if (!(now.isAir() || now.canBeReplaced())) return "Waiting: something stands at " + at.toShortString() + " where the " + name(s) + " goes. Remove it or press Skip.";
        pay(o, s);
        BlockState st = b.defaultBlockState();
        run.lv.setBlock(at, st, 3);
        b.setPlacedBy(run.lv, at, st, owner, new ItemStack(b));
        s.state = Slot.State.DONE; s.waiting = "";
        return null;
    }

    static final String NEEDS_TICK = "Waiting: natural ground stands above the land";

    static Plans.Plan plan(ServerLevel lv, Slot s) { return SiteWalls.is(s) ? SiteWalls.plan(lv, s) : Builds.piece(lv, s.piece, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY); }

    private static String building(Run run, Order o, Memory m, Slot s) {
        ServerLevel lv = run.lv;
        if (!run.ready(s.x0 - 16, s.z0 - 16, s.x1 + 16, s.z1 + 16) || !run.entities(s.x0, s.z0, s.x1, s.z1)) return null;
        List<Work.Cell> cells = m.cells.get(s);
        if (cells == null) {
            Plans.Plan plan = plan(lv, s);
            if (plan == null || Work.version(plan) != s.templateVersion)
                return "Waiting: the design of the " + name(s) + " changed in an update. Press Skip to get its money back and order it again.";
            m.cells.put(s, cells = Work.cells(plan, s.kind.equals("foundation"), o.claimKind == Claim.Kind.EXT));
        }
        AABB plot = new AABB(s.x0, s.floorY - 4, s.z0, s.x1 + 1, s.floorY + 40, s.z1 + 1);
        Entity e = Ground.clearWay(lv, plot, true, plot);
        if (e instanceof net.minecraft.world.entity.player.Player) {
            if (m.at == null) m.at = new BlockPos(s.cx, s.floorY + 1, s.cz);
            return m.onPlot = "Waiting: " + (e.getUUID().equals(o.account.player()) ? "you are" : e.getName().getString() + " is")
                    + " standing where the " + name(s) + " goes. Step off the plot.";
        }
        if (e != null) return "Waiting: " + e.getName().getString() + " is at " + e.blockPosition().toShortString() + " on the plot of the " + name(s) + ". Move it away or press Skip.";
        if (!m.checked.contains(s)) {
            for (Work.Cell c : cells)
                if (lv.getBlockState(c.pos()).hasBlockEntity() && lv.getBlockState(c.pos()).getBlock() != c.want().getBlock())
                    return "Waiting: there is a " + lv.getBlockState(c.pos()).getBlock().getName().getString() + " at " + c.pos().toShortString() + " on the plot of the " + name(s) + ". Move it or press Skip.";
            BlockPos[] first = new BlockPos[1];
            int left = Work.left(lv, o, m.logs, cells, first);
            if (Work.needsTick(lv, o, m.logs, cells, left))
                return NEEDS_TICK + " where the " + name(s) + " goes, from " + first[0].toShortString() + ". In Sites press Clear the ground (your own stone or dirt up there goes too), or dig it away.";
            if (left > CrewRates.LEFT_LIMIT)
                return "Waiting: " + left + " blocks that are yours or a ruin's are in the way of the " + name(s) + ": " + Work.kinds(lv, o, m.logs, cells) + ". The first is at " + first[0].toShortString() + ". Take them away by hand and the crew goes on, or press Skip to leave the " + name(s) + " out.";
            m.checked.add(s);
        }
        pay(o, s);
        s.size = cells.size();
        s.state = Slot.State.BUILDING; s.waiting = "";
        int max = run.fast ? Integer.MAX_VALUE : Math.max(2, cells.size() / CrewRates.BUILD_TICKS);
        int placed = 0, seen = 0;
        while (s.cursor < cells.size() && placed < max && seen < max * 8L && !run.spent()) {
            Work.Cell c = cells.get(s.cursor++);
            seen++;
            if (Work.place(lv, o, m.logs, c)) { placed++; run.blocks--; m.at = c.pos(); }
        }
        if (s.cursor >= cells.size()) finishBuilding(run, o, s, cells);
        return null;
    }

    // ------------------------------------------------------------------ finished
    private static ConstructData.Site site(Order o, Slot s, ServerLevel lv) {
        ConstructData.Site c = new ConstructData.Site();
        c.owner = o.account.player(); c.firm = o.firm; c.what = s.piece; c.tier = s.tier; c.style = s.style; c.rot = s.rot;
        c.cx = s.cx; c.cz = s.cz; c.floorY = s.floorY; c.paid = 0; c.done = true;
        c.x0b = s.x0; c.z0b = s.z0; c.x1b = s.x1; c.z1b = s.z1;
        return c;
    }
    private static void register(ServerLevel lv, Slot s, ConstructData.Site c) {
        ConstructData d = ConstructData.get(lv);
        c.id = d.nextId++;
        c.next = c.pos.size();
        d.sites.put(c.id, c);
        d.setDirty();
        s.siteId = c.id;
    }

    /** A finished building is an ordinary construction site, so the builders' app knows it and nothing else is built over it. */
    private static void finishBuilding(Run run, Order o, Slot s, List<Work.Cell> cells) {
        s.state = Slot.State.DONE;
        if (!s.kind.equals("building")) return;
        ServerLevel lv = run.lv;
        Plans.Plan plan = plan(lv, s);
        ConstructData.Site c = site(o, s, lv);
        List<BlockPos> at = new ArrayList<>();
        for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir() && lv.getBlockState(e.getKey()).getBlock() == e.getValue().getBlock()) at.add(e.getKey());
        Work.join(lv, at);
        for (BlockPos q : at) { c.pos.add(q); c.state.add(lv.getBlockState(q)); }
        SiteWalls.record(s, plan, c);   // 042 milsite
        c.cleaning = 1;   // 042 ground: the land round it meets its floor once the whole order is done
        register(lv, s, c);
        SiteWalls.finished(lv, c);
        if (o.over > 0 && ConstructData.get(lv).sites.remove(o.over) != null) ConstructData.get(lv).setDirty();
        tell(lv.getServer(), o, "The " + name(s) + " is finished at " + s.cx + ", " + s.cz + ".", ChatFormatting.GREEN);
    }

    private static void finishGround(Run run, Order o, Slot s, List<int[]> cols) {
        s.state = Slot.State.DONE;
        ServerLevel lv = run.lv;
        if (o.works()) Works.finished(run, o, s, cols);
        if (o.flat()) return;
        else if (o.claimKind == Claim.Kind.DEED && o.preset.isEmpty() && net.indcomplex.core.Lanes.on("siteworks") && (s.kind.equals("road") || s.kind.equals("parking")))
            net.indcomplex.land.PlotRoads.yardEdge(lv, o.claimId, new net.indcomplex.landsale.Area(s.x0, s.z0, s.x1, s.z1), o.floorY);
        if (s.kind.equals("level")) { Crew.putUp(lv, o); return; }
        if (!s.kind.equals("fence") && !s.kind.equals("power")) return;
        boolean fence = s.kind.equals("fence");
        List<BlockPos> at = new ArrayList<>();
        for (int[] col : cols) {
            if (!run.ready(col[0] - 16, col[1] - 16, col[0] + 16, col[1] + 16)) continue;
            int t = o.works() ? Work.base(lv, col[0], col[1]) : Work.target(o, col[0], col[1]);
            for (var p : Work.pieces(o, s, col[0], col[1])) {
                if (p.getKey() == 0) continue;
                BlockPos q = new BlockPos(col[0], t + p.getKey(), col[1]);
                if (lv.getBlockState(q).getBlock() == p.getValue().getBlock()) at.add(q);
            }
        }
        Work.join(lv, at);
        if (!fence) return;
        // one record per side, so that a record's rectangle is only the fence line and never the whole parcel
        int gateSite = 0;
        for (int side = 0; side < 4; side++) {
            ConstructData.Site c = site(o, s, lv);
            c.what = "campus_fence"; c.wall = true;
            if (side == 0) c.z0b = s.z1; else if (side == 1) c.x1b = s.x0; else if (side == 2) c.z1b = s.z0; else c.x0b = s.x1;
            c.cx = c.x0b; c.cz = c.z0b;
            for (Iterator<BlockPos> it = at.iterator(); it.hasNext(); ) {
                BlockPos q = it.next();
                if (q.getX() < c.x0b || q.getX() > c.x1b || q.getZ() < c.z0b || q.getZ() > c.z1b) continue;
                it.remove();
                c.pos.add(q); c.state.add(lv.getBlockState(q));
                if (Work.gate(o, s, q.getX(), q.getZ())) { c.gate.add(q); c.gateState.add(lv.getBlockState(q)); }
            }
            register(lv, s, c);
            if (side == s.rot) gateSite = s.siteId;
        }
        s.siteId = gateSite;
    }

    static void finishFlatNow(MinecraftServer server, Order o) {
        for (Slot s : o.slots) {
            if (s.state != Slot.State.DONE && s.state != Slot.State.SKIPPED) { s.left = new int[0]; s.state = Slot.State.DONE; s.waiting = ""; }
        }
        finishOrder(server, o);
    }

    private static void finishOrder(MinecraftServer server, Order o) {
        if (o.siteAccount > 0) {
            o.account.refund(server, o.siteAccount, "Builders: money left over");
            o.refunded += o.siteAccount; o.siteAccount = 0;
        }
        o.state = Order.State.DONE; o.waiting = "";
        Crew.dismiss(server.overworld(), o);
        String left = o.slots.stream().anyMatch(s -> s.kind.equals("level")) ? leftAlone(o) : "";
        if (o.flat()) { Flat.finished(server, o, left); o.trim(); o.cleared = true; Flat.tick(server, CampusData.get(server)); return; }
        o.trim();
        tell(server, o, ("The whole order is finished. " + left).trim(), ChatFormatting.GREEN);
        CampusData.get(server).setDirty();
    }

    /** "" or one sentence about the columns the crew works around: how many and where the first one is. */
    static String leftAlone(Order o) {
        int n = o.hard.cardinality(), i = o.hard.nextSetBit(0), w = o.x1 - o.x0 + 1;
        if (n == 0 || o.claimKind == Claim.Kind.EXT) return "";
        return n + (n == 1 ? " spot of ground stays" : " spots of ground stay") + " as before (your blocks, rock, a building or deep water), the first at "
                + (o.x0 + i % w) + ", " + (o.z0 + i / w) + ".";
    }

    static String money(long v) { return "$" + String.format("%,d", v); }

    /** Keeps the order's one sentence; the owner hears a new one once. */
    private static void say(MinecraftServer server, Order o, String why, boolean aloud) {
        if (why.equals(o.waiting)) return;
        o.waiting = why;
        if (aloud) tell(server, o, why, ChatFormatting.YELLOW);
    }
    private static void tell(MinecraftServer server, Order o, String text, ChatFormatting color) {
        ServerPlayer p = server.getPlayerList().getPlayer(o.account.player());
        if (p != null) p.sendSystemMessage(Component.literal("[Builders] " + text).withStyle(color));
    }
}
