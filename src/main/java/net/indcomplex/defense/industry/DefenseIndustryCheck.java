/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import com.mojang.authlib.GameProfile;
import net.indcomplex.aero.AeroGate;
import net.indcomplex.arms.DefCo;
import net.indcomplex.chain.ChainNet;
import net.indcomplex.chips.FabRole;
import net.indcomplex.construct.Halls;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.*;
import net.indcomplex.estate.Buildings;
import net.indcomplex.estate.Facility;
import net.indcomplex.factions.Sides;
import net.indcomplex.licensing.Gate;
import net.indcomplex.licensing.Licensing;
import net.indcomplex.machine.*;
import net.indcomplex.machine.brand.Sizing;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.managerbuy.SupplyData;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.sentry.Sentry;
import net.indcomplex.sentry.SentryBE;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.tank.Tank;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/**
 * Automated verification for /indc check defense_industry.
 * Verifies all 6 deliverables: 15 components, 3 new machines, 2 plants + 2 crew groups,
 * updated & eastern recipes + legacy safety, zero arbitrage loops, Parts Desk,
 * Western/Eastern licenses + origin mark + bloc contracts, and Chain supply-chain planning.
 */
public final class DefenseIndustryCheck {
    private DefenseIndustryCheck() {}

    static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerLevel lv = s.overworld();
        long day = Bank.day(s);
        ServerPlayer p = FakePlayerFactory.get(lv, new GameProfile(UUID.fromString("00000000-0000-4043-8043-000000000043"), "DefIndCheck"));

