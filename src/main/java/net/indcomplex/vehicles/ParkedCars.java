/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.vehicles;

import net.indcomplex.cars.CarKind;
import net.indcomplex.cars.Cars;
import net.indcomplex.cars.CivilianCar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class ParkedCars {
    private ParkedCars() {}
    public static final int NEAR = 96, FAR = 112, MAX_LOADED = 40, REFILL_TICKS = 20 * 60 * 20;

    /** Marks a parking spot. x/y/z = middle of the spot on the road surface, yaw in degrees, kind = "any", "sedan", "hatchback", "pickup", "van", "truck", "sports" or "police". Call it when the town is built. */
    public static void spot(ServerLevel level, double x, double y, double z, float yaw, String kind) {
        if (level == null) return;
        Data d = data(level, true);
        d.add(x, y, z, yaw, kind == null ? "any" : kind);
    }
    public static void init(IEventBus modBus) {
        Cars.init(modBus);
        NeoForge.EVENT_BUS.addListener(ParkedCars::tick);
        NeoForge.EVENT_BUS.addListener(ParkedCars::stopping);
    }

    // ------------------------------------------------------------------ data
    static final class Spot {
        final long key; final double x, y, z; final float yaw; final String kind;
        UUID ent; long refillAt;
        Spot(long key, double x, double y, double z, float yaw, String kind) { this.key = key; this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.kind = kind; }
    }
    static final class Data extends SavedData {
        final Map<Long, Spot> byKey = new LinkedHashMap<>();
        final Map<Long, List<Spot>> grid = new HashMap<>();
        final List<Spot> live = new ArrayList<>();
        boolean display;
        static long cell(double x, double z) { return (((long) Mth.floor(x / 32.0)) << 32) ^ (Mth.floor(z / 32.0) & 0xFFFFFFFFL); }
        void add(double x, double y, double z, float yaw, String kind) {
            long k = BlockPos.asLong(Mth.floor(x), Mth.floor(y), Mth.floor(z));
            Spot old = byKey.get(k);
            if (old != null) { if (old.kind.equals(kind) && old.yaw == yaw) return; remove(old); }
            Spot s = new Spot(k, x, y, z, yaw, kind);
            byKey.put(k, s);
            grid.computeIfAbsent(cell(x, z), c -> new ArrayList<>()).add(s);
            setDirty();
        }
        void remove(Spot s) { byKey.remove(s.key); List<Spot> l = grid.get(cell(s.x, s.z)); if (l != null) l.remove(s); live.remove(s); setDirty(); }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Spot s : byKey.values()) {
                CompoundTag c = new CompoundTag();
                c.putDouble("x", s.x); c.putDouble("y", s.y); c.putDouble("z", s.z); c.putFloat("r", s.yaw); c.putString("k", s.kind); c.putLong("t", s.refillAt);
                l.add(c);
            }
            tag.put("spots", l);
            return tag;
        }
        static Data load(CompoundTag tag, HolderLookup.Provider reg) {
            Data d = new Data();
            for (var t : tag.getList("spots", 10)) {
                CompoundTag c = (CompoundTag) t;
                d.add(c.getDouble("x"), c.getDouble("y"), c.getDouble("z"), c.getFloat("r"), c.getString("k"));
                Spot s = d.byKey.get(BlockPos.asLong(Mth.floor(c.getDouble("x")), Mth.floor(c.getDouble("y")), Mth.floor(c.getDouble("z"))));
                if (s != null) s.refillAt = c.getLong("t");
            }
            d.setDirty(false);
            return d;
        }
    }
    private static final String NAME = "indc_parked_cars";
    private static final Map<ServerLevel, Data> CACHE = new WeakHashMap<>();
    private static final Set<ServerLevel> CHECKED = Collections.newSetFromMap(new WeakHashMap<>());
    private static Data data(ServerLevel lv, boolean create) {
        Data d = CACHE.get(lv);
        if (d != null) return d;
        var store = lv.getDataStorage();
        var f = new SavedData.Factory<>(Data::new, Data::load, null);
        d = create ? store.computeIfAbsent(f, NAME) : store.get(f, NAME);
        if (d != null) CACHE.put(lv, d);
        return d;
    }
    private static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent e) { CACHE.clear(); CHECKED.clear(); }

    public static int spotCount(ServerLevel lv) { Data d = data(lv, false); return d == null ? 0 : d.byKey.size(); }
    public static int liveCount(ServerLevel lv) { Data d = data(lv, false); return d == null ? 0 : d.live.size(); }

    // ------------------------------------------------------------------ release: a car somebody touched is a normal vehicle from now on
    public static void release(CivilianCar c) {
        if (c.spotKey == Long.MIN_VALUE || c.display() || !(c.level() instanceof ServerLevel lv)) return;
        Data d = data(lv, false);
        long key = c.spotKey;
        c.spotKey = Long.MIN_VALUE;
        if (d == null) return;
        Spot s = d.byKey.get(key);
        if (s == null) return;
        s.ent = null; s.refillAt = lv.getGameTime() + REFILL_TICKS; d.live.remove(s); d.setDirty();
    }

    /** Take an untouched spot car away (a building is going up there); the spot stays and refills as usual. */
    public static void drop(CivilianCar c) {
        Data d = c.level() instanceof ServerLevel lv ? data(lv, false) : null;
        Spot s = d == null ? null : d.byKey.get(c.spotKey);
        if (s != null && c.getUUID().equals(s.ent)) { s.ent = null; d.live.remove(s); }
        c.discard();
    }

    // ------------------------------------------------------------------ spawning
    private static int hash(long k, int salt) {
        long h = k * 0x9E3779B97F4A7C15L + salt * 0xBF58476D1CE4E5B9L; h ^= h >>> 31; h *= 0x94D049BB133111EBL; h ^= h >>> 29;
        return (int) (h & 0x7fffffff);
    }
    static CarKind kindFor(Spot s) {
        String k = s.kind.startsWith("display:") ? s.kind.substring(8) : s.kind;
        int c = k.indexOf(':'); if (c >= 0) k = k.substring(0, c);
        if (!k.equals("any")) { CarKind ck = CarKind.byId(k); if (ck != null) return ck; }
        int h = hash(s.key, 1) % 100;
        return h < 24 ? CarKind.HATCH : h < 60 ? CarKind.SEDAN : h < 76 ? CarKind.PICKUP : h < 88 ? CarKind.VAN : h < 96 ? CarKind.SPORTS : CarKind.BOX;
    }
    static int colorFor(Spot s) {
        if (s.kind.startsWith("display:") && s.kind.lastIndexOf(':') > 7) { try { return Integer.parseInt(s.kind.substring(s.kind.lastIndexOf(':') + 1)); } catch (NumberFormatException ignored) { } }
        return hash(s.key, 2) % CarKind.COLOR.length;
    }

    /** the surface y where the wheels stand (builders may pass the road block or the air above it), or NaN when something blocks the spot */
    static double surfaceY(ServerLevel lv, Spot s, CarKind k) {
        int bx = Mth.floor(s.x), bz = Mth.floor(s.z), base = Mth.floor(s.y + 0.001);
        for (int dy : new int[]{0, 1, -1, 2}) {
            int y = base + dy;
            BlockPos below = new BlockPos(bx, y - 1, bz);
            BlockState st = lv.getBlockState(below);
            if (st.getCollisionShape(lv, below).isEmpty()) continue;
            double top = y - 1 + st.getCollisionShape(lv, below).max(net.minecraft.core.Direction.Axis.Y);
            if (top > y + 0.01 || top < y - 0.6) continue;
            if (footprintFree(lv, s, k, top)) return top;
        }
        return Double.NaN;
    }
    /** the oriented car body (length x width x height) must not touch any solid block */
    static boolean footprintFree(ServerLevel lv, Spot s, CarKind k, double y) {
        double yr = s.yaw * Mth.DEG_TO_RAD, fx = -Math.sin(yr), fz = Math.cos(yr), sx = Math.cos(yr), sz = Math.sin(yr);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (double t = -k.len / 2 + 0.2; t <= k.len / 2 - 0.1; t += 0.7)
            for (double w = -k.wid / 2 + 0.1; w <= k.wid / 2 - 0.05; w += 0.8)
                for (double h = 0.3; h < k.hgt; h += 0.7) {
                    m.set(Mth.floor(s.x + fx * t + sx * w), Mth.floor(y + h), Mth.floor(s.z + fz * t + sz * w));
                    if (!lv.getBlockState(m).getCollisionShape(lv, m).isEmpty()) return false;
                }
        return true;
    }

    private static boolean looked(ServerLevel lv, Spot s) {
        Vec3 p = new Vec3(s.x, s.y + 1, s.z);
        for (ServerPlayer pl : lv.players()) {
            if (pl.isSpectator()) continue;
            Vec3 d = p.subtract(pl.getEyePosition());
            double dist = d.length();
            if (dist > NEAR + 16) continue;
            if (dist < 3 || d.normalize().dot(pl.getLookAngle()) > 0.35) return true;
        }
        return false;
    }

    private static Entity spawn(ServerLevel lv, Spot s) {
        CarKind k = kindFor(s);
        double y = surfaceY(lv, s, k);
        if (Double.isNaN(y)) return null;
        CivilianCar c = Cars.TYPES.get(k).get().create(lv);
        if (c == null) return null;
        c.moveTo(s.x, y, s.z, s.yaw, 0);
        c.setYRot(s.yaw); c.setYHeadRot(s.yaw); c.yRotO = s.yaw;
        if (!lv.noCollision(c, c.getBoundingBox().deflate(0.05))) return null;
        c.setColorIndex(colorFor(s));
        boolean display = s.kind.startsWith("display:");
        c.setLocked(true);
        c.spotKey = s.key;
        if (display) { c.setDisplay(true); c.setLocked(true); }
        else c.setFuel(c.fuelCap() * (0.3f + 0.5f * (hash(s.key, 3) % 100) / 100f));
        if (k == CarKind.POLICE) c.setColorIndex(4);
        lv.addFreshEntity(c);
        return c;
    }

    private static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 3) return;
        for (ServerLevel lv : e.getServer().getAllLevels()) {
            if (CHECKED.add(lv)) data(lv, false);
            Data d = CACHE.get(lv);
            if (d == null || d.byKey.isEmpty()) continue;
            List<ServerPlayer> ps = new ArrayList<>();
            for (ServerPlayer p : lv.players()) if (!p.isSpectator() && p.isAlive()) ps.add(p);
            // 1. live cars: gone (chunk unloaded) or abandoned
            for (Iterator<Spot> it = d.live.iterator(); it.hasNext(); ) {
                Spot s = it.next();
                Entity en = s.ent == null ? null : lv.getEntity(s.ent);
                if (en == null || en.isRemoved()) { s.ent = null; it.remove(); continue; }
                boolean near = false;
                for (ServerPlayer p : ps) { double dx = p.getX() - s.x, dz = p.getZ() - s.z; if (dx * dx + dz * dz < FAR * FAR) { near = true; break; } }
                if (!near) { en.discard(); s.ent = null; it.remove(); }
            }
            // 2. new cars near players
            if (ps.isEmpty() || d.live.size() >= MAX_LOADED) continue;
            long now = lv.getGameTime();
            List<Spot> cand = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (ServerPlayer p : ps) {
                int c0x = Mth.floor((p.getX() - NEAR) / 32), c1x = Mth.floor((p.getX() + NEAR) / 32), c0z = Mth.floor((p.getZ() - NEAR) / 32), c1z = Mth.floor((p.getZ() + NEAR) / 32);
                for (int cx = c0x; cx <= c1x; cx++) for (int cz = c0z; cz <= c1z; cz++) {
                    List<Spot> l = d.grid.get(((long) cx << 32) ^ (cz & 0xFFFFFFFFL));
                    if (l == null) continue;
                    for (Spot s : l) {
                        if (s.ent != null || s.refillAt > now || !seen.add(s.key)) continue;
                        double dx = p.getX() - s.x, dz = p.getZ() - s.z;
                        if (dx * dx + dz * dz > NEAR * NEAR) continue;
                        cand.add(s);
                    }
                }
            }
            if (cand.isEmpty()) continue;
            cand.sort(Comparator.comparingDouble(s -> { double b = 1e18; for (ServerPlayer p : ps) b = Math.min(b, p.distanceToSqr(s.x, s.y, s.z)); return b; }));
            int made = 0;
            for (Spot s : cand) {
                if (made >= 8 || d.live.size() >= MAX_LOADED) break;
                BlockPos bp = BlockPos.containing(s.x, s.y, s.z);
                if (!net.indcomplex.core.ChunkGate.has(lv, bp) || !lv.isPositionEntityTicking(bp)) continue;
                if (s.refillAt > 0 && looked(lv, s)) continue;      // an emptied spot refills only out of sight
                Entity en = spawn(lv, s);
                if (en == null) { s.refillAt = now + 600; continue; }   // blocked spot: stays empty, look again in 30 s
                s.ent = en.getUUID(); d.live.add(s); made++;
            }
        }
    }

    // ------------------------------------------------------------------ for commands and tests
    public static String stats(ServerLevel lv) {
        Data d = data(lv, false);
        return d == null ? "no parking spots" : d.byKey.size() + " spots, " + d.live.size() + " parked cars loaded";
    }
    public static void clear(ServerLevel lv) {
        Data d = data(lv, false);
        if (d == null) return;
        for (Spot s : new ArrayList<>(d.live)) { Entity en = s.ent == null ? null : lv.getEntity(s.ent); if (en != null) en.discard(); }
        d.byKey.clear(); d.grid.clear(); d.live.clear(); d.setDirty();
    }
}
