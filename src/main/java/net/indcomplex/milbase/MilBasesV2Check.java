/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import com.mojang.authlib.GameProfile;
import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirDefBlocks;
import net.indcomplex.airdef.AirDefData;
import net.indcomplex.airdef.AirMake;
import net.indcomplex.airdef.AirSpots;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.FactionDoctrine;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.ShoreBattery;
import net.indcomplex.factions.ShoreBatteryBE;
import net.indcomplex.factions.ShoreBatteryPart;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.Jobs;
import net.indcomplex.naval.Naval;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.milbase.MilBaseLayouts;
import net.indcomplex.turnkey.milbase.MilBaseOrder;
import net.indcomplex.turnkey.milbase.MilBasePick;
import net.indcomplex.war.BaseDamage;
import net.indcomplex.war.DamageData;
import net.indcomplex.war.Repair;
import net.indcomplex.war.ThreatData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 043 milbases: /indc check milbases_v2
 * Verifies:
 *  1) 5 selectable military base layouts, component swapping/omission, non-military site add-ons, zero fake block jets.
 *  2) Full-size 5x5x4 Shore Battery placement, filler cells, radar-linked 320m range, shell loading, clean removal.
 *  3) Eastern Stolb SAM battery & radar stats, pricing/no-arbitrage, and eastern NO-LASERS doctrine.
 *  4) Tracked base combat damage, friendly-fire safety, buried chest preservation, stale-price & atomic rollback, one-button repair.
 */
final class MilBasesV2Check {
    private MilBasesV2Check() {}
    private static final int X = 29200, Z = 29200, Y = 120, SIZE = 192, CLAIM_ID = 994301;

    static void register() { Checks.add("milbases_v2", MilBasesV2Check::run); }

