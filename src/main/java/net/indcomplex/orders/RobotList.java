/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.manage.Away;
import net.indcomplex.manage.ManageData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.AutoAssign;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * robotsany: every robot a player or company owns, saved, so screens, counts and buttons work while its chunk is not loaded.
 * A button for a robot that is not loaded is remembered ({@link Rec#pending}); the keeper (manage.AwayChunks) holds its chunk
 * and it is applied as soon as the robot is there. Robots saved before this list are found by loading the chunks around owned
 * machines once, a few at a time.
 */
public final class RobotList extends SavedData {
    public static boolean on() { return Lanes.on("robotsany"); }

    public static final class Rec {
        public UUID id, owner, by;
        public String ownerName = "", name = "", dim = "", status = "", order = "", pending = "";
        public BlockPos pos = BlockPos.ZERO, autoAt, dock, posA, posB;
        public long[] machines = new long[0];
        public int mode, max, battery;
        public boolean auto, orders;
        public long seen;

        /** On Auto, or a hand-set robot that still takes orders: it can do an order. */
        public boolean works() { return orders && mode == AutomatonEntity.Mode.TEND.ordinal(); }
        public boolean covers(BlockPos m) {
            for (long l : machines) if (l == m.asLong()) return true;
            return auto && autoAt != null && autoAt.closerThan(m, OrderManager.RANGE);
        }
        public String at() { return pos.getX() + " " + pos.getY() + " " + pos.getZ() + (dim.equals("minecraft:overworld") ? "" : " (" + ResourceLocation.parse(dim).getPath() + ")"); }
        /** The line a screen shows for a robot that is not loaded. */
        public String farText(long now) {
            long min = Math.max(0, (now - seen) / 1200);
            return "Far away at " + at() + ", seen " + (min < 1 ? "just now" : min + " min ago") + ". "
                    + (pending.isEmpty() ? status : "Waiting to " + words(pending) + " as its place loads.");
        }
    }

    private static String words(String cmd) {
        return switch (cmd) { case "auto" -> "switch to Auto"; case "off" -> "switch off Auto"; default -> cmd; };
    }

    private final Map<UUID, Rec> recs = new LinkedHashMap<>();
    private final Map<UUID, long[]> sites = new HashMap<>();
    /** Chunks around owned machines that were already looked through for robots. */
    private final Set<Long> scanned = new HashSet<>();

    private final Map<UUID, Integer> numbers = new LinkedHashMap<>();
    private int lastNumber;

    /** The number of this robot; carried = the one its own save or item says (0 = none yet). */
    public int number(MinecraftServer s, UUID id, int carried) {
        if (carried > 0) {
            UUID holder = null;
            for (var e : numbers.entrySet()) if (e.getValue() == carried) holder = e.getKey();
            if (id.equals(holder)) return carried;
            boolean taken = holder != null && recs.containsKey(holder);   // a copy of a robot that is still listed (far ones too) or walking around gets its own
            if (holder != null) for (ServerLevel lv : s.getAllLevels()) taken |= lv.getEntity(holder) != null;
            if (!taken) {
                if (holder != null) numbers.remove(holder);
                numbers.put(id, carried);
                lastNumber = Math.max(lastNumber, carried);
                setDirty();
                return carried;
            }
            numbers.remove(id);
        }
        Integer n = numbers.get(id);
        if (n != null) return n;
        numbers.put(id, ++lastNumber);
        setDirty();
        return lastNumber;
    }

    /** For /indc check screens: lists a far robot on a throwaway list, and takes the check's own robots off the saved one. */
    void listFar(UUID id) { recs.put(id, new Rec()); }
    int lastNumber() { return lastNumber; }
    void unnumber(int last, UUID... ids) { for (UUID id : ids) numbers.remove(id); lastNumber = last; setDirty(); }

    public static RobotList get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(RobotList::new, RobotList::load), "indcomplex_robots");
    }

    // ------------------------------------------------------------------ reading
    public Rec rec(UUID id) { return recs.get(id); }

    public List<Rec> list(Predicate<Rec> ok) {
        List<Rec> out = new ArrayList<>();
        for (Rec r : recs.values()) if (ok.test(r)) out.add(r);
        return out;
    }

    public static AutomatonEntity entity(MinecraftServer s, Rec r) {
        ServerLevel lv = level(s, r.dim);
        Entity e = lv == null ? null : lv.getEntity(r.id);
        return e instanceof AutomatonEntity a && a.isAlive() ? a : null;
    }

    public static ServerLevel level(MinecraftServer s, String dim) {
        return s.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim)));
    }

    public static List<Rec> far(MinecraftServer s, Predicate<Rec> ok) {
        if (!on()) return List.of();
        return get(s).list(r -> ok.test(r) && entity(s, r) == null);
    }

    public static boolean anyWorks(MinecraftServer s, UUID owner) {
        if (!on()) return false;
        for (Rec r : get(s).recs.values()) if (r.works() && Business.canUse(r.owner, owner)) return true;
        return false;
    }

    /**
     * The places to hold loaded for this owner's orders; empty = nothing is left to do there. Work = an order that is not
     * paused or on its way, with a claimed step, or with a robot on it that can go on (or a manager who can get what lacks).
     */
    public static List<BlockPos> work(MinecraftServer s, UUID owner) {
        OrderManager om = OrderManager.get(s);
        List<Order> open = om.orders(owner).stream().filter(o -> !o.state.over() && !o.paused && o.state != Order.State.SHIPPING
                && !(o.state == Order.State.LOADING && o.shipMethod.equals("self") && o.note.startsWith("Ready in"))).toList();
        if (open.isEmpty() || om.settings(owner).pauseAll) return List.of();
        RobotList d = get(s);
        List<Rec> robots = d.list(r -> r.works() && Business.canUse(r.owner, owner));
        List<BlockPos> claimed = om.claimed(owner);
        // a blocked order gets a look too now and then: power, a busy machine or full output can clear by themselves
        boolean look = s.overworld().getGameTime() % LOOK_EVERY < LOOK_FOR;
        boolean can = (!robots.isEmpty() || om.hasHands(owner)) && (look || open.stream().anyMatch(o -> o.state != Order.State.BLOCKED
                || net.indcomplex.managerbuy.Supplies.stopLine(s, o).startsWith("Your manager orders")));
        if (!can && claimed.isEmpty()) return List.of();
        Set<BlockPos> out = new LinkedHashSet<>();
        for (Rec r : robots) {
            if (!r.dim.equals("minecraft:overworld")) continue;
            out.add(r.autoAt != null ? r.autoAt : r.pos);
            out.add(r.pos);
            for (BlockPos p : new BlockPos[]{r.dock, r.posA, r.posB}) if (p != null) out.add(p);
        }
        if (can) out.addAll(net.indcomplex.chips.FabCrew.anchors(s, owner));
        out.addAll(claimed);
        for (long p : d.site(owner)) out.add(BlockPos.of(p));
        return new ArrayList<>(out);
    }

    /** Sites whose orders are all blocked are held LOOK_FOR ticks in every LOOK_EVERY. */
    private static final int LOOK_EVERY = 12000, LOOK_FOR = 1200;

    // ------------------------------------------------------------------ writing
    /** Saves what this loaded robot is now. */
    public void note(AutomatonEntity a) { note(a, ChunkGate.around(a.level(), a.blockPosition())); }

    /** words = also the status texts, which read blocks around: not while its chunk is going away. */
    private void note(AutomatonEntity a, boolean words) {
        MinecraftServer s = a.getServer();
        if (s == null) return;
        if (a.owner == null) { forget(a.getUUID()); return; }
        if (!recs.containsKey(a.getUUID())) net.indcomplex.IndComplex.LOG.info("[robots] listed {} of {} at {}, {}, auto {}", a.getUUID(), a.ownerName, a.blockPosition().toShortString(), a.mode(), a.isAuto());
        Rec r = recs.computeIfAbsent(a.getUUID(), k -> new Rec());
        OrderManager om = OrderManager.get(s);
        r.id = a.getUUID(); r.owner = a.owner; r.ownerName = a.ownerName == null ? "" : a.ownerName;
        r.name = a.label(); r.dim = a.level().dimension().location().toString();
        r.pos = a.blockPosition().immutable(); r.autoAt = a.autoAt; r.dock = a.dock; r.posA = a.posA; r.posB = a.posB;
        r.machines = a.machines.stream().mapToLong(BlockPos::asLong).toArray();
        r.mode = a.mode().ordinal(); r.max = a.maxMachines(); r.battery = Math.round(a.batteryFrac() * 100);
        r.auto = a.isAuto(); r.orders = om.worksOnOrders(a.getUUID());
        if (words) { String say = a.savedStatus(); if (say != null) r.status = say; r.order = om.robotOrder(a); }
        r.seen = s.overworld().getGameTime();
        setDirty();
    }

    public void forget(UUID id) { if (recs.remove(id) != null) setDirty(); }

    /** A button for a robot that is not loaded: the newest one counts. */
    public void ask(Rec r, String cmd, UUID by) { r.pending = cmd; r.by = by; setDirty(); }

    /** A command given to the loaded robot replaces one still waiting. */
    public void drop(UUID id) { Rec r = recs.get(id); if (r != null && !r.pending.isEmpty()) { r.pending = ""; setDirty(); } }

    public void site(UUID owner, long[] at) {
        if (!Arrays.equals(sites.get(owner), at)) { sites.put(owner, at); setDirty(); }
    }
    public long[] site(UUID owner) { return sites.getOrDefault(owner, new long[0]); }

    // ------------------------------------------------------------------ events and the tick
    static void left(AutomatonEntity a) {
        MinecraftServer s = a.getServer();
        if (s == null) return;
        var why = a.getRemovalReason();
        if (why != null && why.shouldDestroy() || !a.isAlive() && a.getHealth() <= 0) get(s).forget(a.getUUID());
        else get(s).note(a, false);
    }

    private static final TicketType<ChunkPos> SCAN = TicketType.create("indc_robotscan", Comparator.comparingLong(ChunkPos::toLong), 300);
    private static final Set<Long> scanning = new LinkedHashSet<>();
    private static final Set<UUID> missed = new HashSet<>();
    static void stop() { scanning.clear(); missed.clear(); }

    static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 20 != 11 || !on()) return;
        RobotList d = get(s);
        d.apply(s);
        for (AutomatonEntity a : Triggers.every(s)) if (d.rec(a.getUUID()) == null) d.note(a);
        if (t % 100 != 11) return;
        for (AutomatonEntity a : Triggers.every(s)) d.note(a);
        d.gone(s);
        d.scan(s);
    }

    /** A robot that should be where its chunk is loaded and is nowhere (removed by something that skips the leave event). */
    private void gone(MinecraftServer s) {
        for (var it = recs.values().iterator(); it.hasNext(); ) {
            Rec r = it.next();
            ServerLevel lv = level(s, r.dim);
            if (lv == null || !lv.areEntitiesLoaded(ChunkPos.asLong(r.pos)) || !lv.isPositionEntityTicking(r.pos) || lv.getEntity(r.id) != null) { missed.remove(r.id); continue; }
            if (!missed.add(r.id)) { it.remove(); missed.remove(r.id); setDirty(); }
        }
    }

    private void apply(MinecraftServer s) {
        for (Rec r : list(x -> !x.pending.isEmpty())) {
            AutomatonEntity a = entity(s, r);
            if (a == null || !ChunkGate.around(a.level(), a.blockPosition())) continue;
            ServerPlayer who = r.by == null ? null : s.getPlayerList().getPlayer(r.by);
            if (who == null) who = Away.standIn(s, r.by == null ? r.owner : r.by);
            String cmd = r.pending;
            r.pending = "";
            if (a.mayControl(who)) switch (cmd) {
                case "auto" -> { if (!a.isAuto() && a.maxMachines() > 0) AutoAssign.run(who, a); }
                case "off" -> a.stopAuto();
                case "clear" -> a.clear();
                case "haul" -> a.applyAction(0);
                case "tend" -> a.applyAction(1);
                case "follow" -> a.applyAction(2);
                case "dock" -> a.applyAction(3);
                case "stop" -> a.applyAction(4);
                default -> { }
            }
            note(a);
        }
    }

    /** Old robots saved in unloaded chunks: the chunks around owned machines are loaded once each, a few at a time. */
    private void scan(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        for (var it = scanning.iterator(); it.hasNext(); ) {
            long c = it.next();
            if (lv.areEntitiesLoaded(c)) { scanned.add(c); it.remove(); setDirty(); }
        }
        // also with nobody online: an away business with a manager must find its old robots, or they never work
        if (s.getPlayerList().getPlayerCount() == 0 && !net.indcomplex.manage.Away.on()) return;
        if (scanning.size() < 8) {
            PropertyData land = PropertyData.get(lv);
            String dim = lv.dimension().location().toString();
            look:
            for (ShopRegistry.Rec m : ShopRegistry.get(s).recs.values()) {
                if (!m.dim.equals(dim)) continue;
                Claim claim = land.claimAt(m.pos.getX(), m.pos.getZ());
                if (claim == null || claim.owner == null) continue;
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    long c = ChunkPos.asLong((m.pos.getX() >> 4) + dx, (m.pos.getZ() >> 4) + dz);
                    if (scanned.contains(c)) continue;
                    scanning.add(c);
                    if (scanning.size() >= 8) break look;
                }
            }
        }
        for (long c : scanning) {
            ChunkPos p = new ChunkPos(c);
            lv.getChunkSource().addRegionTicket(SCAN, p, 0, p);
        }
    }

    // ------------------------------------------------------------------ saving
    private static void put(CompoundTag t, String k, BlockPos p) { if (p != null) t.putLong(k, p.asLong()); }
    private static BlockPos at(CompoundTag t, String k) { return t.contains(k) ? BlockPos.of(t.getLong(k)) : null; }

    static RobotList load(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
        RobotList d = new RobotList();
        for (Tag x : t.getList("robots", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Rec r = new Rec();
            r.id = c.getUUID("id"); r.owner = c.getUUID("owner"); r.by = c.hasUUID("by") ? c.getUUID("by") : null;
            r.ownerName = c.getString("ownerName"); r.name = c.getString("name"); r.dim = c.getString("dim");
            r.status = c.getString("status"); r.order = c.getString("order"); r.pending = c.getString("pending");
            r.pos = BlockPos.of(c.getLong("pos")); r.autoAt = at(c, "autoAt"); r.dock = at(c, "dock"); r.posA = at(c, "a"); r.posB = at(c, "b");
            r.machines = c.getLongArray("machines");
            r.mode = c.getInt("mode"); r.max = c.getInt("max"); r.battery = c.getInt("battery");
            r.auto = c.getBoolean("auto"); r.orders = c.getBoolean("orders"); r.seen = c.getLong("seen");
            d.recs.put(r.id, r);
        }
        for (Tag x : t.getList("sites", Tag.TAG_COMPOUND)) d.sites.put(((CompoundTag) x).getUUID("owner"), ((CompoundTag) x).getLongArray("at"));
        for (long c : t.getLongArray("scanned")) d.scanned.add(c);
        for (Tag x : t.getList("numbers", Tag.TAG_COMPOUND)) d.numbers.put(((CompoundTag) x).getUUID("id"), ((CompoundTag) x).getInt("n"));
        d.lastNumber = t.getInt("lastNumber");
        for (Rec r : d.recs.values()) if (!r.name.contains("#")) {   // listed before robots had numbers: give it one now
            int n = d.numbers.computeIfAbsent(r.id, k -> ++d.lastNumber);
            r.name += " #" + n;
            d.setDirty();
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag t, net.minecraft.core.HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Rec r : recs.values()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", r.id); c.putUUID("owner", r.owner); if (r.by != null) c.putUUID("by", r.by);
            c.putString("ownerName", r.ownerName); c.putString("name", r.name); c.putString("dim", r.dim);
            c.putString("status", r.status); c.putString("order", r.order); c.putString("pending", r.pending);
            c.putLong("pos", r.pos.asLong()); put(c, "autoAt", r.autoAt); put(c, "dock", r.dock); put(c, "a", r.posA); put(c, "b", r.posB);
            c.putLongArray("machines", r.machines);
            c.putInt("mode", r.mode); c.putInt("max", r.max); c.putInt("battery", r.battery);
            c.putBoolean("auto", r.auto); c.putBoolean("orders", r.orders); c.putLong("seen", r.seen);
            l.add(c);
        }
        t.put("robots", l);
        ListTag nl = new ListTag();
        for (var e : numbers.entrySet()) { CompoundTag c = new CompoundTag(); c.putUUID("id", e.getKey()); c.putInt("n", e.getValue()); nl.add(c); }
        t.put("numbers", nl);
        t.putInt("lastNumber", lastNumber);
        ListTag st = new ListTag();
        for (var e : sites.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("owner", e.getKey()); c.putLongArray("at", e.getValue());
            st.add(c);
        }
        t.put("sites", st);
        t.putLongArray("scanned", scanned.stream().mapToLong(Long::longValue).toArray());
        return t;
    }
}
