/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

public record Row(String provider, String key, String title, String detail, String alert, List<Action> actions, boolean going) {
    public Row(String provider, String key, String title, String detail, String alert, List<Action> actions) { this(provider, key, title, detail, alert, actions, false); }
    public Row asGoing(boolean on) { return new Row(provider, key, title, detail, alert, actions, on); }
    public Row withActions(List<Action> a) { return new Row(provider, key, title, detail, alert, a, going); }
    public static Row of(String key, String title, String detail) { return new Row("", key, title, detail, "", List.of()); }
    public Row from(String provider) { return new Row(provider, key, title, detail, alert, actions, going); }
    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putString("p", provider); t.putString("k", key); t.putString("t", title); t.putString("d", detail); t.putString("a", alert);
        ListTag l = new ListTag();
        for (Action a : actions) l.add(a.toTag());
        t.put("x", l);
        t.putBoolean("g", going);
        return t;
    }
    public static Row fromTag(CompoundTag t) {
        List<Action> a = new ArrayList<>();
        for (Tag x : t.getList("x", Tag.TAG_COMPOUND)) a.add(Action.fromTag((CompoundTag) x));
        return new Row(t.getString("p"), t.getString("k"), t.getString("t"), t.getString("d"), t.getString("a"), a, t.getBoolean("g"));
    }
}
