/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.look;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Look {
    private Look() {}
    /** id -> block (also "x_stairs", "x_slab"). */
    public static final Map<String, DeferredBlock<? extends Block>> BLOCKS = new LinkedHashMap<>();

    /** A painted block (road line, crosswalk, safety line): its axis follows the way the builder looks. */
    public static final class PaintBlock extends RotatedPillarBlock {
        public PaintBlock(Properties p) { super(p); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis());
        }
    }

    private static MapColor color(String n) {
        return switch (n) {
            case "black" -> MapColor.COLOR_BLACK; case "yellow" -> MapColor.COLOR_YELLOW; case "snow" -> MapColor.SNOW; case "sand" -> MapColor.SAND;
            case "light_gray" -> MapColor.COLOR_LIGHT_GRAY; case "light_blue" -> MapColor.COLOR_LIGHT_BLUE; case "green" -> MapColor.COLOR_GREEN;
            case "terracotta_orange" -> MapColor.TERRACOTTA_ORANGE; case "red" -> MapColor.COLOR_RED; case "brown" -> MapColor.COLOR_BROWN;
            case "wood" -> MapColor.WOOD; case "gray" -> MapColor.COLOR_GRAY; case "terracotta_brown" -> MapColor.TERRACOTTA_BROWN;
            case "blue" -> MapColor.COLOR_BLUE; case "none" -> MapColor.NONE; default -> MapColor.STONE;
        };
    }
    private static SoundType sound(String n) {
        return switch (n) { case "metal" -> SoundType.METAL; case "glass" -> SoundType.GLASS; case "gravel" -> SoundType.GRAVEL; case "wood" -> SoundType.WOOD; case "snow" -> SoundType.SNOW; default -> SoundType.STONE; };
    }
    private static boolean never(BlockState s, net.minecraft.world.level.BlockGetter l, net.minecraft.core.BlockPos p) { return false; }

    public static void init(IEventBus modBus) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Look.class.getResourceAsStream("/assets/indcomplex/look_blocks.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.trim().split("\\|");
                if (f.length < 7) continue;
                String id = f[0], kind = f[1];
                boolean stairs = f[4].equals("1"), slab = f[5].equals("1");
                long price = Long.parseLong(f[6]);
                boolean glassy = kind.equals("translucent") || kind.equals("cutout");
                boolean soft = f[2].equals("wood") || f[2].equals("snow");   // boards, thatch, snow roof: drop without a pickaxe
                BlockBehaviour.Properties props = BlockBehaviour.Properties.of().mapColor(color(f[3])).sound(sound(f[2])).strength(glassy ? 0.6f : 1.8f, glassy ? 0.6f : 6.0f);
                if (kind.equals("trapdoor")) props = props.noOcclusion().isValidSpawn((s, l, p, e) -> false);
                else if (!glassy) { if (!soft) props = props.requiresCorrectToolForDrops(); }
                else props = props.noOcclusion().isValidSpawn((s, l, p, e) -> false).isRedstoneConductor(Look::never).isSuffocating(Look::never).isViewBlocking(Look::never);
                final BlockBehaviour.Properties pr = props;
                DeferredBlock<? extends Block> b = switch (kind) {
                    case "trapdoor" -> Reg.BLOCKS.register(id, () -> new TrapDoorBlock(net.minecraft.world.level.block.state.properties.BlockSetType.OAK, pr));
                    case "axis" -> Reg.BLOCKS.register(id, () -> new PaintBlock(pr));
                    case "translucent", "cutout" -> Reg.BLOCKS.register(id, () -> new TransparentBlock(pr));
                    default -> Reg.BLOCKS.register(id, () -> new Block(pr));
                };
                BLOCKS.put(id, b);
                item(id, b, price);
                if (stairs) {
                    DeferredBlock<? extends Block> st = Reg.BLOCKS.register(id + "_stairs", () -> new StairBlock(b.get().defaultBlockState(), pr));
                    BLOCKS.put(id + "_stairs", st); item(id + "_stairs", st, price * 3 / 2);
                }
                if (slab) {
                    DeferredBlock<? extends Block> sl = Reg.BLOCKS.register(id + "_slab", () -> new SlabBlock(pr));
                    BLOCKS.put(id + "_slab", sl); item(id + "_slab", sl, Math.max(1, price / 2));
                }
            }
        } catch (Exception e) {
            IndComplex.LOG.error("r6_look: block list failed", e);
        }
    }

    private static void item(String id, DeferredBlock<? extends Block> b, long price) {
        var it = Reg.ITEMS.registerSimpleBlockItem(id, b);
        Reg.addToTab(Reg.Tab.MATERIALS, it);
        // sold by the building-material trader (Bedrock Builders Supply): any BLOCK with a base price is on its list
        Shops.price(Reg.MODID + ":" + id, price, Shops.BLOCK);
    }

    /** The block for an id, or null (config off, or not registered). */
    public static Block get(String id) {
        DeferredBlock<? extends Block> b = BLOCKS.get(id);
        return b == null || !b.isBound() ? null : b.get();
    }
}
