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
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One flight: a record moved on by game time, never an entity. startTick is the overworld game time of IGNITION;
 * the countdown runs before it (t &lt; 0). "outcome" and "seed" are server only. "reveal" is what clients may know:
 * the server writes into it when an event happens, and profiles read only reveal (so server and client draw the same).
 */
public final class Flight {
    public enum State { COUNTDOWN, FLYING, DONE, ABORTED, FAILED }
    public static final int COUNTDOWN_TICKS = 200;

    public UUID id = UUID.randomUUID();
    public String owner = "", profile = Profiles.HOP, payload = "";
    public final List<UUID> vehicleIds = new ArrayList<>();
    public State state = State.COUNTDOWN;
    public BlockPos mountPos = BlockPos.ZERO, padPos = BlockPos.ZERO;
    public int offerId;
    public long startTick, seed;
    /** How many of the profile's events have been fired (so a restart never fires one twice). */
    public int fired;
    public boolean paid;
    public UUID launcher;
    public CompoundTag outcome = new CompoundTag(), reveal = new CompoundTag(), extra = new CompoundTag();
    public ListTag crew = new ListTag();
    private CompoundTag kept = new CompoundTag();

    public boolean active() { return state == State.COUNTDOWN || state == State.FLYING; }
    /** Ticks since ignition (negative during the countdown). */
    public double time(long gameTime, float partial) { return gameTime - startTick + partial; }

    public CompoundTag save() {
        CompoundTag t = kept.copy();
        t.putUUID("id", id); t.putString("owner", owner); t.putString("profile", profile); t.putString("payload", payload);
        ListTag v = new ListTag();
        for (UUID u : vehicleIds) v.add(StringTag.valueOf(u.toString()));
        t.put("vehicles", v);
        t.putString("state", state.name()); t.putLong("mount", mountPos.asLong()); t.putLong("pad", padPos.asLong());
        t.putInt("offer", offerId); t.putLong("start", startTick); t.putLong("seed", seed); t.putInt("fired", fired); t.putBoolean("paid", paid);
        if (launcher != null) t.putUUID("launcher", launcher);
        t.put("outcome", outcome); t.put("reveal", reveal); t.put("extra", extra); t.put("crew", crew);
        return t;
    }
    public static Flight load(CompoundTag t) {
        Flight f = new Flight();
        f.kept = t.copy();
        f.id = t.getUUID("id"); f.owner = t.getString("owner"); f.profile = t.getString("profile"); f.payload = t.getString("payload");
        for (Tag v : t.getList("vehicles", Tag.TAG_STRING)) f.vehicleIds.add(UUID.fromString(v.getAsString()));
        f.state = State.valueOf(t.getString("state")); f.mountPos = BlockPos.of(t.getLong("mount")); f.padPos = BlockPos.of(t.getLong("pad"));
        f.offerId = t.getInt("offer"); f.startTick = t.getLong("start"); f.seed = t.getLong("seed"); f.fired = t.getInt("fired"); f.paid = t.getBoolean("paid");
        if (t.hasUUID("launcher")) f.launcher = t.getUUID("launcher");
        f.outcome = t.getCompound("outcome"); f.reveal = t.getCompound("reveal"); f.extra = t.getCompound("extra");
        f.crew = (ListTag) (t.contains("crew") ? t.get("crew") : new ListTag());
        return f;
    }
    /** What goes to clients: no seed, no outcome. */
    public CompoundTag publicTag() {
        CompoundTag t = save();
        for (String k : new String[] {"seed", "outcome", "extra", "launcher", "paid"}) t.remove(k);
        return t;
    }
    public static Flight fromPublic(CompoundTag t) { return load(t); }
}
