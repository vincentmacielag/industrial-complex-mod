/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Module entry: guns, missile launcher + missiles, launch pad + orbital rockets, satellite perks. */
public final class Defense {
    private Defense() {}

    // ---- data components ----
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> MAG =
            Reg.COMPONENTS.registerComponentType("mag", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockPos>> TARGET =
            Reg.COMPONENTS.registerComponentType("target", b -> b.persistent(BlockPos.CODEC).networkSynchronized(BlockPos.STREAM_CODEC));

    // ---- blocks / block entities / menus ----
    public static final DeferredBlock<MissileLauncherBlock> LAUNCHER_BLOCK =
            Machines.registerMultiblock(MachineType.MISSILE_LAUNCHER, MissileLauncherBlock::new, Reg.Tab.DEFENSE);
    public static final DeferredBlock<LaunchPadBlock> PAD_BLOCK =
            Machines.registerMultiblock(MachineType.LAUNCH_PAD, LaunchPadBlock::new, null)   /* 043: retired, satellite.Retired buys old ones back */;
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MissileLauncherBlockEntity>> LAUNCHER_BE =
            Reg.BLOCK_ENTITIES.register("missile_launcher", () -> BlockEntityType.Builder.of(MissileLauncherBlockEntity::new, LAUNCHER_BLOCK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LaunchPadBlockEntity>> PAD_BE =
            Reg.BLOCK_ENTITIES.register("launch_pad", () -> BlockEntityType.Builder.of(LaunchPadBlockEntity::new, PAD_BLOCK.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<LauncherMenu>> LAUNCHER_MENU =
            Reg.MENUS.register("missile_launcher", () -> IMenuTypeExtension.create((id, inv, buf) -> new LauncherMenu(id, inv, buf)));
    public static final DeferredHolder<MenuType<?>, MenuType<PadMenu>> PAD_MENU =
            Reg.MENUS.register("launch_pad", () -> IMenuTypeExtension.create((id, inv, buf) -> new PadMenu(id, inv, buf)));

    // ---- test range + engine stand ----
    private static final net.minecraft.world.level.block.state.BlockBehaviour.Properties props() {
        return net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().mapColor(net.minecraft.world.level.material.MapColor.METAL).strength(4f, 3600000f).noOcclusion();
    }
    private static <B extends net.minecraft.world.level.block.Block> DeferredBlock<B> prop(String id, java.util.function.Supplier<B> f) {
        DeferredBlock<B> b = Reg.BLOCKS.register(id, f);
        Reg.item(id, p -> new net.minecraft.world.item.BlockItem(b.get(), p), Reg.Tab.DEFENSE);
        return b;
    }
    public static final DeferredBlock<RangeTargetBlock> RANGE_BOARD = prop("range_target", () -> new RangeTargetBlock(RangeTargetBlock.Kind.BOARD, props()));
    public static final DeferredBlock<RangeTargetBlock> RANGE_HULK = prop("range_hulk", () -> new RangeTargetBlock(RangeTargetBlock.Kind.HULK, props()));
    public static final DeferredBlock<RangeTargetBlock> RANGE_RADAR = prop("range_radar", () -> new RangeTargetBlock(RangeTargetBlock.Kind.RADAR, props()));
    public static final DeferredBlock<RangeConsoleBlock> RANGE_CONSOLE = prop("range_console", () -> new RangeConsoleBlock(props()));
    public static final DeferredBlock<EngineStandBlock> ENGINE_STAND = prop("engine_test_stand", () -> new EngineStandBlock(props()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RangeTargetBlockEntity>> TARGET_BE =
            Reg.BLOCK_ENTITIES.register("range_target", () -> BlockEntityType.Builder.of(RangeTargetBlockEntity::new, RANGE_BOARD.get(), RANGE_HULK.get(), RANGE_RADAR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RangeConsoleBlockEntity>> CONSOLE_BE =
            Reg.BLOCK_ENTITIES.register("range_console", () -> BlockEntityType.Builder.of(RangeConsoleBlockEntity::new, RANGE_CONSOLE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EngineStandBlockEntity>> STAND_BE =
            Reg.BLOCK_ENTITIES.register("engine_test_stand", () -> BlockEntityType.Builder.of(EngineStandBlockEntity::new, ENGINE_STAND.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<StandMenu>> STAND_MENU =
            Reg.MENUS.register("engine_test_stand", () -> IMenuTypeExtension.create((id, inv, buf) -> new StandMenu(id, inv, buf)));

    // ---- entities ----
    public static final DeferredHolder<EntityType<?>, EntityType<TacticalMissileEntity>> MISSILE =
            Reg.ENTITIES.register("tactical_missile", () -> EntityType.Builder.<TacticalMissileEntity>of(TacticalMissileEntity::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f).clientTrackingRange(24).updateInterval(1).fireImmune().noSave().build("tactical_missile"));
    public static final DeferredHolder<EntityType<?>, EntityType<OrbitalRocketEntity>> ROCKET =
            Reg.ENTITIES.register("orbital_rocket", () -> EntityType.Builder.<OrbitalRocketEntity>of(OrbitalRocketEntity::new, MobCategory.MISC)
                    .sized(3.6f, 40f).clientTrackingRange(96).updateInterval(1).fireImmune().build("orbital_rocket"));

    public static final DeferredHolder<EntityType<?>, EntityType<RpgRocketEntity>> RPG_ROCKET =
            Reg.ENTITIES.register("rpg_rocket", () -> EntityType.Builder.<RpgRocketEntity>of(RpgRocketEntity::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune().noSave().build("rpg_rocket"));
    public static final DeferredHolder<EntityType<?>, EntityType<FragGrenadeEntity>> GRENADE =
            Reg.ENTITIES.register("frag_grenade", () -> EntityType.Builder.<FragGrenadeEntity>of(FragGrenadeEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f).clientTrackingRange(8).updateInterval(2).noSave().build("frag_grenade"));

    public static void init(IEventBus modBus) {
        DefItems.registerJobs();
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, DefConfig.SPEC, "indcomplex-defense.toml");
        modBus.addListener(DefNet::register);
        NeoForge.EVENT_BUS.addListener(DefCommands::register);
        NeoForge.EVENT_BUS.register(Defense.class);
        // satellite perks answer the shared hook
        Hooks.hasPerk = (p, perk) -> p.getServer() != null && Perks.get(p.getServer()).has(p.getUUID(), perk);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) Perks.sync(sp);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        Gunplay.serverTick(e.getServer());
        if (e.getServer().getTickCount() % 100 == 0)
            for (ServerPlayer p : e.getServer().getPlayerList().getPlayers())
                if (Perks.get(e.getServer()).has(p.getUUID(), "gps")) Perks.pushGps(p);
    }
}
