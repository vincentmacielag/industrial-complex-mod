/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.sentry;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.defense.GunType;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.printing.Printing;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.function.Supplier;

public final class Sentry {
    private Sentry() {}

    public enum Kind {
        //     id             title                     range dmg   delay hp-ish eye   shots store  per  ... (store = internal rounds, 0 = ammo stays in the 4 slots, one item per shot)
        LIGHT("sentry_light", "Light Sentry", 24, 4.5f, 3, 1.05, 1, 0, 1, 2),
        HEAVY("sentry_heavy", "Heavy Sentry", 32, 11f, 6, 1.20, 1, 0, 1, 3),
        ROBOT("sentry_post", "Sentry Robot", 28, 6.5f, 4, 1.00, 1, 0, 1, 2),
        RIFLE("sentry_rifle", "Rifle Sentry (7.62x51)", 36, 7f, 2, 1.10, 1, 4000, 500, 3),
        S50("sentry_50", "Sniper Sentry (.50 BMG)", 64, 26f, 24, 1.25, 1, 1500, 250, 4),
        CRAM("sentry_cram", "CRAM Sentry (20 mm)", 44, 3.2f, 1, 1.45, 3, 9000, 1000, 6),
        BOFORS("sentry_bofors", "Bofors Sentry (50 mm)", 56, 13f, 8, 1.50, 1, 2400, 200, 6);
        public final String id, title; public final int range, delay, shots, store, per, defense; public final float damage; public final double eye;
        Kind(String id, String title, int range, float damage, int delay, double eye, int shots, int store, int per, int defense) {
            this.id = id; this.title = title; this.range = range; this.damage = damage; this.delay = delay; this.eye = eye; this.shots = shots; this.store = store; this.per = per; this.defense = defense; }
        public boolean stores() { return store > 0; }
        /** CRAM and Bofors shoot aircraft, drones, rockets and missiles; nobody else does. */
        public boolean aa() { return this == CRAM || this == BOFORS; }
        /** The can/belt item of a calibre sentry. */
        public Item can() { return switch (this) { case RIFLE -> CAN_762.get(); case S50 -> CAN_50.get(); case CRAM -> BELT_20.get(); case BOFORS -> CAN_50MM.get(); default -> null; }; }
        /** Damage multiplier of an ammo item for this turret, 0 = not accepted. Pistol rounds are weak, sniper rounds are the heavy sentry's big-bore load. */
        public float ammoMul(ItemStack s) {
            if (s.isEmpty()) return 0;
            if (stores()) return s.is(can()) ? 1f : 0;
            if (s.is(GunType.PISTOL.ammo())) return this == HEAVY ? 0 : 0.8f;
            if (s.is(GunType.ASSAULT.ammo())) return 1f;
            if (s.is(GunType.SNIPER.ammo())) return this == HEAVY ? 2.4f : 0;
            return 0;
        }
        public String ammoText() {
            return switch (this) { case HEAVY -> "Rifle ammo, Sniper ammo (x2.4 damage)"; case RIFLE -> "7.62x51 ammo box (" + per + " rounds), stores " + store;
                case S50 -> ".50 BMG ammo can (" + per + " rounds), stores " + store; case CRAM -> "20 mm CRAM belt (" + per + " rounds), stores " + store + ". Shoots missiles, rockets, drones and aircraft first";
                case BOFORS -> "50 mm HE flak can (" + per + " rounds), stores " + store + ". Flak against aircraft, drones, missiles and ground";
                default -> "Pistol ammo (weak), Rifle ammo"; };
        }
        public String ammoShort() {
            return switch (this) { case HEAVY -> "rifle / sniper ammo"; case RIFLE -> "7.62 boxes"; case S50 -> ".50 BMG cans"; case CRAM -> "20 mm belts"; case BOFORS -> "50 mm flak cans"; default -> "pistol / rifle ammo"; };
        }
    }

    public static final int OFF = 0, HOSTILE = 1, TRESPASS = 2, EVERYONE = 3;
    public static final String[] MODE_NAMES = {"Off", "Hostile mobs", "Trespassers", "Everyone not friendly"};

