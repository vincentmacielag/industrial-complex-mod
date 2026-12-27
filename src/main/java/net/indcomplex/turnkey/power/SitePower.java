/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.power;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.power.GeneratorBE;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.power.TownPower;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SitePower {
    private SitePower() {}

    private static final int EVERY = 100, CHUNKS_PER_TICK = 8;

    /** One site: its claims, and supply and demand worked out at most once a second. */
    private static final class Group {
        final List<Claim> claims = new ArrayList<>();
        long at = -1000, scanned = -1000;
        int supply, demand;
        boolean in(BlockPos p) {
            for (Claim c : claims) if (c.contains(p.getX(), p.getZ())) return true;
            return false;
        }
    }
    private record Job(Claim claim, int cx, int cz) {}

    private static final Map<String, Group> GROUPS = new HashMap<>();
    private static final Map<String, Boolean> COVERED = new HashMap<>();
    private static final Deque<Job> SCAN = new ArrayDeque<>();

    public static void reset() { GROUPS.clear(); COVERED.clear(); SCAN.clear(); }

    // ------------------------------------------------------------------ the site
    private static boolean sameOwner(Claim a, Claim b) {
        if (a.owner == null || b.owner == null) return false;
        return a.company() ? b.company() && a.biz.equals(b.biz) : !b.company() && a.owner.equals(b.owner);
    }

    private static boolean touch(Claim a, Claim b) {
        return a.x0 <= b.x1 + 1 && b.x0 <= a.x1 + 1 && a.z0 <= b.z1 + 1 && b.z0 <= a.z1 + 1;
    }

    private static Group group(ServerLevel ow, Claim c) {
        String key = TownPower.key(c);
        Group g = GROUPS.get(key);
        if (g != null) {
            boolean good = false;
            for (Claim m : g.claims) { good |= m == c; if (!sameOwner(c, m)) { good = false; break; } }
            if (good) return g;
        }
        g = new Group();
        PropertyData pd = PropertyData.get(ow);
        List<Claim> rest = new ArrayList<>();
        for (List<Claim> from : List.of(List.copyOf(pd.lots.values()), pd.deeds, pd.exts))
            for (Claim o : from) if (o != c && sameOwner(c, o)) rest.add(o);
        g.claims.add(c);
        for (int i = 0; i < g.claims.size(); i++) {
            Claim at = g.claims.get(i);
            for (var it = rest.iterator(); it.hasNext(); ) {
                Claim o = it.next();
                if (touch(at, o)) { g.claims.add(o); it.remove(); }
            }
        }
        for (Claim m : g.claims) GROUPS.put(TownPower.key(m), g);
        return g;
    }

    /** 043: this claim and the same owner's claims that touch it. */
    public static List<Claim> site(ServerLevel ow, Claim c) { return List.copyOf(group(ow, c).claims); }

    // ------------------------------------------------------------------ supply and demand
    /** Running time a fuelled generator has left after standing unwatched for gap ticks. */
    public static int left(int fuel, int water, boolean steam, long gap) {
        return (int) Math.max(0, (steam ? Math.min(fuel, water) : fuel) - Math.max(0, gap));
    }

    private static boolean makes(SiteData.Gen r, long now) {
        if (now - r.last <= 1) return r.running;
        net.indcomplex.power.Gen g = net.indcomplex.power.Gen.values()[r.tier];
        return g.free ? r.enabled : r.running && left(r.fuel, r.water, g == net.indcomplex.power.Gen.STEAM, now - r.last) > 0;
    }

    private static Group fresh(ServerLevel ow, Claim c) {
        Group g = group(ow, c);
        long now = ow.getGameTime();
        if (now - g.at < 20 && now >= g.at) return g;
        g.at = now;
        SiteData d = SiteData.get(ow);
        int supply = 0, demand = 0;
        for (var e : d.gens.entrySet())
            if (g.in(BlockPos.of(e.getKey())) && makes(e.getValue(), now)) supply += SiteKw.supply(e.getValue().tier, ow, BlockPos.of(e.getKey()));
        for (Claim m : g.claims) for (int kw : d.loads.getOrDefault(TownPower.key(m), Map.of()).values()) demand += kw;
        g.supply = supply;
        g.demand = demand;
        return g;
    }

    private static boolean none(ServerLevel ow) { return !Turnkey.on() || SiteData.get(ow).gens.isEmpty(); }

    /** True when the site's own generators carry everything on it. */
    public static boolean covered(ServerLevel ow, Claim c) {
        if (c == null || c.owner == null || none(ow)) return false;
        Group g = fresh(ow, c);
        return g.supply > 0 && g.supply >= g.demand;
    }

    public static boolean covered(ServerLevel l, BlockPos pos) {
        if (l.dimension() != Level.OVERWORLD || none(l)) return false;
        return covered(l, PropertyData.get(l).claimAt(pos.getX(), pos.getZ()));
    }

    /** What the grid charges of a claim's daily fee: the uncovered share, rounded up, never more than the fee. */
    public static long due(long fee, int supply, int demand) {
        if (supply <= 0) return fee;
        if (supply >= demand) return 0;
        return Math.min(fee, (fee * (demand - supply) + demand - 1) / demand);
    }

    public static long bill(ServerLevel ow, Claim c, long fee) {
        if (none(ow)) return fee;
        Group g = fresh(ow, c);
        return due(fee, g.supply, g.demand);
    }

    /** True when a generator in a spot stands anywhere on this claim's site (running or not). */
    public static boolean hasGenerators(ServerLevel ow, Claim c) {
        if (c == null || c.owner == null || none(ow)) return false;
        Group g = group(ow, c);
        for (long p : SiteData.get(ow).gens.keySet()) if (g.in(BlockPos.of(p))) return true;
        return false;
    }

    /** One value for the whole site of pos, for sharing its supply; null when no site generator powers it. */
    public static BlockPos siteKey(ServerLevel l, BlockPos pos) {
        if (l.dimension() != Level.OVERWORLD || none(l)) return null;
        Claim c = PropertyData.get(l).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.owner == null) return null;
        Group g = fresh(l, c);
        if (g.supply <= 0) return null;
        BlockPos key = null;
        for (Claim m : g.claims) {
            BlockPos at = new BlockPos(m.x0, 0, m.z0);
            if (key == null || at.asLong() < key.asLong()) key = at;
        }
        return key;
    }

    /** Kilowatts of the site's own generators not taken by the equipment on it. */
    public static int spare(ServerLevel l, BlockPos pos) {
        if (siteKey(l, pos) == null) return 0;
        Group g = fresh(l, PropertyData.get(l).claimAt(pos.getX(), pos.getZ()));
        return Math.max(0, g.supply - g.demand);
    }

    // ------------------------------------------------------------------ equipment
    private static void scanChunk(ServerLevel ow, SiteData d, Claim c, int cx, int cz) {
        LevelChunk ch = ow.getChunkSource().getChunkNow(cx, cz);
        if (ch == null) return;   // keeps what was last seen
        int kw = 0;
        for (var e : ch.getBlockEntities().entrySet())
            if (c.contains(e.getKey().getX(), e.getKey().getZ())) kw += SiteKw.of(e.getValue().getBlockState());
        String key = TownPower.key(c);
        long at = ChunkPos.asLong(cx, cz);
        Map<Long, Integer> m = d.loads.get(key);
        if (kw == 0) {
            if (m != null && m.remove(at) != null) d.setDirty();
            return;
        }
        if (m == null) d.loads.put(key, m = new HashMap<>());
        Integer was = m.put(at, kw);
        if (was == null || was != kw) d.setDirty();
    }

    /** The loaded chunks of the site, right now. At most once in 5 seconds per site. */
    private static void scan(ServerLevel ow, Claim c) {
        Group g = group(ow, c);
        long now = ow.getGameTime();
        if (now - g.scanned < EVERY && now >= g.scanned) return;
        g.scanned = now;
        g.at = -1000;
        SiteData d = SiteData.get(ow);
        for (Claim m : g.claims)
            for (int cx = m.x0 >> 4; cx <= m.x1 >> 4; cx++)
                for (int cz = m.z0 >> 4; cz <= m.z1 >> 4; cz++) scanChunk(ow, d, m, cx, cz);
    }

    /** /indc check turnkey: count the site's equipment now instead of after the next round. */
    public static void recount(ServerLevel ow, Claim c) {
        group(ow, c).scanned = -1000;
        scan(ow, c);
    }

    // ------------------------------------------------------------------ generators
    /** True when pos is in a generator spot of a finished building (an auto spot: anywhere in that building). */
    private static boolean inSpot(ServerLevel ow, BlockPos pos) {
        SiteData.Gen known = SiteData.get(ow).gens.get(pos.asLong());
        if (known != null && known.tier >= net.indcomplex.power.Gen.REACTOR.ordinal()) return true;
        if (net.indcomplex.core.ChunkGate.has(ow, pos) && ow.getBlockEntity(pos) instanceof GeneratorBE r && r.gen.ordinal() >= net.indcomplex.power.Gen.REACTOR.ordinal()) return true;
        for (ConstructData.Site s : ConstructData.get(ow).sites.values()) {
            if (!s.done || s.wall) continue;
            int x0 = Math.min(s.x0b, s.x1b), x1 = Math.max(s.x0b, s.x1b), z0 = Math.min(s.z0b, s.z1b), z1 = Math.max(s.z0b, s.z1b);
            if (pos.getX() < x0 - 8 || pos.getX() > x1 + 8 || pos.getZ() < z0 - 8 || pos.getZ() > z1 + 8) continue;
            boolean within = pos.getX() >= x0 && pos.getX() <= x1 && pos.getZ() >= z0 && pos.getZ() <= z1;
            for (Spot t : Spots.of(s.what, s.style)) if (t.generator() && t.auto() && within) return true;
            for (var at : Spots.placed(s)) if (at.spot().generator() && at.has(pos)) return true;
        }
        return false;
    }

    private static void write(SiteData.Gen r, GeneratorBE be, long now) {
        r.tier = be.gen.ordinal(); r.fuel = be.fuel; r.water = be.water; r.running = be.running; r.enabled = be.enabled; r.last = now;
    }

    /** A generator appeared or changed: record it if it stands in a spot, forget it if it no longer does. */
    public static void seen(ServerLevel l, GeneratorBE be) {
        if (l.dimension() != Level.OVERWORLD || !Turnkey.on()) return;
        SiteData d = SiteData.get(l);
        long key = be.getBlockPos().asLong();
        SiteData.Gen r = d.gens.get(key);
        boolean spot = inSpot(l, be.getBlockPos());
        if (!spot) {
            if (r != null) { d.gens.remove(key); d.setDirty(); changed(l, be.getBlockPos()); }
            return;
        }
        boolean fresh = r == null;
        if (fresh) d.gens.put(key, r = new SiteData.Gen());
        write(r, be, l.getGameTime());
        d.setDirty();
        if (fresh) {
            Claim c = PropertyData.get(l).claimAt(be.getBlockPos().getX(), be.getBlockPos().getZ());
            if (c != null && c.owner != null) scan(l, c);
        }
        changed(l, be.getBlockPos());
    }

    /** The start of a generator's tick: a site generator pays the fuel for the time nobody ticked it. */
    public static void before(ServerLevel l, GeneratorBE be) {
        if (l.dimension() != Level.OVERWORLD || !Turnkey.on() || be.gen.free) return;
        SiteData.Gen r = SiteData.get(l).gens.get(be.getBlockPos().asLong());
        if (r == null || !r.running) return;
        long gap = l.getGameTime() - r.last - 1;
        if (gap <= 0) return;
        boolean steam = be.gen == net.indcomplex.power.Gen.STEAM;
        int have = steam ? Math.min(be.fuel, be.water) : be.fuel;
        int burnt = have - left(be.fuel, be.water, steam, be.burn(gap));
        be.fuel -= burnt;
        if (steam) be.water -= burnt;
        be.setChanged();
    }

    /** The end of a generator's tick: keeps the record up to date. */
    public static void after(ServerLevel l, GeneratorBE be) {
        if (l.dimension() != Level.OVERWORLD || !Turnkey.on()) return;
        SiteData d = SiteData.get(l);
        SiteData.Gen r = d.gens.get(be.getBlockPos().asLong());
        if (r == null) return;
        write(r, be, l.getGameTime());
        d.setDirty();
    }

    /** The generator was broken or removed. */
    public static void removed(ServerLevel l, BlockPos pos) {
        if (l.dimension() != Level.OVERWORLD) return;
        SiteData d = SiteData.get(l);
        if (d.gens.remove(pos.asLong()) != null) { d.setDirty(); changed(l, pos); }
    }

    /** Something about this site's generators changed: work it out again, and relight it if it went on or off. */
    private static void changed(ServerLevel ow, BlockPos pos) {
        Claim c = PropertyData.get(ow).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.owner == null) return;
        group(ow, c).at = -1000;
        relight(ow, c);
    }

    private static void relight(ServerLevel ow, Claim c) {
        boolean on = covered(ow, c);
        Boolean was = COVERED.put(TownPower.key(c), on);
        if (was == null ? !on : was == on) return;
        for (Claim m : group(ow, c).claims) { COVERED.put(TownPower.key(m), on); TownPower.relight(ow, m); }
    }

    // ------------------------------------------------------------------ tick
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        SiteData d = SiteData.get(ow);
        if (!Turnkey.on()) {   // nothing is remembered while off, so no fuel is taken for that time later
            if (!d.gens.isEmpty()) { d.gens.clear(); d.setDirty(); }
            SCAN.clear();
            return;
        }
        for (int i = 0; i < CHUNKS_PER_TICK && !SCAN.isEmpty(); i++) {
            Job j = SCAN.poll();
            scanChunk(ow, d, j.claim, j.cx, j.cz);
        }
        if (server.getTickCount() % EVERY != 3) return;
        GROUPS.clear();   // claims bought, sold or joined since last time
        long now = ow.getGameTime();
        // generators of buildings that were finished after the generator was put down, and of buildings pulled down
        for (var g : List.copyOf(PowerGrid.gensOf(ow)))
            if (net.indcomplex.core.ChunkGate.has(ow, g.pos()) && ow.getBlockEntity(g.pos()) instanceof GeneratorBE be && d.gens.containsKey(g.pos().asLong()) != inSpot(ow, g.pos()))
                seen(ow, be);
        Set<Claim> claims = new LinkedHashSet<>();
        for (var e : List.copyOf(d.gens.entrySet())) {
            BlockPos p = BlockPos.of(e.getKey());
            if (!net.indcomplex.core.ChunkGate.has(ow, p)) {
                if (!inSpot(ow, p)) { d.gens.remove(e.getKey()); d.setDirty(); continue; }
                if (!makes(e.getValue(), now)) PowerGrid.ranOut(ow, p);
            }
            Claim c = PropertyData.get(ow).claimAt(p.getX(), p.getZ());
            if (c != null && c.owner != null) claims.add(c);
        }
        Set<Group> done = new LinkedHashSet<>();
        boolean refill = SCAN.isEmpty();   // the last round is finished
        for (Claim c : claims) {
            Group g = group(ow, c);
            if (!done.add(g)) continue;
            relight(ow, c);
            if (refill)
                for (Claim m : g.claims)
                    for (int cx = m.x0 >> 4; cx <= m.x1 >> 4; cx++)
                        for (int cz = m.z0 >> 4; cz <= m.z1 >> 4; cz++)
                            if (ow.getChunkSource().getChunkNow(cx, cz) != null) SCAN.add(new Job(m, cx, cz));
        }
    }

    // ------------------------------------------------------------------ words
    /** "Needs 120 kW, own generators 150 kW, grid bill 0 a day", plus fuel. "" = nothing to say. */
    public static String line(MinecraftServer s, Claim c) {
        if (!Turnkey.on() || c == null || c.owner == null) return "";
        ServerLevel ow = s.overworld();
        scan(ow, c);
        Group g = fresh(ow, c);
        if (g.supply <= 0 && g.demand <= 0) return "";
        long bill = 0;
        boolean unordered = false;
        for (Claim m : g.claims) {
            long due = due(TownPower.fee(m), g.supply, g.demand);
            bill += due;
            unordered |= due > 0 && !TownPower.subscribed(ow, m);
        }
        long now = ow.getGameTime();
        long least = Long.MAX_VALUE;
        int stopped = 0;
        for (var e : SiteData.get(ow).gens.entrySet()) {
            if (!g.in(BlockPos.of(e.getKey()))) continue;
            SiteData.Gen r = e.getValue();
            net.indcomplex.power.Gen tier = net.indcomplex.power.Gen.values()[r.tier];
            if (!makes(r, now)) stopped++;
            else if (!tier.free) least = Math.min(least, left(r.fuel, r.water, tier == net.indcomplex.power.Gen.STEAM, now - r.last));
        }
        StringBuilder out = new StringBuilder("Needs " + g.demand + " kW, own generators " + g.supply + " kW, grid bill $" + String.format("%,d", bill) + " a day");
        if (unordered) out.append(" (town power not ordered)");
        out.append('.');
        if (least != Long.MAX_VALUE) out.append(" Fuel lasts about ").append(Math.max(1, least / 1200)).append(" min.");
        if (stopped > 0) out.append(' ').append(stopped).append(stopped == 1 ? " generator is stopped." : " generators are stopped.");
        return out.toString();
    }
}
