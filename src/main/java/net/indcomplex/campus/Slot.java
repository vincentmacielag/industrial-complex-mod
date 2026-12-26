/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.minecraft.nbt.CompoundTag;

public final class Slot {
    /** PLANNED, WAITING (waiting says why), BUILDING, DONE, SKIPPED (refunded). */
    public enum State { PLANNED, WAITING, BUILDING, DONE, SKIPPED }
    public String piece = "";            // catalogue id; for road / parking / power / fence the kind itself
    public String kind = "building";     // building, road, parking, power, fence
    public int tier, style, rot, cx, cz, floorY;
    public int x0, z0, x1, z1;           // footprint
    public int templateVersion;
    public long price, paid;
    public int cursor;                   // next block of the rebuilt plan
    public State state = State.PLANNED;
    public String waiting = "";
    public int size;                     // how many steps the whole slot is, set when work starts (for the refund)
    public int siteId;                   // ConstructData.Site once done
    public int[] run = new int[0];       // 042 milsite: a wall run x1, z1, x2, z2, gate x, gate z, 1 with a gate; empty for everything else
    public int[] left = new int[0];      // ground work: columns passed over because something stood there, still to do

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("piece", piece); t.putString("kind", kind);
        t.putIntArray("n", new int[]{tier, style, rot, cx, cz, floorY, x0, z0, x1, z1, templateVersion, cursor, siteId});
        t.putLong("price", price); t.putLong("paid", paid); t.putString("state", state.name()); t.putString("waiting", waiting); t.putInt("size", size); t.putIntArray("left", left.clone());
        if (run.length > 0) t.putIntArray("run", run.clone());
        return t;
    }
    public static Slot load(CompoundTag t) {
        Slot s = new Slot();
        s.piece = t.getString("piece"); s.kind = t.getString("kind");
        int[] n = t.getIntArray("n");
        if (n.length >= 13) { s.tier = n[0]; s.style = n[1]; s.rot = n[2]; s.cx = n[3]; s.cz = n[4]; s.floorY = n[5]; s.x0 = n[6]; s.z0 = n[7]; s.x1 = n[8]; s.z1 = n[9]; s.templateVersion = n[10]; s.cursor = n[11]; s.siteId = n[12]; }
        s.price = t.getLong("price"); s.paid = t.getLong("paid");
        for (State v : State.values()) if (v.name().equals(t.getString("state"))) s.state = v;
        s.waiting = t.getString("waiting"); s.size = t.getInt("size"); s.left = t.getIntArray("left").clone(); s.run = t.getIntArray("run").clone();
        return s;
    }
}
