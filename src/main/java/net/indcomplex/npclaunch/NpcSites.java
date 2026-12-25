/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.npclaunch;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Lanes;
import net.indcomplex.factions.BuildSlices;
import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.Space;
import net.indcomplex.space.SpaceConfig;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.indcomplex.world.WorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The NPC companies' sites: each known one gets its real equipment once, and the launch sites fly a Heron every so often.
 * Company rockets and flights live only here (never in SpaceData), so no player's missions, money, records or limits see
 * them; they are only added to what is sent to the clients, which draw them like anybody's.
 */
public final class NpcSites {
    private NpcSites() {}

    /** For the map: a company launch site. nextLaunchGameTime is 0 while no launch is scheduled yet. */
    public record LaunchSite(BlockPos pos, String company, long nextLaunchGameTime) {}

    public static final double NEAR = 1500;
    private static final int WARN = 20 * 120, BOOSTER_REST = 20 * 60, ROLL_OUT = 20 * 90;

    public static void init(IEventBus modBus) {
        Company.init();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 20 == 7) tick(e.getServer()); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> workTick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { RUNS.clear(); WARNED.clear(); RETRY.clear(); drawing = null; swap = null; weeds = null; });
        net.indcomplex.core.Checks.add("npclaunch", NpcCheck::run);
    }

    static boolean on() { return Lanes.on("npclaunch"); }
    static boolean flies() { return on() && Lanes.on("space") && Space.enabled() && SpaceConfig.npcLaunches(); }

    // ------------------------------------------------------------------ saved
    static final class Data extends SavedData {
        final Map<String, CompoundTag> sites = new LinkedHashMap<>();
        static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_npcsites");
        }
        private static Data load(CompoundTag t, HolderLookup.Provider r) {
            Data d = new Data();
            CompoundTag all = t.getCompound("sites");
            for (String k : all.getAllKeys()) d.sites.put(k, all.getCompound(k));
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            CompoundTag all = new CompoundTag();
            sites.forEach(all::put);
            t.put("sites", all);
            return t;
        }
    }

    private static String key(WorldData.Entry e) { return e.id() + "@" + e.x() + "," + e.z(); }

    public static List<LaunchSite> launchSites(MinecraftServer s) {
        List<LaunchSite> out = new ArrayList<>();
        Data d = Data.get(s);
        for (WorldData.Entry e : WorldData.get(s.overworld()).structures) {
            if (!e.id().equals("launch_facility")) continue;
            CompoundTag t = d.sites.getOrDefault(key(e), new CompoundTag());
            if (t.getBoolean("done") && !t.contains("mount")) continue;   // no mount: nothing ever flies here
            BlockPos at = t.contains("mount") ? BlockPos.of(t.getLong("mount")) : new BlockPos(e.x(), ChunkGate.sea(s.overworld()) + 1, e.z());
            out.add(new LaunchSite(at, Equip.PLANS.get(e.id()).company(), t.contains("mount") && flies() && t.getLong("next") > s.overworld().getGameTime() ? t.getLong("next") : 0));
        }
        return out;
    }

    // ------------------------------------------------------------------ the tick (once a second)
    private static void tick(MinecraftServer s) {
        if (!on()) { if (!RUNS.isEmpty()) { RUNS.clear(); resync(s); } return; }
        ServerLevel lv = s.overworld();
        Data d = Data.get(s);
        long now = lv.getGameTime();
        for (WorldData.Entry e : WorldData.get(lv).structures) {
            Equip.Plan plan = Equip.PLANS.get(e.id());
            if (plan == null) continue;
            String key = key(e);
            try {
                CompoundTag t = d.sites.get(key);
                if (t == null || !t.getBoolean("done")) {
                    if (drawing == null && weeds == null && now >= RETRY.getOrDefault(key, 0L)
                            && !lv.players().isEmpty() && near(lv, e.x(), e.z(), 300)) upgrade(s, e, plan);
                } else {
                    prune(s, d, t);
                    if (t.contains("mount") && t.contains("pad")) launches(s, d, key, t, plan, now);
                }
            } catch (RuntimeException ex) {   // one bad site must not stop the others
                failed(lv, key, ex);
            }
        }
    }

    private static void failed(ServerLevel lv, String key, Exception ex) {
        RETRY.put(key, lv.getGameTime() + 20 * 600);
        IndComplex.LOG.error("company site {} failed", key, ex);
    }

    /** Equipment an operator or a land clearing took away is no longer drawn from afar. */
    static void prune(MinecraftServer s, Data d, CompoundTag t) {
        ServerLevel lv = s.overworld();
        ListTag l = t.getList("pieces", Tag.TAG_COMPOUND);
        for (int i = l.size() - 1; i >= 0; i--) {
            BlockPos p = BlockPos.of(l.getCompound(i).getLong("p"));
            if (!ChunkGate.hasChunk(lv, p.getX() >> 4, p.getZ() >> 4) || Company.owned(lv.getBlockState(p))) continue;
            String id = l.getCompound(i).getString("id");
            if (id.equals("launch_mount")) t.remove("mount");
            if (id.equals("landing_pad")) t.remove("pad");
            l.remove(i);
            d.setDirty();
            resync(s);
        }
    }

    static boolean assumeNear;   // the self-check has no player
    private static boolean near(ServerLevel lv, int x, int z, double r) {
        if (assumeNear) return true;
        for (ServerPlayer p : lv.players()) if (Math.hypot(p.getX() - x, p.getZ() - z) <= r) return true;
        return false;
    }

    // ------------------------------------------------------------------ the one-time upgrade
    private static String drawing;              // the site being drawn or swapped
    private static Swapping swap;
    private static Equip.Weeds weeds;
    private static final Map<String, Long> RETRY = new HashMap<>();
    private record Swapping(String key, Sites.Site site, Equip.Lie lie, Canvas c, Equip.Swap work) {}

    private static void upgrade(MinecraftServer s, WorldData.Entry e, Equip.Plan plan) {
        ServerLevel lv = s.overworld();
        Sites.Site site = Sites.get(e.id());
        String key = key(e);
        RETRY.put(key, lv.getGameTime() + 20 * 30);   // the search for the sign is not repeated every second
        Equip.Lie lie = Equip.find(lv, site, plan, e.x(), e.z());
        if (lie == null || !Equip.loaded(lv, site, lie)) return;
        drawing = key;
        Canvas c = Equip.draw(lv, site, lie);
        var clip = new net.minecraft.world.level.levelgen.structure.BoundingBox(lie.x0() - 32, lv.getMinBuildHeight(), lie.z0() - 32,
                lie.x0() + c.ww() + 31, lv.getMaxBuildHeight() - 1, lie.z0() + c.wd() + 31);
        BuildSlices.record(lv, clip, () -> site.build().accept(c), ok -> {
            if (!key.equals(drawing)) return;
            if (!ok) { drawing = null; RETRY.put(key, lv.getGameTime() + 20 * 600); return; }
            swap = new Swapping(key, site, lie, c, new Equip.Swap(lv, plan, c));
        });
    }

    /** The swap and the plant sweep, a couple of milliseconds a tick. */
    private static void workTick(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        Swapping w = swap;
        if (w != null) {
            try {
                if (!on() || !Equip.loaded(lv, w.site, w.lie)) { swap = null; drawing = null; }   // tried again later
                else if (w.work.step(2_000_000L)) {
                    swap = null; drawing = null;
                    save(s, w.key, w.site, w.lie, w.c, w.work.out);
                }
            } catch (RuntimeException ex) {
                swap = null; drawing = null;
                failed(lv, w.key, ex);
            }
        }
        if (weeds != null && weeds.step(2_000_000L)) weeds = null;
    }

    /** The whole swap at once (self-check only). */
    static Equip.Done finish(MinecraftServer s, String key, Sites.Site site, Equip.Plan plan, Equip.Lie lie, Canvas c) {
        Equip.Swap all = new Equip.Swap(s.overworld(), plan, c);
        while (!all.step(1_000_000_000L)) {}
        save(s, key, site, lie, c, all.out);
        return all.out;
    }

    private static void save(MinecraftServer s, String key, Sites.Site site, Equip.Lie lie, Canvas c, Equip.Done done) {
        weeds = new Equip.Weeds(s.overworld(), site, c, lie);
        CompoundTag t = new CompoundTag();
        t.putBoolean("done", true);
        ListTag l = new ListTag();
        for (int i = 0; i < done.at.size(); i++) {
            CompoundTag x = new CompoundTag();
            x.putLong("p", done.at.get(i).asLong()); x.putString("id", done.ids.get(i)); x.putInt("f", done.faces.get(i).get3DDataValue());
            l.add(x);
        }
        t.put("pieces", l);
        if (done.mount != null) t.putLong("mount", done.mount.asLong());
        if (done.pad != null) t.putLong("pad", done.pad.asLong());
        Data d = Data.get(s);
        d.sites.put(key, t);
        d.setDirty();
        resync(s);
        IndComplex.LOG.info("company site {} equipped: {} pieces, {} machines, {} dummy blocks removed, {} spots left alone",
                key, done.at.size(), done.machines, done.cleared, done.skipped);
    }

    // ------------------------------------------------------------------ launches
    static final class Run {
        Vehicle vehicle; Flight flight; long hideFrom = -1;
    }
    /** Site key -> what its rocket is doing when it is not simply standing on the mount. Not saved: after a restart it stands there. */
    static final Map<String, Run> RUNS = new HashMap<>();
    private static final Map<String, Long> WARNED = new HashMap<>();
    private static final RandomSource RNG = RandomSource.create();

    private static long gap() {
        int a = SpaceConfig.npcLaunchMin(), b = Math.max(a, SpaceConfig.npcLaunchMax());
        return 1200L * a + (long) (RNG.nextDouble() * 1200L * (b - a));
    }

    static void launches(MinecraftServer s, Data d, String key, CompoundTag t, Equip.Plan plan, long now) {
        ServerLevel lv = s.overworld();
        BlockPos mount = BlockPos.of(t.getLong("mount")), pad = BlockPos.of(t.getLong("pad"));
        Run run = RUNS.get(key);
        if (run != null) { step(s, key, run, mount, now); return; }
        if (!flies() || !near(lv, mount.getX(), mount.getZ(), NEAR)) return;   // nobody near: only the clock
        if (ChunkGate.hasChunk(lv, mount.getX() >> 4, mount.getZ() >> 4) && !Company.owned(lv.getBlockState(mount))) return;   // taken down
        long next = t.getLong("next");
        if (next == 0 || now > next + 100) {   // first time, or the moment passed with nobody there
            next = now + WARN + 600 + (long) (RNG.nextDouble() * (next == 0 ? 20 * 60 * 5 : gap() - WARN));
            t.putLong("next", next);
            d.setDirty();
        }
        if (now >= next - WARN && now < next - Flight.COUNTDOWN_TICKS && WARNED.getOrDefault(key, 0L) != next) {
            WARNED.put(key, next);
            if (SpaceConfig.npcLaunchChat()) warn(lv, plan.company(), mount, next - now);
        }
        if (now >= next - Flight.COUNTDOWN_TICKS) {
            Run r = new Run();
            r.vehicle = vehicle(key, mount);
            Flight f = new Flight();
            f.id = UUID.nameUUIDFromBytes((key + next).getBytes(StandardCharsets.UTF_8));
            f.owner = owner(key); f.profile = Profiles.ORBIT; f.mountPos = mount; f.padPos = pad;
            f.startTick = Math.max(next, now + 1);
            f.vehicleIds.add(r.vehicle.id);
            f.reveal.putString("vehicle", r.vehicle.type);
            f.reveal.putDouble("padTop", net.indcomplex.space.site.SiteNumbers.PAD_TOP);
            r.flight = f;
            r.vehicle.state = Vehicle.State.FLYING;
            RUNS.put(key, r);
            t.putLong("next", f.startTick + gap());
            t.putInt("flights", t.getInt("flights") + 1);
            d.setDirty();
            resync(s);
        }
    }

    /** Flight -> booster on the pad -> rolled away -> the next one on the mount. */
    static void step(MinecraftServer s, String key, Run r, BlockPos mount, long now) {
        if (r.flight != null) {
            MissionProfile p = Profiles.get(r.flight.profile);
            List<MissionProfile.Event> ev = p.events(r.flight);
            if (now - r.flight.startTick < ev.get(ev.size() - 1).tick()) return;
            r.vehicle.state = Vehicle.State.READY;
            r.vehicle.restPos = r.flight.padPos;
            r.vehicle.flights = 1;
            r.flight = null;
            r.hideFrom = now + BOOSTER_REST;
            resync(s);
        } else if (r.vehicle != null && now >= r.hideFrom) {
            r.vehicle = null;
            r.hideFrom = now + ROLL_OUT;
            resync(s);
        } else if (r.vehicle == null && now >= r.hideFrom) {
            RUNS.remove(key);
            resync(s);
        }
    }

    private static String owner(String key) { return "npc:" + key; }

    private static Vehicle vehicle(String key, BlockPos mount) {
        Vehicle v = new Vehicle();
        v.id = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
        v.owner = owner(key); v.type = net.indcomplex.space.Kits.HERON; v.name = "Heron";
        v.mountPos = mount;
        v.state = Vehicle.State.READY;
        return v;
    }

    private static final String[] WIND = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
    static String where(double dx, double dz) {   // +x east, +z south
        return WIND[Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 4)), 8)];
    }

    private static void warn(ServerLevel lv, String company, BlockPos at, long ticks) {
        long min = Math.max(1, Math.round(ticks / 1200.0));
        for (ServerPlayer p : lv.players()) {
            double dx = at.getX() - p.getX(), dz = at.getZ() - p.getZ(), far = Math.hypot(dx, dz);
            if (far > NEAR) continue;
            p.sendSystemMessage(Component.literal(company + " launches a Heron in " + min + (min == 1 ? " minute, " : " minutes, ")
                    + Math.round(far / 10) * 10 + " m " + where(dx, dz)));
        }
    }

    // ------------------------------------------------------------------ what the clients are told
    private static void resync(MinecraftServer s) { SpaceData.get(s).changed(); }

    /** Company pieces and rockets for the far view (SpaceNet). */
    public static void addSites(MinecraftServer s, ListTag pieces, ListTag vehicles) {
        if (s == null || !on()) return;
        for (var site : Data.get(s).sites.entrySet()) {
            CompoundTag t = site.getValue();
            for (Tag x : t.getList("pieces", Tag.TAG_COMPOUND)) {
                CompoundTag e = ((CompoundTag) x).copy();
                e.putString("o", owner(site.getKey()));
                pieces.add(e);
            }
            if (!t.contains("mount") || !t.contains("pad") || !flies()) continue;
            Run r = RUNS.get(site.getKey());
            Vehicle v = r == null ? vehicle(site.getKey(), BlockPos.of(t.getLong("mount"))) : r.vehicle;
            if (v == null) continue;
            CompoundTag e = v.save();
            e.putBoolean("upperOn", v.restPos == null);
            vehicles.add(e);
        }
    }

    public static void addFlights(ListTag flights) {
        for (Run r : RUNS.values()) if (r.flight != null) flights.add(r.flight.publicTag());
    }
}
