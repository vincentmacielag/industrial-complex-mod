/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/**
 * A rocket. A record, never an item. "delivered"/"bought" are the reusable part (Cricket or Heron booster);
 * "upper"/"upperBought" are the Heron upper stage and fairing, emptied at each launch.
 * delivered/upper: ItemStack NBT lists (ItemStack.save) so grades survive. bought/upperBought: full item id -> count (Atlas orders, never items).
 */
public final class Vehicle {
    public enum State { BUILDING, READY, FLYING, NEEDS_SERVICE }

    public UUID id = UUID.randomUUID();
    public String owner = "", type = Kits.CRICKET, name = "";
    public State state = State.BUILDING;
    public BlockPos mountPos = BlockPos.ZERO;
    /** Where it stands if not on the mount (landed booster, until service); null = on the mount. */
    public BlockPos restPos;
    public ListTag delivered = new ListTag(), upper = new ListTag();
    public CompoundTag bought = new CompoundTag(), upperBought = new CompoundTag(), engineGrades = new CompoundTag();
    public int flights, goodLandings, oxygen, kerosene;
    public boolean serviced = true, staticFired;
    /** Overworld game time when the current build or service ends. 0 = nothing running. */
    public long readyAt;
    public CompoundTag extra = new CompoundTag();
    private CompoundTag kept = new CompoundTag();

    public CompoundTag save() {
        CompoundTag t = kept.copy();
        t.putUUID("id", id); t.putString("owner", owner); t.putString("type", type); t.putString("name", name);
        t.putString("state", state.name()); t.putLong("mount", mountPos.asLong());
        if (restPos != null) t.putLong("rest", restPos.asLong()); else t.remove("rest");
        t.put("delivered", delivered); t.put("upper", upper); t.put("bought", bought); t.put("upperBought", upperBought);
        t.put("engineGrades", engineGrades);
        t.putInt("flights", flights); t.putInt("goodLandings", goodLandings); t.putInt("oxygen", oxygen); t.putInt("kerosene", kerosene);
        t.putBoolean("serviced", serviced); t.putBoolean("staticFired", staticFired); t.putLong("readyAt", readyAt);
        t.put("extra", extra);
        return t;
    }
    public static Vehicle load(CompoundTag t) {
        Vehicle v = new Vehicle();
        v.kept = t.copy();
        v.id = t.getUUID("id"); v.owner = t.getString("owner"); v.type = t.getString("type"); v.name = t.getString("name");
        v.state = State.valueOf(t.getString("state")); v.mountPos = BlockPos.of(t.getLong("mount"));
        v.restPos = t.contains("rest") ? BlockPos.of(t.getLong("rest")) : null;
        v.delivered = t.getList("delivered", Tag.TAG_COMPOUND); v.upper = t.getList("upper", Tag.TAG_COMPOUND);
        v.bought = t.getCompound("bought"); v.upperBought = t.getCompound("upperBought"); v.engineGrades = t.getCompound("engineGrades");
        v.flights = t.getInt("flights"); v.goodLandings = t.getInt("goodLandings"); v.oxygen = t.getInt("oxygen"); v.kerosene = t.getInt("kerosene");
        v.serviced = t.getBoolean("serviced"); v.staticFired = t.getBoolean("staticFired"); v.readyAt = t.getLong("readyAt");
        v.extra = t.getCompound("extra");
        return v;
    }
}
