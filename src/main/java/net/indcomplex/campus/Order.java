/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.property.Claim;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Order {
    public enum State { SURVEY, REVIEW, ACTIVE, DONE, CANCELLED }
    public int id;
    public Claim.Kind claimKind = Claim.Kind.DEED;   // EXT only for the single headquarters piece on an owned dock lot
    public int claimId;
    public int[] land = new int[0];                   // 042 milsite: the other deeded plots it stands on, touching the first
    /** Does this order stand on that claim? */
    public boolean on(Claim.Kind kind, int id) { return kind == claimKind && (id == claimId || java.util.Arrays.stream(land).anyMatch(i -> i == id)); }
    public boolean on(Claim c) { return on(c.kind, c.id); }
    public Account account;
    public String firm = "", preset = "";            // preset "" = one single piece
    public int front;                                 // quarter turns, 0 = front south
    public State state = State.SURVEY;
    public Stage stage = Stage.SURVEY;
    public final List<Slot> slots = new ArrayList<>();
    public long total, siteAccount, spent;
    public String waiting = "";                       // "" or one sentence
    public boolean removeTall;
    public final Map<String, Integer> removals = new LinkedHashMap<>();
    public int cursor;                                // position within the current stage (survey: unused after restart)
    public int x0, z0, x1, z1, floorY;                // the ground the crew works on and its one floor height, fixed at the survey
    public long refunded;                             // already given back (skipped pieces, cancel)
    public String note = "";                          // pieces left out of this order, one sentence each
    public int[] gen = new int[0];                    // the world generator's ground height per column of the box (x fastest)
    public long[] logs = new long[0];                 // logs of wild trees found at the survey
    public BitSet hard = new BitSet();
    public BitSet tall = new BitSet();                // columns with natural blocks above the generator's ground
    public boolean seen;
    public long[] crane = new long[0];                // the crane's blocks, to take down again
    public boolean cleared;

    public int over;                                  // add-on: the reserved ground (a construction site) this order builds on; 0 = none
    public boolean works() { return preset.startsWith("works"); }
    public boolean flat() { return preset.equals(Flat.PRESET); }
    public int[] level = new int[0];
    public int[] stands = new int[0];
    /** not saved: what the survey notes of each column, and the limits worked out from stands (see Flat) */
    Flat.Look look;
    int[][] ease;
    public boolean water() { return preset.endsWith("water"); }
    public boolean open() { return state != State.DONE && state != State.CANCELLED; }

    /** An order that is over keeps its slots and money figures only: the survey's columns would be rewritten with every save. */
    void trim() { gen = new int[0]; logs = new long[0]; hard = new BitSet(); tall = new BitSet(); stands = new int[0]; look = null; ease = null; removals.clear(); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id); t.putString("claimKind", claimKind.name()); t.putInt("claimId", claimId); t.put("account", account.save());
        t.putString("firm", firm); t.putString("preset", preset); t.putInt("front", front); t.putString("state", state.name()); t.putString("stage", stage.name());
        ListTag l = new ListTag(); for (Slot s : slots) l.add(s.save()); t.put("slots", l);
        t.putLong("total", total); t.putLong("siteAccount", siteAccount); t.putLong("spent", spent); t.putString("waiting", waiting); t.putBoolean("removeTall", removeTall);
        CompoundTag r = new CompoundTag(); removals.forEach(r::putInt); t.put("removals", r);
        t.putInt("cursor", cursor);
        if (land.length > 0) t.putIntArray("land", land.clone());
        if (level.length > 0) t.putIntArray("level", level.clone());
        if (stands.length > 0) t.putIntArray("stands", stands.clone());
        t.putIntArray("box", new int[]{x0, z0, x1, z1, floorY});
        t.putBoolean("seen", seen); t.putInt("over", over); t.putBoolean("cleared", cleared); t.putLong("refunded", refunded); t.putString("note", note);
        t.putIntArray("gen", gen.clone()); t.putLongArray("logs", logs.clone()); t.putLongArray("hard", hard.toLongArray()); t.putLongArray("tall", tall.toLongArray()); t.putLongArray("crane", crane.clone());
        return t;
    }
    public static Order load(CompoundTag t) {
        Order o = new Order();
        o.id = t.getInt("id");
        for (Claim.Kind v : Claim.Kind.values()) if (v.name().equals(t.getString("claimKind"))) o.claimKind = v;
        o.claimId = t.getInt("claimId"); o.land = t.getIntArray("land").clone(); o.account = Account.load(t.getCompound("account"));
        o.firm = t.getString("firm"); o.preset = t.getString("preset"); o.front = t.getInt("front");
        for (State v : State.values()) if (v.name().equals(t.getString("state"))) o.state = v;
        for (Stage v : Stage.values()) if (v.name().equals(t.getString("stage"))) o.stage = v;
        for (Tag x : t.getList("slots", Tag.TAG_COMPOUND)) o.slots.add(Slot.load((CompoundTag) x));
        o.total = t.getLong("total"); o.siteAccount = t.getLong("siteAccount"); o.spent = t.getLong("spent"); o.waiting = t.getString("waiting"); o.removeTall = t.getBoolean("removeTall");
        CompoundTag r = t.getCompound("removals"); for (String k : r.getAllKeys()) o.removals.put(k, r.getInt(k));
        o.cursor = t.getInt("cursor");
        o.level = t.getIntArray("level").clone(); o.stands = t.getIntArray("stands").clone();
        int[] box = t.getIntArray("box");
        if (box.length == 5) { o.x0 = box[0]; o.z0 = box[1]; o.x1 = box[2]; o.z1 = box[3]; o.floorY = box[4]; }
        o.seen = t.getBoolean("seen"); o.over = t.getInt("over"); o.cleared = t.getBoolean("cleared"); o.refunded = t.getLong("refunded"); o.note = t.getString("note");
        o.gen = t.getIntArray("gen").clone(); o.logs = t.getLongArray("logs").clone(); o.hard = BitSet.valueOf(t.getLongArray("hard")); o.tall = BitSet.valueOf(t.getLongArray("tall")); o.crane = t.getLongArray("crane").clone();
        return o;
    }
}
