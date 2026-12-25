/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.indcomplex.core.Reg;
import net.indcomplex.gcode.MachineKind;
import net.indcomplex.machine.Machines;
import net.indcomplex.material.Materials;
import net.indcomplex.material.Metal;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Real G-code display shop: Desktop CNC Lathe + Mill, Program Card, Machined Part, Display Stand. GAME SIMULATION ONLY. */
public final class Cnc {
    private Cnc() {}
    public static final String BANNER = "Game simulation \u2014 not a real cut.";

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ProgramData>> PROGRAM =
            Reg.COMPONENTS.registerComponentType("program", b -> b.persistent(ProgramData.CODEC).networkSynchronized(ProgramData.STREAM));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PartData>> PART =
            Reg.COMPONENTS.registerComponentType("part_data", b -> b.persistent(PartData.CODEC).networkSynchronized(PartData.STREAM));

    public static final DeferredBlock<DesktopCncBlock> LATHE = Reg.BLOCKS.register("desktop_cnc_lathe",
            () -> new DesktopCncBlock(MachineKind.LATHE, Machines.machineProps()));
    public static final DeferredBlock<DesktopCncBlock> MILL = Reg.BLOCKS.register("desktop_cnc_mill",
            () -> new DesktopCncBlock(MachineKind.MILL, Machines.machineProps()));
    public static final DeferredBlock<DisplayStandBlock> STAND = Reg.BLOCKS.register("display_stand",
            () -> new DisplayStandBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2f, 6f)
                    .sound(SoundType.METAL).noOcclusion()));

    public static final DeferredItem<BlockItem> LATHE_ITEM = Reg.item("desktop_cnc_lathe", p -> new BlockItem(LATHE.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<BlockItem> MILL_ITEM = Reg.item("desktop_cnc_mill", p -> new BlockItem(MILL.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<BlockItem> STAND_ITEM = Reg.item("display_stand", p -> new BlockItem(STAND.get(), p), Reg.Tab.MACHINES);
    public static final DeferredItem<ProgramCardItem> PROGRAM_CARD = Reg.item("program_card", p -> new ProgramCardItem(p.stacksTo(1)), Reg.Tab.MACHINES);
    public static final DeferredItem<MachinedPartItem> MACHINED_PART = Reg.item("machined_part", p -> new MachinedPartItem(p.stacksTo(1)), Reg.Tab.PARTS);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DesktopCncBlockEntity>> DESKTOP_BE =
            Reg.BLOCK_ENTITIES.register("desktop_cnc", () -> BlockEntityType.Builder.of(DesktopCncBlockEntity::new, LATHE.get(), MILL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DisplayStandBlockEntity>> STAND_BE =
            Reg.BLOCK_ENTITIES.register("display_stand", () -> BlockEntityType.Builder.of(DisplayStandBlockEntity::new, STAND.get()).build(null));
    public static final DeferredHolder<MenuType<?>, MenuType<CncMenu>> MENU =
            Reg.MENUS.register("desktop_cnc", () -> IMenuTypeExtension.create(CncMenu::new));

    // ---- client hooks (set by the client setup class; harmless no-ops on a dedicated server) ----
    public static Consumer<CncNet.OpenEditorPacket> OPEN_EDITOR = p -> {};
    public static BiConsumer<net.minecraft.world.InteractionHand, ItemStack> OPEN_CARD_EDITOR = (h, s) -> {};
    public static Consumer<DesktopCncBlockEntity> CLIENT_TICK = be -> {};

    public static void init(IEventBus modBus) {
        modBus.addListener(Cnc::payloads);
        NeoForge.EVENT_BUS.addListener(CncCommands::register);
    }

    private static void payloads(RegisterPayloadHandlersEvent e) { CncNet.register(e); }

    // ---- materials ----
    /** Material id for a stock item (metal ingot or block), or null when the item is not usable stock. */
    public static String materialOf(ItemStack s) {
        if (s.isEmpty()) return null;
        Item it = s.getItem();
        for (Metal m : Metal.values()) {
            if (Materials.INGOT.containsKey(m) && it == Materials.INGOT.get(m).get()) return m.id;
            if (Materials.BLOCK.containsKey(m) && it == Materials.BLOCK.get(m).get().asItem()) return m.id;
        }
        if (it == Items.COPPER_INGOT || it == Items.COPPER_BLOCK) return "copper";
        if (it == Items.IRON_INGOT || it == Items.IRON_BLOCK) return "iron";
        return null;
    }

    public static ItemStack stockItem(String material, int count) {
        for (Metal m : Metal.values()) if (m.id.equals(material)) return new ItemStack(Materials.INGOT.get(m).get(), count);
        return new ItemStack("iron".equals(material) ? Items.IRON_INGOT : Items.COPPER_INGOT, count);
    }

    public static String materialName(String id) {
        for (Metal m : Metal.values()) if (m.id.equals(id)) return m.display;
        return id.isEmpty() ? "Metal" : Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    /** Render tint (RGB) per material; bright so the shaded piece reads as polished metal. */
    public static int materialColor(String id) {
        return switch (id) {
            case "steel" -> 0xB4BCC8;
            case "aluminum" -> 0xE2E8F0;
            case "titanium" -> 0xA9A4C4;
            case "nickel" -> 0xDAD4B4;
            case "inconel" -> 0x8C8272;
            case "copper" -> 0xE09058;
            case "iron" -> 0xC6C6C6;
            default -> 0xC8CED6;
        };
    }

    // ---- program helpers ----
    private static final Pattern LATHE_HDR = Pattern.compile("\\bD[=:]?\\s*[\\d.]+\\s+L[=:]?\\s*[\\d.]+");
    private static final Pattern MILL_HDR = Pattern.compile("\\bX[=:]?\\s*[\\d.]+\\s+Y[=:]?\\s*[\\d.]+\\s+Z[=:]?\\s*[\\d.]+");

    /** Machine kind named by the (STOCK ...) header, or null if there is none. */
    public static MachineKind guessKind(String text) {
        if (text == null) return null;
        for (String line : text.split("\r?\n|\r")) {
            String u = line.toUpperCase();
            int i = u.indexOf("STOCK");
            if (i < 0 || u.indexOf('(') < 0 || u.indexOf('(') > i) continue;
            String rest = u.substring(i + 5);
            Matcher m = MILL_HDR.matcher(rest);
            if (m.find()) return MachineKind.MILL;
            if (LATHE_HDR.matcher(rest).find()) return MachineKind.LATHE;
        }
        return null;
    }

    /** Pages of a Book & Quill or a written book joined with newlines; null if the stack is not a book. */
    public static String bookText(ItemStack s) {
        if (s.isEmpty()) return null;
        if (s.is(Items.WRITABLE_BOOK)) {
            var c = s.get(DataComponents.WRITABLE_BOOK_CONTENT);
            return c == null ? "" : c.getPages(false).collect(Collectors.joining("\n"));
        }
        if (s.is(Items.WRITTEN_BOOK)) {
            var c = s.get(DataComponents.WRITTEN_BOOK_CONTENT);
            return c == null ? "" : c.getPages(false).stream().map(Component::getString).collect(Collectors.joining("\n"));
        }
        return null;
    }
}
