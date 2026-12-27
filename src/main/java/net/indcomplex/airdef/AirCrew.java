/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import net.indcomplex.airdef.AirDefData.Rec;
import net.indcomplex.airdef.AirTypes.Mode;
import net.indcomplex.airdef.AirTypes.State;
import net.indcomplex.airdef.AirTypes.Unit;
import net.indcomplex.command.CommandConsoleBE;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.milbase.CrewLink;
import net.indcomplex.milbase.CrewRole;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

final class AirCrew {
    private AirCrew() {}
    /** How far from the main console a station still belongs to it. */
    private static final int ROOM = 48;
    static BiPredicate<net.minecraft.server.MinecraftServer, String> test;

    static void init() {
        CrewLink.Centers consoles = CrewLink.centers;
        CrewLink.centers = (lv, site) -> AirDef.on() ? center(lv, site) : consoles.of(lv, site);
        CrewLink.seats = AirCrew::seats;
        AirCrewCheck.register();
        AutoLoadCheck.register();
    }
    static void clear() { SEATS.clear(); WATCH.clear(); LOADERS.clear(); said = ""; }

    // ------------------------------------------------------------------ the main console and the seats
    private static boolean station(BlockEntity e) { return e instanceof AirPropBE && e.getBlockState().is(AirDefBlocks.STATION.get()); }

    /** The command console in the control center hall, else a station there, else a console in a command post, else any console, else any station. Loaded chunks only. */
    private static BlockPos center(ServerLevel lv, GuardSites.Site site) {
        BlockPos best = null;
        int bestRank = 9;
        for (Claim c : site.land()) for (int cx = c.x0 >> 4; cx <= c.x1 >> 4; cx++) for (int cz = c.z0 >> 4; cz <= c.z1 >> 4; cz++) {
            var chunk = lv.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (var e : chunk.getBlockEntities().entrySet()) {
                boolean console = e.getValue() instanceof CommandConsoleBE;
                if (!console && !station(e.getValue()) || !site.contains(e.getKey())) continue;
                int in = CrewLink.rank(lv, e.getKey()), rank = console ? in == 0 ? 0 : in + 1 : in == 0 ? 1 : 4;
                if (best == null || rank < bestRank || rank == bestRank && e.getKey().compareTo(best) < 0) { best = e.getKey().immutable(); bestRank = rank; }
            }
        }
        return best;
    }

    private record Held(long at, List<CrewLink.Seat> seats) {}
    private static final Map<BlockPos, Held> SEATS = new HashMap<>();
    private static final CrewRole[] ORDER = {CrewRole.RADAR, CrewRole.BATTERY, CrewRole.RADAR, CrewRole.BATTERY, CrewRole.BATTERY};

    /** One place at every station of this center, front row first: the operators side by side below the display, the watch officer at the last one. */
    private static List<CrewLink.Seat> seats(ServerLevel lv, BlockPos center) {
        if (!AirDef.on()) return List.of();
        long now = lv.getGameTime();
        Held h = SEATS.get(center);
        if (h != null && now >= h.at && now - h.at < 40) return h.seats;
        if (SEATS.size() > 200) SEATS.clear();
        List<CrewLink.Seat> out = List.copyOf(look(lv, center));
        SEATS.put(center.immutable(), new Held(now, out));
        return out;
    }
    private static List<CrewLink.Seat> look(ServerLevel lv, BlockPos center) {
        String holder = AirDefServer.holder(lv, center);
        List<CrewLink.Seat> all = new ArrayList<>();
        for (int cx = (center.getX() - ROOM) >> 4; cx <= (center.getX() + ROOM) >> 4; cx++) for (int cz = (center.getZ() - ROOM) >> 4; cz <= (center.getZ() + ROOM) >> 4; cz++) {
            var chunk = lv.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (var e : chunk.getBlockEntities().entrySet())
                if (station(e.getValue()) && e.getKey().closerThan(center, ROOM) && AirDefServer.holder(lv, e.getKey()).equals(holder)) { CrewLink.Seat s = seat(lv, e.getKey(), e.getValue().getBlockState()); if (s != null) all.add(s); }
        }
        all.sort(Comparator.<CrewLink.Seat>comparingInt(s -> s.facing().get2DDataValue())
                .thenComparingInt(s -> -(s.at().getX() * s.facing().getStepX() + s.at().getZ() * s.facing().getStepZ())).thenComparing(CrewLink.Seat::at));
        List<CrewLink.Seat> out = new ArrayList<>();
        int n = all.size();
        for (int i = 0; i < n; i++) {
            CrewLink.Seat s = all.get(i);
            out.add(new CrewLink.Seat(s.at(), s.facing(), n == 1 ? null : n > 2 && i == n - 1 ? CrewRole.OFFICER : i < ORDER.length ? ORDER[i] : null, s.sit()));
        }
        return out;
    }
    /** The chair in front of a station, else a free place to stand there, else null. */
    private static CrewLink.Seat seat(ServerLevel lv, BlockPos at, BlockState s) {
        if (!(s.getBlock() instanceof AirBigBlock b)) return null;
        Direction f = s.getValue(AirBigBlock.FACING);
        BlockPos stand = null;
        for (BlockPos c : b.cells(at, f)) {
            BlockPos q = c.relative(f);
            if (c.getY() != at.getY() || !ChunkGate.has(lv, q)) continue;
            BlockState there = lv.getBlockState(q);
            if (there.is(AirDefBlocks.CHAIR.get())) return new CrewLink.Seat(q.immutable(), f.getOpposite(), null);
            if (stand == null && open(lv, q) && open(lv, q.above()) && lv.getBlockState(q.below()).isFaceSturdy(lv, q.below(), Direction.UP)) stand = q.immutable();
        }
        return stand == null ? null : new CrewLink.Seat(stand, f.getOpposite(), null, false);
    }
    private static boolean open(ServerLevel lv, BlockPos q) { return lv.getBlockState(q).getCollisionShape(lv, q).isEmpty(); }

