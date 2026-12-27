/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Alarm raising, siren triggering and Ironclad reinforcement waves (capped per site). */
public final class Alarms {
    private Alarms() {}

    private static final Map<UUID, Long> ALERT = new HashMap<>();
    private static final Map<Long, Site> SITES = new HashMap<>();
    private static final List<Wave> PENDING = new ArrayList<>();

    private static final class Site { int spawned; long expire; }
    private record Wave(ResourceKey<Level> dim, BlockPos pos, UUID culprit, long at, long site) {}

    public static long alertUntil(ServerPlayer p) { return ALERT.getOrDefault(p.getUUID(), 0L); }
    public static void forget(ServerPlayer p) { ALERT.remove(p.getUUID()); PENDING.removeIf(w -> w.culprit.equals(p.getUUID())); }

    private static int cap() { return switch (SecConfig.difficulty()) { case 0 -> 4; case 2 -> 10; default -> 6; }; }
    private static int waveSize() { return switch (SecConfig.difficulty()) { case 0 -> 2; case 2 -> 4; default -> 3; }; }

    /** Hooks.alarm entry: a heist, an attack, a camera. Guards in radius turn hostile to the culprit. */
    public static void raise(ServerLevel l, BlockPos pos, LivingEntity culprit, int radius) { raise(l, pos, culprit, radius, true, 2); }

    /**
     * @param site true = heist site (sirens + reinforcements); false = a skirmish (just nearby guards + heat)
     */
    public static void raise(ServerLevel l, BlockPos pos, LivingEntity culprit, int radius, boolean site, int minStars) {
        long gt = l.getGameTime();
        ServerPlayer sp = culprit instanceof ServerPlayer s ? s : null;
        if (sp == null) { siren(l, pos, radius); return; }
        boolean den = net.indcomplex.underworld.Gang.den(l, pos);   // crimeguards: inside a gang's own site only the gang answers; elsewhere gang guards stay out of it
        for (SecurityGuard g : l.getEntitiesOfClass(SecurityGuard.class, new AABB(pos).inflate(radius))) {
            if (g.getOwnerId() != null || net.indcomplex.underworld.Gang.is(g) != den) continue;
            g.provoke(sp);
        }
        if (den) { if (site) siren(l, pos, Math.min(radius + 16, 80)); return; }
        ALERT.put(sp.getUUID(), gt + 1200);
        Wanted.raise(sp, minStars, 0);
        if (site) {
            siren(l, pos, Math.min(radius + 16, 80));
            long key = siteKey(l, pos);
            Site s = SITES.computeIfAbsent(key, k -> new Site());
            s.expire = gt + 6000;
            if (SecConfig.heists() && !net.indcomplex.rules.Rules.inSpawnArea(l, pos) && s.spawned < cap() && PENDING.stream().noneMatch(w -> w.site == key))
                PENDING.add(new Wave(l.dimension(), pos, sp.getUUID(), gt + 600, key));
        }
        Wanted.sync(sp);
    }

    private static void siren(ServerLevel l, BlockPos pos, int radius) { AlarmSirenBlockEntity.trigger(l, pos, radius, 1200); }

    private static long siteKey(ServerLevel l, BlockPos p) {
        return ((long) (p.getX() >> 5) & 0xFFFFFFL) | (((long) (p.getZ() >> 5) & 0xFFFFFFL) << 24) | ((long) l.dimension().location().hashCode() << 48);
    }

    public static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        long gt = server.overworld().getGameTime();
        if (PENDING.isEmpty() && SITES.isEmpty()) return;
        SITES.values().removeIf(s -> s.expire < gt);
        java.util.List<Wave> later = new java.util.ArrayList<>();
        for (Iterator<Wave> it = PENDING.iterator(); it.hasNext(); ) {
            Wave w = it.next();
            ServerLevel l = server.getLevel(w.dim);
            if (l == null) { it.remove(); continue; }
            if (l.getGameTime() < w.at) continue;
            it.remove();
            ServerPlayer p = server.getPlayerList().getPlayer(w.culprit);
            Site s = SITES.get(w.site);
            if (p == null || s == null || !p.isAlive() || p.level() != l || p.blockPosition().distSqr(w.pos) > 110 * 110) continue;
            int nearby = l.getEntitiesOfClass(SecurityGuard.class, new AABB(w.pos).inflate(70)).size();
            int n = Math.min(waveSize(), Math.min(cap() - s.spawned, 16 - nearby));
            int made = 0;
            for (int i = 0; i < n; i++) {
                BlockPos at = findSpawn(l, w.pos, l.random);
                SecurityGuard g = SecurityGuard.create(l, at, null, "reinforcement");
                if (g != null) { g.provoke(p); g.setPersistenceRequired(); made++; }
            }
            s.spawned += made;
            if (made > 0) {
                for (ServerPlayer q : l.players()) if (q.blockPosition().distSqr(w.pos) < 120 * 120)
                    q.displayClientMessage(Component.literal("Ironclad Security, the guard company, sent " + made + (made == 1 ? " guard" : " guards") + " after " + (q == p ? "you" : p.getName().getString()) + "!").withStyle(ChatFormatting.RED), true);
                if (s.spawned < cap() && alertUntil(p) > l.getGameTime())
                    later.add(new Wave(w.dim, w.pos, w.culprit, l.getGameTime() + 600, w.site));
            }
        }
        PENDING.addAll(later);
    }

    static BlockPos findSpawn(ServerLevel l, BlockPos site, net.minecraft.util.RandomSource r) {
        for (int tries = 0; tries < 40; tries++) {
            double a = r.nextDouble() * Math.PI * 2, d = 12 + r.nextInt(10);
            int x = site.getX() + (int) (Math.cos(a) * d), z = site.getZ() + (int) (Math.sin(a) * d);
            for (int y = site.getY() + 6; y >= site.getY() - 6; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (l.getBlockState(p.below()).isFaceSturdy(l, p.below(), net.minecraft.core.Direction.UP) && l.getBlockState(p).isAir() && l.getBlockState(p.above()).isAir())
                    return p;
            }
        }
        int h = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.getX() + 14, site.getZ());
        return new BlockPos(site.getX() + 14, h, site.getZ());
    }
}
