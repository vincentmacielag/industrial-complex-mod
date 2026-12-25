/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The facility pieces (SITE owns this). Sold by Hartmann through the MACHINE price category. */
public final class PieceReg {
    private PieceReg() {}
    public static final Map<String, DeferredBlock<PieceBlock>> BLOCKS = new LinkedHashMap<>();
    private static final List<DeferredBlock<PieceBlock>> FOR_BE = new ArrayList<>();

    public static final DeferredBlock<PieceBlock> LAUNCH_MOUNT = piece("launch_mount", 100_000);
    public static final DeferredBlock<PieceBlock> LANDING_PAD = piece("landing_pad", 40_000);
    public static final DeferredBlock<PieceBlock> FLIGHT_CONSOLE = piece("flight_console", 25_000);
    public static final DeferredBlock<PieceBlock> TRACKING_DISH = piece("tracking_dish", 30_000);
    public static final DeferredBlock<PieceBlock> PROPELLANT_TANK = piece("propellant_tank", 20_000);
    public static final DeferredBlock<PieceBlock> FLAME_DEFLECTOR = piece("flame_deflector", 25_000);
    public static final DeferredBlock<PieceBlock> TOWER_SECTION = piece(net.indcomplex.space.Big.TOWER, net.indcomplex.space.Big.TOWER_PRICE);
    public static final DeferredBlock<PieceBlock> CATCH_ARM = piece(net.indcomplex.space.Big.ARM, net.indcomplex.space.Big.ARM_PRICE);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PieceBE>> BE = Reg.BLOCK_ENTITIES.register("space_piece",
            () -> BlockEntityType.Builder.of(PieceBE::new, FOR_BE.stream().map(DeferredBlock::get).toArray(PieceBlock[]::new)).build(null));

    private static DeferredBlock<PieceBlock> piece(String id, long price) {
        DeferredBlock<PieceBlock> b = Reg.BLOCKS.register(id, () -> new PieceBlock(id,
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, id.equals("launch_mount") ? 1200.0f : 8.0f).sound(SoundType.METAL).noOcclusion()
                        .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
        Reg.item(id, p -> new BlockItem(b.get(), p), Reg.Tab.MACHINES);
        Shops.price("indcomplex:" + id, price, "MACHINE");
        BLOCKS.put(id, b);
        FOR_BE.add(b);
        return b;
    }

    /** Loads the class so everything above registers. */
    static void init(IEventBus modBus) {}
}
