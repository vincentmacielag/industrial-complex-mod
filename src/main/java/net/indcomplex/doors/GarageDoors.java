/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.doors;

import java.util.function.Predicate;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.*;

public final class GarageDoors {
    private GarageDoors() {}

    public static final List<String> STYLES = List.of("steel", "white", "red", "wood", "glass");
    /** size name -> {width, height, styles sold in that size} */
    public record Size(String name, int w, int h, List<String> styles) {}
    public static final List<Size> SIZES = List.of(
            new Size("3x3", 3, 3, STYLES), new Size("5x4", 5, 4, STYLES), new Size("7x5", 7, 5, List.of("steel", "white", "red")));

    public static final Map<String, DeferredBlock<DoorPanelBlock>> PANELS = new LinkedHashMap<>();
    public static final Map<String, DeferredItem<Item>> DOOR_ITEMS = new LinkedHashMap<>();   // "steel_3x3" -> whole door
    public static DeferredBlock<DoorButtonBlock> BUTTON;
    public static DeferredBlock<DoorKeypadBlock> KEYPAD;
    public static DeferredItem<Item> REMOTE;

    private static long price(String style) {
        return switch (style) { case "white" -> 28; case "red" -> 29; case "wood" -> 30; case "glass" -> 40; default -> 25; };
    }

    public static void init(IEventBus modBus) {
        for (String s : STYLES) {
            var b = Reg.BLOCKS.registerBlock("garage_door_" + s, DoorPanelBlock::new, BlockBehaviour.Properties.of()
                    .mapColor(s.equals("wood") ? MapColor.WOOD : s.equals("red") ? MapColor.COLOR_RED : MapColor.METAL)
                    .strength(3f, 6f).sound(s.equals("wood") ? SoundType.WOOD : SoundType.METAL)
                    .noOcclusion().dynamicShape().pushReaction(PushReaction.BLOCK).isViewBlocking((st, l, p) -> false).isSuffocating((st, l, p) -> false));
            PANELS.put(s, b);
            Reg.item("garage_door_" + s, q -> new DoorPanelItem(b.get(), q), new Item.Properties(), Reg.Tab.ECONOMY);
            Shops.price("indcomplex:garage_door_" + s, price(s), Shops.BLOCK);
        }
        for (Size z : SIZES) for (String s : z.styles()) {
            String id = "garage_door_" + s + "_" + z.name();
            DOOR_ITEMS.put(s + "_" + z.name(), Reg.item(id, q -> new DoorItem(s, z.w(), z.h(), q), new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY));
            Shops.price("indcomplex:" + id, price(s) * z.w() * z.h() + 15L * z.w(), Shops.BLOCK);
        }
        BlockBehaviour.Properties plate = BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5f, 6f).sound(SoundType.METAL)
                .noCollission().noOcclusion().pushReaction(PushReaction.DESTROY);
        BUTTON = Reg.BLOCKS.registerBlock("garage_door_button", DoorButtonBlock::new, plate);
        KEYPAD = Reg.BLOCKS.registerBlock("garage_door_keypad", DoorKeypadBlock::new, plate);
        Reg.item("garage_door_button", q -> new BlockItem(BUTTON.get(), q), new Item.Properties(), Reg.Tab.ECONOMY);
        Reg.item("garage_door_keypad", q -> new BlockItem(KEYPAD.get(), q), new Item.Properties(), Reg.Tab.ECONOMY);
        REMOTE = Reg.item("garage_remote", RemoteItem::new, new Item.Properties().stacksTo(1), Reg.Tab.ECONOMY);
        Shops.price("indcomplex:garage_door_button", 20, Shops.BLOCK);
        Shops.price("indcomplex:garage_door_keypad", 90, Shops.BLOCK);
        Shops.price("indcomplex:garage_remote", 60, Shops.BLOCK);

