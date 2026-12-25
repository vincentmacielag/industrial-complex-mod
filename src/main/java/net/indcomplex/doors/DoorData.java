/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

/** Per level: who placed which panel (outside claims), doors in motion, redstone memory and keypad codes. */
public class DoorData extends SavedData {
    /** A door moving from lift {@code from} to {@code to}; t = ticks done. closeAt: shut again at this game time (robot passage), 0 = stay. */
    public static final class Move {
        int from, to, t;
        long closeAt;
        Move(int from, int to) { this.from = from; this.to = to; }
    }
    public record Code(String code, UUID by) {}

    private final Map<Long, UUID> owners = new HashMap<>();
    final Map<Long, Move> moving = new HashMap<>();
    final Set<Long> powered = new HashSet<>();
    final Map<Long, Code> codes = new HashMap<>();

    public static DoorData get(ServerLevel lv) {
        return lv.getDataStorage().computeIfAbsent(new Factory<>(DoorData::new, DoorData::load), "indc_doors");
    }

    public UUID owner(BlockPos p) { return owners.get(p.asLong()); }
    public void setOwner(BlockPos p, UUID u) { if (u == null) owners.remove(p.asLong()); else owners.put(p.asLong(), u); setDirty(); }
    void forget(BlockPos p) { if (owners.remove(p.asLong()) != null | moving.remove(p.asLong()) != null | powered.remove(p.asLong())) setDirty(); }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag o = new ListTag();
        owners.forEach((k, v) -> { CompoundTag c = new CompoundTag(); c.putLong("p", k); c.putUUID("u", v); o.add(c); });
        t.put("owners", o);
        ListTag m = new ListTag();
        moving.forEach((k, v) -> { CompoundTag c = new CompoundTag(); c.putLong("p", k); c.putInt("from", v.from); c.putInt("to", v.to); c.putInt("t", v.t); c.putLong("closeAt", v.closeAt); m.add(c); });
        t.put("moving", m);
        t.putLongArray("powered", powered.stream().mapToLong(Long::longValue).toArray());
        ListTag k = new ListTag();
        codes.forEach((p, v) -> { CompoundTag c = new CompoundTag(); c.putLong("p", p); c.putString("c", v.code()); c.putUUID("u", v.by()); k.add(c); });
        t.put("codes", k);
        return t;
    }

    static DoorData load(CompoundTag t, HolderLookup.Provider reg) {
        DoorData d = new DoorData();
        for (Tag e : t.getList("owners", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) e; d.owners.put(c.getLong("p"), c.getUUID("u")); }
        for (Tag e : t.getList("moving", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) e;
            Move m = new Move(c.getInt("from"), c.getInt("to"));
            m.t = c.getInt("t"); m.closeAt = c.getLong("closeAt");
            d.moving.put(c.getLong("p"), m);
        }
        for (long l : t.getLongArray("powered")) d.powered.add(l);
        for (Tag e : t.getList("codes", Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) e; d.codes.put(c.getLong("p"), new Code(c.getString("c"), c.getUUID("u"))); }
        return d;
    }
}
