/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.ListPaid;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.brand.Brand;
import net.indcomplex.machine.brand.Brands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;

final class EconomyCheck {
    private EconomyCheck() {}

    static void run(Checks.Report r) {
        var server = r.server;
        long day = Bank.day(server);

        // every machine of E01-E21
        Object[][] dear = {{MachineType.DRILL_TAP, 12_500L, 18_000L}, {MachineType.LATHE_15, 14_500L, 22_000L}, {MachineType.CYL_GRINDER, 18_000L, 27_000L},
                {MachineType.FIVE_AXIS_SMALL, 19_000L, 28_000L}, {MachineType.GEAR_HOBBER, 21_000L, 32_000L}, {MachineType.INJECTION_MOLDER, 24_000L, 36_000L},
                {MachineType.SINKER_EDM, 26_000L, 36_000L}, {MachineType.FORGING_PRESS, 28_000L, 40_000L}, {MachineType.FIVE_AXIS_MILL, 28_000L, 40_000L},
                {MachineType.WELD_CELL, 42_000L, 65_000L}, {MachineType.VACUUM_FURNACE, 48_000L, 75_000L}, {MachineType.VTL, 48_000L, 75_000L},
                {MachineType.BIG_BORE_LATHE, 62_000L, 95_000L}, {MachineType.FIVE_AXIS_LARGE, 72_000L, 110_000L}, {MachineType.METAL_PRINTER, 85_000L, 130_000L},
                {MachineType.BAR_FED_LATHE, 90_000L, 140_000L}, {MachineType.LASER_CELL, 110_000L, 160_000L}, {MachineType.HMC, 120_000L, 180_000L},
                {MachineType.GANTRY_MILL, 130_000L, 200_000L}, {MachineType.ROBOTIC_LINE, 200_000L, 300_000L}, {MachineType.VEHICLE_LINE, 90_000L, 180_000L}};
        for (Object[] e : dear) {
            MachineType t = (MachineType) e[0];
            long was = (Long) e[1], now = (Long) e[2];
            String id = Prices.ind(t.id);
            ItemStack owned = stack(id), bought = ListPaid.stamp(stack(id));
            r.check("E " + t.id + " lists at " + now, Prices.base(id) == now && t.price == now && ListPaid.old(t) == was, Prices.base(id));
            long most = best(id, day, owned);
            most = Math.max(most, PriceRules.counterPays(owned, 1_000_000_000L));
            r.check("E " + t.id + " owned from before is worth " + was + " and never sells for that much", PriceRules.value(owned) == was
                    && PriceRules.value(bought) == now && most < was, PriceRules.value(owned) + " / " + PriceRules.value(bought) + ", best sale " + most);
            var state = ((BlockItem) bought.getItem()).getBlock().defaultBlockState();
            var be = ((net.minecraft.world.level.block.EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
            bought.set(Brands.BRAND.get(), "grindlow");
            be.applyComponentsFromItemStack(bought);
            var drops = Block.getDrops(state, server.overworld(), BlockPos.ZERO, be);
            ItemStack drop = drops.isEmpty() ? ItemStack.EMPTY : drops.get(0);
            r.check("E " + t.id + " placed and broken keeps brand and bought price", !drop.isEmpty() && Brands.of(drop) == Brand.GRINDLOW
                    && drop.getOrDefault(ListPaid.LIST_PAID.get(), 0L) == now, Brands.of(drop) + " " + drop.get(ListPaid.LIST_PAID.get()));
        }

        // F spindles
        String[] sp = {"spindle_upgrade_2", "spindle_upgrade_3"};
        long[] spWas = {1_400, 3_000}, spNow = {4_000, 10_000};
        for (int i = 0; i < 2; i++) {
            String id = Prices.ind(sp[i]);
            ItemStack owned = stack(id), made = ListPaid.stamp(stack(id));
            long old = meridian(id, day, owned), neu = meridian(id, day, made);
            r.check("F " + sp[i] + " lists at " + spNow[i], Prices.base(id) == spNow[i], Prices.base(id));
            r.check("F " + sp[i] + " owned from before sells on its old value " + spWas[i] + " (meridian 88%, a nation may pay up to 1.55x)", PriceRules.value(owned) == spWas[i]
                    && old >= spWas[i] * 0.75 && old <= spWas[i] * 1.05 && best(id, day, owned) <= spWas[i] * 1.55, old + ", best " + best(id, day, owned));
            r.check("F " + sp[i] + " made now sells at 65% of " + spNow[i], neu >= spNow[i] * 0.55 && neu <= spNow[i] * 0.78, neu);
            noLoop(r, "F", id, day, made);
        }

        // V military vehicles
        String[] veh = {"pickup_truck", "forklift", "apc"};
        long[] list = {12_000, 7_500, 30_000};
        for (int i = 0; i < 3; i++) {
            String id = Prices.ind(veh[i]);
            ItemStack fresh = stack(id), used = stack(id);
            CompoundTagHolder.mark(used);
            r.check("V " + veh[i] + " lists at " + list[i], Prices.base(id) == list[i], Prices.base(id));
            long f = best(id, day, fresh), u = best(id, day, used);
            r.check("V " + veh[i] + " used one is bid at about 30% of list", u > 0 && u <= list[i] * 0.36 && u < f * 0.4
                    && PriceRules.value(used) == Math.round(list[i] * 0.3), u + " used, " + f + " new");
            noLoop(r, "V", id, day, fresh);
        }

        SupplyCapCheck.run(r);

        // silicon ores
        String raw = Prices.ind("raw_silicon");
        for (String p : new String[]{"silicon_ore", "deepslate_silicon_ore"}) {
            String id = Prices.ind(p);
            long ore = best(id, day, ItemStack.EMPTY), of = best(raw, day, ItemStack.EMPTY);
            r.check("silicon: " + p + " has a buyer, under two raw silicon (no shop sells it, so no loop)", ore > 0 && ore < of * 2, ore + " against " + of);
        }

        // lines for single changes go below, one block each, far enough apart to take one out again

        // ---- L1 orders ----
        long now = server.overworld().getGameTime();
        Object[] cheap = Contracts.feeSample(true, now), hard = Contracts.feeSample(false, now);
        r.check("L1 a basic part order has a smaller fee", cheap != null && (long) cheap[1] > 0 && (long) cheap[1] < (long) cheap[2], java.util.Arrays.toString(cheap));
        r.check("L1 an advanced order keeps its fee", hard != null && hard[1].equals(hard[2]), java.util.Arrays.toString(hard));
        r.check("L1 goods over $1,400 (tier 2) keep the full fee", Contracts.basicFee(15_000, 1_406.25) == 15_000 && Contracts.basicFee(15_000, 182) == 5_206, Contracts.basicFee(15_000, 182));


        // ---- L2 dividends ----
        r.check("L2 dividends below the cap are unchanged", Stocks.dividend(4_000_000) == 16_000 && Stocks.dividend(5_000_000) == 20_000, Stocks.dividend(4_000_000));
        r.check("L2 above $5,000,000 of shares nothing more is paid", Stocks.dividend(50_000_000) == 20_000, Stocks.dividend(50_000_000));


        // ---- L3 bail and fines ----
        int[] plain = net.indcomplex.law.LawConfig.upgraded(500, 400, 0), hand = net.indcomplex.law.LawConfig.upgraded(800, 250, 0), later = net.indcomplex.law.LawConfig.upgraded(500, 400, 1);
        r.check("L3 old default amounts become $2,000 and $1,500", plain[0] == 2000 && plain[1] == 1500, plain[0] + " " + plain[1]);
        r.check("L3 amounts set by hand stay", hand[0] == 800 && hand[1] == 250 && later[0] == 500 && later[1] == 400, hand[0] + " " + hand[1]);


        // nation desk: a round of ammunition is valued as ammunition, not as a gun
        for (String p : new String[]{"pistol_ammo", "rifle_ammo", "shotgun_shells"}) r.check("nation desk values " + p + " at $9 a round", net.indcomplex.factions.Diplomacy.unit(Prices.ind(p)) == 9, net.indcomplex.factions.Diplomacy.unit(Prices.ind(p)));

        // a vehicle that was an army's: bid at no more than the old list price, and it stays so
        String apc = Prices.ind("apc");
        ItemStack army = stack(apc), mine = stack(apc);
        CompoundTagHolder.mark(mine);
        var at = new net.minecraft.nbt.CompoundTag(); at.putFloat("Health", 1); at.putBoolean("Army", true);
        army.set(DataComponents.CUSTOM_DATA, CustomData.of(at));
        r.check("V a hotwired army APC is worth its old $2,296, your own used one $9,000", PriceRules.value(army) == 2296 && PriceRules.value(mine) == 9000, PriceRules.value(army) + " / " + PriceRules.value(mine));
        r.check("V a hotwired army APC is bid at about the old price", best(apc, day, army) <= 2296 * 1.55, best(apc, day, army));
        var v = net.indcomplex.vehicles.Vehicles.APC.get().create(server.overworld());
        v.setFaction("ostrand", 7);
        ItemStack packed = new ItemStack(net.indcomplex.vehicles.Vehicles.APC_ITEM.get());
        v.stampHealth(packed, 5);
        r.check("V packing an army's vehicle marks the item", packed.get(DataComponents.CUSTOM_DATA).copyTag().getBoolean("Army"), packed.get(DataComponents.CUSTOM_DATA));

        // for the report: what the best buyer pays for a spindle made now, against its parts
        for (String p : new String[]{"spindle_upgrade_2", "spindle_upgrade_3"}) {
            String id = Prices.ind(p);
            net.indcomplex.IndComplex.LOG.info("economy035b spindle {} made now: best bid {} shop {}", p, best(id, day, ListPaid.stamp(stack(id))), PriceRules.cheapest(id, day));
        }
        for (String p : new String[]{"silicon_ore", "deepslate_silicon_ore"}) r.check("silicon: no shop sells " + p + " (buy, place and mine with fortune)", !PriceRules.shopSells(Prices.ind(p)), OrderPay.soldBy(Prices.ind(p)));

        // ---- end ----
    }

    /** No crafting recipe, and no buyer pays as much as a shop asks. */
    private static void noLoop(Checks.Report r, String n, String id, long day, ItemStack made) {
        long shop = PriceRules.cheapest(id, day), sale = Math.max(best(id, day, made), PriceRules.counterPays(made, 1_000_000_000L));
        int recipes = 0;
        for (RecipeHolder<?> h : r.server.getRecipeManager().getRecipes())
            if (!h.value().isSpecial() && Prices.idOf(h.value().getResultItem(r.server.registryAccess()).getItem()).equals(id)) recipes++;
        r.check(n + " " + Prices.path(id) + ": no buy and sell loop, no crafting recipe", recipes == 0 && (shop <= 0 || sale <= shop * 0.85 + 1),
                "shop " + shop + ", best sale " + sale + ", recipes " + recipes);
    }

    private static long best(String id, long day, ItemStack s) {
        long top = 0;
        for (var b : Prices.bids(id, day, s, "")) top = Math.max(top, b.unit());
        for (String who : Shops.IN_PERSON_ONLY) for (var b : Prices.bids(id, day, s, who)) top = Math.max(top, b.unit());
        return top;
    }
    private static long meridian(String id, long day, ItemStack s) {
        for (var b : Prices.bids(id, day, s, "")) if (b.company().equals("meridian_motors")) return b.unit();
        return 0;
    }
    private static ItemStack stack(String id) {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)));
    }
    private static final class CompoundTagHolder {
        static void mark(ItemStack s) {
            var t = new net.minecraft.nbt.CompoundTag();
            t.putFloat("hp", 1);
            s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        }
    }
}
