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
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class Construct {
    private Construct() {}
    public static DeferredItem<PlannerItem> SITE_PLANNER, WALL_PLANNER;
    public static DeferredItem<LandGrantItem> LAND_GRANT;
    public static void init(IEventBus modBus) {
        FortBlocks.init();
        SITE_PLANNER = Reg.item("site_planner", q -> new PlannerItem(false, q), new Item.Properties().stacksTo(1), Reg.Tab.DEFENSE);
        WALL_PLANNER = Reg.item("wall_planner", q -> new PlannerItem(true, q), new Item.Properties().stacksTo(1), Reg.Tab.DEFENSE);
        LAND_GRANT = Reg.item("land_grant", LandGrantItem::new, new Item.Properties().stacksTo(16), Reg.Tab.ECONOMY);
        Shops.price("indcomplex:site_planner", 150, Shops.GEAR);
        Shops.price("indcomplex:wall_planner", 150, Shops.GEAR);
        Shops.price("indcomplex:land_grant", 750, Shops.GEAR);
        modBus.addListener(ConstructNet::register);
        NeoForge.EVENT_BUS.addListener(ConstructCommands::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Jobs.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Jobs.reset());
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getLevel() instanceof net.minecraft.server.level.ServerLevel lv && Jobs.staleCrew(lv, e.getEntity())) e.setCanceled(true);
        });
    }
}
