/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Towns, roads and railways knock over grass, flowers and trees while they are built. Those plants must not leave thousands of items
 *  on the ground (13,700 in one test world): a plant item that this mod's own code drops never enters the world, and leaves that
 *  decay far away from any player drop nothing. Plants that players break are not touched. */
public final class NoLitter {
    private NoLitter() {}
    private static final StackWalker W = StackWalker.getInstance();
    public static int stopped;

    public static void init() { NeoForge.EVENT_BUS.addListener(NoLitter::join); }

    static boolean plant(ItemStack s) {
        Item i = s.getItem();
        if (i == Items.WHEAT_SEEDS || i == Items.STICK || i == Items.APPLE || i == Items.SUGAR_CANE || i == Items.BAMBOO || i == Items.CACTUS || i == Items.SNOWBALL || i == Items.KELP) return true;
        if (!(i instanceof BlockItem b)) return false;
        Block k = b.getBlock();
        return k instanceof BushBlock || k instanceof LeavesBlock || k instanceof VineBlock;
    }

    private static void join(EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() || !(e.getEntity() instanceof ItemEntity it) || !(e.getLevel() instanceof ServerLevel lv) || it.getOwner() != null || !plant(it.getItem())) return;
        // only blocks that popped off: things handed to a player with a full inventory or spilled from a chest still drop
        if (!W.walk(st -> st.limit(40).anyMatch(f -> f.getMethodName().equals("popResource") || f.getMethodName().equals("dropResources")))) return;
        boolean mine = W.walk(st -> st.limit(90).anyMatch(f -> f.getClassName().startsWith("net.indcomplex.") && !f.getClassName().contains("NoLitter")));
        if (!mine) mine = !lv.hasNearbyAlivePlayer(it.getX(), it.getY(), it.getZ(), 48) && W.walk(st -> st.limit(60).anyMatch(f -> f.getClassName().endsWith("LeavesBlock")));
        if (mine) { stopped++; e.setCanceled(true); }
    }
}
