/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.shop;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

public final class Shop {
    private Shop() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(ShopNet::register);
        // the Machinists Hall opens a proper hiring screen instead of a chat menu
        Hooks.services.put("machinist_union", p -> PacketDistributor.sendToPlayer(p, new ShopNet.Snap("hire", ShopServer.snapshot(p, "", ""))));
        NeoForge.EVENT_BUS.addListener(Shop::tick);
        NeoForge.EVENT_BUS.addListener(Shop::placed);
    }

    private static final DustParticleOptions GREEN = new DustParticleOptions(new Vector3f(0.2f, 1f, 0.3f), 1f),
            BLUE = new DustParticleOptions(new Vector3f(0.3f, 0.6f, 1f), 1f),
            ORANGE = new DustParticleOptions(new Vector3f(1f, 0.6f, 0.1f), 1f),
            YELLOW = new DustParticleOptions(new Vector3f(1f, 0.95f, 0.2f), 1f);

    /** While you hold a Task Tablet with a robot selected: coloured dotted lines to its pickup (green), drop-off (blue), machines (orange) and dock (yellow). */
    private static void tick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 8 != 0) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            ItemStack st = p.getMainHandItem();
            if (!(st.getItem() instanceof net.indcomplex.automation.TaskTabletItem)) st = p.getOffhandItem();
            if (!(st.getItem() instanceof net.indcomplex.automation.TaskTabletItem)) continue;
            CompoundTag d = st.getOrDefault(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
            ServerLevel lv = p.serverLevel();
            Vec3 from = null;
            if (d.getString("kind").equals("ent")) {
                Entity en = lv.getEntity(d.getUUID("ent"));
                if (en instanceof net.indcomplex.automation.AutomatonEntity a) {
                    from = a.position().add(0, 0.9, 0);
                    link(p, lv, from, a.posA, GREEN); link(p, lv, from, a.posB, BLUE); link(p, lv, from, a.dock, YELLOW);
                    for (BlockPos m : a.machines) link(p, lv, from, m, ORANGE);
                }
            } else if (d.getString("kind").equals("arm")) {
                BlockPos ap = BlockPos.of(d.getLong("pos"));
                if (lv.getBlockEntity(ap) instanceof net.indcomplex.automation.RobotArmBE arm) {
                    from = Vec3.atCenterOf(ap).add(0, 0.6, 0);
                    link(p, lv, from, arm.src, GREEN); link(p, lv, from, arm.tgt, BLUE);
                }
            }
        }
    }

    private static void link(ServerPlayer p, ServerLevel lv, Vec3 from, BlockPos to, DustParticleOptions col) {
        if (to == null) return;
        Vec3 t = Vec3.atCenterOf(to);
        double len = from.distanceTo(t);
        if (len < 0.8 || len > 40) return;
        int n = Math.min(40, (int) (len / 0.7));
        for (int i = 1; i <= n; i++) {
            double f = i / (double) (n + 1);
            lv.sendParticles(p, col, true, from.x + (t.x - from.x) * f, from.y + (t.y - from.y) * f, from.z + (t.z - from.z) * f, 1, 0, 0, 0, 0);
        }
        lv.sendParticles(p, col, true, t.x, t.y + 0.7, t.z, 4, 0.2, 0.1, 0.2, 0);
    }

    /** The player who places a machine owns it (matters outside property claims). */
    static void placed(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) || !(e.getLevel() instanceof net.minecraft.server.level.ServerLevel sl)) return;
        if (!(e.getPlacedBlock().getBlock() instanceof net.indcomplex.machine.MultiblockControllerBlock)) return;
        var reg = ShopRegistry.get(sl.getServer());
        String key = sl.dimension().location() + "|" + e.getPos().asLong();
        var r = new ShopRegistry.Rec();
        r.dim = sl.dimension().location().toString(); r.pos = e.getPos().immutable(); r.owner = sp.getUUID();
        reg.recs.put(key, r); reg.setDirty();
    }
}
