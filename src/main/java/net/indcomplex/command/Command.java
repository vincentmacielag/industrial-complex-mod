/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.core.Reg;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Command {
    private Command() {}

    public static final DeferredBlock<CommandConsoleBlock> CONSOLE = Reg.BLOCKS.register("command_console", () -> new CommandConsoleBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f, 6.0f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 7)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CommandConsoleBE>> CONSOLE_BE = Reg.BLOCK_ENTITIES.register("command_console",
            () -> BlockEntityType.Builder.of(CommandConsoleBE::new, CONSOLE.get()).build(null));
    static { Reg.item("command_console", p -> new BlockItem(CONSOLE.get(), p), Reg.Tab.MACHINES); }

    public static final DeferredBlock<VideoWallBlock> WALL = Reg.BLOCKS.register("video_wall_panel", () -> new VideoWallBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 5)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VideoWallBE>> WALL_BE = Reg.BLOCK_ENTITIES.register("video_wall_panel",
            () -> BlockEntityType.Builder.of(VideoWallBE::new, WALL.get()).build(null));
    static { Reg.item("video_wall_panel", p -> new BlockItem(WALL.get(), p), Reg.Tab.MACHINES); }

    public static final DeferredBlock<LockdownSwitchBlock> SWITCH = Reg.BLOCKS.register("lockdown_switch", () -> new LockdownSwitchBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LockdownSwitchBE>> SWITCH_BE = Reg.BLOCK_ENTITIES.register("lockdown_switch",
            () -> BlockEntityType.Builder.of(LockdownSwitchBE::new, SWITCH.get()).build(null));
    static { Reg.item("lockdown_switch", p -> new BlockItem(SWITCH.get(), p), Reg.Tab.MACHINES); }

    public static final net.neoforged.neoforge.registries.DeferredItem<NetworkKeyItem> KEY =
            Reg.item("network_key", p -> new NetworkKeyItem(p.stacksTo(1)), Reg.Tab.MACHINES);

    public static boolean on() { return net.indcomplex.core.Lanes.on("command"); }
    public static final String OFF_TEXT = "This is switched off on this server right now.";


    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Lockdown::ownerClick);   // before the key and the door itself
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, NetworkKeyItem::click);
        net.indcomplex.core.Checks.add("command_restart", CommandCheck::restart);
        NeoForge.EVENT_BUS.addListener(Lockdown::tick);
        net.indcomplex.doors.DoorControl.HELD = Lockdown::holds;
        modBus.addListener(CommandNet::register);
        net.indcomplex.core.Checks.add("command", CommandCheck::run);
    }
}
