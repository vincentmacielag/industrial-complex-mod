/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.progress;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Lanes;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.space.OwnerKey;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class Effects {
    private Effects() {}

    private static boolean on() { return Progress.on() && Lanes.on("labs"); }

    public static boolean of(MinecraftServer s, UUID u, String node) { return on() && u != null && Research.has(s, u, node); }

    /** Owner as the space records write it: "p:<uuid>" or "b:<business id>" (any member's research counts). */
    public static boolean ofKey(MinecraftServer s, String key, String node) {
        if (s == null || !on() || key == null || key.isEmpty()) return false;
        if (!OwnerKey.isBiz(key)) return of(s, OwnerKey.player(key), node);
        var biz = BizData.get(s).biz.get(OwnerKey.bizId(key));
        if (biz == null) return false;
        for (UUID u : biz.members.keySet()) if (Research.has(s, u, node)) return true;
        return false;
    }

    private record Seen(boolean yes, long at) {}
    private static final Map<String, Seen> AT = new HashMap<>();

    /** For a block that runs every tick: whoever placed it, else whoever owns the land. Looked up every 100 ticks. */
    public static boolean at(ServerLevel lv, BlockPos pos, String node) {
        if (!on()) return false;
        String key = lv.dimension().location() + "|" + pos.asLong();
        long now = lv.getGameTime();
        Seen seen = AT.get(key + node);
        if (seen != null && now >= seen.at() && now - seen.at() < 100) return seen.yes();
        var r = ShopRegistry.get(lv.getServer()).recs.get(key);
        boolean yes = r != null && r.owner != null ? of(lv.getServer(), r.owner, node) : ofKey(lv.getServer(), OwnerKey.of(lv, pos), node);
        AT.put(key + node, new Seen(yes, now));
        return yes;
    }

    static void forget() { AT.clear(); }
}
