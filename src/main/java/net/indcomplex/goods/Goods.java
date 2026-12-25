/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.goods;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.neoforged.neoforge.registries.DeferredItem;
import net.indcomplex.core.Shops;
import net.indcomplex.economy.Contracts;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachineItems.Upgrade;
import net.indcomplex.machine.MachineType.Kind;
import net.indcomplex.material.Metal;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;

import java.util.*;

public final class Goods {
    private Goods() {}

    public static final String LANE = "goods";
    /** Every job this module owns, in the order registered (inputs before what uses them). */
    static final List<String> JOBS = new ArrayList<>();

    /** Sold by the box, not by the hundred: the size class of a customer's order. */
    public static final Set<String> BOXED = Set.of("lathe_chuck", "precision_vise", "cordless_drill", "espresso_machine", "electric_guitar", "prosthetic_hand");
    /** This module's customers in the electronics customers system. */
    public static final Set<String> BUYERS = Set.of("thornbury_tool", "maplecourt_home", "riverbend_music", "harrowgate_medical");

    public static boolean on() { return Lanes.on(LANE); }

    public static void init(IEventBus modBus) {
        tooling();
        drill();
        home();
        medical();
        Checks.add(LANE, GoodsCheck::run);
    }

    public static boolean held(String jobId) { return !on() && JOBS.contains(jobId); }

