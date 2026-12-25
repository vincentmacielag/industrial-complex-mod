/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.UUID;

import net.indcomplex.core.Checks;

public final class HqCheck {
    private HqCheck() {}
    public static void run(Checks.Report r) {
        r.check("hq: needs attention tab exists", Hq.tabs().contains(Tab.ATTENTION));
        for (Tab t : new Tab[]{Tab.COMPANIES, Tab.MONEY, Tab.ORDERS, Tab.PRODUCTION, Tab.ROBOTS, Tab.POWER, Tab.LAND})
            r.check("hq: tab " + t.name() + " is there", Hq.tabs().contains(t));
        MinecraftServer s = ServerLifecycleHooks.getCurrentServer();
        ServerLevel ow = s.overworld();
        ServerPlayer stranger = FakePlayerFactory.get(ow, new GameProfile(UUID.fromString("00000000-0000-0000-0000-00000035b001"), "HqStranger"));
        ShopRegistry reg = ShopRegistry.get(s);

        // a machine and a worker of somebody else, both in a place that is not loaded
        UUID owner = UUID.fromString("00000000-0000-0000-0000-00000035b002");
        BlockPos far = new BlockPos(1_900_000, 70, 1_900_000);
        ShopRegistry.Rec rec = new ShopRegistry.Rec();
        rec.dim = ow.dimension().location().toString();
        rec.pos = far;
        rec.owner = owner;
        rec.snap = new CompoundTag();
        rec.snap.putString("type", "Test mill");
        rec.queue.add("x:1");
        reg.recs.put(rec.key(), rec);
        String worker = UUID.randomUUID().toString();
        CompoundTag w = new CompoundTag();
        w.putString("kind", "npc"); w.putString("id", worker); w.putString("name", "Test"); w.putString("role", "hauler");
        w.putString("dim", rec.dim); w.putInt("px", far.getX()); w.putInt("pz", far.getZ());
        reg.last.computeIfAbsent(stranger.getUUID(), k -> new HashMap<>()).put(worker, w);
        HqQueue q = HqQueue.get(s);
        try {
            int chunks = ow.getChunkSource().getLoadedChunksCount();
            rec.owner = stranger.getUUID();
            for (Tab t : Tab.values()) Hq.rows(stranger, t);
            r.check("hq: a far machine is listed from what was saved", Hq.rows(stranger, Tab.PRODUCTION).stream().anyMatch(x -> x.key().equals(rec.key())));
            r.check("hq: a far worker is listed from what was saved", Hq.rows(stranger, Tab.ROBOTS).stream().anyMatch(x -> x.key().equals(worker)));
            rec.owner = owner;
            r.check("hq: listing every tab loads no chunk", ow.getChunkSource().getLoadedChunksCount() == chunks && !ChunkGate.has(ow, far));

            CompoundTag key = new CompoundTag();
            key.putString("key", rec.key());
            Outcome o = Hq.act(stranger, "production", "qclear", key);
            r.check("hq: a stranger cannot clear someone's machine queue", !o.ok() && rec.queue.size() == 1);
            CompoundTag order = new CompoundTag();
            order.putLong("order", Integer.MAX_VALUE);
            r.check("hq: a forged order number is refused", !Hq.act(stranger, "orders", "cancel", order).ok()
                    && !Hq.act(stranger, "land", "cancel", order).ok());
            CompoundTag biz = new CompoundTag();
            biz.putString("biz", "no_such_company");
            biz.putLong("amt", -5000);
            r.check("hq: a forged company action is refused", !Hq.act(stranger, "companies", "withdraw", biz).ok());
            CompoundTag power = new CompoundTag();
            power.putString("key", "not_mine");
            r.check("hq: forged power and unknown tabs are refused", !Hq.act(stranger, "power", "on", power).ok()
                    && !Hq.act(stranger, "no_such_provider", "x", new CompoundTag()).ok()
                    && !Hq.act(stranger, "production", "explode", key).ok());
            BlockPos here = stranger.blockPosition();
            r.check("hq: without a desk in front of him nothing counts", !HqNet.atDesk(stranger, here) && !HqNet.atDesk(stranger, far));

            CompoundTag id = new CompoundTag();
            id.putString("id", worker);
            int before = q.waiting.size();
            Outcome first = HqNet.run(stranger, "robots", "pause", id);
            Outcome second = HqNet.run(stranger, "robots", "pause", id);
            r.check("hq: an action on an unloaded worker is queued once", first.ok() && !second.ok() && q.waiting.size() == before + 1);
            r.check("hq: the queued action waits while he is away", Hq.provider("robots").ready(stranger, "pause", id) == false);
            reg.last.get(stranger.getUUID()).remove(worker);     // the worker is gone: the queued change may now run and be refused
            r.check("hq: a queued change for a worker who is gone comes off the list", Hq.provider("robots").ready(stranger, "pause", id));
            r.check("hq: nothing loaded the far place", !ChunkGate.has(ow, far));
        } finally {
            reg.recs.remove(rec.key());
            reg.last.remove(stranger.getUUID());
            q.waiting.removeIf(a -> a.player().equals(stranger.getUUID()));
            q.setDirty();
            reg.setDirty();
        }
    }
}