    static BlockBehaviour.Properties props(float hard) { return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(hard, 14f).sound(SoundType.METAL).noOcclusion(); }
    public static final DeferredBlock<SentryBlock> LIGHT = Reg.BLOCKS.register("sentry_light", () -> new SentryBlock(Kind.LIGHT, props(3f)));
    public static final DeferredBlock<SentryBlock> HEAVY = Reg.BLOCKS.register("sentry_heavy", () -> new SentryBlock(Kind.HEAVY, props(6f)));
    /** The robot's block has no item of its own: the sentry_robot product places it (see {@link #onUse}). */
    public static final DeferredBlock<SentryBlock> ROBOT = Reg.BLOCKS.register("sentry_post", () -> new SentryBlock(Kind.ROBOT, props(3.5f)));
    public static final DeferredBlock<SentryBlock> RIFLE = Reg.BLOCKS.register("sentry_rifle", () -> new SentryBlock(Kind.RIFLE, props(4f)));
    public static final DeferredBlock<SentryBlock> S50 = Reg.BLOCKS.register("sentry_50", () -> new SentryBlock(Kind.S50, props(6f)));
    public static final DeferredBlock<SentryBlock> CRAM = Reg.BLOCKS.register("sentry_cram", () -> new SentryBlock(Kind.CRAM, props(8f)));
    public static final DeferredBlock<SentryBlock> BOFORS = Reg.BLOCKS.register("sentry_bofors", () -> new SentryBlock(Kind.BOFORS, props(9f)));
    public static final DeferredItem<SentryItem> RIFLE_ITEM = Reg.item("sentry_rifle", p -> new SentryItem(RIFLE.get(), Kind.RIFLE, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<SentryItem> S50_ITEM = Reg.item("sentry_50", p -> new SentryItem(S50.get(), Kind.S50, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<SentryItem> CRAM_ITEM = Reg.item("sentry_cram", p -> new SentryItem(CRAM.get(), Kind.CRAM, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<SentryItem> BOFORS_ITEM = Reg.item("sentry_bofors", p -> new SentryItem(BOFORS.get(), Kind.BOFORS, p), Reg.Tab.DEFENSE);
    /** Ammo boxes, cans and belts: one item = many rounds, emptied into the turret's internal store. */
    public static final DeferredItem<Item> CAN_762 = Reg.item("ammo_762_box", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> CAN_50 = Reg.item("ammo_50bmg_can", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> BELT_20 = Reg.item("ammo_20mm_belt", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> CAN_50MM = Reg.item("ammo_50mm_flak_can", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<SentryItem> LIGHT_ITEM = Reg.item("sentry_light", p -> new SentryItem(LIGHT.get(), Kind.LIGHT, p), Reg.Tab.DEFENSE);
    public static final DeferredItem<SentryItem> HEAVY_ITEM = Reg.item("sentry_heavy", p -> new SentryItem(HEAVY.get(), Kind.HEAVY, p), Reg.Tab.DEFENSE);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SentryBE>> BE =
            Reg.BLOCK_ENTITIES.register("sentry", () -> BlockEntityType.Builder.of(SentryBE::new, LIGHT.get(), HEAVY.get(), ROBOT.get(), RIFLE.get(), S50.get(), CRAM.get(), BOFORS.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<SentryMenu>> MENU =
            Reg.MENUS.register("sentry", () -> IMenuTypeExtension.create(SentryMenu::new));

    public static final String COMPANY = "aegis_sentry";
    static final java.util.Set<String> ALL_SOLD = java.util.Set.of("indcomplex:sentry_light", "indcomplex:sentry_heavy", "indcomplex:sentry_rifle", "indcomplex:sentry_50", "indcomplex:sentry_cram",
            "indcomplex:sentry_bofors", "indcomplex:ammo_762_box", "indcomplex:ammo_50bmg_can", "indcomplex:ammo_20mm_belt", "indcomplex:ammo_50mm_flak_can");
    public static final long LIGHT_PRICE = 32000, HEAVY_PRICE = 120000;

    /** Block item with a tooltip that explains the property rule. */
    public static final class SentryItem extends BlockItem {
        final Kind kind;
        SentryItem(SentryBlock b, Kind k, Properties p) { super(b, p); kind = k; }
        @Override public void appendHoverText(ItemStack s, Item.TooltipContext c, List<Component> tip, TooltipFlag f) {
            tip.add(Component.literal("Range " + kind.range + " m, ammo: " + kind.ammoText()).withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Right-click it for ammo, modes and friends. Sneak + empty hand picks it up.").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Full modes only on property you own; anywhere else it shoots hostile mobs only.").withStyle(ChatFormatting.GOLD));
        }
    }

    // ------------------------------------------------------------------ rules hook
    private static final ThreadLocal<Boolean> GUARD_SHOT = ThreadLocal.withInitial(() -> false);
    /** Set by {@link SentryBE} only while it shoots a trespasser inside its owner's own claim; read by Rules.onDamage (respawn protection veto). */
    static void guardShot(boolean on) { GUARD_SHOT.set(on); }
    public static boolean guardShotNow(LivingEntity victim) { return GUARD_SHOT.get(); }

    // ------------------------------------------------------------------ init
    public static void init(IEventBus modBus) {
        net.indcomplex.core.Checks.add("sentrygang", SentryGangCheck::run);
        modBus.addListener(SentryNet::register);
        modBus.addListener((RegisterCapabilitiesEvent e) ->
                e.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BE.get(), (be, side) -> be.hopperView()));
        NeoForge.EVENT_BUS.addListener(Sentry::onUse);
        NeoForge.EVENT_BUS.addListener(SentryCommands::register);
        // market: Aegis Sentry Systems sells both turrets and ammo (Tablet > Market)
        Companies.register(COMPANY, "Aegis Sentry Systems", Companies.Kind.SUPPLIER, "salesperson", "sentry turrets and sentry ammo, delivered");
        Shops.price("indcomplex:sentry_light", LIGHT_PRICE, Shops.ARMS);
        Shops.price("indcomplex:sentry_heavy", HEAVY_PRICE, Shops.ARMS);
        for (String[] pr : new String[][]{{"sentry_rifle", "55000"}, {"sentry_50", "135000"}, {"sentry_cram", "265000"}, {"sentry_bofors", "320000"},
                {"ammo_762_box", "900"}, {"ammo_50bmg_can", "1500"}, {"ammo_20mm_belt", "3400"}, {"ammo_50mm_flak_can", "2600"}})
            Shops.price("indcomplex:" + pr[0], Long.parseLong(pr[1]), Shops.ARMS);
        Shops.SELLERS.put(COMPANY, (id, day) -> ALL_SOLD.contains(id) || id.equals("indcomplex:pistol_ammo") || id.equals("indcomplex:rifle_ammo") || id.equals("indcomplex:sniper_ammo") ? 1.0 : 0);
        Shops.BUYERS.put(COMPANY, (id, day) -> ALL_SOLD.contains(id) ? 0.6 : 0);   // players can sell turrets and ammo back
        // craftable from the printed housing route (Assembly Bay)
        Supplier<? extends net.minecraft.world.level.ItemLike> circuit = Parts.CIRCUIT_BOARD, battery = Parts.BATTERY_PACK, harness = Parts.WIRING_HARNESS;
        Supplier<? extends net.minecraft.world.level.ItemLike> housing = () -> Printing.SENTRY_HOUSING.get(), servo = () -> Printing.SERVO_PACK.get(),
                camera = () -> Printing.CAMERA.get(), sensor = () -> Printing.SENSOR_SUITE.get(),
                barrel = () -> Parts.get("rifle_barrel").get(), trigger = () -> Parts.get("trigger_group").get();
        Jobs.register(new Job("sentry_light", LIGHT_ITEM, 1, MachineType.Kind.ASSEMBLY, 1, List.of(Job.in(housing, 1), Job.in(servo, 2), Job.in(camera, 1),
                Job.in(barrel, 1), Job.in(trigger, 1), Job.in(circuit, 2), Job.in(battery, 1), Job.in(harness, 1)), 90 * 20, null, true));
        Jobs.register(new Job("sentry_heavy", HEAVY_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(housing, 2), Job.in(servo, 4), Job.in(sensor, 1), Job.in(camera, 2),
                Job.in(barrel, 2), Job.in(trigger, 1), Job.in(circuit, 3), Job.in(battery, 3), Job.in(harness, 2)), 150 * 20, null, true));
        Supplier<? extends net.minecraft.world.level.ItemLike> receiver = () -> Parts.get("receiver").get(), casing = () -> Parts.get("cartridge_case").get(), panel = () -> Parts.get("body_panel").get(),
                gear = () -> Parts.get("gear").get();
        Jobs.register(new Job("sentry_rifle", RIFLE_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(housing, 1), Job.in(servo, 2), Job.in(camera, 1), Job.in(barrel, 1), Job.in(receiver, 1),
                Job.in(trigger, 1), Job.in(circuit, 2), Job.in(battery, 1), Job.in(harness, 1)), 110 * 20, null, true));
        Jobs.register(new Job("sentry_50", S50_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(housing, 2), Job.in(servo, 3), Job.in(sensor, 1), Job.in(camera, 2), Job.in(barrel, 2),
                Job.in(receiver, 2), Job.in(trigger, 1), Job.in(circuit, 3), Job.in(battery, 2), Job.in(harness, 2)), 170 * 20, null, true));
        Jobs.register(new Job("sentry_cram", CRAM_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(housing, 3), Job.in(servo, 6), Job.in(sensor, 2), Job.in(camera, 2), Job.in(barrel, 6),
                Job.in(receiver, 3), Job.in(gear, 6), Job.in(circuit, 5), Job.in(battery, 4), Job.in(harness, 4)), 240 * 20, null, true));
        Jobs.register(new Job("sentry_bofors", BOFORS_ITEM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(housing, 3), Job.in(servo, 4), Job.in(sensor, 1), Job.in(camera, 1), Job.in(barrel, 2),
                Job.in(receiver, 4), Job.in(panel, 4), Job.in(gear, 4), Job.in(circuit, 3), Job.in(battery, 3), Job.in(harness, 3)), 260 * 20, null, true));
        Supplier<? extends net.minecraft.world.level.ItemLike> powder = () -> net.minecraft.world.item.Items.GUNPOWDER, nugget = () -> net.minecraft.world.item.Items.IRON_NUGGET,
                ingot = () -> net.minecraft.world.item.Items.IRON_INGOT;
        Jobs.register(new Job("ammo_762_box", CAN_762, 1, MachineType.Kind.ASSEMBLY, 1, List.of(Job.in(casing, 24), Job.in(powder, 32), Job.in(nugget, 40)), 40 * 20, null, true));
        Jobs.register(new Job("ammo_50bmg_can", CAN_50, 1, MachineType.Kind.ASSEMBLY, 1, List.of(Job.in(casing, 24), Job.in(powder, 40), Job.in(ingot, 8)), 50 * 20, null, true));
        Jobs.register(new Job("ammo_20mm_belt", BELT_20, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(casing, 48), Job.in(powder, 64), Job.in(ingot, 16), Job.in(harness, 1)), 80 * 20, null, true));
        Jobs.register(new Job("ammo_50mm_flak_can", CAN_50MM, 1, MachineType.Kind.ASSEMBLY, 2, List.of(Job.in(casing, 40), Job.in(powder, 64), Job.in(ingot, 20), Job.in(() -> net.minecraft.world.item.Items.REDSTONE, 8)), 80 * 20, null, true));
    }

    /** Right-click the ground with the printed Sentry Robot product to stand it up as a patrolling guard (the item is used up). */
    static void onUse(PlayerInteractEvent.RightClickBlock e) {
        ItemStack st = e.getItemStack();
        if (e.getHand() != InteractionHand.MAIN_HAND || !st.is(Printing.SENTRY_ROBOT.get())) return;
        e.setCanceled(true); e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getLevel().isClientSide || !(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel lv)) return;
        BlockPos at = e.getPos().relative(e.getFace() == null ? Direction.UP : e.getFace());
        if (!lv.getBlockState(at).canBeReplaced() || !lv.getBlockState(at.below()).isFaceSturdy(lv, at.below(), Direction.UP)) {
            p.displayClientMessage(Component.literal("Sentry Robot needs flat ground."), true); return;
        }
        lv.setBlock(at, ROBOT.get().defaultBlockState(), 3);
        if (lv.getBlockEntity(at) instanceof SentryBE be) be.setOwner(p);
        if (!p.getAbilities().instabuild) st.shrink(1);
        p.displayClientMessage(Component.literal("Sentry Robot deployed. Right-click it to load ammo."), true);
    }
}
