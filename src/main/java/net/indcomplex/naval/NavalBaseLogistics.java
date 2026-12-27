/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Sides;
import net.indcomplex.military.Mil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;

/**
 * 043: Live Naval Base Logistics — Munitions Depot & Repair Pier staffed by NPC Naval Logistics Sailors.
 *
 * - Automatically restocks & repairs friendly country NPC warships pulling into range of any Naval Base or Patrol Station.
 * - Restocks & repairs Player warships and entire fleets docked near the pier for a fair cost, with standing-based
 *   discounts for allied nations and strict refusal for hostile nations ($0 charged).
 */
public final class NavalBaseLogistics {
    private NavalBaseLogistics() {}

    public static final int SERVICE_RADIUS = 175;
    private static final long HULL_RATE_PER_HP = 65L;
    private static final long DC_REFIT_FEE = 2500L;
    private static final long FALLBACK_ROUND_PRICE = 600L;

    public record ServiceResult(boolean ok, boolean refusedHostile, int shipsServiced, long costCharged, double priceMultiplier, String message) {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(NavalBaseLogistics::onTick);
        NeoForge.EVENT_BUS.addListener(NavalBaseLogistics::onInteract);
    }

    /** True if the naval base's nation refuses logistics service to this player due to hostility/war/sanctions. */
    public static boolean isHostile(ServerPlayer player, String nation) {
        if (player == null || nation == null || nation.isEmpty()) return false;
        if (NavalWar.hostileTo(player, nation, player.serverLevel().getGameTime())) return true;
        if (Mil.hostile(player, nation)) return true;
        if (Sides.stage(player.server, player.getUUID(), nation) >= Sides.PORTS) return true;
        return Hooks.standing.get(player, nation) <= -40;
    }

    /** Standing-based pricing multiplier (Allied 30% off, Friendly 15% off, Neutral 100%, Cool +20%). */
    public static double priceMultiplier(ServerPlayer player, String nation) {
        int st = Hooks.standing.get(player, nation);
        if (st >= 50) return 0.70;
        if (st >= 15) return 0.85;
        if (st >= -15) return 1.00;
        return 1.20;
    }

    /** Automatically repairs and restocks friendly NPC warships within range of any loaded naval base pier. */
    private static void onTick(ServerTickEvent.Post ev) {
        if (ev.getServer().getTickCount() % 40 != 19) return;
        ServerLevel ow = ev.getServer().overworld();
        for (NavalBases.Site site : NavalBases.allSites(ow)) {
            if (!ChunkGate.has(ow, site.pierPos())) continue;
            AABB box = new AABB(site.pierPos()).inflate(SERVICE_RADIUS, 40, SERVICE_RADIUS);
            List<WarShip> ships = ow.getEntitiesOfClass(WarShip.class, box, ws -> ws.isAlive() && !ws.sinking() && !ws.playerShip());
            for (WarShip ws : ships) {
                serviceNpcWarship(ow, ws, site);
            }
        }
    }

