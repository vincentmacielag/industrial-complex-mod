/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space;

import net.indcomplex.business.Business;
import net.indcomplex.business.BizData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who owns something: "b:&lt;business id&gt;" or "p:&lt;player uuid&gt;", taken from the claim at the spot, never from who placed it.
 * The owner saved in a vehicle or flight record wins over the land. "" = nobody.
 */
public final class OwnerKey {
    private OwnerKey() {}
    /** Called after a closed company's records moved to its last owner: (oldKey, newKey). MONEY adds one to move its own tags. */
    public static final List<BiConsumer<String, String>> RENAMES = new CopyOnWriteArrayList<>();

    public static String of(ServerLevel lv, BlockPos pos) {
        if (lv != lv.getServer().overworld()) return "";
        Claim c = PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        if (c == null || c.owner == null) return "";
        return c.company() ? "b:" + c.biz : "p:" + c.owner;
    }
    public static boolean isBiz(String key) { return key.startsWith("b:"); }
    public static String bizId(String key) { return isBiz(key) ? key.substring(2) : ""; }
    public static UUID player(String key) {
        if (!key.startsWith("p:")) return null;
        try { return UUID.fromString(key.substring(2)); } catch (IllegalArgumentException e) { return null; }
    }
    /** The person a limit counts against: a company counts as its owner, so companies don't add limits. */
    public static String person(MinecraftServer s, String key) {
        if (!isBiz(key)) return key;
        BizData.Biz b = BizData.get(s).biz.get(bizId(key));
        if (b != null)
            for (Map.Entry<UUID, Integer> m : b.members.entrySet())
                if (m.getValue() == BizData.OWNER) return "p:" + m.getKey();
        UUID heir = SpaceData.get(s).heirOf(bizId(key));
        return heir == null ? key : "p:" + heir;
    }
    public static boolean isMember(String key, UUID who) {
        if (key.isEmpty() || who == null) return false;
        if (isBiz(key)) return Business.isMember(bizId(key), who);
        UUID o = player(key);
        return o != null && Business.canUse(who, o);
    }
    public static List<ServerPlayer> online(MinecraftServer s, String key) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) if (isMember(key, p.getUUID())) out.add(p);
        return out;
    }
    public static String name(MinecraftServer s, String key) {
        if (isBiz(key)) { String n = Business.nameOf(bizId(key)); return n == null ? "a closed company" : n; }
        UUID o = player(key);
        if (o == null) return "nobody";
        var pr = s.getProfileCache() == null ? null : s.getProfileCache().get(o).orElse(null);
        return pr == null ? "a player" : pr.getName();
    }

    /** Remembers each owning company's owner; once a company is gone, its records pass to that player. */
    static void settle(MinecraftServer s, SpaceData d) {
        BizData bd = BizData.get(s);
        for (String key : d.ownerKeys()) {
            if (!isBiz(key)) continue;
            BizData.Biz b = bd.biz.get(bizId(key));
            if (b != null) {
                for (Map.Entry<UUID, Integer> m : b.members.entrySet())
                    if (m.getValue() == BizData.OWNER) { d.heir(bizId(key), m.getKey()); break; }
            } else {
                UUID heir = d.heirOf(bizId(key));
                if (heir == null) continue;
                String to = "p:" + heir;
                d.renameOwner(key, to);
                for (var r : RENAMES) r.accept(key, to);
            }
        }
    }
}
