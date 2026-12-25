/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Economy;
import net.indcomplex.security.Alarms;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.security.Wanted;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class Rules {
    private Rules() {}

    private static final Map<UUID, Long> SPARED = new ConcurrentHashMap<>();   // respawn protection until (game time)
    private static final Map<UUID, Long> LETHAL = new ConcurrentHashMap<>();   // spawn guards may shoot this player until (game time)
    private static final Map<UUID, Long> ARREST = new ConcurrentHashMap<>();   // thief at spawn: arrest attempt at (game time)
    private static final Map<UUID, Long> WARNED = new ConcurrentHashMap<>();
    public static final int LETHAL_TICKS = 6000;   // 5 minutes

    public static void init(IEventBus modBus) {
        net.indcomplex.core.Checks.add("bugs", BugsCheck::run);
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, RulesConfig.SPEC, "indcomplex-rules.toml");
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Rules::onDeath);
        NeoForge.EVENT_BUS.addListener(Rules::onDrops);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered()) onRespawn(p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Rules::onDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Rules::onTarget);
        NeoForge.EVENT_BUS.addListener(Rules::onPlayerTick);
        // load the saved rebuild list at start-up, not in the first tick of play (that load took 350 ms once)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> { try { RulesData.get(e.getServer().overworld()); Rebuild.zones(e.getServer().overworld()); } catch (Throwable t) { IndComplex.LOG.warn("rules: preload failed", t); } });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SPARED.clear(); LETHAL.clear(); ARREST.clear(); WARNED.clear(); });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> RulesCommands.register(e.getDispatcher()));
        Rebuild.init();
        Dealers.init();
    }

    // ------------------------------------------------------------------ queries used by Security (guards)
    // ------------------------------------------------------------------ respawn gate (one helper for guards, soldiers, police, shopkeepers, tills)
    static final long ALIVE = Long.MIN_VALUE;
    static String rkey(String kind, BlockPos p) { return kind + "@" + p.getX() + "," + p.getY() + "," + p.getZ(); }
    /** Call while a post/slot/till is staffed or stocked: remembers that it was there, so a later empty spot counts as a loss. Cheap. */
    public static void noteAlive(ServerLevel lv, BlockPos place, String kind) {
        RulesData d = RulesData.get(lv.getServer().overworld());
        String k = rkey(kind, place);
        Long v = d.readyAt.get(k);
        if (v == null || v != ALIVE) { if (d.readyAt.size() < 20000) { d.readyAt.put(k, ALIVE); d.setDirty(); } }
    }
    /** Call when a post/slot/till was just emptied (guard killed, till robbed, case smashed): starts the wait (config minutes, never under 10). */
    public static void noteLoss(ServerLevel lv, BlockPos place, String kind) {
        RulesData d = RulesData.get(lv.getServer().overworld());
        String k = rkey(kind, place);
        Long v = d.readyAt.get(k);
        if (v != null && v != ALIVE) return;
        d.readyAt.put(k, lv.getGameTime() + RulesConfig.respawnWaitTicks()); d.setDirty();
    }
    /**
     * Ask this where something is EMPTY and you want to refill it. True = go ahead and spawn/restock.
     * False = it was lost less than 10 minutes of game time ago (or it was staffed before and this is the first time we notice it gone).
     * Never lost/never staffed before = true (first stocking). Game time, saved with the world: holds over chunk unloads and restarts.
     * When it returns true the record is cleared; the caller should call noteAlive afterwards (or on the next pass).
     */
    public static boolean respawnReady(ServerLevel lv, BlockPos place, String kind) {
        RulesData d = RulesData.get(lv.getServer().overworld());
        String k = rkey(kind, place);
        Long v = d.readyAt.get(k);
        if (v == null) return true;
        if (v == ALIVE) { d.readyAt.put(k, lv.getGameTime() + RulesConfig.respawnWaitTicks()); d.setDirty(); return false; }
        if (lv.getGameTime() >= v) { d.readyAt.remove(k); d.setDirty(); return true; }
        return false;
    }
    /** Another module's site (insurgent city, colony...) joins the rebuild list. half = half side length. */
    public static void registerZone(ServerLevel lv, BlockPos centre, int half) {
        RulesData d = RulesData.get(lv.getServer().overworld());
        long l = centre.asLong();
        if (!d.extraHalf.containsKey(l)) { d.extraZones.add(l); d.extraHalf.put(l, half); d.setDirty(); }
    }

    static int heldFireCount;
    /** A guard did not shoot because someone else stood in the line. Counted and logged (first few, then every 20th). */
    public static void heldFire(SecurityGuard g, Entity inLine, Entity target) {
        heldFireCount++;
        if (heldFireCount <= 5 || heldFireCount % 20 == 0)
            IndComplex.LOG.info("rules: guard held fire (#{}): {} stands between it and {}", heldFireCount, inLine.getName().getString(), target == null ? "its target" : target.getName().getString());
    }
    public static boolean isSpared(Player p) {
        Long t = SPARED.get(p.getUUID());
        return t != null && p.level().getGameTime() < t;
    }
    public static boolean lethal(Player p) {
        Long t = LETHAL.get(p.getUUID());
        return t != null && p.level().getGameTime() < t;
    }
    /** The spawn town, the spawn casino, the station and the Industrial Park. */
    public static boolean inSpawnArea(Level l, BlockPos p) {
        if (!(l instanceof ServerLevel sl)) return false;
        BlockPos c = Hooks.townCenter.get(sl);
        return p.getX() >= c.getX() - 280 && p.getX() <= c.getX() + 490 && Math.abs(p.getZ() - c.getZ()) <= 250;
    }
    /** True when this guard must not turn on this player (spawn guards stay calm until a guard gets hurt). */
    public static boolean calmFor(SecurityGuard g, Player culprit) {
        return g.getOwnerId() == null && inSpawnArea(g.level(), g.blockPosition()) && !lethal(culprit);
    }
    /** A player hurt or killed a guard: spawn guards may use force on them (5 min, or until they die). */
    public static void guardAttacked(SecurityGuard g, ServerPlayer p) {
        SPARED.remove(p.getUUID());
        if (g.getOwnerId() == null && inSpawnArea(g.level(), g.blockPosition())) {
            if (!lethal(p)) IndComplex.LOG.info("rules: {} hurt a spawn guard: guards there may use force for 5 minutes", p.getGameProfile().getName());
            LETHAL.put(p.getUUID(), g.level().getGameTime() + LETHAL_TICKS);
        }
    }
    /** Alarm near a calm spawn guard (stealing...): a warning, then an arrest attempt. */
    public static void thiefSeen(SecurityGuard g, ServerPlayer p) {
        long now = g.level().getGameTime();
        Long w = WARNED.get(p.getUUID());
        if (w != null && now - w < 400) return;
        WARNED.put(p.getUUID(), now);
        IndComplex.LOG.info("rules: spawn guard warns thief {}, arrest attempt in 5 s", p.getGameProfile().getName());
        p.sendSystemMessage(Component.literal("[Security] Stop right there! Put it back or you are under arrest.").withStyle(ChatFormatting.RED));
        ARREST.put(p.getUUID(), now + 100);
    }

    // ------------------------------------------------------------------ death
    static void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel sl)) return;
        try { standingLoss(p, sl, e.getSource()); } catch (Throwable t) { IndComplex.LOG.warn("rules: standing loss failed", t); }
        int stars = Wanted.level(p);
        Wanted.clear(p); Alarms.forget(p);
        UUID id = p.getUUID();
        IndComplex.LOG.info("rules: {} died (stars {}, lethal {}): heat wiped, grudges forgotten", p.getGameProfile().getName(), stars, lethal(p));
        LETHAL.remove(id); ARREST.remove(id); WARNED.remove(id);
        forgive(p);
    }

    /** Guards, soldiers, police and gunboats forget this player: no targets, no grudges. */
    static void forgive(ServerPlayer p) {
        UUID id = p.getUUID();
        int[] n = {0};
        for (ServerLevel l : p.server.getAllLevels()) {
            for (Entity en : l.getAllEntities()) if (en instanceof SecurityGuard g) { g.forgive(id); n[0]++; }
            for (Mob m : l.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(128), m -> m.getTarget() == p)) { m.setTarget(null); m.getNavigation().stop(); m.setAggressive(false); n[0]++; }
        }
        IndComplex.LOG.info("rules: forgave {} by {} guards/mobs", p.getGameProfile().getName(), n[0]);
        clearMap("net.indcomplex.factions.Factions", "PROVOKED", id);
        clearMap("net.indcomplex.military.Mil", "PROVOKED", id);
        clearMap("net.indcomplex.naval.NavalWar", "PROVOKED", id);
    }

    private static void clearMap(String cls, String field, UUID id) {
        try {
            Field f = Class.forName(cls).getDeclaredField(field);
            f.setAccessible(true);
            Object o = f.get(null);
            if (!(o instanceof Map<?, ?> m)) return;
            m.keySet().removeIf(k -> k instanceof UUID u ? u.equals(id) : k.toString().startsWith(id.toString()));
        } catch (Throwable t) { IndComplex.LOG.debug("rules: could not clear {}.{}", cls, field); }
    }

    // crimeguards: only a nation's own soldiers or police cost standing. Gang members, company and hired guards, animals, monsters, vehicles and sentries do not.
    public static void standingLoss(ServerPlayer p, ServerLevel sl, DamageSource src) {
        int loss = RulesConfig.deathLoss();
        Entity k = src.getEntity();
        if (loss <= 0 || k == null || k instanceof Player) return;
        if (inSpawnArea(sl, p.blockPosition())) { IndComplex.LOG.info("rules: {} died at spawn to {}: no standing loss", p.getGameProfile().getName(), k.getType().getDescriptionId()); return; }
        String nation = null, by = "soldiers";
        if (k instanceof net.indcomplex.factions.Soldier s) { if (!net.indcomplex.underworld.Gang.is(s)) nation = s.nation(); }
        else if (k instanceof net.indcomplex.law.PoliceOfficer || k instanceof net.indcomplex.law.PoliceCar || k instanceof net.indcomplex.law.PoliceHeli || k.getTags().contains("indc_police")) {
            nation = Hooks.nationAt.at(sl, p.blockPosition());
            by = "police";
        }
        if (nation == null || nation.isEmpty()) return;
        var n = net.indcomplex.factions.Nation.get(nation);
        if (n == null) return;
        int before = Hooks.standing.get(p, nation);
        Hooks.addStanding.add(p, nation, -loss, "you died");
        int floor = net.indcomplex.factions.FactionConfig.HOSTILE_BELOW.get() + 1;   // sinking to "enemy" would make them shoot again at once: the loss stops one step above
        int mid = Hooks.standing.get(p, nation);
        if (mid < floor) Hooks.addStanding.add(p, nation, floor - mid, "forgiven");
        IndComplex.LOG.info("rules: {} died to {} people/land: standing {} -> {} (loss {}, floor {})", p.getGameProfile().getName(), nation, before, Hooks.standing.get(p, nation), loss, floor);
        p.sendSystemMessage(Component.literal("[Standing] " + n.name() + " " + by + " killed you. Your standing with them drops by " + loss + ".").withStyle(ChatFormatting.RED));
    }

    static void onRespawn(ServerPlayer p) {
        Wanted.clear(p); Alarms.forget(p);
        int ticks = RulesConfig.protectTicks();
        if (ticks > 0) {
            SPARED.put(p.getUUID(), p.level().getGameTime() + ticks);
            IndComplex.LOG.info("rules: {} respawned, protected for {} s, tablet={}, wanted={}", p.getGameProfile().getName(), ticks / 20, hasTablet(p), net.indcomplex.security.Wanted.level(p));
            p.sendSystemMessage(Component.literal("[Respawn] You are off the radar for " + ticks / 20 + " seconds. Guards, police and soldiers have forgotten you. Attacking ends it.").withStyle(ChatFormatting.GREEN));
        }
        giveTablet(p, true);
        IndComplex.LOG.info("rules: tablet in inventory after respawn: {}", hasTablet(p));
    }

    // ------------------------------------------------------------------ tablet
    static boolean hasTablet(ServerPlayer p) {
        var item = Economy.TABLET.get();
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) return true;
        return false;
    }
    static void giveTablet(ServerPlayer p, boolean say) {
        if (Economy.TABLET == null || hasTablet(p)) return;
        ItemStack t = new ItemStack(Economy.TABLET.get());
        if (!p.getInventory().add(t)) p.drop(t, false);
        if (say) p.sendSystemMessage(Component.literal("[Tablet] Your Tablet is back in your inventory.").withStyle(ChatFormatting.AQUA));
    }
    /** The Tablet never drops on death (one new one comes with the respawn), so nobody can pick up a second. */
    static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer) || Economy.TABLET == null) return;
        var item = Economy.TABLET.get();
        e.getDrops().removeIf(d -> d.getItem().is(item));
    }

    // ------------------------------------------------------------------ protection from attackers
    static void onDamage(LivingIncomingDamageEvent e) {
        LivingEntity v = e.getEntity();
        Entity src = e.getSource().getEntity();
        if (v instanceof ServerPlayer p && isSpared(p)) {
            var ds = e.getSource(); Entity direct = ds.getDirectEntity();
            boolean env = ds.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) || ds.is(net.minecraft.tags.DamageTypeTags.IS_FALL) || ds.is(net.minecraft.tags.DamageTypeTags.IS_DROWNING)
                    || ds.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) && src == null && direct == null;
            boolean byPlayer = src instanceof Player || direct instanceof Player;
            boolean guardSentry = net.indcomplex.sentry.Sentry.guardShotNow(v);
            if (!env && !byPlayer && !guardSentry) { e.setCanceled(true); return; }
        }
        if (src instanceof ServerPlayer a && v != a && SPARED.containsKey(a.getUUID())) SPARED.remove(a.getUUID());
    }

    static void onTarget(LivingChangeTargetEvent e) {
        if (e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && isSpared(p)) e.setCanceled(true);
    }

    static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        long now = p.level().getGameTime();
        if (p.tickCount == 60) giveTablet(p, true);   // login: after the starter kit had its turn, so a new player never gets two
        if (p.tickCount % 10 != 5) return;
        Long a = ARREST.get(p.getUUID());
        if (a != null && now >= a) {
            ARREST.remove(p.getUUID());
            if (p.isAlive() && !p.isCreative() && !p.isSpectator() && inSpawnArea(p.level(), p.blockPosition()) && !net.indcomplex.law.Arrest.isJailed(p)) {
                SecurityGuard near = null;
                for (SecurityGuard g : p.level().getEntitiesOfClass(SecurityGuard.class, p.getBoundingBox().inflate(30))) if (g.getOwnerId() == null && !net.indcomplex.underworld.Gang.is(g)) { near = g; break; }
                IndComplex.LOG.info("rules: arrest attempt on {} (guard near: {})", p.getGameProfile().getName(), near != null);
                if (near != null) { try { net.indcomplex.law.Arrest.bust(p, near); } catch (Throwable t) { IndComplex.LOG.warn("rules: arrest failed", t); } }
                else p.sendSystemMessage(Component.literal("[Security] You got away this time.").withStyle(ChatFormatting.GRAY));
            }
        }
        if (SPARED.containsKey(p.getUUID()) && !isSpared(p)) {
            SPARED.remove(p.getUUID());
            p.displayClientMessage(Component.literal("Respawn protection over."), true);
        }
    }
}
