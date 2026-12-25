/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

final class Reminders {
    private Reminders() {}
    static final String KEY = "indc_remind";

    static boolean has(ServerPlayer sp, int line, int k, int station) {
        for (Tag t : sp.getPersistentData().getList(KEY, Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) t; if (c.getInt("line") == line && c.getInt("k") == k && c.getInt("st") == station) return true; }
        return false;
    }

    static String add(ServerPlayer sp, Timetable.Row row, RailNet.Station from) {
        ServerLevel lv = sp.serverLevel();
        ListTag l = sp.getPersistentData().getList(KEY, Tag.TAG_COMPOUND);
        for (int i = l.size() - 1; i >= 0; i--) { CompoundTag c = l.getCompound(i); if (c.getInt("line") == row.lineId() && c.getInt("k") == row.k() && c.getInt("st") == from.id) { l.remove(i); sp.getPersistentData().put(KEY, l); return "Reminder removed."; } }
        CompoundTag c = new CompoundTag();
        c.putInt("line", row.lineId()); c.putInt("k", row.k()); c.putInt("st", from.id); c.putDouble("at", Timetable.abs(lv) + row.offMin());
        c.putString("txt", Timetable.fmt(row.minute()) + " to " + row.dest() + " from " + from.name);
        l.add(c); sp.getPersistentData().put(KEY, l);
        return "Reminder set: you get a message one game hour before the " + Timetable.fmt(row.minute()) + " to " + row.dest() + ".";
    }

    static void tick(ServerLevel lv, long gt) {
        double now = Timetable.abs(lv);
        for (ServerPlayer sp : lv.players()) {
            var pd = sp.getPersistentData();
            if (!pd.contains(KEY)) continue;
            ListTag l = pd.getList(KEY, Tag.TAG_COMPOUND);
            boolean ch = false;
            for (int i = l.size() - 1; i >= 0; i--) {
                CompoundTag c = l.getCompound(i); double at = c.getDouble("at");
                if (now >= at - 60) {
                    if (now <= at + 20) sp.sendSystemMessage(Component.literal("Train reminder: the " + c.getString("txt") + " leaves in " + Math.max(0, (int) Math.round(at - now)) + " game minutes."));
                    l.remove(i); ch = true;
                } else if (now < at - 1500) { l.remove(i); ch = true; }   // clock was set back a long way
            }
            if (ch) pd.put(KEY, l);
        }
    }
}
