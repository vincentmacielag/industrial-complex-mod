/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mining;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/**
 * The miners and mining robots you see: they dig on their plot, walk to the warehouse counter and back. They are a picture of the
 * records only (never saved, carry nothing); the ore is counted by {@link OreWork}.
 */
public final class MineShow {
    private MineShow() {}

    public static final String MINER = "mine_show_miner", ROBOT = "mine_show_robot";
    private static final int PER_PLOT_MINERS = OreWork.MAX_MINERS, PER_PLOT_ROBOTS = OreWork.MAX_ROBOTS, NEAR = 96;

    private static final class Walker { IndustrialNpc npc; int leg, dir = 1, wait, stuck; boolean hauling; double last = 1e9; }
    private static final Map<String, List<Walker>> SHOWN = new HashMap<>();

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 3) return;
        ServerLevel ow = server.overworld();
        try {
            OreData d = OreData.get(server);
            Env env = new Env(server, CargoData.get(server));
            Set<String> seen = new HashSet<>();
            if (OreApi.on()) for (OreData.Plot p : d.plots.values()) {
                MineSites.Site s = MineSites.byId(p.site);
                if (s == null || !p.status.isEmpty() && !net.indcomplex.minemgmt.MineMgmt.on() || p.miners.isEmpty() && p.robots == 0 || !env.anyOnline(p.account)) continue;
                MineSites.Pad pad = null;
                for (MineSites.Pad a : s.pads()) if (a.id().equals(p.pad)) pad = a;
                if (pad == null || !near(ow, s, pad)) continue;
                seen.add(p.pad);
                show(ow, s, pad, SHOWN.computeIfAbsent(p.pad, k -> new ArrayList<>()), Math.min(PER_PLOT_MINERS, p.miners.size()), Math.min(PER_PLOT_ROBOTS, p.robots));
                for (Walker w : SHOWN.get(p.pad)) if (w.npc != null) net.indcomplex.minemgmt.Looks.label(server, p, w.npc);
            }
            for (var it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (seen.contains(e.getKey())) continue;
                e.getValue().forEach(w -> w.npc.discard());
                it.remove();
            }
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("mining: show tick failed", e); }
    }

    private static boolean near(ServerLevel ow, MineSites.Site s, MineSites.Pad pad) {
        BlockPos c = new BlockPos((pad.x0() + pad.x1()) / 2, pad.y(), (pad.z0() + pad.z1()) / 2), w = MineShed.world(s, 14, 11);
        if (!ow.isPositionEntityTicking(c)) return false;
        for (ServerPlayer p : ow.players()) if (p.distanceToSqr(c.getX(), c.getY(), c.getZ()) < NEAR * NEAR || p.distanceToSqr(w.getX(), w.getY(), w.getZ()) < NEAR * NEAR) return true;
        return false;
    }

    private static void show(ServerLevel ow, MineSites.Site s, MineSites.Pad pad, List<Walker> list, int miners, int robots) {
        list.removeIf(w -> !w.npc.isAlive());
        int m = 0, r = 0;
        for (Walker w : list) if (w.npc.role().equals(ROBOT)) r++; else m++;
        if (m < miners || r < robots) {
            for (; m < miners; m++) list.add(spawn(ow, pad, MINER, list.size()));
            for (; r < robots; r++) list.add(spawn(ow, pad, ROBOT, list.size()));
        } else if (m > miners || r > robots) {
            String role = m > miners ? MINER : ROBOT;
            for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).npc.role().equals(role)) { list.remove(i).npc.discard(); break; }
        }
        list.removeIf(Objects::isNull);
        boolean noShed = OreData.get(ow.getServer()).shedRefused.contains(s.id);   // no building: they stay at the face
        boolean someoneAway = list.stream().anyMatch(w -> w.hauling);
        for (int i = 0; i < list.size(); i++) {
            Walker w = list.get(i);
            if (noShed) w.leg = 0;
            if (w.wait == 1 && w.leg == 1 && w.dir == 1) {
                if (someoneAway) w.wait = 8 + i % 5; else someoneAway = w.hauling = true;
            }
            walk(ow, s, pad, w, i);
        }
    }

    private static Walker spawn(ServerLevel ow, MineSites.Pad pad, String role, int n) {
        IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(ow);
        if (npc == null) return null;
        BlockPos at = face(ow, pad, n);
        npc.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        npc.setup("machinist_union", role, "machinist", role.equals(ROBOT) ? "Mining robot" : null, at);
        ItemStack tool = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("indcomplex:jackhammer")).filter(i -> role.equals(ROBOT)).map(ItemStack::new)
                .orElseGet(() -> new ItemStack(Items.IRON_PICKAXE));
        npc.setItemSlot(EquipmentSlot.MAINHAND, tool);
        npc.setDropChance(EquipmentSlot.MAINHAND, 0);
        ow.addFreshEntity(npc);
        Walker w = new Walker();
        w.npc = npc;
        w.wait = n * 3;
        return w;
    }

    private static BlockPos ground(ServerLevel ow, int x, int z) {
        return new BlockPos(x, ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    /** a spot on the pad where this one digs (the desk in the middle is left free) */
    private static BlockPos face(ServerLevel ow, MineSites.Pad pad, int n) {
        int[][] at = {{2, 2}, {5, 2}, {8, 2}, {11, 2}, {13, 2}, {2, 13}, {5, 13}, {8, 13}, {11, 13}, {13, 13}, {2, 6}, {13, 6}, {2, 10}, {13, 10}};
        int[] a = at[n % at.length];
        BlockPos g = ground(ow, pad.x0() + a[0], pad.z0() + a[1]);
        return g.getY() > pad.y() + 2 ? new BlockPos(g.getX(), pad.y(), g.getZ()) : g;
    }

    /** leg 0 = the digging spot, 1 = the apron before the door, 2 = just inside, 3 = at the counter */
    private static void walk(ServerLevel ow, MineSites.Site s, MineSites.Pad pad, Walker w, int n) {
        IndustrialNpc npc = w.npc;
        if (net.indcomplex.minemgmt.Looks.idle(npc)) { w.leg = 0; w.dir = 1; }
        if (w.wait > 0) {
            w.wait--;
            if (w.leg == 0) npc.swing(InteractionHand.MAIN_HAND);
            if (w.leg == 1 && w.dir == 1 && !net.indcomplex.minemgmt.Looks.idle(npc)) {
                net.indcomplex.minemgmt.Looks.dig(ow, npc);
                if (w.wait == 0) net.indcomplex.minemgmt.Looks.carry(npc, true);
            }
            return;
        }
        BlockPos to = switch (w.leg) {
            case 0 -> face(ow, pad, n);
            case 1 -> ground(ow, MineShed.world(s, 11 + n % 3, 26).getX(), MineShed.world(s, 11 + n % 3, 26).getZ());
            case 2 -> MineShed.world(s, 11 + n % 3, 19);
            default -> MineShed.world(s, 12 + n % 5, 13);
        };
        double dx = to.getX() + 0.5 - npc.getX(), dz = to.getZ() + 0.5 - npc.getZ(), dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 1.8) {
            if (w.leg == 0) { w.dir = 1; w.wait = 16; w.hauling = false; }
            if (w.leg == 0 && net.indcomplex.minemgmt.MineMgmt.on()) { w.wait = net.indcomplex.minemgmt.Looks.idle(npc) ? 2 : 30; }
            if (w.leg == 0 || w.leg == 3) net.indcomplex.minemgmt.Looks.carry(npc, false);
            if (w.leg == 3) { w.dir = -1; w.wait = 4; }
            w.leg += w.dir;
            w.stuck = 0; w.last = 1e9;
            return;
        }
        if (dist > w.last - 0.3) w.stuck++; else w.stuck = 0;
        w.last = dist;
        if (w.stuck > 14) { npc.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, npc.getYRot(), 0); return; }   // a picture: never left standing against a wall
        if (npc.getNavigation().isDone() || w.stuck > 6) {
            double step = Math.min(1, 12 / dist);
            int x = (int) Math.floor(npc.getX() + dx * step), z = (int) Math.floor(npc.getZ() + dz * step);
            BlockPos at = step >= 1 ? to : ground(ow, x, z);
            npc.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.55);
        }
    }

    static void clear() { SHOWN.clear(); }
}