        modBus.addListener(DoorNet::register);
        NeoForge.EVENT_BUS.addListener(DoorCommands::register);
        DoorEvents.init();
    }

    public static BlockState state(String style, Direction facing) {
        DeferredBlock<DoorPanelBlock> b = PANELS.get(style);
        if (b == null) throw new IllegalArgumentException("no garage door style " + style);
        return b.get().defaultBlockState().setValue(DoorPanelBlock.FACING, facing).setValue(DoorPanelBlock.LIFT, 0);
    }

    // ------------------------------------------------------------------ for buildings

    /**
     * Where the blocks go. A plain {@code c::set} lambda stamps without looking (world builders putting up a NEW building). Anything that
     * can read too ({@link #cells}, or the Level version below) is checked first.
     */
    public interface Cells {
        void set(int x, int y, int z, BlockState s);
        /** What is there now; null = this target cannot be read, so nothing is checked. */
        default BlockState get(int x, int y, int z) { return null; }
    }

    /** A checked target from a canvas: {@code GarageDoors.cells(c::set, c::get)}. */
    public static Cells cells(Cells set, Reader get) {
        return new Cells() {
            @Override public void set(int x, int y, int z, BlockState s) { set.set(x, y, z, s); }
            @Override public BlockState get(int x, int y, int z) { return get.get(x, y, z); }
        };
    }

    public interface Reader { BlockState get(int x, int y, int z); }

    /** What a door may replace unless the caller says otherwise: air, grass, water and the old scenery shutter. A wall is not: name it. */
    public static boolean free(BlockState s) {
        return s.isAir() || s.canBeReplaced() || BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("loading_bay_shutter");
    }

    /**
     * A closed door plus its two wall buttons. (x, y, z) = the bottom cell with the smallest x/z; the width (2..9) runs +x for a door facing
     * north/south and +z for east/west, height 2..6; {@code facing} = outside. The wall should continue past the +x/+z end of the door:
     * the outside button goes one step out from that wall cell, the inside button one step in, both at y+1.
     * A target that can be read is checked first: false = blocked (see {@link #problem}) and NOTHING was changed.
     */
    public static boolean place(Cells out, int x, int y, int z, int width, int height, Direction facing, String style) {
        return place(out, x, y, z, width, height, facing, style, true);
    }

    public static boolean place(Cells out, int x, int y, int z, int width, int height, Direction facing, String style, boolean buttons) {
        return place(out, x, y, z, width, height, facing, style, buttons, GarageDoors::free);
    }

    /** {@code mayReplace}: what the opening may be cut out of (e.g. the building's own wall block). The room behind must be free regardless. */
    public static boolean place(Cells out, int x, int y, int z, int width, int height, Direction facing, String style, boolean buttons,
                                Predicate<BlockState> mayReplace) {
        if (problem(out, x, y, z, width, height, facing, style, mayReplace) != null) return false;
        BlockState s = state(style, facing);
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        for (int i = 0; i < width; i++) for (int j = 0; j < height; j++) out.set(x + (alongX ? i : 0), y + j, z + (alongX ? 0 : i), s);
        if (!buttons) return true;
        int bx = x + (alongX ? width : 0), bz = z + (alongX ? 0 : width);
        BlockState b = BUTTON.get().defaultBlockState();
        for (Direction f : new Direction[]{facing, facing.getOpposite()}) {   // a button never overwrites something: no room = no button
            int px = bx + f.getStepX(), pz = bz + f.getStepZ();
            BlockState now = out.get(px, y + 1, pz);
            if (now == null || free(now) || now.is(BUTTON.get())) out.set(px, y + 1, pz, b.setValue(DoorButtonBlock.FACING, f));
        }
        return true;
    }

    /**
     * Why no door fits here, or null if it does. Checked: the size; every cell of the opening is the same door already or may be
     * replaced; the cells 1 deep behind (the door's travel and the way through) and 1 deep in front are free; no door of the same style
     * and facing touches the rectangle (the two would become one). Always null for a target that cannot be read.
     */
    public static String problem(Cells at, int x, int y, int z, int width, int height, Direction facing, String style, Predicate<BlockState> mayReplace) {
        if (!STYLES.contains(style) || facing.getAxis().isVertical()) return "unknown style or direction";
        if (width < 2 || width > 9 || height < 2 || height > 6) return "size must be 2-9 wide and 2-6 high";
        BlockState s = state(style, facing);
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        for (int i = -1; i <= width; i++) for (int j = -1; j <= height; j++) {
            boolean inside = i >= 0 && i < width && j >= 0 && j < height;
            boolean corner = (i < 0 || i >= width) && (j < 0 || j >= height);
            if (corner) continue;
            int cx = x + (alongX ? i : 0), cy = y + j, cz = z + (alongX ? 0 : i);
            BlockState now = at.get(cx, cy, cz);
            if (now == null) return null;
            boolean same = now.getBlock() == s.getBlock() && now.getValue(DoorPanelBlock.FACING) == facing;
            if (!inside) { if (same) return "another door of this style touches it"; continue; }
            if (!same && !mayReplace.test(now)) return "the opening is blocked";
            for (int d : new int[]{-1, 1}) {
                BlockState side = at.get(cx + d * facing.getStepX(), cy, cz + d * facing.getStepZ());
                if (side != null && !free(side) && !side.is(BUTTON.get())) return d < 0 ? "something is behind the door" : "something is in front of the door";
            }
        }
        return null;
    }

    /**
     * Into a world that already has things in it (owned lots, anything a player may have built on): checked, and false = nothing changed.
     * Also refuses to cut a block with a block entity (chests, machines). {@code mayReplace} = the wall the opening is cut out of.
     */
    public static boolean place(Level level, BlockPos at, int width, int height, Direction facing, String style, boolean buttons,
                                Predicate<BlockState> mayReplace) {
        for (int i = 0; i < width; i++) for (int j = 0; j < height; j++) {
            BlockPos q = facing.getAxis() == Direction.Axis.Z ? at.offset(i, j, 0) : at.offset(0, j, i);
            if (!level.isLoaded(q) || level.getBlockEntity(q) != null) return false;
        }
        Cells c = cells((x, y, z, s) -> level.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE),
                (x, y, z) -> level.getBlockState(new BlockPos(x, y, z)));
        return place(c, at.getX(), at.getY(), at.getZ(), width, height, facing, style, buttons, mayReplace);
    }

    /** Stamp through a (position, state) consumer, unchecked (templates of new buildings). */
    public static boolean place(java.util.function.BiConsumer<BlockPos, BlockState> out, BlockPos at, int width, int height, Direction facing, String style) {
        return place((x, y, z, s) -> out.accept(new BlockPos(x, y, z), s), at.getX(), at.getY(), at.getZ(), width, height, facing, style, true);
    }

    static boolean isPanel(Block b) { return b instanceof DoorPanelBlock; }
}
