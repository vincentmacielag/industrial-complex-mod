/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.orders;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** One thing a player's robots are to make and ship. Change it only through {@link OrderManager}. */
public final class Order {
    public static final int BID = 0, QUICK = 1, EXPORT = 2, MANUAL = 3;

    public enum State { PLANNING, BLOCKED, MAKING, LOADING, SHIPPING, DONE, CANCELLED;
        public boolean over() { return this == DONE || this == CANCELLED; } }

    /** An order note that starts so: nothing is wrong, the manager's purchase is on its way. Shown calmly, but robots skip it like a blocked one. */
    public static final String WAITING = "Waiting for delivery";
    /** Comes in the note after what is being made now, before what the rest of the order still lacks. */
    public static final String THEN = ". To finish the order: ";
    public boolean awaiting() { return state == State.PLANNING && note.startsWith(WAITING); }

    public int id;
    public UUID owner;
    public int kind, contractId = -1;
    public String item = "";           // full item id
    public int qty, minGrade = -1;
    public long deadline;              // Bank.now() time, 0 = none
    public State state = State.PLANNING;
    public String note = "";
    /** Why the last automatic booking failed; not saved, the robot tries again. */
    public transient String shipProblem = "";
    /** Why nothing can ship it from the crate ("" = something can); not saved, looked at again every 100 ticks. */
    public transient String noWay = "";
    transient String trouble = "other";
    public java.util.UUID bot;
    public transient long reachAt, shipWait;
    String seenParts = "";             // where its finished parts were last seen; saved, for after a restart
    public String shipMethod = "";     // "" = pick the cheapest that arrives in time
    public boolean buyMissing, paused;
    public int skip = -1;              // manual orders: pieces in the crate that are not this order's (leftovers, earlier orders)
    public long skipAt;                     // the crate that count belongs to
    int seen, held;                    // what was in the crate at this order's turn; what the order claims of it
    boolean told;

    public int done() { return state == State.DONE ? qty : Math.max(0, held - Math.max(0, skip)); }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id); t.putUUID("owner", owner); t.putInt("kind", kind); t.putInt("cid", contractId);
        t.putString("item", item); t.putInt("qty", qty); t.putInt("minG", minGrade); t.putLong("deadline", deadline);
        t.putString("state", state.name()); t.putString("note", note); t.putString("ship", shipMethod);
        t.putBoolean("buy", buyMissing); t.putBoolean("paused", paused); t.putInt("skip", skip); t.putBoolean("told", told);
        t.putLong("skipAt", skipAt); t.putInt("seen", seen); t.putInt("held", held); t.putString("parts", seenParts);
        if (bot != null) t.putUUID("bot", bot);
        return t;
    }

    static Order load(CompoundTag t) {
        Order o = new Order();
        o.id = t.getInt("id"); o.owner = t.getUUID("owner"); o.kind = t.getInt("kind"); o.contractId = t.getInt("cid");
        o.item = t.getString("item"); o.qty = t.getInt("qty"); o.minGrade = t.getInt("minG"); o.deadline = t.getLong("deadline");
        try { o.state = State.valueOf(t.getString("state")); } catch (IllegalArgumentException e) { o.state = State.PLANNING; }
        o.note = t.getString("note"); o.shipMethod = t.getString("ship");
        o.buyMissing = t.getBoolean("buy"); o.paused = t.getBoolean("paused"); o.skip = t.contains("skip") ? t.getInt("skip") : -1; o.told = t.getBoolean("told");
        o.skipAt = t.getLong("skipAt"); o.seen = t.getInt("seen"); o.held = t.getInt("held"); o.seenParts = t.getString("parts");
        if (t.hasUUID("bot")) o.bot = t.getUUID("bot");
        return o;
    }
}