    /** Restocks & repairs a single friendly NPC warship at {@code site}. Returns true if any repair or rearm was applied. */
    public static boolean serviceNpcWarship(ServerLevel lv, WarShip ship, NavalBases.Site site) {
        if (ship == null || ship.sinking() || ship.playerShip() || site == null) return false;
        String f = ship.faction();
        if (f == null || f.isEmpty() || ShipOps.ours(f)) return false;
        boolean friendly = site.nation().equals(f);
        if (!friendly) {
            int myBloc = Sides.bloc(site.nation()), theirBloc = Sides.bloc(f);
            friendly = myBloc != 0 && myBloc == theirBloc;
        }
        if (!friendly) return false;

        boolean changed = false;
        if (ship.health() < ship.maxHealth()) {
            ship.setHealth(ship.maxHealth());
            changed = true;
        }
        int targetMissiles = ShipMissiles.stock(ship.cls());
        if (ship.missiles() < targetMissiles) {
            ship.setMissiles(targetMissiles);
            changed = true;
        }
        if (changed) {
            lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, ship.getX(), ship.getY() + 3.0, ship.getZ(), 8, 2.0, 1.0, 2.0, 0.02);
        }
        return changed;
    }

    /** Right-clicking an NPC Naval Logistics Sailor services the player's docked warship / entire fleet. */
    private static void onInteract(PlayerInteractEvent.EntityInteract ev) {
        if (ev.getHand() != InteractionHand.MAIN_HAND || !(ev.getEntity() instanceof ServerPlayer sp)) return;
        Entity target = ev.getTarget();
        if (!target.getTags().contains(NavalBaseBuilder.LOGISTICS_TAG)) return;
        String siteId = null;
        for (String tag : target.getTags()) {
            if (tag.startsWith("indc_nb:")) { siteId = tag.substring(8); break; }
        }
        NavalBases.Site site = siteId != null ? NavalBases.byId(sp.serverLevel(), siteId) : NavalBases.nearest(sp.serverLevel(), target.blockPosition(), 120);
        servicePlayerFleet(sp, site);
        ev.setCancellationResult(InteractionResult.SUCCESS);
        ev.setCanceled(true);
    }

    /**
     * Repairs and restocks ALL player-owned (or company-shared) warships & FleetShips docked near {@code explicitSite}
     * (or the nearest Naval Base within {@link #SERVICE_RADIUS} blocks).
     */
    public static ServiceResult servicePlayerFleet(ServerPlayer player, NavalBases.Site explicitSite) {
        ServerLevel lv = player.serverLevel();
        NavalBases.Site site = explicitSite != null ? explicitSite : NavalBases.nearest(lv, player.blockPosition(), SERVICE_RADIUS + 40);
        if (site == null) {
            String msg = "[Naval Logistics] Move within " + SERVICE_RADIUS + " blocks of a Naval Base or Patrol Station pier to refit & restock.";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.GRAY));
            return new ServiceResult(false, false, 0, 0, 1.0, msg);
        }

        if (isHostile(player, site.nation())) {
            String msg = "[Naval Logistics - " + site.name() + "] Service REFUSED! " + site.nation() + " considers you hostile. Depart our waters immediately!";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            lv.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0f, 0.9f);
            return new ServiceResult(false, true, 0, 0, 0.0, msg);
        }

        BlockPos anchor = site.pierPos();
        AABB box = new AABB(anchor).inflate(SERVICE_RADIUS, 48, SERVICE_RADIUS);
        List<WarShip> fleet = lv.getEntitiesOfClass(WarShip.class, box,
                ws -> ws.isAlive() && !ws.sinking() && ws.playerShip() && NavyRules.allowed(ws, player));
        if (fleet.isEmpty()) {
            String msg = "[Naval Logistics - " + site.name() + "] No friendly player warships detected within " + SERVICE_RADIUS + " blocks of the repair pier.";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
            return new ServiceResult(false, false, 0, 0, priceMultiplier(player, site.nation()), msg);
        }

        double mult = priceMultiplier(player, site.nation());
        long rawCost = 0;
        int needCount = 0;
        for (WarShip ws : fleet) {
            long c = estimateShipCost(lv, ws);
            if (c > 0) {
                rawCost += c;
                needCount++;
            }
        }
        if (needCount == 0) {
            String msg = "[Naval Logistics - " + site.name() + "] All " + fleet.size() + " vessel(s) in your fleet are already at 100% hull and full munitions.";
            player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.GREEN));
            return new ServiceResult(true, false, fleet.size(), 0, mult, msg);
        }

        long finalCost = Math.max(100L, Math.round(rawCost * mult));
        boolean free = player.getAbilities().instabuild;
        if (!free) {
            Account paid = Account.charge(player, finalCost, "Naval base fleet refit & rearm: " + site.name());
            if (paid == null) {
                String msg = "[Naval Logistics - " + site.name() + "] Fleet refit & munitions restock for " + needCount
                        + " ship(s) costs " + FreightJobs.money(finalCost) + " (" + Business.payerName(player) + "). Insufficient funds.";
                player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
                return new ServiceResult(false, false, 0, 0, mult, msg);
            }
        }

        // Apply full repair & full munitions restock across every ship in the player's docked fleet
        for (WarShip ws : fleet) {
            applyFullService(ws);
            lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, ws.getX(), ws.getY() + 3.0, ws.getZ(), 14, 2.5, 1.2, 2.5, 0.04);
        }
        lv.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8f, 1.15f);

        String discountNote = mult < 0.99 ? " (" + Math.round((1.0 - mult) * 100) + "% ally standing discount)"
                : mult > 1.01 ? " (+" + Math.round((mult - 1.0) * 100) + "% cool standing surcharge)" : "";
        long charged = free ? 0L : finalCost;
        String msg = "[Naval Logistics - " + site.name() + "] Serviced " + needCount + " warship(s): 100% hull repaired, damage control restored, and full munitions loaded for "
                + FreightJobs.money(charged) + discountNote + ".";
        player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.GREEN));
        return new ServiceResult(true, false, needCount, charged, mult, msg);
    }

    /** Estimates raw (pre-discount) repair + munitions restock cost for a single WarShip or FleetShip. */
    public static long estimateShipCost(ServerLevel lv, WarShip ws) {
        long cost = 0;
        float missingHp = Math.max(0f, ws.maxHealth() - ws.health());
        if (missingHp > 0.1f) cost += (long) Math.ceil(missingHp) * HULL_RATE_PER_HP;

        if (ws instanceof FleetShip fs) {
            if (fs.burning() || fs.ops.dc.totalFire() > 0 || fs.ops.dc.engineFactor() < 0.99 || fs.ops.dc.steerFactor() < 0.99) {
                cost += DC_REFIT_FEE;
            }
            for (int w = 0; w < ShipOps.WEAPONS; w++) {
                int room = fs.ops.room(w);
                if (room <= 0) continue;
                long each = ShipOps.price(lv, w);
                if (each <= 0) each = FALLBACK_ROUND_PRICE;
                cost += each * room;
            }
        } else {
            int maxM = ShipMissiles.tubes(ws.cls());
            int needM = Math.max(0, maxM - ws.missiles());
            if (needM > 0) {
                long each = ShipOps.price(lv, ShipOps.ASM);
                if (each <= 0) each = 4500L;
                cost += each * needM;
            }
        }
        return cost;
    }

    private static void applyFullService(WarShip ws) {
        ws.setHealth(ws.maxHealth());
        if (ws instanceof FleetShip fs) {
            fs.ops.fire = 0;
            fs.fires(0);
            fs.ops.dc.dockRestore();
            fs.ops.hangar.dockRestore();
            for (int w = 0; w < ShipOps.WEAPONS; w++) {
                int room = fs.ops.room(w);
                if (room > 0) fs.ops.add(w, room);
            }
        } else {
            ws.setMissiles(ShipMissiles.tubes(ws.cls()));
        }
    }
}
