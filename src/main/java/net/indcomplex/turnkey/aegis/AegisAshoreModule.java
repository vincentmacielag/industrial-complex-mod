/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.aegis;

import net.indcomplex.factions.Nation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Turnkey Aegis Ashore Coastal Defense Station module ($4,800,000 investment).
 * Also automatically links Valemont's US Aegis Ashore coastal network into Valemont's fleet CEC!
 */
public final class AegisAshoreModule {
    private AegisAshoreModule() {}

    public static final long COST = 4_800_000L;

    public static void init(IEventBus modBus) {
        modBus.addListener(AegisAshoreNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    private static void tick(MinecraftServer srv) {
        if (srv.getTickCount() % 200 != 40) return;
        ensureValemontAshore(srv);
    }

    /** Ensures Valemont has an active coastal Aegis Ashore SPY-6 station linked into its US fleet CEC network. */
    public static void ensureValemontAshore(MinecraftServer srv) {
        AegisAshoreData data = AegisAshoreData.get(srv);
        if (data.stations.containsKey("valemont_ashore_1")) return;
        Nation val = Nation.get("valemont");
        if (val == null) return;
        ServerLevel ow = srv.overworld();
        if (ow == null) return;
        BlockPos town = net.indcomplex.core.Hooks.townCenter.get(ow);
        BlockPos pos = new BlockPos(town.getX(), ow.getSeaLevel() + 4, town.getZ() + 450);
        AegisAshoreData.Station st = new AegisAshoreData.Station();
        st.id = "valemont_ashore_1";
        st.name = "Valemont Aegis Ashore SPY-6";
        st.owner = null;
        st.company = "";
        st.faction = "valemont";
        st.claimId = -1;
        st.origin = pos;
        st.deckhousePos = pos;
        st.consolePos = pos.offset(0, 1, 1);
        st.aaPadPos = pos.offset(-13, 1, 0);
        st.asmPadPos = pos.offset(13, 1, 0);
        st.groundPadPos = pos.offset(0, 1, -13);
        data.add(st);
    }
}
