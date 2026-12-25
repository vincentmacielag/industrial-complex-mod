/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class HqQueue extends SavedData {
    public record Queued(int id, UUID player, String provider, String action, CompoundTag args) {}
    public final List<Queued> waiting = new ArrayList<>();
    public int nextId = 1;

    public static HqQueue get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(HqQueue::new, HqQueue::load), "indc_hq");
    }

    /** Runs now if the provider says it is ready, else stores it and says it is queued. */
    public static Outcome run(ServerPlayer p, String provider, String action, CompoundTag args) {
        Provider pr = Hq.provider(provider);
        if (pr == null || !Hq.on() || pr.ready(p, action, args)) return Hq.act(p, provider, action, args);
        HqQueue q = get(p.server);
        q.waiting.add(new Queued(q.nextId++, p.getUUID(), provider, action, args.copy()));
        q.setDirty();
        return Outcome.yes("Queued: runs when that site is loaded.");
    }

    static void tick(MinecraftServer s) {
        if (!Hq.on()) return;
        HqQueue q = get(s);
        for (Queued a : List.copyOf(q.waiting)) {
            ServerPlayer p = s.getPlayerList().getPlayer(a.player());
            Provider pr = Hq.provider(a.provider());
            if (p == null || pr == null || !pr.ready(p, a.action(), a.args())) continue;
            q.waiting.remove(a);
            q.setDirty();
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Headquarters] " + pr.act(p, a.action(), a.args()).say()));
        }
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextId", nextId);
        ListTag l = new ListTag();
        for (Queued a : waiting) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", a.id()); c.putUUID("player", a.player()); c.putString("provider", a.provider()); c.putString("action", a.action()); c.put("args", a.args());
            l.add(c);
        }
        t.put("waiting", l);
        return t;
    }

    static HqQueue load(CompoundTag t, HolderLookup.Provider reg) {
        HqQueue q = new HqQueue();
        q.nextId = Math.max(1, t.getInt("nextId"));
        for (Tag x : t.getList("waiting", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            q.waiting.add(new Queued(c.getInt("id"), c.getUUID("player"), c.getString("provider"), c.getString("action"), c.getCompound("args")));
        }
        return q;
    }
}
