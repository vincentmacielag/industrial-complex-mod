/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.campus;

import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.*;

final class Crew {
    private Crew() {}
    static final String TAG = "icCampus";
    private static final int NEAR = 96, MEN = 3;
    private static final Map<Order, List<Entity>> CREWS = new WeakHashMap<>();

    static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && e.getEntity().getPersistentData().contains(TAG)) e.setCanceled(true);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (!(e.getLevel() instanceof ServerLevel lv) || lv != lv.getServer().overworld() || !isCrane(e.getState())) return;
            long at = e.getPos().asLong();
            for (Order o : CampusData.get(lv.getServer()).orders.values()) for (long l : o.crane) if (l == at) {
                e.setCanceled(true);
                e.getPlayer().sendSystemMessage(net.minecraft.network.chat.Component.literal("[Builders] That is the builders' crane. It comes down when the work is finished."));
                return;
            }
        });
    }
    private static boolean isCrane(BlockState s) { return s.is(Blocks.YELLOW_CONCRETE) || s.is(Blocks.CHAIN); }

    static void tick(ServerLevel lv, CampusData d) {
        if (lv.getGameTime() % 20 != 0) return;
        for (Order o : d.orders.values()) {
            Stepper.Memory m = o.state == Order.State.ACTIVE ? Stepper.memory(o) : null;
            boolean work = m != null && m.at != null && (o.waiting.isEmpty() || o.waiting.equals(m.onPlot)) && lv.getNearestPlayer(m.at.getX(), m.at.getY(), m.at.getZ(), NEAR, false) != null;
            if (!work) { remove(o); continue; }
            men(lv, o, m.at);
            hook(lv, o);
        }
    }

    private static void men(ServerLevel lv, Order o, BlockPos at) {
        List<Entity> crew = CREWS.computeIfAbsent(o, k -> new ArrayList<>());
        crew.removeIf(e -> !e.isAlive());
        while (crew.size() < MEN) {
            IndustrialNpc n = World.NPC.get().create(lv);
            if (n == null) return;
            n.setup("", "builder", "steelworker", null, at);
            n.getPersistentData().putBoolean(TAG, true);
            n.setInvulnerable(true);
            n.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(crew.size() == 0 ? Items.IRON_SHOVEL : Items.IRON_PICKAXE));
            n.setDropChance(EquipmentSlot.MAINHAND, 0);
            n.moveTo(at.getX() + 0.5 + crew.size() - 1, o.floorY + 1, at.getZ() + 2.5, 180, 0);
            if (!lv.addFreshEntity(n)) return;
            crew.add(n);
        }
        for (int i = 0; i < crew.size(); i++) {
            if (!(crew.get(i) instanceof IndustrialNpc n)) continue;
            double tx = at.getX() + 0.5 + (i - 1) * 2, tz = at.getZ() + 2.5;
            if (n.distanceToSqr(tx, n.getY(), tz) > 256) n.moveTo(tx, o.floorY + 1, tz, 180, 0);
            else n.getNavigation().moveTo(tx, o.floorY + 1, tz, 0.9);
            n.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
            n.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static void remove(Order o) {
        List<Entity> crew = CREWS.remove(o);
        if (crew != null) crew.forEach(Entity::discard);
    }

    /** The job is over: the men leave and the crane comes down (now, or when its chunk is next looked at). */
    static void dismiss(ServerLevel lv, Order o) {
        remove(o);
        takeDown(lv, o);
    }

    /** A crane on a free spot of the site: placed only into air, well above every building. */
    static void putUp(ServerLevel lv, Order o) {
        if (o.crane.length > 0 || o.preset.isEmpty() || o.works()) return;
        int high = 12;
        for (Slot s : o.slots) if (s.kind.equals("building")) {
            var p = Builds.piece(lv, s.piece, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY);
            if (p != null) high = Math.max(high, p.y1 - o.floorY + 4);
        }
        high = Math.min(high, 56);
        for (int x = o.x0 + 12; x <= o.x1 - 24; x += 4) for (int z = o.z0 + 12; z <= o.z1 - 12; z += 4) {
            if (!free(o, x, z)) continue;
            List<BlockPos> at = new ArrayList<>();
            for (int y = 1; y <= high; y++) at.add(new BlockPos(x, o.floorY + y, z));
            for (int dx = -4; dx <= 12; dx++) if (dx != 0) at.add(new BlockPos(x + dx, o.floorY + high, z));
            boolean clear = at.stream().allMatch(q -> net.indcomplex.core.ChunkGate.has(lv, q) && lv.getBlockState(q).isAir());
            if (!clear) continue;
            for (BlockPos q : at) lv.setBlock(q, Blocks.YELLOW_CONCRETE.defaultBlockState(), Work.FLAGS);
            for (int y = 1; y <= 6; y++) at.add(new BlockPos(x + 10, o.floorY + high - y, z));      // where the hook hangs
            o.crane = at.stream().mapToLong(BlockPos::asLong).toArray();
            return;
        }
    }
    private static boolean free(Order o, int x, int z) {
        if (Work.kept(o, Work.index(o, x, z))) return false;
        for (Slot s : o.slots) {
            if (s.kind.equals("clear") || s.kind.equals("level") || s.kind.equals("fence")) continue;
            if (x >= s.x0 - 1 && x <= s.x1 + 1 && z >= s.z0 - 1 && z <= s.z1 + 1) return false;
        }
        return true;
    }

    /** The hook goes up and down while somebody watches. */
    private static void hook(ServerLevel lv, Order o) {
        if (o.crane.length < 6) return;
        int length = 1 + (int) (lv.getGameTime() / 40 % 6);
        for (int i = 0; i < 6; i++) {
            BlockPos q = BlockPos.of(o.crane[o.crane.length - 6 + i]);
            if (!net.indcomplex.core.ChunkGate.has(lv, q)) return;
            BlockState now = lv.getBlockState(q);
            if (i < length && now.isAir()) lv.setBlock(q, Blocks.CHAIN.defaultBlockState(), Block.UPDATE_CLIENTS);
            else if (i >= length && now.is(Blocks.CHAIN)) lv.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | 16);
        }
    }

    /** Takes down what is still the crane's. Keeps the list while part of it is not loaded. */
    static void takeDown(ServerLevel lv, Order o) {
        for (long l : o.crane) if (!net.indcomplex.core.ChunkGate.has(lv, BlockPos.of(l))) return;
        for (long l : o.crane) {
            BlockPos q = BlockPos.of(l);
            if (isCrane(lv.getBlockState(q))) lv.setBlock(q, Blocks.AIR.defaultBlockState(), Work.FLAGS);
        }
        o.crane = new long[0];
    }
}
