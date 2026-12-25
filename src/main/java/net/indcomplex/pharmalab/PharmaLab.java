/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharmalab;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PharmaLab {
    private PharmaLab() {}

    public static final String SUPPLIER = "bellcrest_lab_supply";

    /** The five released medicines (item paths). Orders take them only after the QC lab stamped them. */
    public static final List<String> PRODUCTS = List.of("allergy_tablets", "rehydration_salts", "saline_vials", "vaccine_vials", "injector_pens");

    public static DeferredBlock<AirUnitBlock> AIR_UNIT;
    static final String OFF = "Pharma labs are switched off on this server";
    /** The server's off switch for the whole lab (config features.lanesOff). Blocks, items, lot records and money stay. */
    public static boolean on() { return net.indcomplex.core.Lanes.on("pharma"); }
    private static final Set<String> SOLD = Set.of("indcomplex:formula_drum", "indcomplex:culture_media", "indcomplex:vial_pack",
            "indcomplex:pack_stock", "indcomplex:gmp_air_unit");

    public static void init(IEventBus modBus) {
        items();
        Companies.register(SUPPLIER, "Bellcrest Lab Supply", Companies.Kind.SUPPLIER, "chemist",
                "pharma lab supplies: formula drums, culture media, vial packs, pack stock, GMP air units");
        Shops.SELLERS.put(SUPPLIER, (id, day) -> on() && SOLD.contains(id) ? 1.0 : 0);
        PharmaLabJobs.load();
        pools();
        Checks.add("pharma", LabCheck::run);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> LabCommands.register(e));
    }

    private static void items() {
        AIR_UNIT = Reg.BLOCKS.register("gmp_air_unit", () -> new AirUnitBlock(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()));
        Reg.item("gmp_air_unit", p -> new BlockItem(AIR_UNIT.get(), p), new Item.Properties(), Reg.Tab.MACHINES);
        supply("formula_drum", "Supply for the Formulation Reactor.");
        supply("culture_media", "Supply for the Bioreactor Suite.");
        supply("vial_pack", "Supply for the Vial Filling Line.");
        supply("pack_stock", "Supply for the Packaging Line and the Stability Chamber.");
        part("powder_blend", "From the Formulation Reactor.");
        part("coated_tablet_lot", "From the Tablet Press and Coater. Next: Packaging Line.");
        part("stability_report", "From the Stability Chamber. Needed to pack vaccine vials and injector pens.");
        part("culture_batch", "From the Bioreactor Suite. Next: Chromatography Skid.");
        part("purified_protein", "From the Chromatography Skid. Next: Vial Filling Line.");
        part("saline_tray", "From the Vial Filling Line. Next: Packaging Line.");
        part("vaccine_tray", "From the Vial Filling Line. Next: Freeze Dryer.");
        part("lyo_tray", "From the Freeze Dryer. Next: Packaging Line.");
        part("injector_tray", "From the Vial Filling Line. Next: Packaging Line.");
        for (String p : PRODUCTS) {
            part(p + "_unreleased", "Packed but not checked. Orders will not take it.", "Run it through the Pharma QC Lab to release it.");
            part(p, "Released medicine once it shows Inspected, grade A or B.", "Made-up medicine for company orders.");
        }
    }

    private static void supply(String id, String use) {
        Reg.item(id, p -> new LabItem(p, use, "Sold by Bellcrest Lab Supply."), new Item.Properties(), Reg.Tab.PARTS);
    }
    private static void part(String id, String... lines) {
        Reg.item(id, p -> new LabItem(p, lines), new Item.Properties(), Reg.Tab.PARTS);
    }

    /** Company orders, grade B or better. */
    private static void pools() {
        Contracts.addPool("rehydration_salts", 64, 128, "meridian_pharma", 1, 1);
        Contracts.addPool("saline_vials", 48, 96, "calloway_therapeutics", 1, 1);
        Contracts.addPool("allergy_tablets", 64, 128, "meridian_pharma", 1, 1);
        Contracts.addPool("injector_pens", 9, 18, "kestrel_biosciences", 3, 1);
        Contracts.addPool("vaccine_vials", 24, 48, "halvorsen_biologics", 3, 1);
    }

    public static boolean isProduct(String itemId) {
        return itemId.startsWith("indcomplex:") && PRODUCTS.contains(itemId.substring(11));
    }

    /** True for one of the five medicines that the QC lab has not stamped: no order or company hand-in may take it. */
    public static boolean unreleased(ItemStack s, String itemId) {
        return isProduct(itemId) && !Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()));
    }

    /** The QC lab stamps what it releases. Called for every job output, also when room for it is worked out. */
    public static void mark(Job job, ItemStack out) {
        if (job.id().startsWith("lab_release_")) out.set(Machines.INSPECTED.get(), true);
    }

    /** A lab machine finished a cycle: keep the lot record. */
    public static void finished(ProductionMachineBlockEntity be, Job job, ItemStack out) {
        if (!(be.getLevel() instanceof net.minecraft.server.level.ServerLevel lv)) return;
        boolean packed = job.id().startsWith("lab_pack_"), release = job.id().startsWith("lab_release_");
        if (!packed && !release) return;
        MinecraftServer s = lv.getServer();
        String product = job.id().substring(packed ? "lab_pack_".length() : "lab_release_".length());
        UUID owner = owner(s, lv, be);
        long day = lv.getGameTime() / 24000L;
        if (packed) BatchData.get(s).add(product, out.getCount(), owner, day);
        else {
            Integer g = out.get(Machines.GRADE.get());
            BatchData.get(s).release(product, out.getCount(), g == null ? 1 : g, owner, day);
        }
    }

    private static UUID owner(MinecraftServer s, net.minecraft.server.level.ServerLevel lv, ProductionMachineBlockEntity be) {
        ShopRegistry.Rec r = ShopRegistry.get(s).recs.get(lv.dimension().location() + "|" + be.getBlockPos().asLong());
        if (r == null) return null;
        var claim = ShopRegistry.claimAt(s, r);
        return claim != null && claim.owner != null ? claim.owner : r.owner;
    }

    /** "" = this player has every lab machine of the chain; else the ones missing, cheapest first, for the locked row. */
    public static String need(MinecraftServer s, ServerPlayer p, Set<MachineType> chain) {
        if (!on()) return OFF;
        ShopRegistry reg = ShopRegistry.get(s);
        Set<String> have = new java.util.HashSet<>();
        for (ShopRegistry.Rec r : reg.mine(s, p)) have.add(r.snap.getString("typeId"));
        List<MachineType> miss = new ArrayList<>();
        for (MachineType m : chain) if (!have.contains(m.id)) miss.add(m);
        if (miss.isEmpty()) return "";
        miss.sort(java.util.Comparator.comparingLong(m -> m.price));
        long total = 0;
        StringBuilder b = new StringBuilder("Needs ");
        for (MachineType m : miss) {
            if (total > 0) b.append(", ");
            b.append(m.display);
            total += m.price;
        }
        return b.append(" (").append(net.indcomplex.economy.Money.fmt(total)).append(" together)").toString();
    }

    /** What one owner has: lab machines seen on their shop floor, how many pass the clean rule now (loaded ones only), lots released. */
    public record Report(int machines, int clean, int released) {}

    public static Report report(MinecraftServer s, UUID owner) {
        int machines = 0, clean = 0, released = 0;
        ShopRegistry reg = ShopRegistry.get(s);
        for (ShopRegistry.Rec r : new ArrayList<>(reg.recs.values())) {
            MachineType t = type(r.snap.getString("typeId"));
            if (t == null || t.kind != MachineType.Kind.PHARMALAB) continue;
            var claim = ShopRegistry.claimAt(s, r);
            if (!owner.equals(claim != null && claim.owner != null ? claim.owner : r.owner)) continue;
            machines++;
            ProductionMachineBlockEntity be = reg.loaded(s, r);
            if (be != null && (!CleanZone.needed(t) || CleanZone.problem(be.getLevel(), be.getBlockPos(), t.h) == null)) clean++;
        }
        for (BatchData.Lot l : BatchData.get(s).lots) if (l.state == BatchData.RELEASED && owner.equals(l.owner)) released++;
        return new Report(machines, clean, released);
    }

    static MachineType type(String id) {
        for (MachineType t : MachineType.values()) if (t.id.equals(id)) return t;
        return null;
    }

    static String name(String path) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", path)).getDescription().getString();
    }

    static long price(String path) { return Prices.base("indcomplex:" + path); }
}
