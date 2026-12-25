/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.clients;

import com.mojang.serialization.Codec;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Lanes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Clients {
    private Clients() {}

    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "indcomplex");
    /** On goods a machine built from the player's own fab chips. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> OWN_CHIPS = COMPONENTS.register("own_chips",
            () -> DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());

    public static boolean on() { return Lanes.on("clients"); }

    public static void init(IEventBus modBus) {
        COMPONENTS.register(modBus);
        for (var c : Customers.ALL.values()) Companies.register(c.id(), c.name(), Companies.Kind.ISSUER, "exec", c.sells());
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> {
            ClientMath.reset();
            net.indcomplex.hq.my.Lines.register(new CustomerLine());   // here, so it shows after the other lines of My businesses
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            int tick = e.getServer().getTickCount();
            if (tick % 20 == 7) ClientOrders.settle(e.getServer());
            if (tick % 200 == 47 && on()) ClientOrders.fill(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((ItemTooltipEvent e) -> {
            if (e.getItemStack().has(OWN_CHIPS.get())) e.getToolTip().add(Component.literal("Made with your own chips").withStyle(ChatFormatting.AQUA));
        });
        Checks.add("clients", ClientCheck::run);
    }
}
