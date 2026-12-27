/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.naval.NavalWar;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class Battles {
    private Battles() {}

    static final class Battle {
        final UUID owner; final ServerLevel level; final boolean sea; final long start;
        final Map<UUID, String> units = new LinkedHashMap<>(), down = new HashMap<>();
        long away; int spawned; boolean over; Vec3 origin;
        Battle(UUID owner, ServerLevel level, boolean sea, long start) { this.owner = owner; this.level = level; this.sea = sea; this.start = start; }
    }
    private static final Map<UUID, Battle> ALL = new HashMap<>();
    private static final Random RNG = new Random();
    static final int LIMIT = 6 * Threat.MINUTE, SEEK_GAP = 15, AUTO_GAP = 25;

    static Battle of(UUID u) { return ALL.get(u); }
    static boolean knows(Entity e) { for (Battle b : ALL.values()) if (b.units.containsKey(e.getUUID())) return true; return false; }
    static UUID ownerOf(Entity e) { for (Battle b : ALL.values()) if (b.units.containsKey(e.getUUID())) return b.owner; return null; }
    static boolean near(ServerLevel lv, Vec3 at) {
        for (Battle b : ALL.values()) {
            if (b.level != lv) continue;
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(b.owner);
            if (p != null && p.position().distanceToSqr(at) < 500 * 500) return true;
            if (b.origin != null && b.origin.distanceToSqr(at) < 500 * 500) return true;
            for (UUID id : b.units.keySet()) {
                Entity e = lv.getEntity(id);
                if (e != null && e.position().distanceToSqr(at) < 250 * 250) return true;
            }
        }
        return false;
    }
    /** Used by CampaignCheck to verify sea/air battle explosion protection without spawning real ships. */
    static void registerTestBattle(UUID owner, ServerLevel lv, Vec3 origin) {
        Battle b = new Battle(owner, lv, true, lv.getGameTime());
        b.origin = origin;
        ALL.put(owner, b);
    }
    /** Units of all fights that live now, strikes included. */
    static int active() {
        int n = 0;
        for (Battle b : ALL.values()) n += b.units.size() - b.down.size();
        for (Raid r : Director.raids()) n += r.units.size() - r.down.size() + r.allies.size();
        return n;
    }

    static String cannot(ServerPlayer p) {
        if (!Campaign.attacks()) return "Attacks by countries are switched off on this server.";
        Camp c = Campaign.camp(p);
        if (c == null || !c.war()) return "You are not at war.";
        if (ALL.containsKey(p.getUUID())) return "A fight is on.";
        if (Director.raid(p.getUUID()) != null) return "Your site is under attack.";
        long wait = c.battle - Campaign.threat(p).online;
        if (wait > 0) return "They need " + (wait + Threat.MINUTE - 1) / Threat.MINUTE + " more min to gather.";
        boolean sea = p.getVehicle() instanceof WarShip;
        if (!sea && !(flying(p))) return "Take the helm of your warship, or fly your combat aircraft.";
        if ((sea ? c.ships + c.allyShips : c.planes + c.allyPlanes) <= 0) return sea ? "They have no ships left for now." : "They have no aircraft left for now.";
        return active() + 1 > WarConfig.maxUnits() ? "Too many units are fighting on this server. Try again soon." : "";
    }
    private static boolean flying(ServerPlayer p) { Entity v = p.getVehicle(); return (v instanceof Fighter || v instanceof AttackHeli) && !v.onGround(); }
    static String seek(ServerPlayer p) {
        String no = cannot(p);
        if (!no.isEmpty()) return no;
        return start(p, p.getVehicle() instanceof WarShip) ? "" : "They found no way to reach you here. Go to open water or higher.";
    }
    static void auto(ServerPlayer p, ThreatData.P t, Camp c, long now, long session) {
        if (now % (Threat.STEP * 30L) != 0 || now < c.battle + (AUTO_GAP - SEEK_GAP) * (long) Threat.MINUTE || now - session < 5L * Threat.MINUTE || t.coming != null) return;
        if (cannot(p).isEmpty()) start(p, p.getVehicle() instanceof WarShip);
    }

    static boolean start(ServerPlayer p, boolean sea) {
        Camp c = Campaign.camp(p);
        ServerLevel lv = p.serverLevel();
        if (c == null || lv != p.server.overworld()) return false;
        Battle b = new Battle(p.getUUID(), lv, sea, lv.getGameTime());
        ALL.put(p.getUUID(), b);
        int own = Assets.count(p.server, p.getUUID(), sea ? Assets.WARSHIP : Assets.AIRCRAFT);
        int n = Math.min(sea ? 3 : 4, 1 + (own >= 4 ? 1 : 0) + (Math.abs(c.score) > 30 ? 1 : 0));
        n = Math.min(n, Math.min(WarConfig.maxUnits() - active(), sea ? c.ships : c.planes));
        for (int i = 0; i < n; i++) spawn(b, p, c, c.enemy, i);
        if (!c.ally.isEmpty() && (sea ? c.allyShips : c.allyPlanes) > 0 && active() < WarConfig.maxUnits()) spawn(b, p, c, c.ally, n);
        if (b.units.isEmpty()) { ALL.remove(p.getUUID()); return false; }
        b.spawned = b.units.size();
        long now = Campaign.threat(p).online;
        c.battle = now + SEEK_GAP * (long) Threat.MINUTE; c.lastFight = now;
        WarData.get(p.server).setDirty();
        Entity one = lv.getEntity(b.units.keySet().iterator().next());
        String dir = one == null ? "" : " from the " + Director.compass(p.blockPosition(), one.blockPosition());
        Director.title(p, sea ? "ENEMY SHIPS" : "ENEMY AIRCRAFT", b.spawned + dir);
        Director.say(p, b.spawned + (sea ? " enemy ship" : " enemy aircraft") + (sea && b.spawned > 1 ? "s" : "") + dir + ". Fight, or get 500 m away.", ChatFormatting.RED);
        Director.sync(p, false);
        return true;
    }
    private static void spawn(Battle b, ServerPlayer p, Camp c, String nation, int i) {
        double base = RNG.nextDouble() * Math.PI * 2;
        for (int k = 0; k < 16; k++) {
            double a = base + k * Math.PI / 8, dist = b.sea ? 95 + RNG.nextInt(30) : 125;
            double x = p.getX() + Math.cos(a) * dist, z = p.getZ() + Math.sin(a) * dist;
            float yaw = (float) Math.toDegrees(Math.atan2(-(p.getX() - x), p.getZ() - z));
            if (!b.level.hasChunk((int) x >> 4, (int) z >> 4)) continue;
            if (b.sea) {
                String slot = i == 0 && c.sunk >= 3 ? "destroyer" : c.sunk + i >= 2 ? "frigate" : "corvette";
                WarClass cls = NavalWar.modernClass(nation, slot, b.level.random);
                if (!open(b.level, p, x, z)) continue;
                WarShip w = NavalWar.spawn(b.level, x, p.getY(), z, nation, cls, yaw);
                if (w == null) continue;
                NavalWar.provoke(p, nation, b.level.getGameTime());
                b.units.put(w.getUUID(), nation);
                return;
            }
            boolean heli = p.getVehicle() instanceof AttackHeli;
            boolean east = net.indcomplex.factions.Sides.defaultBloc(nation) < 0;
            String airframe = heli
                    ? (east ? "heli_attack_e" : "")
                    : (east ? (i == 0 && c.sunk >= 2 ? "jet_stealth_e" : i % 2 == 0 ? "jet_medium_e" : "jet_light_e")
                            : ("valemont".equals(nation) ? (i == 0 && c.sunk >= 2 ? "jet_strike_w" : "jet_light_w") : "jet_light_w"));
            net.minecraft.world.entity.EntityType<? extends VehicleBase> et = heli ? Vehicles.ATTACK_HELI.get()
                    : ("jet_stealth_e".equals(airframe) || "jet_strike_w".equals(airframe) ? Vehicles.STEALTH.get() : Vehicles.JET.get());
            VehicleBase v = et.create(b.level);
            if (v == null) return;
            if (!airframe.isEmpty()) { v.addTag("indc_air:" + airframe); v.setModelId(airframe); }
            double y = Math.max(p.getY() + 15, b.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z) + 45);
            v.moveTo(x, y, z, yaw, 0);
            v.setFaction(nation, 100 + RNG.nextInt(900));
            v.setFuel(1.0e9f); v.rearmAll(); v.addTag("indc_raider");
            b.units.put(v.getUUID(), nation);   // before adding: the join filter must know it
            if (!b.level.addFreshEntity(v)) { b.units.remove(v.getUUID()); return; }
            UUID me = p.getUUID();
            v.warOrders(p.position(), e -> e.getUUID().equals(me) && !(e instanceof ServerPlayer q && (q.isCreative() || q.isSpectator())));
            if (v instanceof Fighter f) f.launchOnPatrol();
            return;
        }
    }
    /** Water for a hull: the middle and four points around it. */
    private static boolean open(ServerLevel lv, ServerPlayer p, double x, double z) {
        for (int[] q : new int[][]{{0, 0}, {14, 0}, {-14, 0}, {0, 14}, {0, -14}}) {
            int bx = (int) x + q[0], bz = (int) z + q[1], y = lv.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) - 1;
            if (Math.abs(y - p.getY()) > 14 || !lv.getFluidState(new net.minecraft.core.BlockPos(bx, y, bz)).is(net.minecraft.tags.FluidTags.WATER)) return false;
        }
        return true;
    }

    /** From EntityLeaveLevelEvent, before the world forgets it. */
    static void left(Entity e) {
        if (e.getRemovalReason() == null || !e.getRemovalReason().shouldDestroy()) return;
        for (Battle b : ALL.values()) {
            String nation = b.units.get(e.getUUID());
            if (nation == null || b.down.containsKey(e.getUUID())) continue;
            b.down.put(e.getUUID(), nation);
            ServerPlayer p = b.level.getServer().getPlayerList().getPlayer(b.owner);
            Camp c = p == null ? null : Campaign.camp(p);
            if (c != null && c.war() && e instanceof VehicleBase v && v.health() <= 0) Campaign.shotDown(p, c, nation, b.owner.equals(v.lastAttacker()));
        }
    }
    /** An enemy unit or an attack is close enough to be the reason of a loss. */
    static boolean enemyNear(ServerPlayer p, Camp c, Entity e) {
        if (ALL.containsKey(p.getUUID())) return true;
        Raid r = Director.raid(p.getUUID());
        if (r != null && r.center != null && r.center.distSqr(e.blockPosition()) < 300 * 300) return true;
        for (Entity x : e.level().getEntities(e, e.getBoundingBox().inflate(200), x -> x instanceof WarShip w && c.against(w.faction()) || x instanceof VehicleBase v && v.isLocked() && c.against(v.faction()))) return true;
        for (var s : net.indcomplex.military.MilData.get(p.server.overworld()).sites) if (c.against(s.nation) && s.center.distSqr(e.blockPosition()) < 250 * 250) return true;
        return false;
    }

    static void tick(MinecraftServer s) {
        for (Battle b : new ArrayList<>(ALL.values())) {
            ServerPlayer p = s.getPlayerList().getPlayer(b.owner);
            long now = b.level.getGameTime();
            Camp c = p == null ? null : Campaign.camp(p);
            if (c == null || !c.war() || p.serverLevel() != b.level) { stop(b.owner); continue; }
            int alive = 0; double near = Double.MAX_VALUE;
            for (UUID id : b.units.keySet()) {
                Entity e = b.level.getEntity(id);
                if (b.down.containsKey(id)) continue;
                if (e instanceof WarShip w && w.sinking()) continue;   // counted when it has gone under
                alive++;
                if (e != null) near = Math.min(near, e.distanceTo(p));
            }
            boolean sinking = b.sea && alive == 0 && b.down.size() < b.units.size();
            if (sinking && now - b.start < LIMIT + 600) continue;
            if (alive == 0) { over(b, p, "You won the fight."); continue; }
            b.away = near > 450 || !p.isAlive() ? b.away + 10 : 0;
            if (b.away >= 200) { if (b.down.isEmpty() && p.isAlive()) Campaign.score(p, c, -2, "you broke off"); over(b, p, "The fight is over."); continue; }
            if (now - b.start >= LIMIT) { over(b, p, "They turned back."); continue; }
            if (now % 40 == 0) p.displayClientMessage(Component.literal((b.sea ? "Enemy ships: " : "Enemy aircraft: ") + alive + (near < 9999 ? ", nearest " + (int) near + " m" : "")).withStyle(ChatFormatting.YELLOW), true);
        }
    }
    private static void over(Battle b, ServerPlayer p, String why) { stop(b.owner); Director.say(p, why, ChatFormatting.GREEN); Director.sync(p, false); }
    static void stop(UUID owner) {
        Battle b = ALL.remove(owner);
        if (b == null) return;
        for (UUID id : b.units.keySet()) {
            Entity e = b.level.getEntity(id);
            if (e != null && !(e instanceof VehicleBase v && (v.isStolen() || v.getControllingPassenger() instanceof ServerPlayer))) e.discard();
            else if (e != null) e.removeTag("indc_raider");
        }
    }
    static void clear() { for (UUID u : new ArrayList<>(ALL.keySet())) stop(u); }
}
