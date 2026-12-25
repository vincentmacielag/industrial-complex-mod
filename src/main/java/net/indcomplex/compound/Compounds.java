/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.compound;

import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class Compounds {
    private Compounds() {}
    /** Walls, fences, gates, towers, emplacement pits: the only player blocks raid damage may touch (and it is restored). */
    public static final TagKey<Block> FORTIFICATION = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("indcomplex", "fortification"));

    private static final Map<ResourceKey<Level>, Map<BlockPos, CompoundDevice>> DEV = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_ALERT = new ConcurrentHashMap<>();

    public static void register(CompoundDevice d) { DEV.computeIfAbsent(d.deviceLevel().dimension(), k -> new ConcurrentHashMap<>()).put(d.devicePos().immutable(), d); }
    public static void unregister(CompoundDevice d) { Map<BlockPos, CompoundDevice> m = DEV.get(d.deviceLevel().dimension()); if (m != null) m.remove(d.devicePos(), d); }
    public static void clear() { DEV.clear(); LAST_ALERT.clear(); }

    public static Collection<CompoundDevice> all(ServerLevel lv) { Map<BlockPos, CompoundDevice> m = DEV.get(lv.dimension()); return m == null ? List.of() : m.values(); }
    public static @Nullable CompoundDevice at(ServerLevel lv, BlockPos p) { Map<BlockPos, CompoundDevice> m = DEV.get(lv.dimension()); return m == null ? null : m.get(p); }

    public static List<CompoundDevice> owned(ServerLevel lv, UUID owner) {
        List<CompoundDevice> out = new ArrayList<>();
        for (CompoundDevice d : all(lv)) if (owner.equals(d.owner())) out.add(d);
        return out;
    }
    public static List<CompoundDevice> linked(ServerLevel lv, String linkId) {
        List<CompoundDevice> out = new ArrayList<>();
        if (linkId == null || linkId.isEmpty()) return out;
        for (CompoundDevice d : all(lv)) if (linkId.equals(d.linkId())) out.add(d);
        return out;
    }
    public static List<CompoundDevice> near(ServerLevel lv, BlockPos p, double r) {
        List<CompoundDevice> out = new ArrayList<>(); double r2 = r * r;
        for (CompoundDevice d : all(lv)) if (d.devicePos().distSqr(p) <= r2) out.add(d);
        return out;
    }

    /** Sum of defenseValue over the owner's working devices; linked radars add 25 % to devices sharing their link. */
    public static int defenseRating(ServerLevel lv, UUID owner) {
        List<CompoundDevice> mine = owned(lv, owner);
        Set<String> radarLinks = new HashSet<>();
        for (CompoundDevice d : mine) if (d.working() && "radar".equals(d.kind()) && !d.linkId().isEmpty()) radarLinks.add(d.linkId());
        double sum = 0;
        for (CompoundDevice d : mine) if (d.working()) sum += d.defenseValue() * (radarLinks.contains(d.linkId()) && !"radar".equals(d.kind()) ? 1.25 : 1.0);
        return (int) Math.round(sum);
    }

    /** True when p lies in a wilderness DEED claim (not a city or park lot) that the player owns or is a member of. Overworld only. */
    public static boolean ownTerritory(ServerLevel lv, BlockPos p, UUID player) {
        if (lv.dimension() != Level.OVERWORLD) return false;
        Claim c = PropertyData.get(lv).claimAt(p.getX(), p.getZ());
        return c != null && c.kind == Claim.Kind.DEED && c.isMember(player);
    }
    /** All deed claims the player owns or is a member of. */
    public static List<Claim> territory(MinecraftServer s, UUID player) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : PropertyData.get(s.overworld()).deeds) if (c.isMember(player)) out.add(c);
        return out;
    }
    public static boolean hasTerritory(MinecraftServer s, UUID player) { return !territory(s, player).isEmpty(); }

    /**
     * Tell the owner something (contact on radar, camera movement, raid warning). Chat line plus a short ping sound;
     * the same key is sent at most once every cooldownTicks. Returns true if it was sent (owner online).
     */
    public static boolean alert(MinecraftServer s, UUID owner, String key, Component msg, int cooldownTicks) {
        long now = s.overworld().getGameTime();
        String k = owner + "|" + key;
        Long last = LAST_ALERT.get(k);
        if (last != null && now - last < cooldownTicks) return false;
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p == null) return false;
        LAST_ALERT.put(k, now);
        p.sendSystemMessage(msg);
        p.level().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
        return true;
    }
}
