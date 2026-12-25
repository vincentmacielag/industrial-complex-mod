/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Soldier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Another nation raids the open markets and villages. Warning, soldiers + vehicle, traders hide, fighters defend, clean-up, reopen. */
final class Raids {
    private Raids() {}
    static final Random R = new Random();
    static final int MAX_RAIDERS = 6, MAX_EXTRA = 3;

    static String pickEnemy(DesertData d) {
        // red_mesa is the standing enemy; the others by how aggressive their policy is
        if (R.nextInt(100) < 55) return "red_mesa";
        List<String> ids = new ArrayList<>(); List<Integer> w = new ArrayList<>(); int tot = 0;
        for (String id : new String[]{"ostrand", "brinehold", "saltmarsh", "ironhaven", "valemont", "verdant"}) {
            if (Nation.get(id) == null) continue;
            int a = Math.max(5, Policy.of(id).aggression()); ids.add(id); w.add(a); tot += a;
        }
        if (ids.isEmpty()) return "red_mesa";
        int k = R.nextInt(tot);
        for (int i = 0; i < ids.size(); i++) { k -= w.get(i); if (k < 0) return ids.get(i); }
        return ids.get(0);
    }

    static String nationName(String id) { Nation n = Nation.get(id); return n == null ? id : n.name(); }

    /** Once a second. */
    static void tick(MinecraftServer s, long now) {
        DesertData d = DesertData.get(s); ServerLevel lv = s.overworld();
        if (d.warChangeAt == 0) { d.warChangeAt = now + 48000L + R.nextInt(48000); d.setDirty(); }
        if (now > d.warChangeAt) { if (R.nextInt(100) < 35) d.warNation = pickEnemy(d); d.warChangeAt = now + 48000L + R.nextInt(48000); d.setDirty(); }
        for (DesertData.Site site : d.sites) {
            boolean near = false;
            for (ServerPlayer p : s.getPlayerList().getPlayers())
                if (p.level() == lv && Math.abs(p.getX() - site.pos.getX()) < 130 && Math.abs(p.getZ() - site.pos.getZ()) < 130) { near = true; break; }
            switch (site.state) {
                case 0 -> {
                    if (!near || !(site.market || site.kind.equals("insurgent_city"))) break;
                    site.playMin += 1 / 60.0;
                    if (site.playMin >= site.nextRaidMin && now >= site.closedUntil) startWarning(lv, d, site, now);
                }
                case 1 -> { if (now >= site.stateUntil) startRaid(lv, d, site, now); }
                case 2 -> raidTick(lv, d, site, now);
                case 3 -> { if (now >= site.stateUntil) finishCleanup(lv, d, site, now); }
                default -> site.state = 0;
            }
        }
    }

    static void broadcast(ServerLevel lv, DesertData.Site site, Component c, int range) {
        for (ServerPlayer p : lv.getServer().getPlayerList().getPlayers())
            if (p.level() == lv && Math.abs(p.getX() - site.pos.getX()) < range && Math.abs(p.getZ() - site.pos.getZ()) < range) p.sendSystemMessage(c);
    }

    static void startWarning(ServerLevel lv, DesertData d, DesertData.Site site, long now) {
        site.enemy = R.nextInt(100) < 70 ? d.warNation : pickEnemy(d);
        site.state = 1; site.stateUntil = now + 1200; d.setDirty();
        Component head = Component.literal(nationName(site.enemy) + " troops are heading for " + site.name + ". Raid in about a minute.");
        broadcast(lv, site, head.copy().withStyle(ChatFormatting.RED), 220);
        try { Hooks.postNews.post(lv, "war", head, site.pos); } catch (Exception ignored) {}
        for (Entity t : Ents.tagged(lv, site, Ents.T_TRADER, 40)) if (t.getTags().contains(Ents.T_TRADER)) { /* they start packing: stay until the raid */ }
    }

