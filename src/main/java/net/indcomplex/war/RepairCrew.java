/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.*;

final class RepairCrew {
    private RepairCrew() {}

    static final String TAG = "icRepairCrew";
    private static final int NEAR = 96, MEN = 2;
    private static final Map<UUID, List<Entity>> CREWS = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getEntity().getPersistentData().contains(TAG)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> CREWS.clear());
    }

    static boolean ours(Entity e) { return e.getPersistentData().contains(TAG); }

    static void tick(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        Map<UUID, DamageData.Owner> owners = DamageData.get(s).owners;
        for (var e : owners.entrySet()) {
            DamageData.Item i = Repair.on() && Director.raid(e.getKey()) == null ? Repair.nextSpot(s, e.getValue()) : null;
            BlockPos at = i == null ? null : BlockPos.of(i.pos);
            if (at == null || lv.getNearestPlayer(at.getX(), at.getY(), at.getZ(), NEAR, false) == null) { remove(e.getKey()); continue; }
            men(lv, e.getKey(), at);
        }
    }

    /** A place to stand next to the work: ground not far below or above it, else the spot itself. */
    private static BlockPos stand(ServerLevel lv, BlockPos at, int man) {
        for (int far = 2; far <= 4; far++) for (int side = 0; side < 4; side++) {
            int turn = (side + man * 2) % 4;
            int x = at.getX() + (turn == 0 ? far : turn == 2 ? -far : man), z = at.getZ() + (turn == 1 ? far : turn == 3 ? -far : man);
            if (!ChunkGate.hasBlock(lv, x, z)) continue;
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - at.getY()) <= 4) return new BlockPos(x, y, z);
        }
        return at.above();
    }

    private static void men(ServerLevel lv, UUID owner, BlockPos at) {
        List<Entity> crew = CREWS.computeIfAbsent(owner, k -> new ArrayList<>());
        crew.removeIf(x -> !x.isAlive());
        while (crew.size() < MEN) {
            IndustrialNpc n = World.NPC.get().create(lv);
            if (n == null) return;
            BlockPos q = stand(lv, at, crew.size());
            n.setup("", "builder", "steelworker", null, q);
            n.getPersistentData().putBoolean(TAG, true);
            n.setInvulnerable(true);
            n.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(crew.isEmpty() ? Items.IRON_SHOVEL : Items.IRON_PICKAXE));
            n.setDropChance(EquipmentSlot.MAINHAND, 0);
            n.moveTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, 0, 0);
            if (!lv.addFreshEntity(n)) return;
            crew.add(n);
        }
        for (int k = 0; k < crew.size(); k++) {
            if (!(crew.get(k) instanceof IndustrialNpc n)) continue;
            BlockPos q = stand(lv, at, k);
            if (n.distanceToSqr(q.getX() + 0.5, q.getY(), q.getZ() + 0.5) > 144) n.moveTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, 0, 0);
            else n.getNavigation().moveTo(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, 0.9);
            n.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
            n.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static void remove(UUID owner) {
        List<Entity> crew = CREWS.remove(owner);
        if (crew != null) crew.forEach(Entity::discard);
    }
}