    // ------------------------------------------------------------------ Automatic
    /** The control center this station belongs to, for this player; null = none is found. */
    static BlockPos of(ServerPlayer p, BlockPos station) {
        GuardSites.Site site = GuardSites.at(p.server, p.getUUID(), station);
        return site == null ? null : CrewLink.center(p.serverLevel(), site);
    }
    /** Automatic may fire: a radar operator and a battery operator are at work in the control center where it was chosen. The only place that asks. */
    static boolean onDuty(ServerLevel lv, Rec r) {
        if (r.holder.startsWith("n:")) return true;
        if (test != null) return test.test(lv.getServer(), r.holder);
        if (r.center == 0) return false;
        BlockPos c = BlockPos.of(r.center);
        return r.holder.equals(AirDefServer.holder(lv, c)) && CrewLink.crewOnDuty(lv, c);
    }
    static boolean onDuty(ServerLevel lv, String holder, BlockPos center) { return holder.startsWith("n:") || (test != null ? test.test(lv.getServer(), holder) : center != null && CrewLink.crewOnDuty(lv, center)); }
    /** Ticks from the first look at a target to the automatic launch. A missile is only seconds away: they need half as long. */
    static int reaction(ServerLevel lv, Rec r, boolean missile) {
        if (r.holder.startsWith("n:")) return missile ? 20 : 45;
        int t = r.center == 0 ? 100 : CrewLink.reactionTicks(lv, BlockPos.of(r.center));
        return missile ? t / 2 : t;
    }
    /** "" = the crew is at work, else what is missing. */
    static String missing(ServerLevel lv, BlockPos center) {
        return center == null ? "There is no control center on this land." : !ChunkGate.has(lv, center) ? "Nobody is near the control center." : CrewLink.missing(lv, center);
    }