    static BlockPos surface(ServerLevel lv, int x, int z) {
        if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) return null;
        return new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    static void startRaid(ServerLevel lv, DesertData d, DesertData.Site site, long now) {
        site.state = 2; site.stateUntil = now + 4800 + R.nextInt(2400); site.kills = 0; d.setDirty();
        // the traders close up and hide
        for (Entity t : Ents.tagged(lv, site, Ents.T_TRADER, 40)) t.discard();
        // enemy soldiers come in from one side, with a vehicle
        double ang = R.nextDouble() * Math.PI * 2; int dist = site.radius() + 30;
        int n = Math.min(MAX_RAIDERS, site.kind.equals("insurgent_city") ? 6 : 4), made = 0;
        for (int i = 0; i < n; i++) {
            int x = site.pos.getX() + (int) (Math.cos(ang) * dist) + R.nextInt(9) - 4, z = site.pos.getZ() + (int) (Math.sin(ang) * dist) + R.nextInt(9) - 4;
            BlockPos p = surface(lv, x, z);
            if (p == null) p = surface(lv, site.pos.getX() + (int) (Math.cos(ang) * (dist - 25)), site.pos.getZ() + (int) (Math.sin(ang) * (dist - 25)));
            if (p == null) continue;
            Soldier so = Factions.spawn(lv, site.enemy, i == 0 ? "patrol" : "trooper", p, site.pos, null, 7200);
            if (so != null) { so.addTag(Ents.T_RAID); so.addTag(Ents.T_ALL + site.id); made++; }
        }
        BlockPos vp = surface(lv, site.pos.getX() + (int) (Math.cos(ang) * (dist + 8)), site.pos.getZ() + (int) (Math.sin(ang) * (dist + 8)));
        if (vp != null) {
            String type = Policy.of(site.enemy).aggression() >= 60 && R.nextBoolean() ? "helicopter" : "apc";
            try {
                BlockPos at = type.equals("helicopter") ? vp.above(14) : vp;
                Entity v = Hooks.spawnVehicle.spawn(lv, at, type, site.enemy, true);
                if (v != null) { v.addTag(Ents.T_RAID); v.addTag(Ents.T_ALL + site.id); }
            } catch (Exception ignored) {}
        }
        // extra defenders from the houses
        int extra = site.kind.equals("insurgent_city") ? MAX_EXTRA : 2; int total = Ents.count(lv, site, Ents.T_FIGHT);
        for (int i = 0; i < extra && total + i < 40; i++) {
            double a = R.nextDouble() * Math.PI * 2; int rr = 10 + R.nextInt(site.radius() / 2);
            BlockPos p = surface(lv, site.pos.getX() + (int) (Math.cos(a) * rr), site.pos.getZ() + (int) (Math.sin(a) * rr));
            if (p != null) Ents.fighter(lv, p, "Defender", site, Ents.T_EXTRA);
        }
        Component head = Component.literal("Soldiers of " + nationName(site.enemy) + " are attacking " + site.name + "!").withStyle(ChatFormatting.DARK_RED);
        broadcast(lv, site, head, 220);
        try { Hooks.postNews.post(lv, "war", head, site.pos); } catch (Exception ignored) {}
        if (made == 0) { site.stateUntil = now + 100; }
    }