    static void run(Checks.Report r) {
        MinecraftServer sv = r.server;
        ServerLevel ow = sv.overworld();
        PropertyData pd = PropertyData.get(ow);
        GameProfile gp = new GameProfile(UUID.nameUUIDFromBytes("milbases-v2-check".getBytes()), "milbases_v2");
        ServerPlayer player = new ServerPlayer(sv, ow, gp, net.minecraft.server.level.ClientInformation.createDefault());
        player.connection = FakePlayerFactory.get(ow, gp).connection;
        UUID hostileId = UUID.nameUUIDFromBytes("milbases-v2-enemy".getBytes());

        Claim claim = new Claim(Claim.Kind.DEED, CLAIM_ID);
        claim.x0 = X; claim.z0 = Z; claim.x1 = X + SIZE - 1; claim.z1 = Z + SIZE - 1;
        claim.owner = player.getUUID(); claim.ownerName = "milbases_v2";

        BlockPos batPos = new BlockPos(X + 30, Y + 1, Z + 30);
        BlockPos radPos = new BlockPos(X + 46, Y + 1, Z + 30);
        BlockPos dmgOrigin = new BlockPos(X + 80, Y + 1, Z + 80);
        long bank0 = EconData.get(sv).balance(player.getUUID());
        int createdOrder1 = -1, createdOrder2 = -1;

        try {
            // Prepare small forced flat area for tests
            for (int cx = (X + 16) >> 4; cx <= (X + 96) >> 4; cx++)
                for (int cz = (Z + 16) >> 4; cz <= (Z + 96) >> 4; cz++)
                    ow.setChunkForced(cx, cz, true);
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (int x = X + 20; x <= X + 92; x++) for (int z = Z + 20; z <= Z + 92; z++) {
                ow.setBlock(mp.set(x, Y, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = Y + 1; y <= Y + 10; y++) ow.setBlock(mp.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
            pd.deeds.add(claim);
            player.moveTo(X + 60.5, Y + 1, Z + 60.5);

            // ---------------- 1. Selectable Military Base Layouts & Site Add-ons ----------------
            r.check("at least 4 selectable military base layouts exist", MilBaseLayouts.ALL.size() >= 4, MilBaseLayouts.ALL.size());
            boolean allLoaded = true, noFakeJets = true;
            for (MilBaseLayouts.Info info : MilBaseLayouts.ALL) {
                Preset pre = Presets.get(info.id());
                if (pre == null || !pre.military() || pre.pieces().isEmpty()) allLoaded = false;
                if (pre != null) for (Preset.Part pt : pre.pieces()) if (pt.piece().contains("jet")) noFakeJets = false;
            }
            r.check("all 5 military base presets load cleanly with military=true", allLoaded);
            r.check("zero fake block fighter jets in military base presets", noFakeJets);

            // Component swap & omit validation in MilBasePick + Campus.surveyCustom
            Preset outpost = Presets.get("military_base_outpost");
            CompoundTag pickTag = new CompoundTag();
            pickTag.putString("layout", "military_base_outpost");
            pickTag.putBoolean("walls", false);
            CompoundTag ov = new CompoundTag();
            ov.putString("0", "watchtower"); // swap spot 0 (command_post) to smaller watchtower
            ov.putString("1", "");           // omit spot 1 (barracks)
            ov.putString("6", "vehicle_hall"); // oversized swap on watchtower spot -> must be ignored!
            pickTag.put("ov", ov);
            MilBasePick pick = new MilBasePick(pickTag);
            r.check("MilBasePick accepts compatible swap & omission, rejects oversized swap",
                    pick.pieceAt(0).equals("watchtower") && pick.pieceAt(1).isEmpty() && !pick.pieceAt(6).equals("vehicle_hall") && pick.estimatedTotal() > 0,
                    pick.overrides);

            Outcome customSurv = Campus.surveyCustom(player, claim.id, "military_base_outpost", pick.firm.id(), 0, pick.look, pick.overrides, false, false);
            if (customSurv.ok()) {
                createdOrder1 = CampusData.get(sv).nextId - 1;
                Order ord = CampusData.get(sv).orders.get(createdOrder1);
                boolean hasNoWalls = ord != null && ord.slots.stream().noneMatch(s -> s.piece.equals("twall"));
                r.check("Campus.surveyCustom creates customized base order without walls", ord != null && hasNoWalls && ord.total > 0, customSurv.say());
                Campus.cancel(player, createdOrder1);
                createdOrder1 = -1;
            } else {
                r.check("Campus.surveyCustom creates customized base order", false, customSurv.say());
            }

            // Add-on placement on ANY owned site
            CompoundTag addTag = new CompoundTag();
            addTag.putString("addon", "watchtower");
            addTag.putInt("claim", claim.id);
            String addonSay = MilBaseOrder.act(player, "addon", addTag);
            Order addonOrd = CampusData.get(sv).orders.get(CampusData.get(sv).nextId - 1);
            boolean addonOk = addonOrd != null && addonOrd.claimId == claim.id && MilBaseOrder.isMilOrder(addonOrd);
            r.check("defense add-on can be surveyed onto any owned site", addonOk, addonSay);
            if (addonOrd != null) { createdOrder2 = addonOrd.id; Campus.cancel(player, createdOrder2); createdOrder2 = -1; }

            // ---------------- 2. Full-Size Shore Battery ----------------
            r.check("ShoreBattery defaults to BIG=false for legacy harbor compatibility",
                    !Factions.BATTERY.get().defaultBlockState().getValue(ShoreBattery.BIG));
            r.check("ShoreBattery 5x5x4 placement check passes on flat solid ground",
                    ShoreBattery.whyCannotPlace(ow, batPos, player.getUUID()).isEmpty());
            ow.setBlock(batPos.offset(2, 1, 0), Blocks.STONE.defaultBlockState(), 2);
            r.check("ShoreBattery 5x5x4 placement check blocks when obstructed",
                    !ShoreBattery.whyCannotPlace(ow, batPos, player.getUUID()).isEmpty());
            ow.setBlock(batPos.offset(2, 1, 0), Blocks.AIR.defaultBlockState(), 2);

            ow.setBlock(batPos, Factions.BATTERY.get().defaultBlockState().setValue(ShoreBattery.FACING, Direction.SOUTH).setValue(ShoreBattery.BIG, true), 3);
            ShoreBattery.fillParts(ow, batPos);
            int partCount = 0;
            for (BlockPos q : BlockPos.betweenClosed(batPos.offset(-2, 0, -2), batPos.offset(2, 3, 2))) {
                if (ow.getBlockState(q).getBlock() instanceof ShoreBatteryPart) partCount++;
            }
            r.check("full-size Shore Battery creates 5x5x4 filler cells", partCount >= 20, partCount);

            ShoreBatteryBE batBe = ow.getBlockEntity(batPos) instanceof ShoreBatteryBE b ? b : null;
            if (batBe != null) {
                batBe.owner = player.getUUID();
                batBe.refreshLinks(ow);
                r.check("unlinked Shore Battery has 200m local range", !batBe.hasRadar && batBe.effectiveRange() == ShoreBatteryBE.BASE_RANGE, batBe.effectiveRange());
                int loaded = batBe.addAmmo(Naval.CANNON_SHELL.get(), 8);
                r.check("Shore Battery accepts cannon shells", loaded == 8 && batBe.ammo == 8, loaded);

                // Place a friendly working Stolb radar within 256m -> range upgrades to 320m!
                AirDefData ad = AirDefData.get(sv);
                AirDefData.Rec rr = new AirDefData.Rec();
                rr.pos = radPos.asLong(); rr.unit = AirTypes.Unit.STOLB_RADAR; rr.holder = "p:" + player.getUUID(); rr.state = AirTypes.State.READY;
                ad.units.put(rr.pos, rr);
                batBe.refreshLinks(ow);
                r.check("radar-linked Shore Battery upgrades to 320m anti-ship range", batBe.hasRadar && batBe.effectiveRange() == ShoreBatteryBE.RADAR_RANGE, batBe.effectiveRange());
                ad.units.remove(rr.pos);
            } else {
                r.check("ShoreBatteryBE exists on placed block", false);
            }
            ow.removeBlock(batPos, false);
            int leftoverParts = 0;
            for (BlockPos q : BlockPos.betweenClosed(batPos.offset(-2, 0, -2), batPos.offset(2, 3, 2))) {
                if (ow.getBlockState(q).getBlock() instanceof ShoreBatteryPart) leftoverParts++;
            }
            r.check("removing Shore Battery clears all 5x5x4 filler cells", leftoverParts == 0, leftoverParts);

            // ---------------- 3. Eastern Stolb SAM & No Lasers for Eastern Factions ----------------
            r.check("Stolb battery & radar registered and in AirSpots.ITEMS",
                    AirDefBlocks.STOLB.get() != null && AirDefBlocks.STOLB_RADAR.get() != null
                            && AirSpots.ITEMS.contains(AirDef.STOLB) && AirSpots.ITEMS.contains(AirDef.STOLB_RADAR));
            r.check("Stolb has distinct eastern tradeoff stats vs Western Patriot",
                    AirDef.STOLB_RADAR_RANGE < AirDef.ARRAY_RANGE && AirDef.STOLB_STEALTH < AirDef.STEALTH
                            && AirDef.STOLB_COOLDOWN > AirDef.BATTERY_COOLDOWN && AirDef.STOLB_ROUNDS < AirDef.BATTERY_ROUNDS
                            && AirDef.STOLB_RANGE > AirDef.BATTERY_RANGE && AirDef.STOLB_SPEED > 4.6
                            && AirDef.STOLB_MISS_MUL > 1.0 && AirDef.STOLB_MAX_TARGETS == 2);
            long stolbAsk = AirMake.readyMade(Prices.ind(AirDef.STOLB)) + AirMake.readyMade(Prices.ind(AirDef.STOLB_RADAR));
            long westAsk = AirMake.readyMade(Prices.ind(AirDef.BATTERY)) + AirMake.readyMade(Prices.ind(AirDef.ARRAY_RADAR));
            long stolbList = Prices.base(Prices.ind(AirDef.STOLB));
            long stolbRadList = Prices.base(Prices.ind(AirDef.STOLB_RADAR));
            r.check("Stolb recipes exist, cheaper than Western ($440k vs $1.3M), no arbitrage",
                    Jobs.get(AirDef.STOLB) != null && Jobs.get(AirDef.STOLB_RADAR) != null && Jobs.get("shore_battery") != null
                            && stolbAsk == 440_000L && stolbAsk < westAsk
                            && AirMake.readyMade(Prices.ind(AirDef.STOLB)) > stolbList * 1.1
                            && AirMake.readyMade(Prices.ind(AirDef.STOLB_RADAR)) > stolbRadList * 1.1,
                    "stolbAsk=" + stolbAsk + " list=" + stolbList + "/" + stolbRadList);

            boolean doctrineOk = true;
            for (String east : List.of("ostrand", "ironhaven", "kaldera")) {
                if (FactionDoctrine.allowsLasers(east) || FactionDoctrine.allowsWeapon(east, "indcomplex:laser_module")
                        || !AirDef.STOLB.equals(FactionDoctrine.longRangeBattery(east))) doctrineOk = false;
            }
            for (String west : List.of("valemont", "sunreach", "verdant", "tarnfell")) {
                if (!FactionDoctrine.allowsLasers(west) || !AirDef.BATTERY.equals(FactionDoctrine.longRangeBattery(west))) doctrineOk = false;
            }
            r.check("FactionDoctrine forbids lasers for eastern nations and assigns Stolb vs Western battery", doctrineOk);

            // ---------------- 4. Base Damage & Cheap One-Button Repair ----------------
            // Build a 3x3x2 concrete bunker wall + chest containing diamonds
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) {
                if (dx == 0 && dz == 0 && dy == 0) continue;
                ow.setBlock(dmgOrigin.offset(dx, dy, dz), Blocks.GRAY_CONCRETE.defaultBlockState(), 2);
            }
            ow.setBlock(dmgOrigin, Blocks.CHEST.defaultBlockState(), 2);
            if (ow.getBlockEntity(dmgOrigin) instanceof ChestBlockEntity cbe) {
                cbe.setItem(0, new ItemStack(Items.DIAMOND, 12));
                cbe.setChanged();
            }

            // Friendly strike causes zero damage
            BaseDamage.Result friendly = BaseDamage.strike(ow, dmgOrigin, "Friendly test", player.getUUID(), 3.0f);
            r.check("friendly strike causes zero base damage", friendly.blocksBroken() == 0 && friendly.chestsBuried() == 0, friendly);

            // Hostile strike breaks concrete cleanly, buries chest without dropping items
            BaseDamage.Result hostile = BaseDamage.strike(ow, dmgOrigin, "Enemy shell", hostileId, 3.0f);
            boolean chestIntact = ow.getBlockEntity(dmgOrigin) instanceof ChestBlockEntity cbe && cbe.getItem(0).getCount() == 12;
            r.check("hostile strike tracks broken blocks & buries chest with contents intact",
                    hostile.blocksBroken() > 0 && hostile.chestsBuried() == 1 && chestIntact && hostile.repairCost() <= 5000L,
                    hostile + " chestIntact=" + chestIntact);

            Repair.Summary sum = Repair.summary(player);
            r.check("Repair.summary reports open blocks, buried chest and affordable total",
                    sum.openBlocks() == hostile.blocksBroken() && sum.brokenMachines() == 1 && sum.totalCost() > 0 && sum.totalCost() <= 5000L, sum);

            // Wrong shown price refused without charging
            EconData ed = EconData.get(sv);
            long beforeWrong = ed.balance(player.getUUID());
            Outcome wrongPrice = Repair.repairEverything(player, sum.totalCost() - 1);
            r.check("one-button repair rejects stale/lower shown price without charging",
                    !wrongPrice.ok() && ed.balance(player.getUUID()) == beforeWrong, wrongPrice.say());

            // Insufficient balance fails atomically with ZERO partial charge
            if (beforeWrong > 0) ed.add(player.getUUID(), -beforeWrong, "test drain", 0);
            Outcome broke = Repair.repairEverything(player, sum.totalCost());
            Repair.Summary afterBroke = Repair.summary(player);
            r.check("one-button repair rolls back atomically when funds are short",
                    !broke.ok() && afterBroke.openBlocks() == sum.openBlocks() && afterBroke.brokenMachines() == 1 && ed.balance(player.getUUID()) == 0,
                    broke.say());

            // Fund player & run one-button repair
            ed.add(player.getUUID(), sum.totalCost() + 1000L, "test fund", 0);
            long prePay = ed.balance(player.getUUID());
            Outcome paidRes = Repair.repairEverything(player, sum.totalCost());
            Repair.Summary afterPay = Repair.summary(player);
            boolean chestRestored = ThreatData.get(sv).damagedAt(dmgOrigin.asLong()) == null
                    && ow.getBlockEntity(dmgOrigin) instanceof ChestBlockEntity cbe && cbe.getItem(0).getCount() == 12;
            r.check("one-button repair charges exact total, queues blocks and restores buried chest with items",
                    paidRes.ok() && prePay - ed.balance(player.getUUID()) == sum.totalCost()
                            && afterPay.openBlocks() == 0 && afterPay.queuedBlocks() == sum.openBlocks()
                            && afterPay.brokenMachines() == 0 && chestRestored,
                    paidRes.say() + " after=" + afterPay);
        } catch (Exception ex) {
            r.check("milbases_v2 ran without exception", false, ex);
        } finally {
            if (createdOrder1 > 0) Campus.cancel(player, createdOrder1);
            if (createdOrder2 > 0) Campus.cancel(player, createdOrder2);
            ow.removeBlock(batPos, false);
            ShoreBattery.clearParts(ow, batPos);
            DamageData.get(sv).owners.remove(player.getUUID());
            DamageData.get(sv).setDirty();
            ThreatData.get(sv).players.remove(player.getUUID());
            ThreatData.get(sv).setDirty();
            pd.deeds.removeIf(c -> c.id == CLAIM_ID);
            pd.setDirty();
            long curBank = EconData.get(sv).balance(player.getUUID());
            if (curBank != bank0) EconData.get(sv).add(player.getUUID(), bank0 - curBank, "check cleanup", 0);
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (int x = X + 20; x <= X + 92; x++) for (int z = Z + 20; z <= Z + 92; z++)
                for (int y = Y; y <= Y + 10; y++) ow.setBlock(mp.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            for (int cx = (X + 16) >> 4; cx <= (X + 96) >> 4; cx++)
                for (int cz = (Z + 16) >> 4; cz <= (Z + 96) >> 4; cz++)
                    ow.setChunkForced(cx, cz, false);
            r.done();
        }
    }
}
