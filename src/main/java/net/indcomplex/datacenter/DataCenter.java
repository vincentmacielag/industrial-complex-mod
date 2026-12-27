/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.Contracts;
import net.indcomplex.core.Shops;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.PartItem;
import net.indcomplex.machine.brand.PartSize;
import net.indcomplex.machine.brand.Sizing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

public final class DataCenter {
    private DataCenter() {}

    /** New items by id, in registration order (for buyers, the self check and the no-bonus list). */
    public static final Map<String, DeferredItem<? extends Item>> ITEMS = new LinkedHashMap<>();

    public static final boolean CHIPS = chips();
    private static boolean chips() {
        try { Class.forName("net.indcomplex.chips.Chips", false, DataCenter.class.getClassLoader()); return true; }
        catch (ClassNotFoundException e) { return false; }
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion();
    }
    public static final DeferredBlock<DcBlock> RACK = Reg.BLOCKS.register("server_rack", () -> new DcBlock(DcBlock.Kind.RACK, metal()));
    public static final DeferredBlock<DcBlock> CONSOLE = Reg.BLOCKS.register("dc_console", () -> new DcBlock(DcBlock.Kind.CONSOLE, metal().lightLevel(s -> 6)));
    public static final DeferredBlock<DcBlock> COOLER = Reg.BLOCKS.register("room_cooler", () -> new DcBlock(DcBlock.Kind.COOLER, metal()));
    public static final DeferredBlock<DcBlock> UPS = Reg.BLOCKS.register("ups_unit", () -> new DcBlock(DcBlock.Kind.UPS, metal()));
    public static final DeferredBlock<DcBlock> CHILLER = Reg.BLOCKS.register("chiller_plant", () -> new DcBlock(DcBlock.Kind.CHILLER, metal()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DcBE>> BE = Reg.BLOCK_ENTITIES.register("data_center",
            () -> BlockEntityType.Builder.of(DcBE::new, RACK.get(), CONSOLE.get(), COOLER.get(), UPS.get(), CHILLER.get()).build(null));

    private static DeferredItem<Item> part(String id, String material) {
        DeferredItem<Item> it = Reg.item(id, p -> new PartItem(material, p), new Item.Properties(), Reg.Tab.PARTS);
        ITEMS.put(id, it);
        return it;
    }
    private static void block(String id, DeferredBlock<DcBlock> b) {
        ITEMS.put(id, Reg.item(id, p -> new BlockItem(b.get(), p) {
            @Override public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
                out.add(Component.translatable("tooltip.indcomplex." + id));
            }
        }, Reg.Tab.MACHINES));
    }

    /** An input by item id, looked up when first used (chips, screens and keyboards are registered elsewhere). */
    private static Job.Input in(String id, int n) {
        ResourceLocation key = ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id);
        return new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.get(key)), n);
    }
    private static void job(String id, MachineType.Kind kind, int tier, PartSize size, int out, int secs, Job.Input... ins) {
        DeferredItem<? extends Item> item = ITEMS.get(id);
        Jobs.register(new Job(id, item, out, kind, tier, List.of(ins), secs * 20, null, true));
        Sizing.job(id, size);
    }

    public static void init(IEventBus modBus) {
        String[][] parts = {{"pc_fan", "Plastic"}, {"fiber_cable", "Glass"}, {"patch_cable", "Copper"}, {"heat_sink", "Aluminum"}, {"computer_case", "Steel"},
                {"server_chassis", "Steel"}, {"rack_frame", "Steel"}, {"capacitor_set", "Aluminum"}, {"cpu_cooler", "Aluminum"}, {"motherboard", "Electronics"},
                {"memory_module", "Electronics"}, {"hard_drive", "Electronics"}, {"storage_drive", "Electronics"}, {"power_supply", "Electronics"},
                {"network_card", "Electronics"}, {"rack_pdu", "Electronics"}, {"router", "Electronics"}, {"network_switch", "Electronics"},
                {"server_service_kit", "Electronics"}, {"desktop_computer", "Electronics"}, {"compute_server", "Electronics"}, {"storage_server", "Electronics"}};
        for (String[] p : parts) part(p[0], p[1]);
        if (CHIPS) part("ai_server", "Electronics");
        block("server_rack", RACK);
        block("dc_console", CONSOLE);
        block("room_cooler", COOLER);
        block("ups_unit", UPS);
        block("chiller_plant", CHILLER);

        MachineType.Kind MOLD = MachineType.Kind.MOLD, EL = MachineType.Kind.ELECTRONICS;
        String petg = "petg_spool", steel = "steel_plate", alu = "aluminum_plate";
        job("pc_fan", MOLD, 1, PartSize.S, 4, 8, in(petg, 1), in("minecraft:copper_ingot", 4));
        job("fiber_cable", MOLD, 1, PartSize.S, 4, 8, in("minecraft:glass", 4), in(petg, 1));
        job("patch_cable", MOLD, 1, PartSize.S, 4, 8, in("minecraft:copper_ingot", 2), in(petg, 1));
        job("heat_sink", MachineType.Kind.MILLING, 1, PartSize.S, 2, 10, in("aluminum_ingot", 3));
        job("computer_case", MachineType.Kind.BEND, 1, PartSize.M, 2, 10, in(steel, 3), in("plastic_housing", 2));
        job("server_chassis", MachineType.Kind.BEND, 1, PartSize.M, 1, 16, in(steel, 2), in(alu, 2), in("pc_fan", 4));
        job("rack_frame", MachineType.Kind.WELD, 2, PartSize.M, 1, 20, in(steel, 6), in("steel_ingot", 4));
        job("capacitor_set", EL, 2, PartSize.S, 8, 8, in(alu, 1), in(petg, 1));
        job("cpu_cooler", EL, 2, PartSize.S, 2, 10, in("heat_sink", 2), in("pc_fan", 2));
        job("motherboard", EL, 2, PartSize.S, 1, 24, in("circuit_board", 2), in("logic_chip", 2), in("capacitor_set", 2), in("connector_set", 2));
        job("memory_module", EL, 2, PartSize.S, 2, 12, in("circuit_board", 1), in("memory_chip", 4));
        job("hard_drive", EL, 2, PartSize.S, 1, 14, in(alu, 1), in("circuit_board", 1), in("logic_chip", 1));
        job("storage_drive", EL, 2, PartSize.S, 1, 18, in("memory_chip", 2), in("logic_chip", 1), in("circuit_board", 1), in("electronics_enclosure", 1));
        job("power_supply", EL, 2, PartSize.S, 1, 16, in("power_chip", 2), in("capacitor_set", 2), in("circuit_board", 1), in("electronics_enclosure", 1), in("pc_fan", 1));
        job("network_card", EL, 2, PartSize.S, 2, 12, in("circuit_board", 1), in("logic_chip", 1), in("connector_set", 1));
        job("rack_pdu", EL, 2, PartSize.S, 1, 16, in("electronics_enclosure", 1), in("wiring_harness", 2), in("power_chip", 1), in("connector_set", 4));
        job("router", EL, 2, PartSize.S, 1, 24, in("circuit_board", 2), in("logic_chip", 2), in("network_card", 1), in("connector_set", 4), in("electronics_enclosure", 1));
        job("network_switch", EL, 3, PartSize.M, 1, 30, in("motherboard", 1), in("logic_chip", 4), in("power_supply", 1), in("connector_set", 4), in("fiber_cable", 2));
        job("server_service_kit", EL, 2, PartSize.S, 2, 12, in("pc_fan", 2), in("capacitor_set", 1), in("connector_set", 2), in("wiring_harness", 1));
        job("desktop_computer", EL, 2, PartSize.M, 1, 30, in("computer_case", 1), in("motherboard", 1), in("logic_chip", 4), in("cpu_cooler", 1),
                in("memory_module", 2), in("storage_drive", 1), in("power_supply", 1));
        job("compute_server", EL, 3, PartSize.M, 1, 45, in("server_chassis", 1), in("motherboard", 1), in("logic_chip", 8), in("cpu_cooler", 2),
                in("memory_module", 4), in("storage_drive", 1), in("power_supply", 2), in("network_card", 1));
        job("storage_server", EL, 3, PartSize.M, 1, 45, in("server_chassis", 1), in("motherboard", 1), in("logic_chip", 4), in("cpu_cooler", 1),
                in("memory_module", 2), in("hard_drive", 8), in("power_supply", 2), in("network_card", 1));
        if (CHIPS) job("ai_server", EL, 3, PartSize.M, 1, 90, in("server_chassis", 1), in("motherboard", 1), in("processor_chip", 2), in("cpu_cooler", 2),
                in("memory_module", 8), in("accelerator_card", 4), in("storage_drive", 2), in("power_supply", 4));
        job("server_rack", EL, 2, PartSize.M, 1, 20, in("rack_frame", 1), in("wiring_harness", 2), in("patch_cable", 4), in("rack_pdu", 1));
        job("dc_console", EL, 2, PartSize.M, 1, 30, in("desktop_computer", 1), in("monitor", 2), in("keyboard", 1), in("mouse", 1), in("router", 1), in("fiber_cable", 2));
        job("room_cooler", EL, 2, PartSize.M, 1, 40, in("cooling_pump_s", 1), in("pc_fan", 8), in("formed_chassis", 1), in("circuit_board", 1));

        job("ups_unit", EL, 2, PartSize.M, 1, 30, in("battery_pack", 4), in("power_chip", 4), in("capacitor_set", 2), in("formed_chassis", 1), in("circuit_board", 1));
        job("chiller_plant", EL, 3, PartSize.M, 1, 80, in("cooling_pump_s", 4), in("pc_fan", 16), in("formed_chassis", 2), in("wiring_harness", 2), in("circuit_board", 1));

        buyers();
        Shops.price("indcomplex:smt_line", MachineType.SMT_LINE.price, Prices.MACHINE);
        modBus.addListener(DcNet::register);
        NeoForge.EVENT_BUS.addListener(Hosting::tick);
        NeoForge.EVENT_BUS.addListener(Deals::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartingEvent e) -> orders());
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            if (DcBE.server(e.getItemStack()) && (Wear.condition(e.getItemStack()) < Wear.NEW || Wear.broken(e.getItemStack())))
                e.getToolTip().add(Component.translatable(Wear.broken(e.getItemStack()) ? "dc.indcomplex.tip_broken" : "dc.indcomplex.tip_worn", Wear.condition(e.getItemStack())));
            if (DcBE.server(e.getItemStack()))
                e.getToolTip().add(Component.translatable("dc.indcomplex.server_tip", Hosting.MAX_SERVERS));
        });
        Checks.add("data", DcCheck::run);
        Checks.add("datacenter_chips", DcChipsCheck::run);
    }

    private static void buyer(String company, double f, String... ids) {
        Set<String> s = new HashSet<>();
        for (String p : ids) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    private static void buyers() {
        buyer("meridian_motors", 0.88, "pc_fan", "fiber_cable", "patch_cable", "heat_sink", "computer_case", "server_chassis", "rack_frame", "capacitor_set",
                "cpu_cooler", "motherboard", "memory_module", "hard_drive", "storage_drive", "power_supply", "network_card", "rack_pdu", "router",
                "server_rack", "dc_console", "room_cooler", "server_service_kit", "ups_unit", "chiller_plant");
        buyer("meridian_motors", 0.9, "network_switch", "desktop_computer");
        buyer("atlas_aerospace", 0.9, "compute_server", "storage_server");
        if (CHIPS) buyer("fdpa", 0.9, "ai_server");
    }

    private static boolean ordersIn;

    /** The new items on the order board: at server start, when the config says whether this is switched on. */
    private static void orders() {
        if (ordersIn || !on()) return;
        ordersIn = true;
        if (CHIPS) Contracts.addPool("ai_server", 1, 2, "fdpa", 3, -1);
        Contracts.addPool("motherboard", 4, 12, "meridian_motors", 1, -1);
        Contracts.addPool("memory_module", 8, 24, "meridian_motors", 1, -1);
        Contracts.addPool("storage_drive", 4, 10, "meridian_motors", 1, -1);
        Contracts.addPool("power_supply", 4, 10, "meridian_motors", 1, -1);
        Contracts.addPool("desktop_computer", 2, 6, "meridian_motors", 2, -1);
        Contracts.addPool("network_switch", 2, 6, "atlas_aerospace", 2, -1);
        Contracts.addPool("compute_server", 2, 6, "atlas_aerospace", 2, -1);
        Contracts.addPool("storage_server", 1, 4, "atlas_aerospace", 2, -1);
    }

    /** Why this land cannot change hands now, or null: racks on it still hold servers or a switch. From the books, so nothing has to be loaded. */
    public static String handover(net.minecraft.server.MinecraftServer s, net.indcomplex.property.Claim c) {
        for (var e : DcData.get(s).nodes.entrySet()) {
            DcData.Node n = e.getValue();
            if (n.kind() != DcBlock.Kind.RACK || n.racked() == 0 && !n.sw()) continue;
            net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.of(e.getKey());
            if (c.contains(at.getX(), at.getZ()))
                return "Take the servers and switches out of your racks first (rack at " + at.getX() + ", " + at.getY() + ", " + at.getZ() + ").";
        }
        return null;
    }

    /** Set by the self-check to try the switched-off behaviour. */
    static boolean offForCheck;
    static boolean on() { return !offForCheck && net.indcomplex.core.Lanes.on("data"); }
    /** Whether a job waits because this is switched off: only the data center's own parts. */
    public static boolean held(String job) { return ITEMS.containsKey(job) && !on(); }

    /** All ids an order for which must pay no equipment bonus. */
    public static List<String> ids() { return new ArrayList<>(ITEMS.keySet()); }
}
