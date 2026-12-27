/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fort;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.milbase.BaseSpots;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.*;
import java.util.function.Predicate;

public final class CommandPlaces {
    private CommandPlaces() {}
    public static final String OFFICE = "command_post", CENTER = net.indcomplex.airdef.AirDef.CENTER;

    public static boolean any(MinecraftServer s, UUID owner) {
        return FortOrders.plannedPost(s, owner) || !placed(s, owner).isEmpty() || !built(s, owner, OFFICE).isEmpty() || !built(s, owner, CENTER).isEmpty();
    }

    /** Where guards without a numbered post stand by: the offices first, then the doors of the halls. */
    public static List<BlockPos> posts(MinecraftServer s, UUID owner) {
        Set<BlockPos> out = new LinkedHashSet<>(FortOrders.marks(s, owner, OFFICE));
        for (ConstructData.Site b : built(s, owner, OFFICE)) { BlockPos m = b.marks.get(OFFICE); if (m != null && b.done) out.add(m); }
        out.addAll(placed(s, owner));
        for (ConstructData.Site b : built(s, owner, CENTER)) out.add(door(b));
        return new ArrayList<>(out);
    }

    private static List<BlockPos> placed(MinecraftServer s, UUID owner) {
        ServerLevel lv = s.overworld();
        List<BlockPos> out = new ArrayList<>();
        var known = net.indcomplex.war.WarData.get(s).players.get(owner);
        if (known != null) for (long l : known.posts) {
            BlockPos q = BlockPos.of(l);
            Claim c = PropertyData.get(lv).claimAt(q.getX(), q.getZ());
            if (c != null && c.isMember(owner) && (!ChunkGate.has(lv, q) || BuiltInRegistries.BLOCK.getKey(lv.getBlockState(q).getBlock()).getPath().equals(OFFICE))) out.add(q);
        }
        return out;
    }

    public static BlockPos target(MinecraftServer s, UUID owner, Predicate<BlockPos> in) {
        for (ConstructData.Site b : built(s, owner, CENTER)) { BlockPos q = door(b); if (in.test(q)) return q; }
        return null;
    }

    /** The place beside the main door. */
    private static BlockPos door(ConstructData.Site b) {
        List<BlockPos> l = BaseSpots.guards(b);
        return l.isEmpty() ? new BlockPos(b.cx, b.floorY + 1, b.cz) : l.get(0);
    }

    private static List<ConstructData.Site> built(MinecraftServer s, UUID owner, String what) {
        ServerLevel lv = s.overworld();
        List<ConstructData.Site> out = new ArrayList<>();
        for (ConstructData.Site b : ConstructData.get(lv).sites.values()) {
            if (b.wall || !b.what.equals(what) || !b.owner.equals(owner) || !b.done && b.carry == null) continue;
            Claim c = PropertyData.get(lv).claimAt(b.cx, b.cz);
            if (c != null && c.isMember(owner) && (!b.done || stands(lv, b))) out.add(b);
        }
        return out;
    }

    /** Not mined or blown up, as far as the loaded chunks show. */
    private static boolean stands(ServerLevel lv, ConstructData.Site b) {
        BlockPos m = b.marks.get(OFFICE);
        if (b.what.equals(OFFICE) && m != null) return !ChunkGate.has(lv, m) || BuiltInRegistries.BLOCK.getKey(lv.getBlockState(m).getBlock()).getPath().equals(OFFICE);
        int seen = 0, there = 0;
        for (int i = 0, step = Math.max(1, b.pos.size() / 60); i < b.pos.size(); i += step) {
            BlockPos q = b.pos.get(i);
            if (!ChunkGate.has(lv, q)) continue;
            seen++;
            if (lv.getBlockState(q).getBlock() == b.state.get(i).getBlock()) there++;
        }
        return seen < 10 || there * 2 >= seen;
    }
}