    static void raidTick(ServerLevel lv, DesertData d, DesertData.Site site, long now) {
        List<Entity> raiders = Ents.tagged(lv, site, Ents.T_RAID, 140);
        List<Entity> fighters = Ents.tagged(lv, site, Ents.T_FIGHT, 20);
        int alive = 0; for (Entity e : raiders) if (e instanceof Soldier) alive++;
        // cross targets every few seconds
        for (Entity e : raiders) if (e instanceof Mob m && !fighters.isEmpty() && (m.getTarget() == null || !m.getTarget().isAlive() || R.nextInt(4) == 0)) {
            Entity best = null; double bd = 1e9;
            for (Entity f : fighters) { double dd = f.distanceToSqr(m); if (dd < bd) { bd = dd; best = f; } }
            if (best instanceof LivingEntity le && bd < 70 * 70) m.setTarget(le);
        }
        for (Entity f : fighters) if (f instanceof Mob m && !raiders.isEmpty() && (m.getTarget() == null || !m.getTarget().isAlive() || !(m.getTarget() instanceof Soldier))) {
            Entity best = null; double bd = 1e9;
            for (Entity r : raiders) { if (!(r instanceof Soldier)) continue; double dd = r.distanceToSqr(m); if (dd < bd) { bd = dd; best = r; } }
            if (best instanceof LivingEntity le && bd < 60 * 60 && (m.getTarget() == null || !(m.getTarget() instanceof ServerPlayer))) m.setTarget(le);
        }
        // noise and smoke around the market
        if (R.nextInt(3) == 0) {
            double a = R.nextDouble() * Math.PI * 2, rr = R.nextDouble() * site.radius() * 0.7;
            double x = site.pos.getX() + Math.cos(a) * rr, z = site.pos.getZ() + Math.sin(a) * rr;
            double y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) x, (int) z);
            lv.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 1, z, 12, 1.5, 1.5, 1.5, 0.02);
            lv.sendParticles(ParticleTypes.EXPLOSION, x, y + 1, z, 2, 1, 0.5, 1, 0);
            lv.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3f, 0.8f + R.nextFloat() * 0.3f);
        }
        boolean over = now >= site.stateUntil || (alive == 0 && now >= site.stateUntil - 4800 + 1800);
        if (over) {
            boolean won = alive == 0;
            Component head = Component.literal(won ? "The raid on " + site.name + " was beaten back. " + nationName(site.enemy) + " withdrew." : nationName(site.enemy) + " troops pulled out of " + site.name + " after a hard fight.").withStyle(ChatFormatting.YELLOW);
            broadcast(lv, site, head, 220);
            try { Hooks.postNews.post(lv, "war", head, site.pos); } catch (Exception ignored) {}
            site.state = 3; site.stateUntil = now + 300; d.setDirty();
        }
    }

    static void finishCleanup(ServerLevel lv, DesertData d, DesertData.Site site, long now) {
        for (Entity e : Ents.tagged(lv, site, Ents.T_RAID, 160)) e.discard();
        for (Entity e : Ents.tagged(lv, site, Ents.T_EXTRA, 40)) e.discard();
        site.state = 0; site.playMin = 0; site.nextRaidMin = 25 + R.nextInt(21);
        site.closedUntil = now + 12000L + R.nextInt(3000);   // 10+ min before the market opens
        d.setDirty();
        broadcast(lv, site, Component.literal("Clean-up in " + site.name + ". The market reopens in about ten minutes.").withStyle(ChatFormatting.GRAY), 200);
    }

    /** Called every second for sites with a closed market: bring the traders back once it is time. */
    static void reopen(ServerLevel lv, DesertData d, long now) {
        for (DesertData.Site site : d.sites) {
            if (site.state != 0 || !site.market && !site.kind.equals("insurgent_city")) continue;
            if (now < site.closedUntil) continue;
            boolean near = false;
            for (ServerPlayer p : lv.getServer().getPlayerList().getPlayers()) if (Math.abs(p.getX() - site.pos.getX()) < 110 && Math.abs(p.getZ() - site.pos.getZ()) < 110) { near = true; break; }
            if (!near) continue;
            if (Ents.count(lv, site, Ents.T_TRADER) > 0) continue;
            for (Pen.Spot sp : site.spots) if (sp.kind().equals("trader") || sp.kind().equals("elder") || sp.kind().equals("folk")) { if (sp.kind().equals("trader") && !site.market && !sp.what().equals("dust_tea")) continue; Ents.spawn(lv, site, sp); }
        }
    }

    static void raiderKilled(ServerLevel lv, ServerPlayer p, Entity e) {
        DesertData d = DesertData.get(lv.getServer());
        DesertData.Site site = Desert.nearest(d, p, 160);
        if (site == null || site.state != 2) return;
        site.kills++;
        Hooks.deposit.deposit(p, 150, "Bounty: raider killed defending " + site.name);
        if (site.kills == 2 && !Temper.hostile(p)) Temper.peace(p, 36000L, "You fought for " + site.name + ". The people there will not forget it.");
    }
}
