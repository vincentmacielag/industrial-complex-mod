/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Saved orders, what each robot holds, the old-way switch and the owners' settings. */
final class OrderData extends SavedData {
    /** A robot's task; {@code base} = the machine's part counter when it was taken. */
    record Held(Task task, int base) {}

    final Map<Integer, Order> orders = new LinkedHashMap<>();
    final Map<UUID, Held> held = new LinkedHashMap<>();
    final Set<UUID> keep = new HashSet<>();          // robots set to keep a chosen part running
    final Map<UUID, Settings> settings = new LinkedHashMap<>();
    int nextId = 1;
    final Map<String, Integer> kept = new LinkedHashMap<>();   // "dim pos item" -> finished pieces of ended orders still in that crate
    final Map<UUID, Integer> chat = new LinkedHashMap<>();
    final Set<UUID> autoTold = new HashSet<>();

    static OrderData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(OrderData::new, OrderData::load, null), "indc_orders");
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Order o : orders.values()) l.add(o.save());
        tag.put("orders", l);
        ListTag h = new ListTag();
        held.forEach((robot, x) -> { CompoundTag t = x.task().save(reg); t.putUUID("robot", robot); t.putInt("base", x.base()); h.add(t); });
        tag.put("held", h);
        ListTag k = new ListTag();
        for (UUID u : keep) { CompoundTag t = new CompoundTag(); t.putUUID("u", u); k.add(t); }
        tag.put("keep", k);
        ListTag st = new ListTag();
        settings.forEach((u, s) -> { CompoundTag t = s.save(); t.putUUID("u", u); st.add(t); });
        tag.put("settings", st);
        tag.putInt("nextId", nextId);
        CompoundTag ch = new CompoundTag();
        chat.forEach((u, m) -> ch.putInt(u.toString(), m));
        tag.put("chat", ch);
        ListTag told = new ListTag();
        for (UUID u : autoTold) { CompoundTag t = new CompoundTag(); t.putUUID("u", u); told.add(t); }
        tag.put("autoTold", told);
        CompoundTag kp = new CompoundTag();
        kept.forEach(kp::putInt);
        tag.put("kept", kp);
        return tag;
    }

    static OrderData load(CompoundTag tag, HolderLookup.Provider reg) {
        OrderData d = new OrderData();
        for (Tag x : tag.getList("orders", Tag.TAG_COMPOUND)) { Order o = Order.load((CompoundTag) x); d.orders.put(o.id, o); }
        for (Tag x : tag.getList("held", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            d.held.put(t.getUUID("robot"), new Held(Task.load(t, reg), t.getInt("base")));
        }
        for (Tag x : tag.getList("keep", Tag.TAG_COMPOUND)) d.keep.add(((CompoundTag) x).getUUID("u"));
        for (Tag x : tag.getList("settings", Tag.TAG_COMPOUND)) d.settings.put(((CompoundTag) x).getUUID("u"), Settings.load((CompoundTag) x));
        d.nextId = Math.max(1, tag.getInt("nextId"));
        CompoundTag ch = tag.getCompound("chat");
        for (String k : ch.getAllKeys()) d.chat.put(UUID.fromString(k), ch.getInt(k));
        for (Tag x : tag.getList("autoTold", Tag.TAG_COMPOUND)) d.autoTold.add(((CompoundTag) x).getUUID("u"));
        CompoundTag kp = tag.getCompound("kept");
        for (String k : kp.getAllKeys()) d.kept.put(k, kp.getInt(k));
        // saved before this was counted: the manual orders still listed say what they left in their crate (the sweep cuts it to what is there)
        if (!tag.contains("kept")) for (Order o : d.orders.values()) {
            int own = !o.state.over() || o.kind != Order.MANUAL || o.skipAt == 0 ? 0 : o.state == Order.State.DONE ? o.qty : o.held - Math.max(0, o.skip);
            if (own > 0) d.kept.merge("minecraft:overworld " + o.skipAt + " " + o.item, own, Integer::sum);
        }
        return d;
    }
}
