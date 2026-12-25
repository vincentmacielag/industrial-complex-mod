/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heists;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.security.Alarms;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Records every guard of a place that stays (bank, shop, gate...; never trucks, trains or ships, see security/LooseGuards) as a post and replaces dead or missing ones after a while. */
public final class GuardPosts {
    private GuardPosts() {}

    private static boolean wrapped;
    private static Hooks.GuardSpawner original;
    /** Label of the site currently being built (so posts know where they belong). */
    static String currentSite = "";

    /** Wrap Hooks.spawnGuard once, after every module has installed its provider. */
    static void wrap(MinecraftServer server) {
        if (wrapped) return;
        wrapped = true;
        original = Hooks.spawnGuard;
        Hooks.spawnGuard = (level, pos, owner, post) -> {
            Entity e = original.spawn(level, pos, owner, post);
            if (e != null && owner == null && net.indcomplex.security.LooseGuards.isPost(level, post)) record(level.getServer(), pos, post, e);
            return e;
        };
    }

    static void record(MinecraftServer server, BlockPos pos, String post, Entity guard) {
        HeistData d = HeistData.get(server);
        for (HeistData.Post p : d.posts) if (p.guard != null && p.guard.equals(guard.getUUID())) return;
        HeistData.Post p = new HeistData.Post();
        p.pos = pos.immutable(); p.post = post; p.site = currentSite; p.guard = guard.getUUID();
        d.posts.add(p);
        d.setDirty();
    }

    static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof SecurityGuard g) || !(g.level() instanceof ServerLevel l) || g.getOwnerId() != null) return;
        HeistData d = HeistData.get(l.getServer());
        HeistData.Post p = d.find(g.getUUID());
        if (p != null) { p.missingSince = l.getGameTime(); d.setDirty(); }
    }

    private static boolean unsafe(ServerLevel l, BlockPos pos, long now) {
        double r = HConfig.safeRadius();
        for (ServerPlayer p : l.players()) {
            if (p.isSpectator()) continue;
            double dx = p.getX() - pos.getX(), dz = p.getZ() - pos.getZ();
            if (dx * dx + dz * dz > r * r) continue;
            if (Hooks.isWanted.is(p) || Alarms.alertUntil(p) > now) return true;
        }
        return false;
    }

    static void onTick(ServerTickEvent.Post e) {
        MinecraftServer server = e.getServer();
        if (server.getTickCount() % 100 != 17) return;
        int home = net.indcomplex.security.LooseGuards.takeSentHome();
        if (home > 0) IndComplex.LOG.info("guards: {} leftover truck / train / ship / gang site guards went home", home);
        if (!HConfig.respawn()) return;
        step(server, false);
    }

    /** One pass. force = replace every missing guard now (dev command), ignoring the timer and the safety checks. Returns replaced count. */
    static int step(MinecraftServer server, boolean force) {
        ServerLevel l = server.overworld();
        HeistData d = HeistData.get(server);
        long now = l.getGameTime();
        int made = 0;
        for (HeistData.Post p : d.posts) {
            if (!l.isPositionEntityTicking(p.pos)) { if (!force) continue; l.getChunk(p.pos); }
            Entity g = p.guard == null ? null : l.getEntity(p.guard);
            if (g instanceof SecurityGuard sg && sg.isAlive()) { if (p.missingSince >= 0) { p.missingSince = -1; d.setDirty(); } continue; }
            if (p.missingSince < 0) { p.missingSince = now; d.setDirty(); }
            if (!force && (now - p.missingSince < HConfig.respawnTicks() || unsafe(l, p.pos, now))) continue;
            Entity n = original.spawn(l, p.pos, null, p.post);
            if (n != null) { p.guard = n.getUUID(); p.missingSince = -1; made++; d.setDirty(); }
        }
        if (made > 0) IndComplex.LOG.info("heists: replaced {} site guards", made);
        return made;
    }

    static int missing(MinecraftServer server) {
        HeistData d = HeistData.get(server);
        ServerLevel l = server.overworld();
        int n = 0;
        for (HeistData.Post p : d.posts) { Entity g = p.guard == null ? null : l.getEntity(p.guard); if (!(g instanceof SecurityGuard sg && sg.isAlive())) n++; }
        return n;
    }
}