    static void job(String id, Kind kind, int tier, float secs, Metal metal, Object... in) {
        List<Job.Input> ins = new ArrayList<>();
        for (int k = 0; k < in.length; k += 2) {
            String src = (String) in[k];
            ResourceLocation rl = ResourceLocation.parse(src.indexOf(':') >= 0 ? src : "indcomplex:" + src);
            ins.add(new Job.Input(() -> Ingredient.of(BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.BARRIER)), (Integer) in[k + 1]));
        }
        Jobs.register(new Job(id, () -> BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)), 1, kind, tier, List.copyOf(ins),
                Math.round(secs * 20), metal, false));
        JOBS.add(id);
    }

    static void buyer(String company, double f, String... paths) {
        Set<String> s = new HashSet<>();
        for (String p : paths) s.add("indcomplex:" + p);
        Shops.BUYERS.merge(company, (id, d) -> s.contains(id) ? f : 0, (a, b) -> (id, d) -> Math.max(a.of(id, d), b.of(id, d)));
    }

    // ---- 1: workholding and cutters ----

    private static void tooling() {
        Reg.item("chuck_jaws", Reg.Tab.PARTS);
        job("chuck_jaws", Kind.HEAT, 1, 20f, null, "steel_ingot", 4);
        job("end_mill_set", Kind.GRIND, 1, 24f, Metal.STEEL, "steel_ingot", 4, "nickel_ingot", 2);
        job("collet_set", Kind.TURNING, 1, 24f, Metal.STEEL, "steel_ingot", 5);
        job("lathe_chuck", Kind.TURNING, 2, 40f, Metal.STEEL, "chuck_jaws", 1, "steel_ingot", 6, "gear", 1);
        job("precision_vise", Kind.MILLING, 1, 36f, Metal.STEEL, "chuck_jaws", 1, "steel_plate", 2, "shaft", 1);
        buyer("meridian_motors", 0.88, "chuck_jaws", "end_mill_set", "collet_set", "lathe_chuck", "precision_vise");
        Contracts.addPool("end_mill_set", 2, 6, "hartmann_machine_tools", 1, -1);
        Contracts.addPool("collet_set", 2, 6, "hartmann_machine_tools", 1, -1);
        Contracts.addPool("lathe_chuck", 1, 3, "hartmann_machine_tools", 2, -1);
        Contracts.addPool("precision_vise", 1, 3, "hartmann_machine_tools", 2, -1);
    }

    // ---- 2: the cordless drill ----

    public static final DeferredItem<DrillItem> CORDLESS_DRILL = Reg.item("cordless_drill", DrillItem::new, Reg.Tab.PARTS);

    private static void drill() {
        Reg.item("drill_chuck", Reg.Tab.PARTS);
        Reg.item("planetary_gearset", Reg.Tab.PARTS);
        job("drill_chuck", Kind.TURNING, 1, 10f, Metal.STEEL, "steel_ingot", 2);
        job("planetary_gearset", Kind.GEAR, 2, 16f, Metal.STEEL, "gear", 3, "bushing", 2);
        job("cordless_drill", Kind.ASSEMBLY, 1, 30f, null, "brushless_motor_set", 1, "planetary_gearset", 1, "drill_chuck", 1, "plastic_housing", 2, "battery_pack", 1);
        buyer("meridian_motors", 0.88, "drill_chuck", "planetary_gearset");
        buyer("cornerstone_realty", 0.9, "cordless_drill");
        Contracts.addPool("cordless_drill", 2, 6, "cornerstone_realty", 1, -1);
        Contracts.addPool("planetary_gearset", 2, 8, "meridian_motors", 1, -1);
    }

    // ---- 3: shop and home goods ----

    public static final DeferredItem<GuitarItem> ELECTRIC_GUITAR = Reg.item("electric_guitar", GuitarItem::new, Reg.Tab.ECONOMY);
    public static DeferredBlock<GoodsBlock> MECH_KEYBOARD, ESPRESSO_MACHINE;
    static final int BEANS_PER_CUP = 3;

    private static DeferredBlock<GoodsBlock> block(String id, VoxelShape ns, VoxelShape ew, GoodsBlock.Use use) {
        DeferredBlock<GoodsBlock> b = Reg.BLOCKS.register(id, () -> new GoodsBlock(
                BlockBehaviour.Properties.of().strength(1.0f).sound(SoundType.METAL).noOcclusion(), ns, ew, use));
        Reg.item(id, p -> new BlockItem(b.get(), p), Reg.Tab.ECONOMY);
        return b;
    }

    private static void home() {
        Reg.item("knife_blade", Reg.Tab.PARTS);
        Reg.item("espresso_boiler", Reg.Tab.PARTS);
        Reg.item("key_switch_set", Reg.Tab.PARTS);
        Reg.item("keycap_set", Reg.Tab.PARTS);
        Reg.item("guitar_body", Reg.Tab.PARTS);
        Reg.item("guitar_neck", Reg.Tab.PARTS);
        Reg.item("guitar_pickup_set", Reg.Tab.PARTS);
        Reg.item("chef_knife", p -> new Item(p.stacksTo(1).component(DataComponents.TOOL, new Tool(List.of(
                Tool.Rule.minesAndDrops(List.of(Blocks.COBWEB), 15f), Tool.Rule.overrideSpeed(BlockTags.SWORD_EFFICIENT, 9f)), 1f, 0))), Reg.Tab.ECONOMY);
        MECH_KEYBOARD = block("mech_keyboard", Block.box(1, 0, 5, 15, 3, 11), Block.box(5, 0, 1, 11, 3, 15), (level, pos, p) ->
                level.playSound(null, pos, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.7f, 1.3f + level.random.nextFloat() * 0.6f));
        ESPRESSO_MACHINE = block("espresso_machine", Block.box(2, 0, 3, 14, 14, 13), Block.box(3, 0, 2, 13, 14, 14), Goods::brew);

        job("knife_blade", Kind.HEAT, 1, 12f, null, "steel_ingot", 2);
        job("chef_knife", Kind.GRIND, 1, 14f, Metal.STEEL, "knife_blade", 1, "minecraft:oak_planks", 2);
        job("espresso_boiler", Kind.TUBE, 1, 16f, null, "minecraft:copper_ingot", 6);
        job("espresso_machine", Kind.ASSEMBLY, 1, 30f, null, "espresso_boiler", 1, "circuit_board", 1, "steel_plate", 2, "plastic_housing", 1, "connector_set", 1);
        job("key_switch_set", Kind.MOLD, 2, 14f, null, "petg_spool", 1, "minecraft:copper_ingot", 2, "spring_kit", 1);
        job("keycap_set", Kind.MOLD, 2, 10f, null, "pla_spool", 2);
        job("mech_keyboard", Kind.ASSEMBLY, 1, 20f, null, "key_switch_set", 1, "keycap_set", 1, "circuit_board", 1, "aluminum_plate", 1);
        job("guitar_body", Kind.ROUTER, 1, 24f, null, "minecraft:oak_log", 3);
        job("guitar_neck", Kind.ROUTER, 1, 18f, null, "minecraft:oak_log", 1, "steel_ingot", 1);
        job("guitar_pickup_set", Kind.ASSEMBLY, 1, 14f, null, "minecraft:copper_ingot", 4, "minecraft:iron_ingot", 2);
        job("electric_guitar", Kind.ASSEMBLY, 1, 30f, null, "guitar_body", 1, "guitar_neck", 1, "guitar_pickup_set", 1, "connector_set", 1);

        buyer("meridian_motors", 0.88, "knife_blade", "espresso_boiler", "key_switch_set", "keycap_set", "guitar_body", "guitar_neck", "guitar_pickup_set");
        buyer("cornerstone_realty", 0.9, "chef_knife", "espresso_machine", "mech_keyboard", "electric_guitar");
        Contracts.addPool("chef_knife", 4, 12, "greenfield_farms", 0, -1);
        Contracts.addPool("espresso_machine", 2, 4, "cornerstone_realty", 1, -1);
        Contracts.addPool("mech_keyboard", 4, 10, "volt_wire", 1, -1);
        Contracts.addPool("electric_guitar", 1, 4, "cornerstone_realty", 1, -1);
    }

    /** Three cocoa beans in the hand make one Coffee. The beans are worth more than the cup, so it is no money maker. */
    private static void brew(Level level, BlockPos pos, Player p) {
        if (!on()) { say(p, "The espresso machine is switched off on this server."); return; }
        ItemStack held = p.getMainHandItem();
        if (!held.is(Items.COCOA_BEANS) || held.getCount() < BEANS_PER_CUP) { say(p, "Hold " + BEANS_PER_CUP + " cocoa beans and right-click to pull a coffee."); return; }
        Item coffee = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "coffee"));
        held.shrink(BEANS_PER_CUP);
        p.getInventory().placeItemBackInInventory(new ItemStack(coffee));
        level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.8f, 1.2f);
        if (level instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 6, 0.1, 0.1, 0.1, 0.01);
    }

    static void say(Player p, String text) { p.displayClientMessage(Component.literal(text), true); }

    // ---- 4: medical gear ----

    public static DeferredBlock<MriBlock> MRI_SCANNER;
    static final long SCAN_WAIT = 12_000;
    private static final String LAST_SCAN = "indcomplexMriAt";

    private static void medical() {
        Reg.item("mri_magnet_coil", Reg.Tab.PARTS);
        Reg.item("mri_gradient_coil", Reg.Tab.PARTS);
        Reg.item("mri_cryostat", Reg.Tab.PARTS);
        Reg.item("hip_stem", Reg.Tab.PARTS);
        Reg.item("hip_cup", Reg.Tab.PARTS);
        Reg.item("hip_implant", Reg.Tab.ECONOMY);
        Reg.item("prosthetic_hand", Reg.Tab.ECONOMY);
        MRI_SCANNER = Reg.BLOCKS.register("mri_scanner", () -> new MriBlock(
                BlockBehaviour.Properties.of().strength(1.0f).sound(SoundType.METAL).noOcclusion(), Goods::scan));
        Reg.item("mri_scanner", p -> new BlockItem(MRI_SCANNER.get(), p), Reg.Tab.ECONOMY);

        job("mri_magnet_coil", Kind.COIL, 2, 90f, null, "minecraft:copper_ingot", 48, "nickel_ingot", 16, "titanium_ingot", 8);
        job("mri_gradient_coil", Kind.ASSEMBLY, 1, 40f, null, "minecraft:copper_ingot", 24, "epoxy_resin", 2, "connector_set", 2);
        job("mri_cryostat", Kind.WELD, 2, 60f, null, "steel_plate", 12, "aluminum_plate", 10);
        job("mri_scanner", Kind.ASSEMBLY, 1, 180f, null, "mri_magnet_coil", 1, "mri_gradient_coil", 1, "mri_cryostat", 1, "monitor", 2, "circuit_board", 8, "wiring_harness", 4, "body_panel", 6);
        job("hip_stem", Kind.FORGE, 2, 24f, Metal.TITANIUM, "titanium_ingot", 2);
        job("hip_cup", Kind.TURNING, 2, 20f, Metal.TITANIUM, "titanium_ingot", 1);
        job("hip_implant", Kind.GRIND, 2, 30f, Metal.TITANIUM, "hip_stem", 1, "hip_cup", 1);
        job("prosthetic_hand", Kind.ASSEMBLY, 1, 60f, null, "servo_pack", 1, "drilled_bracket", 4, "circuit_board", 1, "plastic_housing", 2, "battery_pack", 1);

        buyer("meridian_motors", 0.88, "mri_magnet_coil", "mri_gradient_coil", "mri_cryostat");
        buyer("meridian_pharma", 0.9, "mri_scanner", "prosthetic_hand", "hip_implant", "hip_stem", "hip_cup");
        Contracts.addPool("hip_implant", 4, 12, "machinist_union", 2, -1);
        Contracts.addPool("prosthetic_hand", 1, 3, "meridian_pharma", 2, -1);
        Contracts.addPool("mri_scanner", 1, 1, "meridian_pharma", 3, -1);
        // hospital orders: Civic Health Trust (the hospital customer) orders implants and hands too
        buyer("civic_health", 0.88, "prosthetic_hand");
        Contracts.addPool("hip_implant", 2, 8, "civic_health", 2, -1);
        Contracts.addPool("prosthetic_hand", 1, 2, "civic_health", 2, -1);
    }

    /** One full scan each half Minecraft day: full health, and whatever was wrong with you is found and treated. */
    private static void scan(Level level, BlockPos pos, Player p) {
        if (!on()) { say(p, "The scanner is switched off on this server."); return; }
        long now = level.getServer().overworld().getGameTime(), last = p.getPersistentData().getLong(LAST_SCAN);
        if (p.getPersistentData().contains(LAST_SCAN) && now - last < SCAN_WAIT) { say(p, "Your last scan is still fresh. Come back in " + ((SCAN_WAIT - (now - last)) / 1200 + 1) + " min."); return; }
        p.getPersistentData().putLong(LAST_SCAN, now);
        List<Holder<MobEffect>> bad = new ArrayList<>();
        for (MobEffectInstance e : p.getActiveEffects()) if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) bad.add(e.getEffect());
        bad.forEach(p::removeEffect);
        p.setHealth(p.getMaxHealth());
        level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.2f, 1.8f);
        say(p, bad.isEmpty() ? "Scan clear. Health restored." : "Scan done: " + bad.size() + " problem" + (bad.size() == 1 ? "" : "s") + " treated. Health restored.");
    }

    private static boolean has(ProductionMachineBlockEntity be, Upgrade u) { return on() && be.has(u); }

    /** Extra speed from a vise and end mills (mills) or a chuck (lathes). One of each counts. */
    public static float speed(ProductionMachineBlockEntity be) {
        Kind k = be.machineType().kind;
        float s = 1f;
        if (k == Kind.MILLING && has(be, Upgrade.VISE)) s *= 1.15f;
        if (k == Kind.MILLING && has(be, Upgrade.END_MILL)) s *= 1.2f;
        if (k == Kind.TURNING && has(be, Upgrade.CHUCK)) s *= 1.2f;
        return s;
    }

    /** A collet set holds true: on lathes and mills about one part in three comes out a grade better. */
    public static boolean betterGrade(ProductionMachineBlockEntity be, float roll) {
        Kind k = be.machineType().kind;
        return (k == Kind.TURNING || k == Kind.MILLING) && has(be, Upgrade.COLLET) && roll < 0.35f;
    }

    /** End mills wear: one point for every finished cycle on a mill. */
    public static void wear(ProductionMachineBlockEntity be) {
        if (!on() || be.machineType().kind != Kind.MILLING) return;
        for (int i = ProductionMachineBlockEntity.UP0; i < ProductionMachineBlockEntity.UP0 + ProductionMachineBlockEntity.UP_N; i++) {
            ItemStack s = be.inv.getStackInSlot(i);
            if (!(s.getItem() instanceof MachineItems.UpgradeItem up) || up.upgrade != Upgrade.END_MILL) continue;
            ItemStack n = s.copy();
            n.setDamageValue(n.getDamageValue() + 1);
            be.inv.setStackInSlot(i, n.getDamageValue() >= n.getMaxDamage() ? ItemStack.EMPTY : n);
            return;   // only the set that is cutting
        }
    }
}
