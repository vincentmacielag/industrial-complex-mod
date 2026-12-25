/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.construct;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

public final class FortBlocks {
    private FortBlocks() {}
    /** vanilla block path -> twin */
    private static final Map<String, DeferredBlock<Block>> TWINS = new LinkedHashMap<>();

    public static void init() {
        for (String s : FortList.FULL) twin(s, "full", Block::new);
        for (String s : FortList.PILLAR) twin(s, "pillar", RotatedPillarBlock::new);
        for (String s : FortList.SLAB) twin(s, "slab", SlabBlock::new);
        for (String s : FortList.STAIRS) twin(s, "stairs", p -> new StairBlock(Blocks.STONE.defaultBlockState(), p));
        for (String s : FortList.WALL) twin(s, "wall", WallBlock::new);
        for (String s : FortList.FENCE) twin(s, "fence", FenceBlock::new);
        for (String s : FortList.GATE) twin(s, "gate", p -> new FenceGateBlock(s.startsWith("spruce") ? WoodType.SPRUCE : s.startsWith("dark") ? WoodType.DARK_OAK : WoodType.OAK, p));
        for (String s : FortList.BARS) twin(s, "bars", IronBarsBlock::new);
        for (String s : FortList.CHAIN) twin(s, "chain", ChainBlock::new);
    }

    private static void twin(String vanilla, String kind, Function<BlockBehaviour.Properties, Block> make) {
        DeferredBlock<Block> b = Reg.BLOCKS.register("fort_" + vanilla,
                () -> make.apply(BlockBehaviour.Properties.ofFullCopy(BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(vanilla)))));
        Reg.item("fort_" + vanilla, p -> new net.minecraft.world.item.BlockItem(b.get(), p), Reg.Tab.DEFENSE);
        TWINS.put(vanilla, b);
        Shops.price("indcomplex:fort_" + vanilla, FortList.PRICE.getOrDefault(kind, 10), Shops.BLOCK);
    }

    /** The fort_ twin of a vanilla state with the same shape properties; anything without a twin is returned as is. */
    public static BlockState map(BlockState s) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (!"minecraft".equals(id.getNamespace())) return s;
        DeferredBlock<Block> t = TWINS.get(id.getPath());
        if (t == null) return s;
        BlockState out = t.get().defaultBlockState();
        for (Property<?> p : s.getProperties()) out = copy(s, out, p);
        return out;
    }
    private static <T extends Comparable<T>> BlockState copy(BlockState from, BlockState to, Property<T> p) {
        return to.hasProperty(p) ? to.setValue(p, from.getValue(p)) : to;
    }
    public static Block of(String vanilla) { return TWINS.get(vanilla).get(); }

    /** List price of a new block raids can break: the twin's construction price, else the mod's own price, else a full block's. */
    public static long price(Block b) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        if (id.getPath().startsWith("fort_")) {
            String s = id.getPath().substring(5);
            String[][] kinds = {FortList.FULL, FortList.PILLAR, FortList.SLAB, FortList.STAIRS, FortList.WALL, FortList.FENCE, FortList.GATE, FortList.BARS, FortList.CHAIN};
            String[] names = {"full", "pillar", "slab", "stairs", "wall", "fence", "gate", "bars", "chain"};
            for (int i = 0; i < kinds.length; i++) if (java.util.Arrays.asList(kinds[i]).contains(s)) return FortList.PRICE.getOrDefault(names[i], 10);
        }
        long own = net.indcomplex.economy.Prices.base(id.toString());
        return own > 0 ? own : FortList.PRICE.getOrDefault("full", 10);
    }
}
