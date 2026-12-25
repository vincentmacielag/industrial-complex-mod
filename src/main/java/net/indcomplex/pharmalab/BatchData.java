/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The lot records: the last 200 lots. A lot is written when it is packed and marked when the QC lab has checked it. */
public class BatchData extends SavedData {
    static final int KEEP = 200;
    public static final int WAITING = 0, RELEASED = 1, FAILED = 2;

    public static final class Lot {
        public int number, quantity, grade = -1, state = WAITING;
        public long day;
        public String product = "";
        public UUID owner;
    }

    public final List<Lot> lots = new ArrayList<>();
    private int next = 1;

    public static BatchData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BatchData::new, BatchData::load, (DataFixTypes) null), "indcomplex_lots");
    }

    Lot add(String product, int quantity, UUID owner, long day) {
        Lot l = new Lot();
        l.number = next++; l.product = product; l.quantity = quantity; l.owner = owner; l.day = day;
        lots.add(l);
        while (lots.size() > KEEP) lots.remove(0);
        setDirty();
        return l;
    }

    /**
     * The QC lab checked this many units of a product. The oldest waiting records are marked first; one that is only partly checked
     * is split, so the records never show more units than were made. Units with no waiting record get one.
     */
    void release(String product, int quantity, int grade, UUID owner, long day) {
        int left = quantity;
        for (int i = 0; i < lots.size() && left > 0; i++) {
            Lot x = lots.get(i);
            if (x.state != WAITING || !x.product.equals(product) || !java.util.Objects.equals(x.owner, owner)) continue;
            if (x.quantity > left) {
                Lot rest = new Lot();
                rest.number = next++; rest.product = product; rest.quantity = x.quantity - left; rest.owner = owner; rest.day = x.day;
                lots.add(i + 1, rest);
                x.quantity = left;
            }
            left -= x.quantity;
            mark(x, grade);
        }
        if (left > 0) mark(add(product, left, owner, day), grade);
        while (lots.size() > KEEP) lots.remove(0);
        setDirty();
    }

    private static void mark(Lot l, int grade) {
        l.grade = grade;
        l.state = grade <= 1 ? RELEASED : FAILED;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag list = new ListTag();
        for (Lot l : lots) {
            CompoundTag t = new CompoundTag();
            t.putInt("n", l.number); t.putString("product", l.product); t.putInt("qty", l.quantity); t.putInt("grade", l.grade);
            t.putInt("state", l.state); t.putLong("day", l.day);
            if (l.owner != null) t.putUUID("owner", l.owner);
            list.add(t);
        }
        tag.put("lots", list);
        tag.putInt("next", next);
        return tag;
    }

    static BatchData load(CompoundTag tag, HolderLookup.Provider reg) {
        BatchData d = new BatchData();
        for (Tag raw : tag.getList("lots", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Lot l = new Lot();
            l.number = t.getInt("n"); l.product = t.getString("product"); l.quantity = t.getInt("qty"); l.grade = t.getInt("grade");
            l.state = t.getInt("state"); l.day = t.getLong("day");
            if (t.hasUUID("owner")) l.owner = t.getUUID("owner");
            d.lots.add(l);
        }
        d.next = Math.max(1, tag.getInt("next"));
        return d;
    }
}