    private static final Map<String, int[]> WATCH = new HashMap<>();
    static String said = "";
    /** Once a second: says it when Automatic stops because somebody of the crew is missing, and when it works again. The launchers ask meanwhile. */
    static void watch(ServerLevel lv, AirDefData d) {
        Set<String> seen = new HashSet<>();
        for (Rec r : d.units.values()) {
            if (r.unit.radar() || r.mode != Mode.AUTO || r.holder.isEmpty() || r.state == State.ASLEEP || !seen.add(r.holder + "|" + r.center)) continue;
            boolean on = onDuty(lv, r);
            int[] w = WATCH.computeIfAbsent(r.holder + "|" + r.center, k -> new int[]{-1, 0});
            if (w[0] == (on ? 1 : 0) || w[0] < 0 && !on) { w[1] = 0; continue; }
            if (w[0] >= 0 && ++w[1] < 3) continue;
            boolean first = w[0] < 0;
            w[0] = on ? 1 : 0; w[1] = 0;
            if (first) continue;
            said = on ? "The crew is back at work: Automatic works again." : "Automatic has stopped: " + low(missing(lv, r.center == 0 ? null : BlockPos.of(r.center))) + " Your launchers ask you before each shot now.";
            for (ServerPlayer p : AirDefServer.members(lv.getServer(), r.holder)) AirDefServer.say(p, said, false);
        }
        WATCH.keySet().retainAll(seen);
    }
    static String low(String s) { return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1); }

    static UUID officer(ServerLevel lv, String holder, String key, String text) {
        for (var e : CrewLink.watch(lv).entrySet()) if (holder.equals(AirDefServer.holder(lv, e.getKey()))) return CrewLink.tell(lv, e.getKey(), key, text) ? e.getValue() : null;
        return null;
    }

    // ------------------------------------------------------------------ launchers for ammo runners and the watch officer
    private static final Map<Long, Loader> LOADERS = new HashMap<>();
    /** Called once a second for a launcher whose land is awake. */
    static void here(ServerLevel lv, Rec r) {
        Loader l = LOADERS.get(r.pos);
        if (r.holder.isEmpty()) { gone(r.pos); return; }
        if (l == null || l.r != r) { gone(r.pos); LOADERS.put(r.pos, l = new Loader(lv, r)); Compounds.register(l); }
        l.who = owner(lv, r);
    }
    static void gone(long pos) { Loader l = LOADERS.remove(pos); if (l != null) Compounds.unregister(l); }
    private static UUID owner(ServerLevel lv, Rec r) {
        if (r.holder.startsWith("p:")) try { return UUID.fromString(r.holder.substring(2)); } catch (IllegalArgumentException e) { return null; }
        BlockPos p = BlockPos.of(r.pos);
        Claim c = net.indcomplex.command.Site.claimAt(lv, p.getX(), p.getZ());
        return c == null ? null : c.owner;
    }
    /** What is carried here comes out of an ammo dump: it waits like rounds from a player's own bag, costs nothing again and is never paid back as money. */
    private static final class Loader implements AirSupply.Launcher {
        final ServerLevel lv; final Rec r; UUID who;
        Loader(ServerLevel lv, Rec r) { this.lv = lv; this.r = r; }
        @Override public UUID owner() { return who; }
        @Override public ServerLevel deviceLevel() { return lv; }
        @Override public BlockPos devicePos() { return BlockPos.of(r.pos); }
        @Override public String kind() { return r.unit == Unit.STOLB ? "sam_long_e" : r.unit == Unit.BATTERY ? "sam_battery" : "sam_launcher"; }
        @Override public String linkId() { return ""; }
        @Override public void setLinkId(String id) {}
        @Override public List<Item> ammoTypes() { return List.of(AirDefServer.round(r.unit)); }
        @Override public int ammoSpace(Item it) { return it == AirDefServer.round(r.unit) ? AirDefServer.room(lv, r) : 0; }
        @Override public int addAmmo(Item it, int count) { return it == AirDefServer.round(r.unit) ? AirDefServer.carry(lv, r, count) : 0; }
        @Override public float ammoFill() { return AirDef.on() ? (r.rounds + r.queued) / (float) AirDefServer.max(r.unit) : 1f; }
        @Override public int defenseValue() { return 0; }
        @Override public boolean battery() { return r.unit.longRange(); }
        @Override public List<BlockPos> cells() {
            BlockPos o = devicePos();
            BlockState s = ChunkGate.has(lv, o) ? lv.getBlockState(o) : null;
            return s != null && s.getBlock() instanceof AirBigBlock b ? b.cells(o, s.getValue(AirBigBlock.FACING)) : List.of(o.offset(-6, 0, -1), o.offset(6, 0, 1));   // one block, but a 13 m truck along x is drawn on it
        }
        @Override public boolean insert() { return AirDefServer.insert(lv, r); }
        @Override public void loading(net.minecraft.world.phys.Vec3 from) { AirDefServer.hands(lv, r, from); }
        @Override public List<net.minecraft.world.phys.Vec3> spots() {
            BlockPos o = devicePos();
            BlockState s = ChunkGate.has(lv, o) ? lv.getBlockState(o) : null;
            if (s != null && s.getBlock() instanceof AirBigBlock b) {   // behind the truck: the box lies along it, its rear ends over the bumper
                net.minecraft.core.Direction f = s.getValue(AirBigBlock.FACING);
                boolean ns = f.getAxis() == net.minecraft.core.Direction.Axis.Z;
                return List.of(new net.minecraft.world.phys.Vec3(o.getX() + (ns ? b.w() : b.d()) / 2.0 - f.getStepX() * (b.d() / 2.0 + 4.5), o.getY(), o.getZ() + (ns ? b.d() : b.w()) / 2.0 - f.getStepZ() * (b.d() / 2.0 + 4.5)));
            }
            double x = o.getX() + 0.5 - 30 / 16.0;
            return List.of(new net.minecraft.world.phys.Vec3(x, o.getY(), o.getZ() + 5.5), new net.minecraft.world.phys.Vec3(x, o.getY(), o.getZ() - 4.5));
        }
        @Override public int tube(java.util.Set<Integer> busy) {
            int full = lv.getBlockEntity(devicePos()) instanceof AirUnitBE b ? b.canisters : (1 << r.rounds) - 1, max = AirDefServer.max(r.unit);
            for (int i = 0; i < max; i++) if ((full >> i & 1) == 0 && !busy.contains(i)) return i;
            return Math.max(0, max - 1);
        }
    }
}
