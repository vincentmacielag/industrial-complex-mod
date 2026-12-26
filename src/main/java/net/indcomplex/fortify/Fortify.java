/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.fortify;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.heavy.Heavy;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Parts;
import net.indcomplex.printing.Printing;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.function.Supplier;

public final class Fortify {
    private Fortify() {}
    private static final Logger LOG = LoggerFactory.getLogger("indcomplex");
    static void log(String msg, Object... args) { LOG.info("[emplace] " + msg, args); }

    private static DeferredHolder<EntityType<?>, EntityType<Emplaced>> gunType(String id) {
        return Reg.ENTITIES.register(id, () -> EntityType.Builder.<Emplaced>of(Emplaced::new, MobCategory.MISC)
                .sized(0.9f, 1.0f).clientTrackingRange(16).updateInterval(2).fireImmune().build(id));
    }
    public static final DeferredHolder<EntityType<?>, EntityType<Emplaced>> MG30 = gunType("emplacement_mg30"), RECOILLESS = gunType("emplacement_recoilless"),
            TOW = gunType("emplacement_tow"), SPIKE = gunType("emplacement_spike");
    public static final DeferredHolder<EntityType<?>, EntityType<RocketEntity>> ROCKET = Reg.ENTITIES.register("emplacement_rocket",
            () -> EntityType.Builder.<RocketEntity>of(RocketEntity::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(24).updateInterval(1).fireImmune().noSave().build("emplacement_rocket"));

    private static DeferredItem<EmplacementItem> gun(Gun g) { return Reg.item(g.item, p -> new EmplacementItem(g, p), Reg.Tab.DEFENSE); }
    public static final DeferredItem<EmplacementItem> MG30_ITEM = gun(Gun.MG30), RECOILLESS_ITEM = gun(Gun.RECOILLESS), TOW_ITEM = gun(Gun.TOW), SPIKE_ITEM = gun(Gun.SPIKE);
    public static final DeferredItem<Item> CAN_30 = Reg.item("ammo_30cal_can", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> SHELL = Reg.item("recoilless_shell", Item::new, new Item.Properties().stacksTo(16), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> TOW_MISSILE = Reg.item("tow_missile", Item::new, new Item.Properties().stacksTo(8), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> SPIKE_MISSILE = Reg.item("spike_missile", Item::new, new Item.Properties().stacksTo(8), Reg.Tab.DEFENSE);

    private static BlockBehaviour.Properties wall(MapColor c, float hard, SoundType s) { return BlockBehaviour.Properties.of().mapColor(c).strength(hard, 12f).sound(s).noOcclusion(); }
    public static final DeferredBlock<Block> SANDBAG = Reg.BLOCKS.register("emplacement_sandbag", () -> new FortifyBlocks.Wall(wall(MapColor.SAND, 1.5f, SoundType.SAND)));
    public static final DeferredBlock<Block> CONCRETE = Reg.BLOCKS.register("emplacement_concrete", () -> new FortifyBlocks.Wall(wall(MapColor.STONE, 4f, SoundType.STONE)));
    public static final DeferredItem<Item> SANDBAG_ITEM = Reg.item("emplacement_sandbag", p -> new FortifyBlocks.WallItem(SANDBAG.get(), p), Reg.Tab.DEFENSE);
    public static final DeferredItem<Item> CONCRETE_ITEM = Reg.item("emplacement_concrete", p -> new FortifyBlocks.WallItem(CONCRETE.get(), p), Reg.Tab.DEFENSE);

    public record Ammo(Supplier<? extends Item> item, int rounds) {}
    private static final Supplier<Item> BMG = () -> net.indcomplex.defense.DefItems.ITEMS.get("bmg_ammo").get(), CAN50 = () -> net.indcomplex.defense.DefItems.ITEMS.get("ammo_can_50").get();
    static List<Ammo> ammo(Gun g) {
        return switch (g) {
            case MG50 -> List.of(new Ammo(BMG, 1), new Ammo(CAN50, 150), new Ammo(net.indcomplex.sentry.Sentry.CAN_50, 250));
            case MG30 -> List.of(new Ammo(CAN_30, 250), new Ammo(() -> net.indcomplex.defense.GunType.ASSAULT.ammo(), 1));
            case RECOILLESS -> List.of(new Ammo(SHELL, 1));
            case TOW -> List.of(new Ammo(TOW_MISSILE, 1));
            case SPIKE -> List.of(new Ammo(SPIKE_MISSILE, 1));
        };
    }
    public static Item gunItem(Gun g) {
        return switch (g) {
            case MG50 -> net.indcomplex.defense.DefItems.HEAVY_MG.get();
            case MG30 -> MG30_ITEM.get();
            case RECOILLESS -> RECOILLESS_ITEM.get();
            case TOW -> TOW_ITEM.get();
            case SPIKE -> SPIKE_ITEM.get();
        };
    }
    static Emplaced create(Gun g, ServerLevel sl) {
        return switch (g) {
            case MG50 -> new net.indcomplex.heavy.HeavyMgEntity(Heavy.MG.get(), sl);
            case MG30 -> new Emplaced(MG30.get(), sl);
            case RECOILLESS -> new Emplaced(RECOILLESS.get(), sl);
            case TOW -> new Emplaced(TOW.get(), sl);
            case SPIKE -> new Emplaced(SPIKE.get(), sl);
        };
    }

    // 042 milbase: below
    public static boolean install(Gun g, ServerLevel sl, net.minecraft.core.BlockPos at, net.minecraft.core.Direction facing, java.util.UUID owner, Item ammo, int count, String link, String tag, boolean raised) {
        Emplaced e = create(g, sl);
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, facing.toYRot(), 0);
        e.place(owner, 0);
        if (count > 0) e.addAmmo(ammo, count);
        e.setLinkId(link);
        e.addTag(tag);
        if (raised) e.raise();
        return sl.addFreshEntity(e);
    }

    public static final String COMPANY = "bastion_ordnance";

    public static void init(IEventBus modBus) {
        modBus.addListener(FortifyNet::register);
        net.indcomplex.milbase.MountsCheck.register();   // 042 milbase
        NeoForge.EVENT_BUS.addListener(Fortify::commands);
        Companies.register(COMPANY, "Bastion Ordnance", Companies.Kind.SUPPLIER, "salesperson", "mounted weapons, their ammo and emplacement walls");
        String[][] prices = {{"mg_30cal", "14000"}, {"recoilless_rifle", "38000"}, {"tow_launcher", "95000"}, {"spike_launcher", "240000"},
                {"ammo_30cal_can", "600"}, {"recoilless_shell", "900"}, {"tow_missile", "4500"}, {"spike_missile", "14000"}};
        java.util.Set<String> sold = new java.util.HashSet<>();
        Shops.price("indcomplex:emplacement_sandbag", 40, Shops.ARMS); Shops.price("indcomplex:emplacement_concrete", 90, Shops.ARMS);
        sold.add("indcomplex:emplacement_sandbag"); sold.add("indcomplex:emplacement_concrete");
        for (String[] pr : prices) { Shops.price("indcomplex:" + pr[0], Long.parseLong(pr[1]), Shops.ARMS); sold.add("indcomplex:" + pr[0]); }
        Shops.SELLERS.put(COMPANY, (id, day) -> sold.contains(id) ? 1.0 : 0);
        Shops.BUYERS.put(COMPANY, (id, day) -> sold.contains(id) ? 0.6 : 0);

        Supplier<ItemLike> barrel = () -> Parts.get("rifle_barrel").get(), receiver = () -> Parts.get("receiver").get(), trigger = () -> Parts.get("trigger_group").get(),
                rail = () -> Parts.get("frame_rail").get(), gear = () -> Parts.get("gear").get(), spring = () -> Parts.get("spring_kit").get(), casing = () -> Parts.get("cartridge_case").get(),
                panel = () -> Parts.get("body_panel").get(), circuit = () -> Parts.CIRCUIT_BOARD.get(), harness = () -> Parts.WIRING_HARNESS.get(), battery = () -> Parts.BATTERY_PACK.get(),
                camera = () -> Printing.CAMERA.get(), sensor = () -> Printing.SENSOR_SUITE.get(), servo = () -> Printing.SERVO_PACK.get(),
                powder = () -> net.minecraft.world.item.Items.GUNPOWDER, nugget = () -> net.minecraft.world.item.Items.IRON_NUGGET, ingot = () -> net.minecraft.world.item.Items.IRON_INGOT,
                tnt = () -> net.minecraft.world.item.Items.TNT, copper = () -> net.minecraft.world.item.Items.COPPER_INGOT;
        job("mg_30cal", MG30_ITEM, 2, 60, Job.in(barrel, 1), Job.in(receiver, 2), Job.in(trigger, 1), Job.in(rail, 2), Job.in(spring, 1));
        job("recoilless_rifle", RECOILLESS_ITEM, 2, 100, Job.in(barrel, 3), Job.in(receiver, 2), Job.in(trigger, 1), Job.in(rail, 3), Job.in(panel, 1));
        job("tow_launcher", TOW_ITEM, 2, 160, Job.in(barrel, 2), Job.in(rail, 3), Job.in(gear, 3), Job.in(camera, 1), Job.in(circuit, 3), Job.in(harness, 2), Job.in(battery, 1));
        job("spike_launcher", SPIKE_ITEM, 2, 220, Job.in(barrel, 2), Job.in(rail, 3), Job.in(servo, 3), Job.in(sensor, 2), Job.in(camera, 2), Job.in(circuit, 5), Job.in(harness, 3), Job.in(battery, 2));
        job("ammo_30cal_can", CAN_30, 1, 35, Job.in(casing, 16), Job.in(powder, 20), Job.in(nugget, 24));
        job("recoilless_shell", SHELL, 1, 30, Job.in(casing, 4), Job.in(tnt, 1), Job.in(copper, 2));
        job("tow_missile", TOW_MISSILE, 2, 60, Job.in(panel, 1), Job.in(tnt, 2), Job.in(powder, 16), Job.in(circuit, 1), Job.in(harness, 1), Job.in(copper, 4));
        job("spike_missile", SPIKE_MISSILE, 2, 90, Job.in(panel, 1), Job.in(tnt, 2), Job.in(powder, 16), Job.in(sensor, 1), Job.in(circuit, 2), Job.in(ingot, 4));
    }
    private static void job(String id, Supplier<? extends Item> out, int tier, int seconds, Job.Input... in) {
        Jobs.register(new Job(id, out, 1, MachineType.Kind.ASSEMBLY, tier, List.of(in), seconds * 20, null, true));
    }

    // ------------------------------------------------------------------ /indc emplace test <kind>
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("emplace").requires(s -> s.hasPermission(2))
                .then(Commands.literal("test").then(Commands.argument("kind", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("mg50", "mg30", "recoilless", "tow", "spike"), b))
                        .executes(c -> test(c.getSource(), StringArgumentType.getString(c, "kind")))))));
    }

    private static int test(CommandSourceStack src, String kind) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        ServerLevel sl = p.serverLevel();
        Gun g = switch (kind) { case "mg50" -> Gun.MG50; case "mg30" -> Gun.MG30; case "recoilless" -> Gun.RECOILLESS; case "tow" -> Gun.TOW; case "spike" -> Gun.SPIKE; default -> null; };
        if (g == null) { src.sendFailure(Component.literal("Kinds: mg50 mg30 recoilless tow spike")); return 0; }
        Vec3 eye = p.getEyePosition();
        var hit = sl.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(32)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 at = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(4))
                : Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
        float yaw = Math.round(p.getYRot() / 90f) * 90f;
        // clear the last test scene
        for (Entity old : sl.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(at, at).inflate(100), x -> x.getTags().contains("indc_emplace_test"))) old.discard();
        Emplaced e = create(g, sl);
        e.moveTo(at.x, at.y, at.z, yaw, 0);
        e.place(p.getUUID(), g.max);
        e.addTag("indc_emplace_test");
        sl.addFreshEntity(e);
        // stand-in gunner: any Mob works (in the full mod a hired guard does this)
        Mob crew = EntityType.VILLAGER.create(sl);
        if (crew != null && g != Gun.SPIKE) {          // the Spike is left alone to show auto mode
            Vec3 s = e.crewSpot();
            crew.moveTo(s.x, s.y, s.z, yaw, 0);
            crew.setNoAi(true); crew.addTag("indc_emplace_test");
            sl.addFreshEntity(crew);
            e.setCrew(crew);
        }
        String enemy = switch (g) { case MG50, MG30 -> "indcomplex:pickup_truck"; case RECOILLESS -> "indcomplex:apc"; default -> "indcomplex:tank"; };
        Entity t = EntityType.byString(enemy).map(type -> type.create(sl)).orElse(null);
        if (t == null) { src.sendFailure(Component.literal("Missing entity " + enemy)); return 0; }
        Vec3 far = at.add(Vec3.directionFromRotation(0, yaw).scale(60));
        int y = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(far.x), (int) Math.floor(far.z));
        t.moveTo(far.x, y, far.z, yaw + 90, 0);
        t.addTag("indc_raid_test"); t.addTag("indc_emplace_test");
        sl.addFreshEntity(t);
        log("test {} gun at {} target {} at {}", g.kind, e.blockPosition().toShortString(), enemy, t.blockPosition().toShortString());
        src.sendSuccess(() -> Component.literal("Crewed " + g.title + " placed, enemy 60 blocks out."), false);
        return 1;
    }
}
