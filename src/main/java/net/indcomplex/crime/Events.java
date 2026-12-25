/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import net.indcomplex.core.Hooks;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.Protection;
import net.indcomplex.security.Loot;
import net.indcomplex.townlife.Builder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * Server-wide crime events: about one per 20-40 minutes of play, never two at once, never within 150 blocks of a player who just died,
 * never on a claimed lot. Insurgent ambush, roadside checkpoint, syndicate jewelry robbery, shop shakedown, smuggling drop.
 * Each cleans itself up after a few minutes. Stop it for a reward and standing, join in for loot, or ignore it.
 */
public final class Events {
    private Events() {}
    static final class Ev {
        int id; String kind; BlockPos centre; long start, end; ServerLevel lv; String label = "";
        final List<UUID> actors = new ArrayList<>(); final List<UUID> extras = new ArrayList<>(); boolean driven, onFoot, escaped; net.minecraft.world.phys.Vec3 truckAt;
        final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        int killed; boolean rewarded; long rewardAt; BlockPos flee; final List<ItemStack> loot = new ArrayList<>();
        final Set<UUID> fighters = new HashSet<>();
    }
    static Ev active;
    /** self-test: stand-in players (fake players are not in level.players()) */
    static List<ServerPlayer> testPlayers = null;
    static List<ServerPlayer> audience(ServerLevel lv) { List<ServerPlayer> l = new ArrayList<>(lv.players()); if (testPlayers != null) l.addAll(testPlayers); return l; }
    static int nextId = 1;
    static long nextAt = -1;
    static long lastGt;
    static final Map<UUID, long[]> DEATHS = new HashMap<>();   // player -> {x, z, gameTime}

    public static boolean isActive(int id) { return active != null && active.id == id; }
    public static String status() {
        if (active == null) return "no crime event running" + (nextAt > 0 ? "; next one in about " + Math.max(0, (nextAt - lastGt) / 1200) + " min" : "");
        return "#" + active.id + " " + active.kind + " at " + active.centre.toShortString() + ", " + Math.max(0, (active.end - lastGt) / 20) + " s left, " + active.killed + "/" + active.actors.size() + " down";
    }
    public static void died(ServerPlayer p) { DEATHS.put(p.getUUID(), new long[]{p.getBlockX(), p.getBlockZ(), p.level().getGameTime()}); }

    static void tick(MinecraftServer s) {
        ServerLevel ow = s.overworld();
        long gt = ow.getGameTime();
        lastGt = gt;
        if (active != null) { run(s, gt); return; }
        if (!CrimeConfig.events() || ow.players().isEmpty()) return;
        if (nextAt < 0) { nextAt = gt + 1200L * (CrimeConfig.minMin() / 2 + ow.random.nextInt(Math.max(1, CrimeConfig.minMin() / 2))); return; }
        if (gt < nextAt) return;
        if (start(s, null)) nextAt = gt + 1200L * (CrimeConfig.minMin() + ow.random.nextInt(Math.max(1, CrimeConfig.maxMin() - CrimeConfig.minMin() + 1)));
        else nextAt = gt + 1200;
    }

