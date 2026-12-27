/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class FleetOpsCheck {
    private FleetOpsCheck() {}
    private static final int W = 76, Z0 = -190, Z1 = 440, DEEP = 7;
    private static final UUID A = UUID.nameUUIDFromBytes("fleetops-a".getBytes());
    private static final UUID B = UUID.nameUUIDFromBytes("fleetops-b".getBytes());

    static void run(Checks.Report r) {
        ServerLevel lv = r.server.overworld();
        r.limit(4000);
        BlockPos s = lv.getSharedSpawnPos();
        BlockPos at = new BlockPos((s.getX() & ~15) + 3200, lv.getMaxBuildHeight() - 40, (s.getZ() & ~15) + 608);
        List<ChunkPos> area = new ArrayList<>();
        for (int x = (at.getX() - W - 16) >> 4; x <= (at.getX() + W + 16) >> 4; x++) {
            for (int z = (at.getZ() + Z0 - 16) >> 4; z <= (at.getZ() + Z1 + 16) >> 4; z++) area.add(new ChunkPos(x, z));
        }
        for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, true);

        r.after(80, () -> {
            try {
                pool(lv, at, false);
                runAll(r, lv, at);
            } catch (Throwable t) {
                net.indcomplex.IndComplex.LOG.error("fleetops check", t);
                r.check("no error in fleetops check", false, t);
            } finally {
                cleanup(lv, at, area);
                r.done();
            }
        });
    }

    private static void runAll(Checks.Report r, ServerLevel lv, BlockPos at) {
        double waterY = at.getY() + DEEP + 0.89;
        FleetShip ffg = FleetSale.deliver(lv, new FleetSale.Spot(at.getX() + 0.5, waterY, at.getZ() + 0.5, 0f, ""), WarClass.FFG_W, A, "");
        FleetShip ddg = FleetSale.deliver(lv, new FleetSale.Spot(at.getX() + 40.5, waterY, at.getZ() - 92.5, 0f, ""), WarClass.DDG_W, A, "");
        r.check("delivered FFG and DDG test ships", ffg != null && ddg != null);
        if (ffg == null || ddg == null) return;

        ServerPlayer p = player(lv, A, "FleetOpsA", at.above(12));
        ServerPlayer stranger = player(lv, B, "FleetOpsB", at.above(12));

        // ---------------------------------------------------------------- 0. Offline protection & NavyRules
        r.check("offline protection shields unmanned ship whose owner is offline", ffg.offlineProtected());
        float hpBefore = ffg.health();
        ffg.takeShellHit(40f, ShipOps.RAIDER, null);
        r.check("offline protected ship takes zero damage", ffg.health() == hpBefore, ffg.health() + " vs " + hpBefore);

        // Board FFG as owner A (now actively crewed -> not offline protected)
        p.startRiding(ffg);
        stranger.startRiding(ffg);
        r.check("crewed ship is no longer offline protected", !ffg.offlineProtected());

        // Stranger blocked from DC / Hangar / RHIB / Fleet commands
        ffg.ops.op(stranger, op(ShipOpsNet.DC_SEAL, 0, 0, 0, 0));
        ffg.ops.op(stranger, op(ShipOpsNet.RHIB_DEPLOY, 0, 0, 0, 0));
        r.check("NavyRules blocks stranger from DC and RHIB ops", !ffg.ops.dc.sections()[0].sealed && ffg.ops.hangar.rhibStowed == 1);
        stranger.stopRiding();

        // ---------------------------------------------------------------- 1. Damage Control
        r.check("compartment layout: FFG has 6 sections, DDG has 8 sections", ffg.ops.dc.count() == 6 && ddg.ops.dc.count() == 8,
                ffg.ops.dc.count() + "/" + ddg.ops.dc.count());
        // Physical hit at the bow damages section 0 (Bow & Gun)
        Vec3 bowWorld = DeckPhysics.world(ffg, 0, ffg.cls().deck, ffg.cls().len * 0.42);
        ffg.takeHitAt(60f, bowWorld, ShipOps.RAIDER, null);
        DamageControl.Section bowSec = ffg.ops.dc.sections()[0];
        r.check("directional hit damages Bow & Gun compartment", bowSec.integrity < 100f && ffg.health() < ffg.maxHealth(),
                "bow integrity=" + bowSec.integrity + " hp=" + ffg.health());

        // Seal bulkhead doors -> bow gun system goes offline and fire/water spread blocked
        ffg.ops.op(p, op(ShipOpsNet.DC_SEAL, 0, 0, 0, 0));
        r.check("sealing bow bulkhead disables bow gun system", bowSec.sealed && !ffg.ops.dc.systemOperational(DamageControl.Sys.GUN));
        r.check("bow weapon reports plain-English reason when sealed", ffg.ops.why(ShipOps.BOW, null).toLowerCase().contains("sealed"),
                ffg.ops.why(ShipOps.BOW, null));
        ffg.ops.op(p, op(ShipOpsNet.DC_SEAL, 0, 0, 0, 0)); // reopen

        // Fire suppression system extinguishes fire & consumes 1 charge
        bowSec.fire = 2;
        int sup0 = ffg.ops.dc.suppressCharges;
        ffg.ops.op(p, op(ShipOpsNet.DC_SUPPRESS, 0, 0, 0, 0));
        r.check("fire suppression extinguishes compartment fire and uses 1 charge",
                bowSec.fire == 0 && ffg.ops.dc.suppressCharges == sup0 - 1, "fire=" + bowSec.fire + " charges=" + ffg.ops.dc.suppressCharges);

        // Field repair at sea patches breach & restores integrity up to 60% using repair supplies
        bowSec.integrity = 20f;
        bowSec.breach = 40f;
        ffg.setHealth(ffg.maxHealth() * 0.35f);
        int kits0 = ffg.ops.dc.repairSupplies;
        ffg.ops.op(p, op(ShipOpsNet.DC_REPAIR, 0, 0, 0, 0));
        for (int i = 0; i < 400; i++) tick(ffg);
        r.check("field repair patches breach and restores integrity up to 60% cap using kits",
                bowSec.breach < 1f && bowSec.integrity >= 59.5f && bowSec.integrity <= 60.5f && ffg.ops.dc.repairSupplies < kits0,
                "breach=" + bowSec.breach + " integ=" + bowSec.integrity + " kits=" + ffg.ops.dc.repairSupplies + "/" + kits0);

        // Auto DC suppresses fire and seals critically flooded compartment (>75%)
        DamageControl.Section engSec = ffg.ops.dc.sections()[3];
        engSec.fire = 2;
        engSec.breach = 82f;
        ffg.ops.op(p, op(ShipOpsNet.DC_AUTO, 0, 0, 0, 0));
        for (int i = 0; i < 100; i++) tick(ffg);
        r.check("auto DC suppresses fire and seals critical flood", engSec.fire == 0 && engSec.sealed,
                "fire=" + engSec.fire + " sealed=" + engSec.sealed);
        r.check("sealed engine room reduces ship max speed", ffg.ops.dc.engineFactor() < 0.5, ffg.ops.dc.engineFactor());

        // Save / load DC state
        CompoundTag dcSave = new CompoundTag();
        ffg.saveWithoutId(dcSave);
        FleetShip clone = Naval.FLEET_SHIP.get().create(lv);
        clone.load(dcSave);
        r.check("DC state persists through NBT save/load",
                clone.ops.dc.autoDc && clone.ops.dc.sections()[3].sealed && clone.ops.dc.suppressCharges == ffg.ops.dc.suppressCharges);
        ffg.ops.dc.dockRestore();
        ffg.setHealth(ffg.maxHealth());

        // ---------------------------------------------------------------- 2. Shipboard Helicopters
        r.check("hangar capacity: FFG = 1 heli, DDG = 2 helis (Burke Flight III)",
                ffg.ops.hangar.capacity() == 1 && ddg.ops.hangar.capacity() == 2,
                ffg.ops.hangar.capacity() + "/" + ddg.ops.hangar.capacity());
        ShipHangar.Slot slot0 = ffg.ops.hangar.slots()[0];
        r.check("helicopter starts stowed inside hangar", slot0.state == ShipHangar.STOWED && slot0.progress == 0f);

        // Roll out opens hangar door and rolls heli onto flight deck
        int hd = ffg.ops.hangar.hangarDoorIdx();
        ffg.ops.op(p, op(ShipOpsNet.HELI_ROLL, 0, 0, 0, 0));
        for (int i = 0; i < 60; i++) tick(ffg);
        r.check("roll out opens hangar door and puts helicopter on flight deck",
                hd >= 0 && ffg.door(hd) > 0 && slot0.state == ShipHangar.ON_DECK && slot0.progress >= 0.99f,
                "door=" + (hd >= 0 ? ffg.door(hd) : -1) + " state=" + slot0.state + " p=" + slot0.progress);

        // Launch with AI pilot requires PILOT role
        ffg.ops.op(p, op(ShipOpsNet.HELI_LAUNCH, 0, ShipHangar.ORD_PATROL, 0, 0));
        r.check("autonomous launch requires hired air crew pilot", slot0.state == ShipHangar.ON_DECK && ffg.ops.note.toLowerCase().contains("pilot"),
                ffg.ops.note);

        // Grant PILOT role and launch on SCOUT
        ffg.ops.crew |= 1 << ShipOps.PILOT;
        int scoutZ = at.getZ() + 180;
        ffg.ops.op(p, op(ShipOpsNet.HELI_LAUNCH, 0, ShipHangar.ORD_SCOUT, at.getX(), scoutZ));
        NavalHeli heli = ffg.ops.hangar.liveHeli(slot0);
        r.check("helicopter launches into world as NavalHeli on Scout order",
                slot0.state == ShipHangar.AIRBORNE && heli != null && heli.order() == ShipHangar.ORD_SCOUT);

        if (heli != null) {
            // Place heli out beyond ship's degraded radar range and spawn a distant target there to prove heli relays contacts beyond ship radar!
            ffg.ops.dc.sections()[2].sealed = true; // radar factor = 0.35
            double farDist = Math.ceil(ffg.cls().radarRange() * ffg.ops.dc.radarFactor()) + 30.0;
            double farZ = ffg.getZ() + farDist;
            heli.moveTo(at.getX() + 0.5, waterY + 26, farZ - 15.0);
            WarShip farRaider = NavalWar.spawn(lv, at.getX() + 0.5, waterY, farZ, ShipOps.RAIDER, WarClass.PATROL, 90);
            ffg.ops.scan();
            ShipOps.Contact spotted = farRaider != null ? ffg.ops.seen.get(farRaider.getId()) : null;
            r.check("airborne helicopter relays distant contact [viaHeli] beyond ship radar",
                    spotted != null && spotted.viaHeli && spotted.side == ShipOps.HOSTILE,
                    spotted == null ? "not seen (raider=" + (farRaider != null) + " farZ=" + farZ + ")" : "viaHeli=" + spotted.viaHeli + " dist=" + spotted.dist);
            if (farRaider != null) farRaider.discard();
            ffg.ops.dc.sections()[2].sealed = false;

            // Low fuel triggers auto-RTB
            heli.moveTo(ffg.ops.hangar.deckWorld(0).x, ffg.ops.hangar.deckWorld(0).y + 20, ffg.ops.hangar.deckWorld(0).z);
            CompoundTag lowFuel = new CompoundTag();
            heli.saveWithoutId(lowFuel);
            lowFuel.putFloat("Fuel", 180f);
            heli.load(lowFuel);
            heli.tick();
            r.check("low fuel automatically switches helicopter to RTB", heli.order() == ShipHangar.ORD_RTB, heli.order());

            // Bring heli onto aft flight deck -> lands and stows back inside hangar
            Vec3 pad = ffg.ops.hangar.deckWorld(0);
            heli.moveTo(pad.x, pad.y + 1.0, pad.z);
            for (int i = 0; i < 65; i++) {
                if (!heli.isRemoved()) heli.tick();
                tick(ffg);
            }
            r.check("helicopter lands, folds, stows back in hangar, and closes hangar door",
                    heli.isRemoved() && slot0.state == ShipHangar.STOWED && slot0.progress <= 0.01f && (hd < 0 || ffg.door(hd) == 0),
                    "removed=" + heli.isRemoved() + " state=" + slot0.state + " p=" + slot0.progress + " door=" + (hd >= 0 ? ffg.door(hd) : -1));
        }

        // ---------------------------------------------------------------- 3. RHIBs & Life Rafts
        int bd = ffg.ops.hangar.boatDoorIdx();
        ffg.ops.op(p, op(ShipOpsNet.RHIB_DEPLOY, 0, 0, 0, 0));
        List<RhibEntity> rhibs = lv.getEntitiesOfClass(RhibEntity.class, new AABB(at).inflate(120));
        r.check("deploy RHIB opens boat bay/davit and spawns 6-seat RhibEntity",
                ffg.ops.hangar.rhibStowed == 0 && !rhibs.isEmpty() && rhibs.get(0).maxSeats() == 6 && (bd < 0 || ffg.door(bd) > 0),
                "stowed=" + ffg.ops.hangar.rhibStowed + " found=" + rhibs.size());

        if (!rhibs.isEmpty()) {
            RhibEntity rh = rhibs.get(0);
            ffg.ops.op(p, op(ShipOpsNet.RHIB_LOAD, 0, 0, 0, 0));
            r.check("RHIB loads repair supplies from parent ship", rh.supplies() == 4, rh.supplies());
            // Recover RHIB hoists back aboard & closes davit
            ffg.ops.op(p, op(ShipOpsNet.RHIB_RECOVER, 0, 0, 0, 0));
            r.check("recover RHIB hoists boat aboard and closes davit",
                    rh.isRemoved() && ffg.ops.hangar.rhibStowed == 1 && (bd < 0 || ffg.door(bd) == 0),
                    "removed=" + rh.isRemoved() + " stowed=" + ffg.ops.hangar.rhibStowed);
        }

        // Abandon ship drops inflatable life rafts & seats player
        int raftsBefore = ffg.ops.hangar.raftsLeft;
        ffg.ops.op(p, op(ShipOpsNet.ABANDON, 0, 0, 0, 0));
        List<LifeRaftEntity> rafts = lv.getEntitiesOfClass(LifeRaftEntity.class, new AABB(at).inflate(120));
        r.check("abandon ship drops life rafts and boards evacuating player",
                ffg.ops.hangar.raftsLeft < raftsBefore && !rafts.isEmpty() && p.getVehicle() instanceof LifeRaftEntity,
                "rafts=" + rafts.size() + " vehicle=" + p.getVehicle());
        ffg.ops.scan();
        boolean raftOnRadar = !rafts.isEmpty() && ffg.ops.seen.containsKey(rafts.get(0).getId());
        r.check("life raft is visible on ship radar for rescue", raftOnRadar);
        p.stopRiding();
        // Verify empty raft cleanup timer works
        if (!rafts.isEmpty()) {
            LifeRaftEntity rf = rafts.get(0);
            for (int i = 0; i < LifeRaftEntity.EMPTY_DESPAWN_TICKS + 5 && !rf.isRemoved(); i++) rf.tick();
            r.check("empty life raft vanishes cleanly after timeout", rf.isRemoved());
        }
        for (LifeRaftEntity rf : rafts) if (!rf.isRemoved()) rf.discard();

        // ---------------------------------------------------------------- 4. Fleet Orders & Multi-Ship Command
        p.startRiding(ffg);
        FleetData.get(lv.getServer()).seen(ffg);
        FleetData.get(lv.getServer()).seen(ddg);
        // Assign DDG to group "Alpha" and issue FOLLOW formation order to all other ships
        ffg.ops.op(p, op(ShipOpsNet.FLEET_GROUP, -1, 1, 0, 0)); // FFG -> Alpha
        ffg.ops.op(p, op(ShipOpsNet.FLEET_ORDER, -1, FleetOrders.FOLLOW, ffg.getBlockX(), ffg.getBlockZ()));
        ffg.ops.op(p, op(ShipOpsNet.FLEET_ROE, -1, FleetOrders.ROE_FREE, 0, 0));
        r.check("fleet orders set FOLLOW formation on second ship and ROE/Group on flagship",
                ddg.ops.fleet.order == FleetOrders.FOLLOW && ffg.getUUID().equals(ddg.ops.fleet.leaderId)
                        && "Alpha".equals(ffg.ops.fleet.group) && ffg.ops.fleet.roe == FleetOrders.ROE_FREE,
                "ddgOrder=" + ddg.ops.fleet.order + " grp=" + ffg.ops.fleet.group + " roe=" + ffg.ops.fleet.roe);

        // Tick DDG in formation -> moves toward formation slot behind flagship
        double ddgStartDist = ddg.position().distanceTo(DeckPhysics.world(ffg, 48, 0, -62));
        for (int i = 0; i < 280; i++) tick(ddg);
        double ddgEndDist = ddg.position().distanceTo(DeckPhysics.world(ffg, 48, 0, -62));
        r.check("follower ship maneuvers toward formation slot", ddgEndDist < ddgStartDist - 2.0,
                String.format(java.util.Locale.ROOT, "%.1f -> %.1f", ddgStartDist, ddgEndDist));

        // Return to port & repair order automatically restores damaged DDG when near a harbor master
        BlockPos portDesk = at.offset(W - 4, DEEP + 2, 0);
        NavalData.get(lv).add(portDesk);
        ddg.setHealth(ddg.maxHealth() * 0.5f);
        ddg.ops.dc.sections()[0].integrity = 30f;
        ddg.ops.dc.suppressCharges = 2;
        ddg.ops.fleet.setOrder(FleetOrders.PORT_REPAIR, portDesk.getX(), portDesk.getZ(), null, 0);
        for (int i = 0; i < 20; i++) tick(ddg);
        r.check("PORT_REPAIR at harbor restores hull, compartments, and DC charges",
                ddg.health() == ddg.maxHealth() && ddg.ops.dc.sections()[0].integrity == 100f
                        && ddg.ops.dc.suppressCharges == ddg.ops.dc.maxSuppress && ddg.ops.fleet.order == FleetOrders.HOLD,
                "hp=" + ddg.health() + " sup=" + ddg.ops.dc.suppressCharges + " ord=" + ddg.ops.fleet.order);
        NavalData.get(lv).ports.remove(portDesk.asLong());

        p.stopRiding();
    }

    private static void tick(FleetShip s) { s.tickCount++; s.tick(); }
    private static ShipOpsNet.Op op(int o, int a, int b, double x, double z) { return new ShipOpsNet.Op(o, a, b, x, z, 0f, 0f); }

    private static void cleanup(ServerLevel lv, BlockPos at, List<ChunkPos> area) {
        AABB box = new AABB(at).inflate(450);
        for (var e : lv.getEntitiesOfClass(ShipBase.class, box)) e.discard();
        for (var e : lv.getEntitiesOfClass(NavalHeli.class, box)) e.discard();
        pool(lv, at, true);
        for (ChunkPos c : area) lv.setChunkForced(c.x, c.z, false);
    }

    private static ServerPlayer player(ServerLevel lv, UUID id, String name, BlockPos p) {
        GameProfile who = new GameProfile(id, name);
        ServerPlayer s = new ServerPlayer(lv.getServer(), lv, who, net.minecraft.server.level.ClientInformation.createDefault());
        s.connection = FakePlayerFactory.get(lv, who).connection;
        s.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return s;
    }

    private static void pool(ServerLevel lv, BlockPos at, boolean away) {
        BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        for (int pass = 0; pass < 2; pass++) {
            for (int x = -W; x <= W; x++) {
                for (int z = Z0; z <= Z1; z++) {
                    for (int y = 0; y <= DEEP + 1; y++) {
                        boolean wall = y == 0 || Math.abs(x) == W || z == Z0 || z == Z1;
                        if (wall != (away ? pass == 1 : pass == 0)) continue;
                        lv.setBlock(at.offset(x, y, z), away ? air : wall ? y > DEEP ? air : stone : y > DEEP ? air : water, 2 | 16);
                    }
                }
            }
        }
    }
}