        checkComponents(r, day);
        checkMachinesAndPlacement(r, s, lv);
        checkBuildingsAndCrews(r, lv);
        checkRecipesAndLegacy(r);
        checkAntiArbitrage(r, day);
        checkPartsDeskAndContracts(r, s, p);
        checkOriginRoundtrips(r, lv);
        checkChainPlanning(r, s, lv, p);
        r.done();
    }

    private static void checkComponents(Checks.Report r, long day) {
        int ok = 0;
        for (String path : DefenseItems.COMPONENT_IDS) {
            String id = Prices.ind(path);
            Item it = Prices.item(id);
            r.check("comp_reg_" + path, it != Items.AIR, "missing item " + id);
            long base = Prices.base(id);
            r.check("comp_price_" + path, base > 0 && base == DefenseBase.BASE.getOrDefault(path, 0L),
                    path + " base=" + base + " expected=" + DefenseBase.BASE.get(path));
            r.check("comp_job_" + path, Jobs.producing(it).isPresent(), "no job for " + path);
            boolean anySells = false;
            for (String sup : Catalog.suppliers()) {
                if (Catalog.sells(sup, id, day)) { anySells = true; break; }
            }
            r.check("comp_never_sold_" + path, !anySells, path + " leaked into a shop");
            List<Prices.Bid> bids = Prices.bids(id, day, ItemStack.EMPTY, "");
            boolean hasIronvale = bids.stream().anyMatch(b -> b.company().equals("ironvale_defense") && b.unit() < base);
            r.check("comp_buyer_" + path, hasIronvale, path + " missing <list buyer");
            ok++;
        }
        r.check("comp_count_15", ok == 15, "expected 15 components, got " + ok);
    }

    private static void placeMultiblock(ServerLevel lv, BlockPos origin, Direction facing, MachineType mt) {
        Block blk = Machines.PRODUCTION.get(mt).get();
        lv.setBlock(origin, blk.defaultBlockState().setValue(MultiblockControllerBlock.FACING, facing), 3);
        for (BlockPos cell : Multiblock.cells(origin, facing, mt)) {
            if (cell.equals(origin)) continue;
            lv.setBlock(cell, Machines.PART_BLOCK.get().defaultBlockState(), 3);
            if (lv.getBlockEntity(cell) instanceof MachinePartBlockEntity part) part.setController(origin);
        }
    }

    private static void clearMultiblock(ServerLevel lv, BlockPos origin, Direction facing, MachineType mt) {
        for (BlockPos cell : Multiblock.cells(origin, facing, mt)) lv.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
    }

    private static void checkMachinesAndPlacement(Checks.Report r, MinecraftServer s, ServerLevel lv) {
        r.check("enum_order_machines",
                MachineType.HEAVY_VEHICLE_LINE.ordinal() > MachineType.FITTING_BAY.ordinal()
                        && MachineType.GUN_BARREL_LINE.ordinal() > MachineType.HEAVY_VEHICLE_LINE.ordinal()
                        && MachineType.OPTICS_CLEAN_ROOM.ordinal() > MachineType.GUN_BARREL_LINE.ordinal(),
                "new machines must be appended at end of MachineType");

        for (MachineType mt : new MachineType[]{MachineType.HEAVY_VEHICLE_LINE, MachineType.GUN_BARREL_LINE, MachineType.OPTICS_CLEAN_ROOM}) {
            r.check("mach_block_" + mt.id, Machines.PRODUCTION.containsKey(mt), "no block for " + mt.id);
            r.check("mach_item_" + mt.id, Machines.MACHINE_ITEMS.containsKey(mt), "no item for " + mt.id);
            r.check("mach_rank4_" + mt.id, AeroGate.needRank(mt) == 4, mt.id + " rank=" + AeroGate.needRank(mt));
            r.check("mach_jobs_" + mt.id, !Jobs.forMachine(mt).isEmpty(), "no jobs on " + mt.id);
        }

        // Robot Welding Cell and Section Welding Line both accept armored_hull and armored_turret
        Job hullJob = Jobs.get("armored_hull"), turretJob = Jobs.get("armored_turret");
        r.check("weld_hull_fits", hullJob != null && MachineType.WELD_CELL.canRun(hullJob) && Sizing.fits(MachineType.WELD_CELL, hullJob),
                "WELD_CELL cannot run armored_hull");
        r.check("weld_turret_fits", turretJob != null && MachineType.WELD_CELL.canRun(turretJob) && Sizing.fits(MachineType.WELD_CELL, turretJob),
                "WELD_CELL cannot run armored_turret");
        r.check("section_hull_fits", hullJob != null && MachineType.SECTION_LINE.canRun(hullJob) && Sizing.fits(MachineType.SECTION_LINE, hullJob),
                "SECTION_LINE cannot run armored_hull");
        r.check("section_turret_fits", turretJob != null && MachineType.SECTION_LINE.canRun(turretJob) && Sizing.fits(MachineType.SECTION_LINE, turretJob),
                "SECTION_LINE cannot run armored_turret");

        // Place each of the 3 machines in-world high in the sky, verify BE + job + origin stamp, then clean up
        BlockPos basePos = lv.getSharedSpawnPos().offset(1820, 0, 1820);
        int y = 210;
        MachineType[] testMachines = {MachineType.GUN_BARREL_LINE, MachineType.OPTICS_CLEAN_ROOM, MachineType.HEAVY_VEHICLE_LINE};
        String[] testJobs = {"heavy_gun", "fire_control_set", "tank"};
        List<BlockPos> placed = new ArrayList<>();
        try {
            for (int x = -4; x <= 44; x++) for (int z = -4; z <= 20; z++) {
                lv.setBlock(basePos.offset(x, y - 1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int dy = 0; dy <= 10; dy++) lv.setBlock(basePos.offset(x, y + dy, z), Blocks.AIR.defaultBlockState(), 2);
            }
            int xOff = 0;
            for (int idx = 0; idx < testMachines.length; idx++) {
                MachineType mt = testMachines[idx];
                BlockPos pos = basePos.offset(xOff, y, 2);
                xOff += mt.w + 3;
                placeMultiblock(lv, pos, Direction.NORTH, mt);
                placed.add(pos);
                boolean beOk = lv.getBlockEntity(pos) instanceof ProductionMachineBlockEntity;
                r.check("place_" + mt.id, beOk, "failed to place " + mt.id);
                if (lv.getBlockEntity(pos) instanceof ProductionMachineBlockEntity be) {
                    Job j = Jobs.get(testJobs[idx]);
                    r.check("job_exists_" + testJobs[idx], j != null, "missing job " + testJobs[idx]);
                    if (j != null) {
                        ItemStack out = j.result().copy();
                        DefenseOrigin.stampMade(be, j, out);
                        if (testJobs[idx].equals("tank")) {
                            r.check("tank_origin_stamped", DefenseOrigin.isCompanyBuilt(out), "tank output missing company origin");
                        }
                        r.check("can_run_" + testJobs[idx], mt.canRun(j) && Sizing.fits(mt, j), mt.id + " cannot run " + testJobs[idx]);
                    }
                }
            }
        } finally {
            for (int i = 0; i < placed.size(); i++) clearMultiblock(lv, placed.get(i), Direction.NORTH, testMachines[i]);
            for (int x = -4; x <= 44; x++) for (int z = -4; z <= 20; z++) {
                lv.setBlock(basePos.offset(x, y - 1, z), Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    private static void checkBuildingsAndCrews(Checks.Report r, ServerLevel lv) {
        r.check("fac_armor_rank4", Buildings.rankOf("estate_armor_plant") == 4, "ARMOR_PLANT rank != 4");
        r.check("fac_weapons_rank4", Buildings.rankOf("estate_weapons_plant") == 4, "WEAPONS_PLANT rank != 4");
        int[] af = Facility.ARMOR_PLANT.footprint(), wf = Facility.WEAPONS_PLANT.footprint();
        r.check("fac_armor_size", af[0] == 65 && af[1] == 49, "ARMOR_PLANT size=" + af[0] + "x" + af[1]);
        r.check("fac_weapons_size", wf[0] == 51 && wf[1] == 39, "WEAPONS_PLANT size=" + wf[0] + "x" + wf[1]);

        Halls.checkOne(r, lv, "estate_armor_plant");
        Halls.checkOne(r, lv, "estate_weapons_plant");

        List<FabRole> armorRoles = Arrays.stream(FabRole.values()).filter(x -> x.plant == FabRole.Plant.ARMOR).toList();
        List<FabRole> weaponRoles = Arrays.stream(FabRole.values()).filter(x -> x.plant == FabRole.Plant.WEAPONS).toList();
        r.check("crew_armor_4", armorRoles.size() == 4
                && FabRole.ARMOR_WELDER.wage == 650 && FabRole.ARMOR_GUN.wage == 600
                && FabRole.ARMOR_FITTER.wage == 600 && FabRole.ARMOR_HANDLER.wage == 350, "ARMOR crew mismatch");
        r.check("crew_weapons_4", weaponRoles.size() == 4
                && FabRole.WP_OPTICS.wage == 700 && FabRole.WP_FITTER.wage == 650
                && FabRole.WP_MUNITIONS.wage == 600 && FabRole.WP_TEST.wage == 700, "WEAPONS crew mismatch");
    }

    private static void checkRecipesAndLegacy(Checks.Report r) {
        Job tank = Jobs.get("tank");
        r.check("tank_on_armorline", tank != null && tank.kind() == MachineType.Kind.ARMORLINE, "tank not on ARMORLINE");
        r.check("tank_uses_heavy_gun", tank != null && jobUses(tank, "heavy_gun") && jobUses(tank, "armored_hull") && jobUses(tank, "fire_control_set"),
                "tank recipe missing new components");
        Job mb = Jobs.get("missile_battery");
        r.check("mb_uses_components", mb != null && jobUses(mb, "mission_computer") && jobUses(mb, "compact_radar") && jobUses(mb, "fire_control_set"),
                "missile_battery missing new components");
        Job jet = Jobs.get("jig_fighter_jet");
        r.check("jet_uses_components", jet != null && jobUses(jet, "cockpit_set") && jobUses(jet, "compact_radar") && jobUses(jet, "mission_computer"),
                "fighter_jet missing new components");

        // Frozen bases preserved for old-world counter safety
        r.check("frozen_tank_base", Prices.base("indcomplex:tank") == 35_888L, "tank base changed: " + Prices.base("indcomplex:tank"));
        r.check("frozen_mb_base", Prices.base("indcomplex:missile_battery") == 26_600L, "missile_battery base changed: " + Prices.base("indcomplex:missile_battery"));
        r.check("frozen_jet_base", Prices.base("indcomplex:fighter_jet") == 125_000L, "fighter_jet base changed: " + Prices.base("indcomplex:fighter_jet"));
        r.check("tank_dealer_ask", PriceRules.ASKS.getOrDefault("indcomplex:tank", 0L) == 90_000L, "tank dealer ask=" + PriceRules.ASKS.get("indcomplex:tank"));

        // Eastern twins & new items exist and have valid jobs
        for (String id : new String[]{"tank_e", "ifv_w", "ifv_e", "carrier_e", "mrap_w", "mrap_e", "armored_truck",
                "shorad_w", "shorad_e", "laser_w", "interceptor_e", "ammo_30mm_belt", "ammo_130mm_shell",
                "sentry_cram_e", "sentry_bofors_e", "sentry_5in_e", "jet_light_w", "jet_light_e", "jet_medium_e",
                "jet_strike_w", "jet_stealth_e", "heli_attack_e", "heli_transport_e"}) {
            Item it = Prices.item(Prices.ind(id));
            r.check("unit_reg_" + id, it != Items.AIR && Jobs.producing(it).isPresent(), "missing item or job for " + id);
        }

        // Legacy _old jobs are hidden from pickers and OrderManager
        for (String leg : new String[]{"tank_old", "missile_battery_old", "interceptor_old", "cram_old", "flak_old"}) {
            Job lj = Jobs.get(leg);
            r.check("legacy_reg_" + leg, lj != null && Jobs.LEGACY.contains(leg), "missing legacy job " + leg);
            if (lj != null) {
                boolean shown = false;
                for (MachineType mt : MachineType.values()) if (Jobs.forMachine(mt).contains(lj)) shown = true;
                r.check("legacy_hidden_" + leg, !shown, leg + " leaked into Jobs.forMachine");
                r.check("legacy_not_in_planner_" + leg, !OrderManager.jobs(lj.output().get()).contains(lj), leg + " leaked into OrderManager.jobs");
            }
        }
    }

    private static void checkAntiArbitrage(Checks.Report r, long day) {
        int loops = 0;
        Set<String> checkIds = new LinkedHashSet<>();
        for (String c : DefenseItems.COMPONENT_IDS) checkIds.add(Prices.ind(c));
        checkIds.addAll(DefenseBase.ASK_P.keySet());
        for (String id : checkIds) {
            if (!Prices.exists(id)) continue;
            long cheapest = PriceRules.cheapest(id, day);
            if (cheapest > 0) {
                double top = Prices.topAny(id, day);
                if (top >= cheapest) loops++;
            }
            ItemStack imp = Supplies.importsForCheck(Prices.item(id), 1);
            if (!Prices.bids(id, day, imp, "").isEmpty()) loops++;
            if (PriceRules.counterPays(imp, 1000) != 0) loops++;
        }
        r.check("zero_arbitrage_loops", loops == 0, "found " + loops + " buy-resell or import-resell loops");
        r.check("defco_no_tank_apc", !DefCo.Cat.VEHICLES.items.contains("indcomplex:tank") && !DefCo.Cat.VEHICLES.items.contains("indcomplex:apc"),
                "tank or apc still in DefCo.Cat.VEHICLES");
    }

    private static void checkPartsDeskAndContracts(Checks.Report r, MinecraftServer s, ServerPlayer p) {
        UUID u = p.getUUID();
        String acct = "p:" + u;
        EconData ed = EconData.get(s);
        ContractBoard board = ContractBoard.get(s);
        long savedBal = ed.balance(u);
        int savedRep = ed.rep(u);
        int savedValStand = Hooks.standing.get(p, "valemont");
        int savedOstStand = Hooks.standing.get(p, "ostrand");
        ContractBoard.Contract valTank = null, ostTank = null, failTest = null;
        try {
            ed.add(u, 50_000_000L - ed.balance(u), "check", Bank.day(s));
            ed.rep.put(u, 500);
            boolean blocClean = true;
            for (Bloc.Role role : Bloc.Role.values()) {
                String w = Bloc.pick(role, "valemont");
                String e = Bloc.pick(role, "ostrand");
                if (w != null && Bloc.itemSide(w) < 0) blocClean = false;
                if (e != null && Bloc.itemSide(e) > 0) blocClean = false;
            }
            r.check("bloc_strict_separation", blocClean, "bloc pick crossed sides");

            // Standing & defense license gate
            Sides.stand(s, u, "valemont", -savedValStand, "check reset");
            Sides.stand(s, u, "ostrand", -savedOstStand, "check reset");
            String lowSt = Licensing.buy(p, Gate.DEFENSE_WEST + ":valemont");
            r.check("lic_needs_standing", !Gate.hasDefenseLicense(s, u, 1) && lowSt.contains("standing"), "bought west license at standing 0: " + lowSt);
            Sides.stand(s, u, "valemont", 25, "check");
            Sides.stand(s, u, "ostrand", 25, "check");
            String buyW = Licensing.buy(p, Gate.DEFENSE_WEST + ":valemont");
            String buyE = Licensing.buy(p, Gate.DEFENSE_EAST + ":ostrand");
            r.check("lic_buy_west", buyW.startsWith("Issued:") && Gate.hasDefenseLicense(s, u, 1), "west license failed: " + buyW);
            r.check("lic_buy_east", buyE.startsWith("Issued:") && Gate.hasDefenseLicense(s, u, -1), "east license failed: " + buyE);

            // Offers & pay multipliers
            List<DefenseContracts.Offer> valOffers = DefenseContracts.offers(s, acct, "valemont");
            List<DefenseContracts.Offer> ostOffers = DefenseContracts.offers(s, acct, "ostrand");
            r.check("offers_valemont", !valOffers.isEmpty() && valOffers.stream().allMatch(o -> Bloc.itemSide(o.itemPath()) >= 0), "bad valemont offers");
            r.check("offers_ostrand", !ostOffers.isEmpty() && ostOffers.stream().allMatch(o -> Bloc.itemSide(o.itemPath()) <= 0), "bad ostrand offers");

            // Sign a Valemont Bulwark tank contract (qty 2): 1.5x pay, 10% advance
            long balBeforeSign = ed.balance(u);
            String[] err = new String[1];
            valTank = DefenseContracts.sign(p, acct, "valemont", Bloc.Role.TANK, 2, err);
            r.check("sign_valemont_tank", valTank != null && valTank.item.equals("indcomplex:tank"), "failed: " + err[0]);
            if (valTank != null) {
                long expectedTotal = Math.round(DefenseBase.askP("tank") * 1.5) * 2L;
                long expectedAdv = Math.round(expectedTotal * 0.10);
                r.check("valemont_pay_1_5x", valTank.winBid == expectedTotal, "valemont pay=" + valTank.winBid + " expected=" + expectedTotal);
                r.check("valemont_adv_10pct", ed.balance(u) - balBeforeSign == expectedAdv, "valemont advance mismatch");

                // Parts Desk: works for signed contract at list & 115%, caps at contract need
                long engList = DefenseBase.BASE.get("heavy_engine_pack");
                Supplies.Quote qEng = PartsDesk.quote(s, valTank, Prices.item("indcomplex:heavy_engine_pack"), 2);
                r.check("desk_comp_list", qEng != null && qEng.price() == engList * 2, "desk engine quote=" + (qEng == null ? "null" : qEng.price()));
                Supplies.Quote qOver = PartsDesk.quote(s, valTank, Prices.item("indcomplex:heavy_engine_pack"), 3);
                r.check("desk_cap_enforced", qOver == null, "desk allowed buying over contract cap");
                Supplies.Quote qSub = PartsDesk.quote(s, valTank, Prices.item("indcomplex:composite_armor_plate"), 1);
                long expectedSub = Math.round(Prices.base("indcomplex:composite_armor_plate") * 1.15);
                r.check("desk_subpart_115", qSub != null && qSub.price() == expectedSub, "desk subpart quote mismatch");
                PartsDesk.consume(s, valTank, "indcomplex:heavy_engine_pack", 2);
                r.check("desk_quota_saved", SupplyData.deskBought(s, valTank.id, "indcomplex:heavy_engine_pack") == 2
                        && PartsDesk.quote(s, valTank, Prices.item("indcomplex:heavy_engine_pack"), 1) == null, "desk quota not consumed");
                List<ItemStack> parcel = Supplies.parcel(Prices.item("indcomplex:heavy_engine_pack"), 2, PartsDesk.SHOP_NAME);
                r.check("desk_parcel_marked_import", !parcel.isEmpty() && Supplies.isImport(parcel.get(0)), "desk parcel missing indc_import");

                // Delivery checks: dealer-bought refused, legacy pattern refused, company-built accepted
                p.getInventory().clearContent();
                p.getInventory().add(new ItemStack(Tank.TANK_ITEM.get(), 2));
                var dealerRes = DefenseContracts.deliver(p, valTank);
                r.check("deliver_refuses_dealer", !dealerRes.ok() && dealerRes.message().toLowerCase().contains("built"), "dealer tank accepted: " + dealerRes.message());

                p.getInventory().clearContent();
                p.getInventory().add(DefenseOrigin.stampLegacy(new ItemStack(Tank.TANK_ITEM.get(), 2)));
                var legRes = DefenseContracts.deliver(p, valTank);
                r.check("deliver_refuses_legacy", !legRes.ok(), "legacy tank accepted");

                p.getInventory().clearContent();
                p.getInventory().add(DefenseOrigin.stamp(new ItemStack(Tank.TANK_ITEM.get()), "p:" + u));
                p.getInventory().add(DefenseOrigin.stamp(new ItemStack(Tank.TANK_ITEM.get()), "p:" + u));
                long balBeforeDel = ed.balance(u);
                var okRes = DefenseContracts.deliver(p, valTank);
                r.check("deliver_accepts_company_built", okRes.ok() && valTank.state == ContractBoard.S_DONE, "company-built tank refused: " + okRes.message());
                r.check("deliver_pays_remainder", ed.balance(u) - balBeforeDel == expectedTotal - expectedAdv, "remainder pay wrong");
            }

            // Delivering to Valemont should have dropped Ostrand's standing via Sides.arms; restore Ostrand standing for Eastern contract test
            int ostAfterVal = Hooks.standing.get(p, "ostrand");
            r.check("sides_arms_penalized_east", ostAfterVal < 25, "ostrand standing after valemont delivery=" + ostAfterVal);
            Sides.stand(s, u, "ostrand", 30 - ostAfterVal, "check restore east");

            // Ostrand Tverd contract: 1.3x pay, 25% advance, refuses Western Bulwark with exact message
            long balBeforeOst = ed.balance(u);
            ostTank = DefenseContracts.sign(p, acct, "ostrand", Bloc.Role.TANK, 2, err);
            r.check("sign_ostrand_tank_e", ostTank != null && ostTank.item.equals("indcomplex:tank_e"), "failed: " + err[0]);
            if (ostTank != null) {
                long expOst = Math.round(DefenseBase.askP("tank_e") * 1.3) * 2L;
                long expOstAdv = Math.round(expOst * 0.25);
                r.check("ostrand_pay_1_3x", ostTank.winBid == expOst, "ostrand pay=" + ostTank.winBid);
                r.check("ostrand_adv_25pct", ed.balance(u) - balBeforeOst == expOstAdv, "ostrand advance mismatch");
                p.getInventory().clearContent();
                p.getInventory().add(DefenseOrigin.stamp(new ItemStack(Tank.TANK_ITEM.get()), "p:" + u));
                var wrongSide = DefenseContracts.deliver(p, ostTank);
                r.check("ostrand_refuses_bulwark", !wrongSide.ok() && wrongSide.message().contains("Ostrand flies and drives its own models: Tverd, not Bulwark"),
                        "wrong side msg: " + wrongSide.message());
            }

            // Failed contract takes advance back
            failTest = DefenseContracts.sign(p, acct, "ostrand", Bloc.Role.CARRIER, 2, err);
            if (failTest != null) {
                long adv = failTest.advanced;
                long balAfterSign = ed.balance(u);
                DefenseContracts.failed(s, failTest);
                r.check("failed_claws_back_advance", balAfterSign - ed.balance(u) == adv, "advance not clawed back on failure");
            }
        } finally {
            p.getInventory().clearContent();
            if (valTank != null) board.contracts.remove(valTank);
            if (ostTank != null) board.contracts.remove(ostTank);
            if (failTest != null) board.contracts.remove(failTest);
            board.setDirty();
            ed.add(u, savedBal - ed.balance(u), "check restore", Bank.day(s));
            ed.rep.put(u, savedRep);
            ed.setDirty();
        }
    }

    private static void checkOriginRoundtrips(Checks.Report r, ServerLevel lv) {
        ItemStack tankStack = DefenseOrigin.stamp(new ItemStack(Tank.TANK_ITEM.get()), "b:testco");
        VehicleBase v = Tank.TANK.get().create(lv);
        if (v != null) {
            v.defenseOrigin = DefenseOrigin.originOf(tankStack);
            CompoundTag nbt = new CompoundTag();
            v.saveWithoutId(nbt);
            VehicleBase v2 = Tank.TANK.get().create(lv);
            if (v2 != null) {
                v2.load(nbt);
                ItemStack packed = new ItemStack(Tank.TANK_ITEM.get());
                v2.stampHealth(packed, v2.maxHealth());
                r.check("origin_vehicle_roundtrip", DefenseOrigin.isCompanyBuilt(packed) && DefenseOrigin.originOf(packed).equals("b:testco"),
                        "vehicle origin lost on save/load/packUp");
            }
        }

        BlockPos sp = lv.getSharedSpawnPos().offset(1860, 215, 1860);
        try {
            lv.setBlock(sp, Sentry.CRAM_E.get().defaultBlockState(), 3);
            if (lv.getBlockEntity(sp) instanceof SentryBE be) {
                be.defenseOrigin = "b:testco";
                CompoundTag saved = be.saveWithoutMetadata(lv.registryAccess());
                be.defenseOrigin = "";
                be.loadWithComponents(saved, lv.registryAccess());
                ItemStack out = be.itemFor();
                r.check("origin_sentry_roundtrip", DefenseOrigin.isCompanyBuilt(out) && out.is(Sentry.CRAM_E_ITEM.get()),
                        "sentry_cram_e origin lost on save/load");
            }
        } finally {
            lv.setBlock(sp, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static void checkChainPlanning(Checks.Report r, MinecraftServer s, ServerLevel lv, ServerPlayer p) {
        UUID u = p.getUUID();
        ContractBoard board = ContractBoard.get(s);
        PropertyData pd = PropertyData.get(lv);
        BlockPos origin = lv.getSharedSpawnPos().offset(1900, 210, 1900);
        Claim testClaim = new Claim(Claim.Kind.DEED, 943043);
        testClaim.x0 = origin.getX() - 4; testClaim.x1 = origin.getX() + 60;
        testClaim.z0 = origin.getZ() - 4; testClaim.z1 = origin.getZ() + 40;
        testClaim.owner = u; testClaim.business = "Defense Chain Check";
        MachineType[] mts = {MachineType.HEAVY_VEHICLE_LINE, MachineType.VEHICLE_LINE};
        List<BlockPos> placedMachines = new ArrayList<>();
        ContractBoard.Contract tankContract = null, mbContract = null;
        try {
            pd.deeds.add(testClaim);
            for (int x = 0; x < 45; x++) for (int z = 0; z < 25; z++) {
                lv.setBlock(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int dy = 0; dy < 8; dy++) lv.setBlock(origin.offset(x, dy, z), Blocks.AIR.defaultBlockState(), 2);
            }
            int xOff = 2;
            for (MachineType mt : mts) {
                BlockPos pos = origin.offset(xOff, 0, 2);
                xOff += mt.w + 3;
                placeMultiblock(lv, pos, Direction.NORTH, mt);
                placedMachines.add(pos);
                if (lv.getBlockEntity(pos) instanceof ProductionMachineBlockEntity be) {
                    ShopRegistry.touchNow(be);
                    String key = lv.dimension().location() + "|" + pos.asLong();
                    ShopRegistry.Rec rec = ShopRegistry.get(s).recs.get(key);
                    if (rec != null) rec.owner = u;
                }
            }
            // Plan a signed Valemont Bulwark tank contract via ChainNet
            tankContract = new ContractBoard.Contract();
            tankContract.id = board.nextId++; tankContract.kind = ContractBoard.BID; tankContract.tier = 4;
            tankContract.issuer = DefenseContracts.issuer("valemont"); tankContract.item = "indcomplex:tank";
            tankContract.qty = 1; tankContract.budget = tankContract.winBid = 3_600_000L;
            tankContract.state = ContractBoard.S_AWARDED; tankContract.winner = u; tankContract.winnerName = p.getGameProfile().getName();
            tankContract.closeAt = Bank.now(s); tankContract.deliverBy = Bank.now(s) + 5 * ContractBoard.DAY;
            board.contracts.add(tankContract);

            CompoundTag tankState = ChainNet.state(p, tankContract.id, "", true);
            var tankRows = tankState.getList("rows", 10);
            boolean sawHull = false, sawGun = false, sawFcs = false;
            for (var t : tankRows) {
                String it = ((CompoundTag) t).getString("item");
                if (it.equals("indcomplex:armored_hull")) sawHull = true;
                if (it.equals("indcomplex:heavy_gun")) sawGun = true;
                if (it.equals("indcomplex:fire_control_set")) sawFcs = true;
            }
            r.check("chain_plans_tank", tankRows.size() > 1 && sawHull && sawGun && sawFcs,
                    "chain tank rows missing components (rows=" + tankRows.size() + ")");
            r.check("chain_tank_no_stuck", tankState.getInt("stuck") == 0,
                    "chain tank has stuck rows: " + tankState.getInt("stuck"));

            // Plan a signed Valemont missile_battery contract via ChainNet
            mbContract = new ContractBoard.Contract();
            mbContract.id = board.nextId++; mbContract.kind = ContractBoard.BID; mbContract.tier = 4;
            mbContract.issuer = DefenseContracts.issuer("valemont"); mbContract.item = "indcomplex:missile_battery";
            mbContract.qty = 1; mbContract.budget = mbContract.winBid = 5_700_000L;
            mbContract.state = ContractBoard.S_AWARDED; mbContract.winner = u; mbContract.winnerName = p.getGameProfile().getName();
            mbContract.closeAt = Bank.now(s); mbContract.deliverBy = Bank.now(s) + 5 * ContractBoard.DAY;
            board.contracts.add(mbContract);

            CompoundTag mbState = ChainNet.state(p, mbContract.id, "", true);
            var mbRows = mbState.getList("rows", 10);
            boolean sawInt = false, sawMc = false, sawCr = false;
            for (var t : mbRows) {
                String it = ((CompoundTag) t).getString("item");
                if (it.equals("indcomplex:interceptor_missile")) sawInt = true;
                if (it.equals("indcomplex:mission_computer")) sawMc = true;
                if (it.equals("indcomplex:compact_radar")) sawCr = true;
            }
            r.check("chain_plans_mb", mbRows.size() > 1 && sawInt && sawMc && sawCr,
                    "chain missile_battery rows missing components (rows=" + mbRows.size() + ")");
            r.check("chain_mb_no_stuck", mbState.getInt("stuck") == 0,
                    "chain missile_battery has stuck rows: " + mbState.getInt("stuck"));
        } finally {
            if (tankContract != null) board.contracts.remove(tankContract);
            if (mbContract != null) board.contracts.remove(mbContract);
            board.setDirty();
            for (int i = 0; i < placedMachines.size(); i++) {
                clearMultiblock(lv, placedMachines.get(i), Direction.NORTH, mts[i]);
                ShopRegistry.get(s).recs.remove(lv.dimension().location() + "|" + placedMachines.get(i).asLong());
            }
            for (int x = 0; x < 45; x++) for (int z = 0; z < 25; z++) {
                lv.setBlock(origin.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 2);
            }
            pd.deeds.remove(testClaim);
            pd.setDirty();
        }
    }

    private static boolean jobUses(Job j, String path) {
        Item target = Prices.item(Prices.ind(path));
        for (Job.Input in : j.inputs()) {
            for (ItemStack st : in.ingredient().getItems()) if (st.is(target)) return true;
        }
        return false;
    }
}
