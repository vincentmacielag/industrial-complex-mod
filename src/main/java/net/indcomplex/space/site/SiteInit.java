/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.space.SpaceApi;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.SpaceNet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

/** SITE start: pieces, mount screen, assembly, service, Atlas orders, test site. */
public final class SiteInit {
    private SiteInit() {}
    public static void init(IEventBus modBus) {
        PieceReg.init(modBus);
        SpaceNet.mountHandler = (p, pos, act, data) -> { if (act.equals("use")) PieceBlock.useDrawn(p, pos); else MountMenu.handle(p, pos, act, data); };
        SpaceApi.launch = guard(SpaceApi.launch);   // runs after SIM's init: the site rules hold for every caller
        PieceJobs.init();
        RocketCheck.init();
        net.indcomplex.space.Space.LISTENERS.add(TowerDamage::event);
        net.indcomplex.space.OwnerKey.RENAMES.add((from, to) -> {
            var s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (s != null) TowerDamage.rename(SpaceData.get(s), from, to);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 20 == 11) Assembly.tick(e.getServer()); });
    }

    /** Puts the site rules (pieces, parts, propellant) in front of the flight code's poll and go. */
    private static SpaceApi.Launch guard(SpaceApi.Launch in) {
        return new SpaceApi.Launch() {
            private String site(ServerPlayer p, BlockPos mount) {
                String owner = net.indcomplex.space.OwnerKey.of(p.server.overworld(), mount);
                if (!net.indcomplex.space.OwnerKey.isMember(owner, p.getUUID())) return "This launch mount is not on your land.";
                return Assembly.launchProblem(p.server, SpaceData.get(p.server), mount, owner);
            }
            @Override public String poll(ServerPlayer p, BlockPos mount) { String s = site(p, mount); return s.isEmpty() ? in.poll(p, mount) : s; }
            @Override public String go(ServerPlayer p, BlockPos mount) { String s = site(p, mount); return s.isEmpty() ? in.go(p, mount) : s; }
            @Override public String abort(ServerPlayer p, BlockPos mount) { return in.abort(p, mount); }
            @Override public String testFire(ServerPlayer p, UUID vehicle, BlockPos at) { var v = SpaceData.get(p.server).vehicles.get(vehicle);
                String type = v == null ? "" : v.type;
                if (net.indcomplex.space.Big.ANVIL.equals(type) && net.indcomplex.space.Big.methane(v) < net.indcomplex.space.Big.STACK_METHANE)
                    return "Not fuelled: load " + net.indcomplex.space.Big.STACK_METHANE + " Liquid Methane (sold by Bedrock Builders) on the mount screen. A test keeps the load.";
                return Assembly.on(type) ? in.testFire(p, vehicle, at) : net.indcomplex.space.Big.isBig(type) ? net.indcomplex.space.Big.OFF : Assembly.OFF; }
            @Override public CompoundTag status(MinecraftServer s, BlockPos mount) { return in.status(s, mount); }
        };
    }
}
