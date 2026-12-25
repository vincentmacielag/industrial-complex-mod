/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** Real estate module: Cornerstone Commercial Realty, the Industrial Park, wilderness land deeds, property protection. */
public final class Property {
    private Property() {}

    public static final DeferredBlock<RealtyDeskBlock> REALTY_DESK = Reg.BLOCKS.register("realty_desk",
            () -> new RealtyDeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<ForSaleSignBlock> FOR_SALE_SIGN = Reg.BLOCKS.register("for_sale_sign",
            () -> new ForSaleSignBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ForSaleSignBE>> FOR_SALE_BE = Reg.BLOCK_ENTITIES.register("for_sale_sign",
            () -> BlockEntityType.Builder.of(ForSaleSignBE::new, FOR_SALE_SIGN.get()).build(null));
    public static final DeferredItem<BlockItem> REALTY_DESK_ITEM = Reg.item("realty_desk", p -> new BlockItem(REALTY_DESK.get(), p), Reg.Tab.ECONOMY);
    public static final DeferredItem<BlockItem> FOR_SALE_SIGN_ITEM = Reg.item("for_sale_sign", p -> new BlockItem(FOR_SALE_SIGN.get(), p), Reg.Tab.ECONOMY);
    public static final DeferredItem<LandDeedItem> LAND_DEED = Reg.item("land_deed", p -> new LandDeedItem(p.stacksTo(16)), Reg.Tab.ECONOMY);

    private static boolean onDeed(net.minecraft.world.level.levelgen.structure.BoundingBox b) {
        var s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (s == null || !s.isSameThread()) return false;
        for (Claim c : PropertyData.get(s.overworld()).deeds) if (c.owner != null && c.x0 <= b.maxX() && c.x1 >= b.minX() && c.z0 <= b.maxZ() && c.z1 >= b.minZ()) return true;
        return false;
    }

    public static void init(IEventBus modBus) {
        net.indcomplex.core.Checks.add("parkground", ParkCheck::run);
        net.indcomplex.core.Checks.add("lotclear", LotClearCheck::run);
        net.indcomplex.core.Checks.add("saves", r -> net.indcomplex.core.SaveCheck.run(r));
        Hooks.services.put("cornerstone_realty", Property::openRealty);
        Hooks.canBuild = Protection::canBuild;
        Hooks.registerLot = PropertyExt::register;
        Hooks.lotBuilding = PropertyExt::building;
        Hooks.claimed = Property::onDeed;
        NeoForge.EVENT_BUS.register(Protection.class);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> BuildQueue.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> CityLots.startTicks = 0);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> CityLots.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> PlotDistricts.tick(e.getServer()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> PlotDistricts.reset());
        NeoForge.EVENT_BUS.addListener(PropertyCommands::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> BuildQueue.reset());
        modBus.addListener(PropertyNet::register);
        PropertyDev.init();
    }

    /** Open the realty screen for a player (desk block, NPC or tablet). */
    public static void openRealty(ServerPlayer p) {
        ServerLevel ow = p.server.overworld();
        BuildQueue.ensurePark(ow);
        PropertyNet.sendSnapshot(p, "");
    }

    public static Component money(long v) { return Component.literal(String.format("$%,d", v)); }
    public static boolean admin(Player p) { return p.isCreative() && p.hasPermissions(2); }
    public static BlockPos pos(int x, int y, int z) { return new BlockPos(x, y, z); }
}
