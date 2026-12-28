/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** All persistent real-estate state (overworld data storage). */
public final class PropertyData extends SavedData {
    public static final int STATE_NONE = 0, STATE_GROUND = 1, STATE_DONE = 3;

    public int parkState = STATE_NONE;
    public int ox, oz, groundY;                       // park origin (rel 0,0) in world, ground surface Y
    public final ArrayDeque<Long> pendingChunks = new ArrayDeque<>();
    public int groundStep;                            // how far the first pending chunk is built
    public final Map<Integer, Claim> lots = new LinkedHashMap<>();
    public final List<Claim> deeds = new ArrayList<>();
    public final List<Claim> exts = new ArrayList<>();
    public int nextDeed = 1;
    public final double[] mult = new double[Tier.values().length];
    public long lastWeek = 0;
    public boolean extrasPlaced;                      // gate/office/for-sale signs queued

    public PropertyData() { Arrays.fill(mult, 1.0); }

    public static PropertyData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new Factory<>(PropertyData::new, PropertyData::load), "indcomplex_property");
    }

    public Claim lotClaim(int id) { return lots.get(id); }

    /** Lot claims are created lazily from the layout once the park origin is known. */
    public void initLots() {
        for (ParkLayout.LotSpec l : ParkLayout.LOTS) {
            Claim c = lots.computeIfAbsent(l.id, i -> new Claim(Claim.Kind.LOT, i));
            c.x0 = ox + l.px0; c.x1 = ox + l.px1; c.z0 = oz + l.pz0; c.z1 = oz + l.pz1;
        }
    }

    public long priceOf(Tier t) { return Math.max(50, Math.round(t.basePrice * mult[t.ordinal()] / 50.0) * 50); }
    public long priceOf(Claim lot) { return priceOf(ParkLayout.lot(lot.id).tier); }
    public long sellBack(Claim c) { return Math.round((c.kind == Claim.Kind.LOT ? priceOf(c) : c.paid) * 0.85); }

    /** Weekly (7 in-game days) market drift of +-10%, mean-reverting. */
    public void drift(long gameTime, RandomSource rnd) {
        long week = gameTime / (24000L * 7);
        if (week <= lastWeek) return;
        for (long w = lastWeek; w < week && w < lastWeek + 8; w++)
            for (int i = 0; i < mult.length; i++) {
                double m = mult[i] * (1.0 + (rnd.nextDouble() * 2 - 1) * 0.10);
                m += (1.0 - m) * 0.08;
                mult[i] = Math.max(0.6, Math.min(1.5, m));
            }
        lastWeek = week;
        setDirty();
    }

    /** The claim covering a world column (owned or unsold lot, or deed), or null. Park-level protection is separate. */
    public Claim claimAt(int x, int z) {
        if (parkState != STATE_NONE && x >= ox + ParkLayout.X_MIN && x <= ox + ParkLayout.X_MAX) {
            for (Claim c : lots.values()) if (c.contains(x, z)) return c;
        }
        for (Claim c : deeds) if (c.contains(x, z)) return c;
        for (Claim c : exts) if (c.contains(x, z)) return c;
        return null;
    }
    public boolean inPark(int x, int z) {
        return parkState != STATE_NONE && x >= ox + ParkLayout.X_MIN && x <= ox + ParkLayout.X_MAX && z >= oz + ParkLayout.Z_MIN && z <= oz + ParkLayout.Z_MAX;
    }
    public List<Claim> ownedBy(UUID u) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : lots.values()) if (u.equals(c.owner)) out.add(c);
        for (Claim c : deeds) if (u.equals(c.owner)) out.add(c);
        for (Claim c : exts) if (u.equals(c.owner)) out.add(c);
        return out;
    }
    /** Every claim this player may access: owned personally, partner-shared, or held by an active company they belong to. */
    public List<Claim> accessibleBy(UUID u) {
        List<Claim> out = new ArrayList<>();
        if (u == null) return out;
        for (Claim c : lots.values()) if (c.owner != null && c.isMember(u)) out.add(c);
        for (Claim c : deeds) if (c.owner != null && c.isMember(u)) out.add(c);
        for (Claim c : exts) if (c.owner != null && c.isMember(u)) out.add(c);
        return out;
    }
    public Claim find(Claim.Kind k, int id) {
        if (k == Claim.Kind.LOT) return lots.get(id);
        if (k == Claim.Kind.EXT) { for (Claim c : exts) if (c.id == id) return c; return null; }
        for (Claim c : deeds) if (c.id == id) return c;
        return null;
    }
    public BlockPos lotOrigin(ParkLayout.LotSpec l) { return new BlockPos(ox + l.px0, groundY, oz + l.pz0); }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("parkState", parkState); t.putInt("ox", ox); t.putInt("oz", oz); t.putInt("groundY", groundY);
        t.putBoolean("extras", extrasPlaced); t.putInt("nextDeed", nextDeed); t.putLong("lastWeek", lastWeek);
        long[] pc = new long[pendingChunks.size()]; int i = 0;
        for (long l : pendingChunks) pc[i++] = l;
        t.putLongArray("pending", pc);
        t.putInt("groundStep", groundStep);
        { ListTag ml = new ListTag(); for (double v : mult) ml.add(net.minecraft.nbt.DoubleTag.valueOf(v)); t.put("mult", ml); }
        ListTag ll = new ListTag(); for (Claim c : lots.values()) ll.add(c.save()); t.put("lots", ll);
        ListTag dl = new ListTag(); for (Claim c : deeds) dl.add(c.save()); t.put("deeds", dl);
        ListTag el = new ListTag(); for (Claim c : exts) el.add(c.save()); t.put("exts", el);
        return t;
    }

    public static PropertyData load(CompoundTag t, HolderLookup.Provider reg) {
        PropertyData d = new PropertyData();
        d.parkState = t.getInt("parkState"); d.ox = t.getInt("ox"); d.oz = t.getInt("oz"); d.groundY = t.getInt("groundY");
        d.extrasPlaced = t.getBoolean("extras"); d.nextDeed = Math.max(1, t.getInt("nextDeed")); d.lastWeek = t.getLong("lastWeek");
        for (long l : t.getLongArray("pending")) d.pendingChunks.add(l);
        d.groundStep = t.getInt("groundStep");
        ListTag m = t.getList("mult", Tag.TAG_DOUBLE);
        for (int i = 0; i < Math.min(m.size(), d.mult.length); i++) d.mult[i] = m.getDouble(i);
        for (Tag x : t.getList("lots", Tag.TAG_COMPOUND)) { Claim c = Claim.load((CompoundTag) x); d.lots.put(c.id, c); }
        for (Tag x : t.getList("deeds", Tag.TAG_COMPOUND)) d.deeds.add(Claim.load((CompoundTag) x));
        for (Tag x : t.getList("exts", Tag.TAG_COMPOUND)) d.exts.add(Claim.load((CompoundTag) x));
        return d;
    }
}