    /** forced = a kind from /crime event, or null for a random one. */
    public static boolean start(MinecraftServer s, String forced) {
        if (active != null) return false;
        ServerLevel ow = s.overworld();
        List<ServerPlayer> ps = audience(ow);
        ps.removeIf(p -> p.isSpectator() || !p.isAlive());
        if (ps.isEmpty()) return false;
        Collections.shuffle(ps, new Random(ow.getGameTime()));
        for (ServerPlayer p : ps) {
            String kind = forced != null ? forced : pickKind(ow, p);
            Ev e = new Ev(); e.lv = ow; e.kind = kind; e.id = nextId; e.start = ow.getGameTime(); e.end = e.start + CrimeConfig.cleanupTicks();
            boolean ok;
            try {
                ok = switch (kind) {
                    case "ambush" -> ambush(e, p); case "checkpoint" -> checkpoint(e, p); case "robbery" -> robbery(e, p, true);
                    case "shakedown" -> robbery(e, p, false); case "smuggle" -> smuggle(e, p); default -> false;
                };
            } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("crime: event {} failed", kind, ex); ok = false; }
            if (ok && (kind.equals("ambush") || kind.equals("checkpoint") || kind.equals("smuggle"))
                    && net.indcomplex.underworld.KeepOut.near(ow, e.centre.getX(), e.centre.getZ(), 8)) ok = false;   // not at a player's gate
            if (!ok) { cleanup(e); continue; }
            nextId++;
            active = e;
            announce(ow, e);
            net.indcomplex.IndComplex.LOG.info("crime: event #{} {} at {} ({} actors)", e.id, kind, e.centre.toShortString(), e.actors.size());
            return true;
        }
        return false;
    }

    static String pickKind(ServerLevel lv, ServerPlayer p) {
        boolean desert = Camp.desert(lv, p.blockPosition());
        double r = lv.random.nextDouble();
        if (desert) return r < 0.4 ? "ambush" : r < 0.65 ? "checkpoint" : r < 0.8 ? "smuggle" : r < 0.92 ? "robbery" : "shakedown";
        return r < 0.12 ? "ambush" : r < 0.22 ? "checkpoint" : r < 0.45 ? "smuggle" : r < 0.75 ? "robbery" : "shakedown";
    }
    static String nation(ServerLevel lv, BlockPos p) { try { return Hooks.nationAt.at(lv, p); } catch (Exception e) { return null; } }

    static void announce(ServerLevel ow, Ev e) {
        Hooks.postNews.post(ow, "crime", Component.literal(e.label), e.centre);
        for (ServerPlayer p : ow.players()) {
            double d = Math.sqrt(p.blockPosition().distSqr(e.centre));
            if (d > 450) continue;
            p.sendSystemMessage(Component.literal("CRIME ALERT: " + e.label + " (" + (int) d + " m " + compass(e.centre.getX() - p.getX(), e.centre.getZ() - p.getZ()) + ", at " + e.centre.getX() + " " + e.centre.getZ() + "). Stop them for a reward, or stay clear.").withStyle(ChatFormatting.GOLD));
        }
    }
    static String compass(double dx, double dz) {
        double a = Math.toDegrees(Math.atan2(dz, dx));
        String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        return n[Math.floorMod((int) Math.round(a / 45.0), 8)];
    }

    static boolean nearDeath(BlockPos c, long gt) {
        for (long[] d : DEATHS.values()) if (gt - d[2] < 6000 && Math.hypot(c.getX() - d[0], c.getZ() - d[1]) < 150) return true;
        return false;
    }
    /** A flat, loaded, unclaimed spot minD..maxD blocks from the player. */
    static BlockPos spot(ServerLevel lv, ServerPlayer pl, int minD, int maxD) {
        Random r = new Random(lv.getGameTime() * 31 + pl.getUUID().hashCode());
        PropertyData pd = PropertyData.get(lv);
        for (int i = 0; i < 24; i++) {
            double a = r.nextDouble() * Math.PI * 2; int d = minD + r.nextInt(Math.max(1, maxD - minD));
            int x = pl.getBlockX() + (int) (Math.cos(a) * d), z = pl.getBlockZ() + (int) (Math.sin(a) * d);
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
            int g = Builder.ground(lv, x, z);
            if (g == Integer.MIN_VALUE) continue;
            BlockPos c = new BlockPos(x, g + 1, z);
            if (Protection.protectedPos(pd, c) || Hooks.protectedArea.is(lv, c) || nearDeath(c, lv.getGameTime())) continue;
            boolean flat = true;
            for (int dx = -3; dx <= 3 && flat; dx += 3) for (int dz = -3; dz <= 3; dz += 3) { int h = Builder.ground(lv, x + dx, z + dz); if (h == Integer.MIN_VALUE || Math.abs(h - g) > 2) { flat = false; break; } }
            if (flat) return c;
        }
        return null;
    }
    static Insurgent spawn(Ev e, String faction, String role, BlockPos near, int spread, boolean aggro) {
        ServerLevel lv = e.lv; Random r = new Random(lv.random.nextLong());
        for (int t = 0; t < 8; t++) {
            int x = near.getX() + r.nextInt(spread * 2 + 1) - spread, z = near.getZ() + r.nextInt(spread * 2 + 1) - spread;
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
            int g = Builder.ground(lv, x, z);
            if (g == Integer.MIN_VALUE) continue;
            Insurgent i = CrimeEntities.INSURGENT.get().create(lv);
            if (i == null) return null;
            i.moveTo(x + 0.5, g + 1, z + 0.5, r.nextFloat() * 360f, 0);
            i.eventId = e.id; i.aggroAll = aggro;
            i.setup(faction, role, new BlockPos(x, g + 1, z));
            i.finalizeSpawn(lv, lv.getCurrentDifficultyAt(i.blockPosition()), MobSpawnType.EVENT, null);
            lv.addFreshEntity(i);
            e.actors.add(i.getUUID());
            return i;
        }
        return null;
    }
    static void put(Ev e, BlockPos p, BlockState s) {
        BlockState old = e.lv.getBlockState(p);
        if (!old.isAir() && !old.canBeReplaced()) return;
        e.blocks.put(p, s); e.lv.setBlock(p, s, 3);
    }

    static boolean ambush(Ev e, ServerPlayer p) {
        BlockPos c = spot(e.lv, p, 60, 110); if (c == null) return false;
        e.centre = c;
        for (int i = 0; i < 4; i++) spawn(e, Insurgent.DUST, "raider", c, 5, true);
        String nat = nation(e.lv, c);
        e.label = "The Dust Reckoning is raiding the road" + (nat != null ? " in " + pretty(nat) : "");
        if (e.actors.size() < 3) return false;
        put(e, c, Blocks.CHEST.defaultBlockState());
        if (e.lv.getBlockEntity(c) instanceof ChestBlockEntity ch) { int k = 0; for (ItemStack s : Loot.cargo(e.lv.random)) if (k < 20) ch.setItem(k++, s); ch.setItem(26, net.indcomplex.security.SecItems.cash(500 + e.lv.random.nextInt(900))); }
        return true;
    }
    static boolean checkpoint(Ev e, ServerPlayer p) {
        BlockPos c = spot(e.lv, p, 60, 110); if (c == null) return false;
        BlockPos road = null; try { road = Hooks.roadAhead.find(e.lv, p.blockPosition(), p.getYRot(), 80); } catch (Exception ignored) { }
        if (road != null && net.indcomplex.core.ChunkGate.hasChunk(e.lv, road.getX() >> 4, road.getZ() >> 4) && !Protection.protectedPos(PropertyData.get(e.lv), road)) {
            int g = Builder.ground(e.lv, road.getX(), road.getZ()); if (g != Integer.MIN_VALUE) c = new BlockPos(road.getX(), g + 1, road.getZ());
        }
        e.centre = c;
        for (int dx = -4; dx <= 4; dx++) { if (dx >= -1 && dx <= 1) continue; put(e, c.offset(dx, 0, 0), Blocks.SANDSTONE_WALL.defaultBlockState()); }
        put(e, c.offset(-4, 1, 0), Blocks.LANTERN.defaultBlockState()); put(e, c.offset(4, 1, 0), Blocks.LANTERN.defaultBlockState());
        put(e, c.offset(-3, 0, 1), Blocks.BARREL.defaultBlockState()); put(e, c.offset(3, 0, 1), Blocks.BARREL.defaultBlockState());
        spawn(e, Insurgent.DUST, "toll", c.offset(0, 0, 2), 1, false);
        spawn(e, Insurgent.DUST, "toll", c.offset(1, 0, 2), 1, false);
        spawn(e, Insurgent.DUST, "raider", c.offset(0, 0, -2), 3, false);
        spawn(e, Insurgent.DUST, "raider", c.offset(0, 0, -3), 3, false);
        e.label = "Insurgents set up a toll checkpoint on the road ($200 to pass)";
        return e.actors.size() >= 3;
    }
    static boolean smuggle(Ev e, ServerPlayer p) {
        BlockPos c = spot(e.lv, p, 70, 120); if (c == null) return false;
        e.centre = c;
        boolean dust = Camp.desert(e.lv, c) || e.lv.random.nextBoolean();
        String fac = dust ? Insurgent.DUST : Insurgent.SYNDICATE;
        put(e, c, Blocks.BARREL.defaultBlockState()); put(e, c.offset(1, 0, 0), Blocks.CHEST.defaultBlockState()); put(e, c.offset(-1, 0, 0), Blocks.HAY_BLOCK.defaultBlockState());
        put(e, c.offset(0, 0, 1), Blocks.LANTERN.defaultBlockState());
        if (e.lv.getBlockEntity(c.offset(1, 0, 0)) instanceof ChestBlockEntity ch) {
            ch.setItem(0, Jewelry.stolen(Jewelry.GEM.get(), 2 + e.lv.random.nextInt(3))); ch.setItem(1, Jewelry.stolen(Jewelry.PHONE.get(), 3 + e.lv.random.nextInt(4)));
            ch.setItem(2, net.indcomplex.security.SecItems.cash(800 + e.lv.random.nextInt(1200))); ch.setItem(3, Jewelry.stolen(Jewelry.LAPTOP.get(), 1 + e.lv.random.nextInt(2)));
        }
        for (int i = 0; i < 3; i++) spawn(e, fac, "raider", c, 4, false);
        e.label = (dust ? "Insurgents" : "Syndicate smugglers") + " are making a contraband drop";
        return e.actors.size() >= 2;
    }
    static boolean robbery(Ev e, ServerPlayer p, boolean rob) {
        CrimeData d = CrimeData.get(e.lv.getServer());
        long gt = e.lv.getGameTime();
        CrimeData.Shop best = null; double bd = 1e18;
        for (CrimeData.Shop s : d.shops) {
            BlockPos f = BlockPos.of(s.front);
            if (s.type.equals("syndicate") || s.robbedUntil > gt || !net.indcomplex.core.ChunkGate.has(e.lv, f)) continue;
            double dd = f.distSqr(p.blockPosition());
            if (dd < bd && dd < 420 * 420 && !nearDeath(f, gt)) { bd = dd; best = s; }
        }
        if (best == null) { net.indcomplex.IndComplex.LOG.info("crime: robbery: no free shop near the player"); return false; }
        BlockPos f = BlockPos.of(best.front);
        e.centre = f;
        best.robbedUntil = gt + 24000; d.setDirty();
        String nm = best.type.equals("electronics") ? "electronics store" : best.type.equals("pawn") ? "pawn shop" : "jewelry store";
        if (!rob) {
            for (int i = 0; i < 3; i++) spawn(e, Insurgent.SYNDICATE, "raider", f, 3, false);
            e.label = "Syndicate thugs are shaking down a " + nm + " for protection money";
            return e.actors.size() >= 2;
        }
        for (int i = 0; i < 3; i++) spawn(e, Insurgent.SYNDICATE, "thief", f, 2, true);
        if (e.actors.size() < 2) { net.indcomplex.IndComplex.LOG.info("crime: robbery: only {} thieves could be placed at {}", e.actors.size(), f.toShortString()); return false; }
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(f.offset(-14, -2, -14), f.offset(14, 6, 14))) {
            BlockState bs = e.lv.getBlockState(q);
            if (bs.getBlock() instanceof CaseBlock && !bs.getValue(CaseBlock.BROKEN) && n < 12) { e.loot.add(CaseBlock.smash(e.lv, q.immutable(), bs, null)); n++; }
        }
        for (var ie : e.lv.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f).inflate(16))) if (Jewelry.isStolen(ie.getItem())) ie.discard();
        Hooks.alarm.raise(e.lv, f, null, 50);
        BlockPos car = f.offset(0, 0, 6);
        try {
            int g = Builder.ground(e.lv, car.getX(), car.getZ());
            if (g != Integer.MIN_VALUE) { Entity v = Hooks.spawnVehicle.spawn(e.lv, new BlockPos(car.getX(), g + 1, car.getZ()), "pickup_truck", "syndicate", false); if (v != null) e.extras.add(v.getUUID()); }
        } catch (Exception ignored) { }
        double a = e.lv.random.nextDouble() * Math.PI * 2;
        e.flee = f.offset((int) (Math.cos(a) * 70), 0, (int) (Math.sin(a) * 70));
        e.label = "Syndicate crew is robbing a " + nm + " (" + n + " cases smashed). Police are on the way";
        return true;
    }
    static String pretty(String s) { StringBuilder b = new StringBuilder(); for (String w : s.split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); return b.toString().trim(); }

    static void run(MinecraftServer s, long gt) {
        Ev e = active;
        if (gt % 20 != 3) return;
        ServerLevel lv = e.lv;
        int alive = 0;
        for (UUID u : e.actors) {
            Entity en = lv.getEntity(u);
            if (en instanceof Insurgent i && i.isAlive()) {
                alive++;
                if (e.flee != null && gt - e.start > 900 && i.role().equals("thief") && !e.escaped) {
                    Entity truck = null; for (UUID xu : e.extras) { Entity xe = lv.getEntity(xu); if (xe instanceof net.indcomplex.vehicles.VehicleBase) { truck = xe; break; } }
                    if (truck != null && !e.onFoot && i.getVehicle() == null && truck.getPassengers().size() < 3) {   // every thief that fits climbs in, the first one drives off
                        i.clearRestriction();
                        if (i.startRiding(truck, true) && !e.driven) { e.driven = true; e.truckAt = truck.position(); ((net.indcomplex.vehicles.VehicleBase) truck).startPatrol(net.minecraft.world.phys.Vec3.atCenterOf(e.flee)); }
                    }
                    if (truck == null) e.onFoot = true;
                    // the truck has no path (hasn't moved 6 blocks 40 s after boarding) or thieves still at the shop after 60 s: dismount and run
                    if (e.driven && !e.onFoot && gt - e.start > 1700 && truck != null && e.truckAt != null && truck.position().distanceToSqr(e.truckAt) < 36) { e.onFoot = true; i.stopRiding(); }
                    if (i.getVehicle() == null && i.getTarget() == null && (e.onFoot || gt - e.start > 1200)) { i.clearRestriction(); i.getNavigation().moveTo(e.flee.getX(), e.flee.getY(), e.flee.getZ(), 1.25); }
                }
            }
        }
        // the crew gets away if nobody is near them 2 minutes after the robbery began: the event ends cleanly
        if (e.flee != null && !e.rewarded && alive > 0 && gt - e.start > 2400 && !e.escaped) {
            boolean watched = false;
            for (UUID u : e.actors) { Entity en = lv.getEntity(u); if (en != null) for (ServerPlayer p : lv.players()) if (p.distanceToSqr(en) < 24 * 24) watched = true; }
            if (!watched) {
                e.escaped = true;
                Hooks.postNews.post(lv, "crime", Component.literal("The crew got away: " + e.label.split("\\(")[0].trim()), e.centre);
                net.indcomplex.IndComplex.LOG.info("crime: event #{} crew escaped", e.id);
                cleanup(e); active = null; return;
            }
        }
        if (!e.rewarded && alive == 0 && !e.actors.isEmpty() && e.killed > 0) {
            e.rewarded = true; e.rewardAt = gt;
            long pay = 1200 + 300L * e.actors.size();
            for (ServerPlayer p : audience(lv)) {
                if (!e.fighters.contains(p.getUUID())) continue;
                net.indcomplex.IndComplex.LOG.info("crime: event #{} reward ${} to {}, no standing: the crooks are a gang, not a nation)", e.id, pay, p.getName().getString());   // crimeguards
                Hooks.deposit.deposit(p, pay, "Crime bounty");
                p.sendSystemMessage(Component.literal("Crime stopped. Bounty $" + String.format("%,d", pay) + ".").withStyle(ChatFormatting.GREEN));
            }
            Hooks.postNews.post(lv, "crime", Component.literal("Crime stopped: " + e.label.split("\\(")[0].trim()), e.centre);
        }
        if (gt >= e.end || (e.rewarded && gt - e.rewardAt > 1200)) { cleanup(e); active = null; }
    }

    static void cleanup(Ev e) {
        ServerLevel lv = e.lv;
        for (UUID u : e.actors) { Entity en = lv.getEntity(u); if (en != null) en.discard(); }
        for (UUID u : e.extras) { Entity en = lv.getEntity(u); if (en != null) en.discard(); }
        for (var en : e.blocks.entrySet()) {
            BlockPos p = en.getKey();
            if (net.indcomplex.core.ChunkGate.has(lv, p) && lv.getBlockState(p).getBlock() == en.getValue().getBlock()) { lv.removeBlockEntity(p); lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3); }
        }
        e.blocks.clear();
        net.indcomplex.IndComplex.LOG.info("crime: event #{} cleaned up", e.id);
    }

    /** A player killed one of the crooks. */
    static void killed(ServerLevel lv, Insurgent i, ServerPlayer p) {
        Ev e = active;
        if (e != null && i.eventId == e.id) {
            e.killed++; e.fighters.add(p.getUUID());
            if (i.role().equals("thief") && !e.loot.isEmpty()) i.spawnAtLocation(e.loot.remove(0));
        }
        Hooks.deposit.deposit(p, 100, "Crook bounty");
    }
    static void helped(Insurgent i, ServerPlayer p) { if (active != null && i.eventId == active.id) active.fighters.add(p.getUUID()); }
}
