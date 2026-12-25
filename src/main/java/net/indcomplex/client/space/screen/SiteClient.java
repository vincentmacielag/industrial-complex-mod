/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.screen;

import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.space.SpaceNet;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.site.PieceBlock;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client start of the launch sites: the mount screen, and no break animation on a mount that holds a rocket. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SiteClient {
    private SiteClient() {}
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        SpaceNet.onMount = (pos, data) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof MountScreen s && s.pos.equals(pos)) s.update(data);
            else if (!data.getBoolean("refresh")) mc.setScreen(new MountScreen(pos, data));
        };
        PieceBlock.clientHolds = pos -> {
            var rec = SpaceClient.PIECES.get(pos);
            if (rec != null) for (var f : SpaceClient.FLIGHTS.values())
                if (f.owner.equals(rec.owner()) && net.indcomplex.space.site.TowerDamage.inUse(f, pos, rec.piece().equals(net.indcomplex.space.Big.ARM))) return true;
            for (Vehicle v : SpaceClient.VEHICLES.values()) if (v.mountPos.equals(pos) && !(net.indcomplex.space.Big.isShip(v) && v.state == net.indcomplex.space.Vehicle.State.FLYING)) return true;
            return false;
        };
    }
}
