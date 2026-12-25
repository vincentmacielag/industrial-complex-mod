/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space;

import net.indcomplex.space.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.*;

/** What the client knows: placed pieces, vehicles and running flights, as the server last sent them (overworld only). */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SpaceClient {
    private SpaceClient() {}
    public static final Map<BlockPos, SiteRec> PIECES = new LinkedHashMap<>();
    /** Public fields only: no delivered items. */
    public static final Map<UUID, Vehicle> VEHICLES = new LinkedHashMap<>();
    public static final Map<UUID, Flight> FLIGHTS = new LinkedHashMap<>();
    /** Where catch arms are bent (space/site/TowerDamage). */
    public static final net.minecraft.nbt.ListTag BENT = new net.minecraft.nbt.ListTag();

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        SpaceNet.onSites = t -> {
            PIECES.clear(); VEHICLES.clear();
            BENT.clear(); BENT.addAll(t.getList("bent", Tag.TAG_COMPOUND));
            for (Tag x : t.getList("pieces", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                BlockPos p = BlockPos.of(c.getLong("p"));
                PIECES.put(p, new SiteRec(p, c.getString("id"), Direction.from3DDataValue(c.getInt("f")), c.getString("o")));
            }
            for (Tag x : t.getList("vehicles", Tag.TAG_COMPOUND)) { Vehicle v = Vehicle.load((CompoundTag) x); VEHICLES.put(v.id, v); }
        };
        SpaceNet.onFlights = t -> {
            FLIGHTS.clear();
            for (Tag x : t.getList("flights", Tag.TAG_COMPOUND)) { Flight f = Flight.fromPublic((CompoundTag) x); FLIGHTS.put(f.id, f); }
        };
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut out) -> { PIECES.clear(); VEHICLES.clear(); FLIGHTS.clear(); BENT.clear(); });
    }

    /** Ticks since ignition of this flight, right now. */
    public static double time(Flight f, float partial) {
        var lv = Minecraft.getInstance().level;
        return lv == null ? 0 : f.time(lv.getGameTime(), partial);
    }
    /** True when a running flight is using this vehicle (draw it from the flight, not standing). */
    public static boolean flying(UUID vehicle) {
        for (Flight f : FLIGHTS.values()) if (f.vehicleIds.contains(vehicle)) return true;
        return false;
    }
}
