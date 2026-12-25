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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.*;

/** A piece of land that can have an owner: a park lot or a 16x16 wilderness deed claim. World coordinates, all heights. */
public final class Claim {
    public enum Kind { LOT, DEED, EXT }
    public final Kind kind;
    public final int id;                 // lot id or deed id
    public int x0, z0, x1, z1;           // world bounds (inclusive)
    public UUID owner;                   // null = unsold (lots only)
    public String ownerName = "";
    public String business = "";
    public String biz = "";
    public long paid;                    // what the owner paid (deeds: claim price)
    public boolean built;                // lots: shell finished
    public boolean clearing;             // lots: sold back, its building still has to come down (saved: a restart must not leave it standing)
    public final Map<UUID, String> partners = new LinkedHashMap<>();
    public final Map<UUID, String> heirs = new LinkedHashMap<>();   // members of the company that held this when it closed: they split a later sale
    public String heirsOf = "";          // that company's name
    public final List<Long> signs = new ArrayList<>();   // wall sign positions of the building
    // EXT = lot registered by another module (nation towns); price is fixed, region = nation id or town
    public String key = "", region = "", lotKind = "";
    public String nameSpot = "";   // OwnerSign: whose name stands where
    public boolean presetSign;
    public boolean land;           // for sale as bare land (saved; older saves: worked out from the price on load)
    public int bw, bd;             // the finished building's floor where it is smaller than the lot (saved; 0 = same as the lot)
    public long price; public int y0, y1; public long signPos; public boolean signPlaced;
    public boolean turned;       // the unsold board's facing has been looked at (BoardSpot.turn, once per world)

    public Claim(Kind kind, int id) { this.kind = kind; this.id = id; }

    public boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
    public boolean isMember(UUID u) { return u != null && (u.equals(owner) || partners.containsKey(u) || (!biz.isEmpty() && net.indcomplex.business.Business.isMember(biz, u))
            || (kind == Kind.DEED && ownerShares(u))); }
    /** The owner, or someone in a company with them. Land a company holds is shared by that company only (see isMember). */
    public boolean ownerShares(UUID u) { return owner != null && (company() ? owner.equals(u) : net.indcomplex.business.Business.canUse(u, owner)); }
    /** Bought with a company account, and that company still exists. */
    public boolean company() { return !biz.isEmpty() && net.indcomplex.business.Business.nameOf(biz) != null; }
    /** Who the signs and messages name: the company while it owns this, else the buyer. Looked up live so a rename follows. */
    public String ownerLabel() { String n = net.indcomplex.business.Business.nameOf(biz); return n != null ? n : ownerName; }
    public BlockPos center(int y) { return new BlockPos((x0 + x1) / 2, y, (z0 + z1) / 2); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind.name()); t.putInt("id", id);
        t.putInt("x0", x0); t.putInt("z0", z0); t.putInt("x1", x1); t.putInt("z1", z1);
        if (owner != null) t.putUUID("owner", owner);
        t.putString("ownerName", ownerName); t.putString("business", business); t.putString("biz", biz);
        t.putLong("paid", paid); t.putBoolean("built", built); t.putBoolean("clearing", clearing);
        t.putString("nameSpot", nameSpot); t.putString("key", key); t.putString("region", region); t.putString("lotKind", lotKind); t.putBoolean("presetSign", presetSign); t.putLong("price", price); t.putBoolean("land", land); t.putInt("bw", bw); t.putInt("bd", bd); t.putInt("y0", y0); t.putInt("y1", y1); t.putLong("signPos", signPos); t.putBoolean("signPlaced", signPlaced); t.putBoolean("turned", turned);
        ListTag pl = new ListTag();
        for (var e : partners.entrySet()) { CompoundTag p = new CompoundTag(); p.putUUID("u", e.getKey()); p.putString("n", e.getValue()); pl.add(p); }
        t.put("partners", pl);
        if (!heirs.isEmpty()) {
            ListTag hl = new ListTag();
            for (var e : heirs.entrySet()) { CompoundTag h = new CompoundTag(); h.putUUID("u", e.getKey()); h.putString("n", e.getValue()); hl.add(h); }
            t.put("heirs", hl); t.putString("heirsOf", heirsOf);
        }
        ListTag sl = new ListTag();
        for (long l : signs) sl.add(LongTag.valueOf(l));
        t.put("signs", sl);
        return t;
    }

    public static Claim load(CompoundTag t) {
        Claim c = new Claim(Kind.valueOf(t.getString("kind")), t.getInt("id"));
        c.x0 = t.getInt("x0"); c.z0 = t.getInt("z0"); c.x1 = t.getInt("x1"); c.z1 = t.getInt("z1");
        if (t.hasUUID("owner")) c.owner = t.getUUID("owner");
        c.ownerName = t.getString("ownerName"); c.business = t.getString("business"); c.biz = t.getString("biz");
        c.paid = t.getLong("paid"); c.built = t.getBoolean("built"); c.clearing = t.getBoolean("clearing");
        c.nameSpot = t.getString("nameSpot"); c.key = t.getString("key"); c.region = t.getString("region"); c.lotKind = t.getString("lotKind"); c.presetSign = t.getBoolean("presetSign"); c.price = t.getLong("price"); c.y0 = t.getInt("y0"); c.y1 = t.getInt("y1"); c.signPos = t.getLong("signPos"); c.signPlaced = t.getBoolean("signPlaced"); c.turned = t.getBoolean("turned");
        for (Tag p : t.getList("partners", Tag.TAG_COMPOUND)) { CompoundTag ct = (CompoundTag) p; c.partners.put(ct.getUUID("u"), ct.getString("n")); }
        for (Tag h : t.getList("heirs", Tag.TAG_COMPOUND)) { CompoundTag ct = (CompoundTag) h; c.heirs.put(ct.getUUID("u"), ct.getString("n")); }
        c.heirsOf = t.getString("heirsOf");
        c.bw = t.getInt("bw"); c.bd = t.getInt("bd");
        c.land = t.contains("land") ? t.getBoolean("land") : c.kind == Kind.EXT
                && LotPrice.oldLandOnly(c.region, c.lotKind, (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1), c.price);
        for (Tag s : t.getList("signs", Tag.TAG_LONG)) c.signs.add(((LongTag) s).getAsLong());
        return c;
    }
}
