/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.moon2;

import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Set;

/** No weapons, military vehicles, cars, aircraft or drones off the Earth. Nothing is used up: the click just does nothing. */
public final class Guards {
    private Guards() {}

    /** item classes that shoot, throw, blow up or deploy, by simple name, so no weapon code is touched */
    private static final Set<String> CLASSES = Set.of("GunItem", "RpgLauncherItem", "SamLauncherItem", "FragGrenadeItem", "DynamiteItem",
            "BreachingChargeItem", "EmplacementItem", "DroneItem", "DroneControllerItem", "RemoteDetonatorItem");

    static void init() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e) -> block(e, e.getEntity(), e.getItemStack()));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            block(e, e.getEntity(), e.getItemStack());
            if (!e.isCanceled()) Work.sample(e);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> block(e, e.getEntity(), e.getItemStack()));
    }

    public static boolean offEarth(Entity e) { return Moon2.on() && e != null && MoonTravel.where(e) != MoonTravel.Where.EARTH; }

    public static boolean banned(ItemStack st) {
        if (st.isEmpty()) return false;
        var item = st.getItem();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        if (item instanceof net.indcomplex.vehicles.VehicleItem) return item != Moonbase.ROVER_ITEM.get();
        if (id.getNamespace().equals("indcomplex") && (id.getPath().startsWith("sentry_") || id.getPath().equals("cargo_drone"))) return true;
        for (Class<?> c = item.getClass(); c != null; c = c.getSuperclass()) if (CLASSES.contains(c.getSimpleName())) return true;
        return false;
    }

    public static boolean refuse(Player p) {
        if (!offEarth(p)) return false;
        p.displayClientMessage(Component.literal("Weapons and combat vehicles do not work off the Earth."), true);
        return true;
    }

    private static void block(net.neoforged.bus.api.ICancellableEvent e, Player p, ItemStack st) {
        if (banned(st) && refuse(p)) e.setCanceled(true);
    }
}
